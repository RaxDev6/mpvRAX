/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.cast

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Discovers Google Cast / Chromecast / Android TV / Google TV devices over local Wi-Fi and Phone Hotspots.
 * Uses a dual-strategy:
 * 1. Multicast mDNS (_googlecast._tcp.local)
 * 2. Hotspot Subnet Unicast mDNS & DIAL probing (HTTP 8008)
 */
class GoogleCastDiscovery(
  private val context: Context,
) {
  private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
  private val okHttpClient =
    OkHttpClient.Builder()
      .connectTimeout(3, TimeUnit.SECONDS)
      .readTimeout(3, TimeUnit.SECONDS)
      .build()

  private val _devices = MutableStateFlow<List<CastDevice>>(emptyList())
  val devices: StateFlow<List<CastDevice>> = _devices.asStateFlow()

  private val _isSearching = MutableStateFlow(false)
  val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

  private val discoveredMap = ConcurrentHashMap<String, CastDevice>()
  private var discoveryJob: Job? = null

  fun startDiscovery() {
    if (discoveryJob?.isActive == true) return
    _isSearching.value = true

    discoveryJob =
      scope.launch {
        try {
          launch { listenForMdns() }
          runDiscoveryPasses()

          while (isActive) {
            delay(15_000)
            runDiscoveryPasses()
          }
        } catch (e: Exception) {
          Log.w(TAG, "Error in Google Cast discovery", e)
        } finally {
          _isSearching.value = false
        }
      }
  }

  fun refresh() {
    scope.launch {
      _isSearching.value = true
      try {
        runDiscoveryPasses()
      } finally {
        _isSearching.value = false
      }
    }
  }

  fun stopDiscovery() {
    discoveryJob?.cancel()
    discoveryJob = null
    _isSearching.value = false
  }

  private suspend fun runDiscoveryPasses() {
    withContext(Dispatchers.IO) {
      launch { searchMulticastMdns() }
      launch { searchHotspotSubnetMdnsAndDial() }
    }
  }

  /**
   * Layer 1: Multicast mDNS Query on 224.0.0.251:5353 for _googlecast._tcp.local
   */
  private suspend fun searchMulticastMdns() {
    val queryBytes = buildMdnsQuery("_googlecast._tcp.local") ?: return
    val mdnsGroup = InetAddress.getByName("224.0.0.251")

    withContext(Dispatchers.IO) {
      val interfaces = getActiveNetworkInterfaces()
      for (iface in interfaces) {
        runCatching {
          DatagramSocket(null).use { socket ->
            socket.reuseAddress = true
            val bindAddr = iface.inetAddresses.asSequence().firstOrNull { it is Inet4Address }
            if (bindAddr != null) {
              socket.bind(InetSocketAddress(bindAddr, 0))
            }
            socket.soTimeout = 2000
            val packet = DatagramPacket(queryBytes, queryBytes.size, mdnsGroup, 5353)
            socket.send(packet)

            val buffer = ByteArray(4096)
            val startTime = System.currentTimeMillis()
            while (System.currentTimeMillis() - startTime < 2500 && scope.isActive) {
              val rxPacket = DatagramPacket(buffer, buffer.size)
              try {
                socket.receive(rxPacket)
                parseMdnsResponse(rxPacket.data, rxPacket.length, rxPacket.address.hostAddress ?: "")
              } catch (_: Exception) {
                break
              }
            }
          }
        }
      }
    }
  }

  /**
   * Layer 2: Hotspot & Subnet Unicast mDNS & DIAL Probing (Port 8008)
   * Sends unicast mDNS queries and probes DIAL HTTP endpoints across the private subnet.
   */
  private suspend fun searchHotspotSubnetMdnsAndDial() {
    withContext(Dispatchers.IO) {
      val localIpv4s = getLocalPrivateIpv4Addresses()
      if (localIpv4s.isEmpty()) return@withContext

      val queryBytes = buildMdnsQuery("_googlecast._tcp.local") ?: return@withContext
      val targetsToScan = mutableSetOf<String>()

      for (localIp in localIpv4s) {
        val hostAddress = localIp.hostAddress ?: continue
        val ipParts = hostAddress.split(".")
        if (ipParts.size == 4) {
          val prefix = "${ipParts[0]}.${ipParts[1]}.${ipParts[2]}"
          val selfLastOctet = ipParts[3].toIntOrNull() ?: 1
          for (i in 1..254) {
            if (i != selfLastOctet) {
              targetsToScan.add("$prefix.$i")
            }
          }
        }
      }

      val semaphore = Semaphore(25)

      // 1. Unicast mDNS
      for (ip in targetsToScan) {
        launch {
          semaphore.withPermit {
            runCatching {
              DatagramSocket().use { socket ->
                socket.soTimeout = 1200
                val targetAddr = InetAddress.getByName(ip)
                val packet = DatagramPacket(queryBytes, queryBytes.size, targetAddr, 5353)
                socket.send(packet)

                val buffer = ByteArray(4096)
                val rxPacket = DatagramPacket(buffer, buffer.size)
                socket.receive(rxPacket)
                parseMdnsResponse(rxPacket.data, rxPacket.length, ip)
              }
            }
          }
        }
      }

      // 2. DIAL Probing on Port 8008
      for (ip in targetsToScan) {
        launch {
          semaphore.withPermit {
            if (isPortOpen(ip, 8008, 400)) {
              probeDialEndpoint(ip)
            }
          }
        }
      }
    }
  }

  private suspend fun listenForMdns() {
    withContext(Dispatchers.IO) {
      runCatching {
        val mdnsGroup = InetAddress.getByName("224.0.0.251")
        MulticastSocket(5353).use { socket ->
          socket.soTimeout = 5000
          runCatching { socket.joinGroup(mdnsGroup) }

          val buffer = ByteArray(4096)
          while (scope.isActive) {
            try {
              val packet = DatagramPacket(buffer, buffer.size)
              socket.receive(packet)
              parseMdnsResponse(packet.data, packet.length, packet.address.hostAddress ?: "")
            } catch (_: Exception) {
              delay(100)
            }
          }
        }
      }
    }
  }

  private fun probeDialEndpoint(ip: String) {
    // Try eureka_info first (Chromecast setup endpoint)
    runCatching {
      val request = Request.Builder().url("http://$ip:8008/setup/eureka_info?params=name,model_name,build_info").build()
      val response = okHttpClient.newCall(request).execute()
      if (response.isSuccessful) {
        val body = response.body?.string() ?: ""
        if (body.startsWith("{")) {
          val json = JSONObject(body)
          val name = json.optString("name", "").ifBlank { "Chromecast ($ip)" }
          val model = json.optString("model_name", "Chromecast")
          val id = "cast:$ip:8009"

          addOrUpdateDevice(
            CastDevice(
              id = id,
              name = name,
              protocol = CastProtocol.GOOGLE_CAST,
              hostIp = ip,
              port = 8009,
              manufacturer = "Google Inc.",
              modelName = model,
              googleCastDevice = GoogleCastDeviceInfo(
                host = ip,
                port = 8009,
                friendlyName = name,
                model = model,
                id = id,
                dialUrl = "http://$ip:8008/apps",
              ),
            ),
          )
          return
        }
      }
    }

    // Fallback: SSDP device description from port 8008
    runCatching {
      val request = Request.Builder().url("http://$ip:8008/ssdp/device-desc.xml").build()
      val response = okHttpClient.newCall(request).execute()
      if (response.isSuccessful) {
        val xml = response.body?.string() ?: ""
        val dbf = DocumentBuilderFactory.newInstance()
        val doc = dbf.newDocumentBuilder().parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
        val friendlyName = doc.getElementsByTagName("friendlyName").item(0)?.textContent?.trim()
        val modelName = doc.getElementsByTagName("modelName").item(0)?.textContent?.trim()
        val udn = doc.getElementsByTagName("UDN").item(0)?.textContent?.trim()

        if (!friendlyName.isNullOrBlank()) {
          val id = udn ?: "cast:$ip:8009"
          addOrUpdateDevice(
            CastDevice(
              id = id,
              name = friendlyName,
              protocol = CastProtocol.GOOGLE_CAST,
              hostIp = ip,
              port = 8009,
              manufacturer = "Google",
              modelName = modelName ?: "Chromecast",
              googleCastDevice = GoogleCastDeviceInfo(
                host = ip,
                port = 8009,
                friendlyName = friendlyName,
                model = modelName,
                id = id,
                dialUrl = "http://$ip:8008/apps",
              ),
            ),
          )
        }
      }
    }
  }

  private fun parseMdnsResponse(data: ByteArray, length: Int, sourceIp: String) {
    if (length < 12) return
    try {
      val str = String(data, 0, length, Charsets.ISO_8859_1)
      if (!str.contains("_googlecast") && !str.contains("fn=")) return

      // Simple, fast extraction of mDNS TXT records
      val fnIdx = str.indexOf("fn=")
      var friendlyName = ""
      if (fnIdx != -1) {
        val end = str.indexOfAny(charArrayOf('\u0000', '\u0001', '\u0002', '\n', '\r'), fnIdx)
        friendlyName = if (end != -1) str.substring(fnIdx + 3, end) else str.substring(fnIdx + 3)
      }

      val mdIdx = str.indexOf("md=")
      var modelName: String? = null
      if (mdIdx != -1) {
        val end = str.indexOfAny(charArrayOf('\u0000', '\u0001', '\u0002', '\n', '\r'), mdIdx)
        modelName = if (end != -1) str.substring(mdIdx + 3, end) else str.substring(mdIdx + 3)
      }

      val idIdx = str.indexOf("id=")
      var deviceId: String? = null
      if (idIdx != -1) {
        val end = str.indexOfAny(charArrayOf('\u0000', '\u0001', '\u0002', '\n', '\r'), idIdx)
        deviceId = if (end != -1) str.substring(idIdx + 3, end) else str.substring(idIdx + 3)
      }

      val cleanName = friendlyName.trim().ifBlank { modelName?.trim() ?: "Google Cast ($sourceIp)" }
      val cleanId = deviceId?.trim()?.ifBlank { "cast:$sourceIp:8009" } ?: "cast:$sourceIp:8009"

      if (sourceIp.isNotBlank() && sourceIp != "0.0.0.0") {
        addOrUpdateDevice(
          CastDevice(
            id = cleanId,
            name = cleanName,
            protocol = CastProtocol.GOOGLE_CAST,
            hostIp = sourceIp,
            port = 8009,
            manufacturer = "Google",
            modelName = modelName?.trim(),
            googleCastDevice = GoogleCastDeviceInfo(
              host = sourceIp,
              port = 8009,
              friendlyName = cleanName,
              model = modelName?.trim(),
              id = cleanId,
            ),
          ),
        )
      }
    } catch (e: Exception) {
      Log.d(TAG, "Error parsing mDNS packet: ${e.message}")
    }
  }

  private fun addOrUpdateDevice(device: CastDevice) {
    discoveredMap[device.id] = device.copy(lastSeen = System.currentTimeMillis())
    updateDeviceList()
  }

  private fun updateDeviceList() {
    val cutoff = System.currentTimeMillis() - 120_000
    discoveredMap.entries.removeIf { it.value.lastSeen < cutoff }
    _devices.update { discoveredMap.values.sortedBy { it.name } }
  }

  private fun buildMdnsQuery(serviceName: String): ByteArray? {
    return try {
      val baos = ByteArrayOutputStream()
      val dos = DataOutputStream(baos)

      dos.writeShort(0x0000) // Transaction ID
      dos.writeShort(0x0000) // Flags: standard query
      dos.writeShort(0x0001) // Questions: 1
      dos.writeShort(0x0000) // Answer RRs
      dos.writeShort(0x0000) // Authority RRs
      dos.writeShort(0x0000) // Additional RRs

      // QNAME: e.g. _googlecast._tcp.local
      for (part in serviceName.split(".")) {
        val bytes = part.toByteArray(Charsets.UTF_8)
        dos.writeByte(bytes.size)
        dos.write(bytes)
      }
      dos.writeByte(0x00) // End of QNAME

      dos.writeShort(0x000c) // QTYPE: PTR (12)
      dos.writeShort(0x0001) // QCLASS: IN (1)

      dos.flush()
      baos.toByteArray()
    } catch (_: Exception) {
      null
    }
  }

  private fun getActiveNetworkInterfaces(): List<NetworkInterface> {
    return runCatching {
      NetworkInterface.getNetworkInterfaces()?.asSequence()?.filter {
        it.isUp && !it.isLoopback && it.inetAddresses.hasMoreElements()
      }?.toList() ?: emptyList()
    }.getOrDefault(emptyList())
  }

  private fun getLocalPrivateIpv4Addresses(): List<Inet4Address> {
    val result = mutableListOf<Inet4Address>()
    for (iface in getActiveNetworkInterfaces()) {
      for (addr in iface.inetAddresses) {
        if (addr is Inet4Address && !addr.isLoopbackAddress) {
          if (addr.isSiteLocalAddress || addr.isLinkLocalAddress || isPrivateIpv4(addr.hostAddress)) {
            result.add(addr)
          }
        }
      }
    }
    return result
  }

  private fun isPrivateIpv4(ip: String?): Boolean {
    if (ip == null) return false
    return ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.") || ip.startsWith("169.254.")
  }

  private fun isPortOpen(ip: String, port: Int, timeoutMs: Int): Boolean {
    return try {
      Socket().use { socket ->
        socket.connect(InetSocketAddress(ip, port), timeoutMs)
        true
      }
    } catch (_: Exception) {
      false
    }
  }

  companion object {
    private const val TAG = "GoogleCastDiscovery"
  }
}
