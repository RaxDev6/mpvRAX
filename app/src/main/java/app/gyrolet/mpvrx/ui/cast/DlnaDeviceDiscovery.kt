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
import android.net.wifi.WifiManager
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
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.Socket
import java.net.URI
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory

class DlnaDeviceDiscovery(
  private val context: Context,
) {
  private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
  private val okHttpClient =
    OkHttpClient.Builder()
      .connectTimeout(4, TimeUnit.SECONDS)
      .readTimeout(4, TimeUnit.SECONDS)
      .build()

  private val _devices = MutableStateFlow<List<DlnaDevice>>(emptyList())
  val devices: StateFlow<List<DlnaDevice>> = _devices.asStateFlow()

  private val _isSearching = MutableStateFlow(false)
  val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

  private val discoveredMap = ConcurrentHashMap<String, DlnaDevice>()
  private var discoveryJob: Job? = null
  private var multicastLock: WifiManager.MulticastLock? = null

  fun startDiscovery() {
    if (discoveryJob?.isActive == true) return
    _isSearching.value = true
    acquireMulticastLock()

    discoveryJob =
      scope.launch {
        try {
          // Launch multicast listener
          launch { listenForSsdp() }

          // Run discovery passes
          runDiscoveryPasses()

          // Periodic re-scan while active
          while (isActive) {
            delay(15_000)
            runDiscoveryPasses()
          }
        } catch (e: Exception) {
          Log.w(TAG, "Error in DLNA discovery loop", e)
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
    releaseMulticastLock()
    _isSearching.value = false
  }

  private suspend fun runDiscoveryPasses() {
    withContext(Dispatchers.IO) {
      // 1. Multicast SSDP M-SEARCH across all active network interfaces
      launch { searchMulticastSsdp() }

      // 2. Unicast SSDP and hotspot subnet probing (handles hotspot networks where multicast is filtered)
      launch { searchHotspotAndSubnetDevices() }
    }
  }

  private fun acquireMulticastLock() {
    try {
      val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
      multicastLock = wifi?.createMulticastLock("mpvRx_DlnaMulticastLock")?.apply {
        setReferenceCounted(true)
        acquire()
      }
    } catch (e: Exception) {
      Log.w(TAG, "Could not acquire MulticastLock", e)
    }
  }

  private fun releaseMulticastLock() {
    try {
      multicastLock?.let {
        if (it.isHeld) it.release()
      }
      multicastLock = null
    } catch (e: Exception) {
      Log.w(TAG, "Could not release MulticastLock", e)
    }
  }

  /**
   * Layer 1: Standard Multicast SSDP M-SEARCH
   * Broadcasts to 239.255.255.250:1900 on all valid interfaces.
   */
  private suspend fun searchMulticastSsdp() {
    val searchTargets =
      listOf(
        "urn:schemas-upnp-org:device:MediaRenderer:1",
        "urn:schemas-upnp-org:service:AVTransport:1",
        "urn:schemas-upnp-org:service:RenderingControl:1",
        "upnp:rootdevice",
        "ssdp:all",
      )

    withContext(Dispatchers.IO) {
      val interfaces = getActiveNetworkInterfaces()
      for (st in searchTargets) {
        val ssdpQuery =
          "M-SEARCH * HTTP/1.1\r\n" +
            "HOST: 239.255.255.250:1900\r\n" +
            "MAN: \"ssdp:discover\"\r\n" +
            "MX: 3\r\n" +
            "ST: $st\r\n" +
            "\r\n"
        val bytes = ssdpQuery.toByteArray(Charsets.UTF_8)
        val multicastGroup = InetAddress.getByName("239.255.255.250")

        // Try sending on each active interface
        for (iface in interfaces) {
          runCatching {
            DatagramSocket(null).use { socket ->
              socket.reuseAddress = true
              val bindAddr = iface.inetAddresses.asSequence().firstOrNull { it is Inet4Address }
              if (bindAddr != null) {
                socket.bind(InetSocketAddress(bindAddr, 0))
              }
              socket.broadcast = true
              socket.soTimeout = 2000

              val packet = DatagramPacket(bytes, bytes.size, multicastGroup, 1900)
              socket.send(packet)

              val receiveData = ByteArray(4096)
              val startTime = System.currentTimeMillis()
              while (System.currentTimeMillis() - startTime < 2500 && scope.isActive) {
                val receivePacket = DatagramPacket(receiveData, receiveData.size)
                try {
                  socket.receive(receivePacket)
                  val response = String(receivePacket.data, 0, receivePacket.length, Charsets.UTF_8)
                  parseSsdpHeader(response)
                } catch (_: Exception) {
                  break
                }
              }
            }
          }
        }
      }
    }
  }

  /**
   * Layer 2: Hotspot & Local Subnet Unicast SSDP and Probing.
   * On phone hotspot networks, Android OEM kernels often filter or drop multicast UDP packets
   * between host and tethered clients. Unicast SSDP M-SEARCH directly to target IP:1900
   * bypasses this restriction completely!
   */
  private suspend fun searchHotspotAndSubnetDevices() {
    withContext(Dispatchers.IO) {
      val localIpv4s = getLocalPrivateIpv4Addresses()
      if (localIpv4s.isEmpty()) return@withContext

      // Check ARP table for connected clients on hotspot
      val arpIps = getArpConnectedIps()

      val targetsToScan = mutableSetOf<String>()
      targetsToScan.addAll(arpIps)

      // Derive subnet /24 IP ranges for active private interfaces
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

      val semaphore = Semaphore(30) // Concurrent socket limit
      val unicastQuery =
        "M-SEARCH * HTTP/1.1\r\n" +
          "HOST: 239.255.255.250:1900\r\n" +
          "MAN: \"ssdp:discover\"\r\n" +
          "MX: 2\r\n" +
          "ST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n" +
          "\r\n"
      val queryBytes = unicastQuery.toByteArray(Charsets.UTF_8)

      // Common UPnP / DLNA descriptor ports used by Smart TVs
      val commonUpnpPorts = listOf(1900, 8008, 8080, 7676, 55000, 60000, 49152, 49153, 49154)
      val commonDescPaths =
        listOf(
          "/description.xml",
          "/device-desc.xml",
          "/upnp/dev/MediaRenderer/desc.xml",
          "/dmr.xml",
          "/rootDesc.xml",
          "/setup.xml",
          "/smp_2_",
          "/smp_4_",
        )

      // 1. Send Unicast SSDP packets to each IP in the subnet
      for (ip in targetsToScan) {
        launch {
          semaphore.withPermit {
            runCatching {
              DatagramSocket().use { socket ->
                socket.soTimeout = 1200
                val targetAddr = InetAddress.getByName(ip)
                val packet = DatagramPacket(queryBytes, queryBytes.size, targetAddr, 1900)
                socket.send(packet)

                val buffer = ByteArray(4096)
                val rxPacket = DatagramPacket(buffer, buffer.size)
                socket.receive(rxPacket)
                val response = String(rxPacket.data, 0, rxPacket.length, Charsets.UTF_8)
                parseSsdpHeader(response)
              }
            }
          }
        }
      }

      // 2. For ARP-connected clients or fast direct probe, check common HTTP ports if SSDP UDP is blocked
      for (ip in arpIps) {
        for (port in commonUpnpPorts) {
          if (port == 1900) continue
          launch {
            semaphore.withPermit {
              if (isPortOpen(ip, port, 400)) {
                for (path in commonDescPaths) {
                  val url = "http://$ip:$port$path"
                  fetchAndParseDeviceXml("probe:$url", url)
                }
              }
            }
          }
        }
      }
    }
  }

  private suspend fun listenForSsdp() {
    withContext(Dispatchers.IO) {
      runCatching {
        val multicastGroup = InetAddress.getByName("239.255.255.250")
        MulticastSocket(1900).use { socket ->
          socket.soTimeout = 5000
          runCatching { socket.joinGroup(multicastGroup) }

          val buffer = ByteArray(4096)
          while (scope.isActive) {
            try {
              val packet = DatagramPacket(buffer, buffer.size)
              socket.receive(packet)
              val message = String(packet.data, 0, packet.length, Charsets.UTF_8)
              if (message.contains("NOTIFY") || message.contains("HTTP/1.1 200 OK")) {
                parseSsdpHeader(message)
              }
            } catch (_: Exception) {
              delay(100)
            }
          }
        }
      }
    }
  }

  private fun parseSsdpHeader(response: String) {
    val lines = response.split("\r\n", "\n")
    var location: String? = null
    var usn: String? = null
    var nts: String? = null

    for (line in lines) {
      val parts = line.split(":", limit = 2)
      if (parts.size == 2) {
        val key = parts[0].trim().uppercase()
        val value = parts[1].trim()
        when (key) {
          "LOCATION" -> location = value
          "USN" -> usn = value
          "NTS" -> nts = value
        }
      }
    }

    if (nts == "ssdp:byebye" && usn != null) {
      discoveredMap.remove(usn)
      updateDeviceList()
      return
    }

    if (!location.isNullOrBlank()) {
      val deviceId = usn ?: location
      scope.launch(Dispatchers.IO) {
        fetchAndParseDeviceXml(deviceId, location)
      }
    }
  }

  private fun fetchAndParseDeviceXml(
    deviceId: String,
    locationUrl: String,
  ) {
    // If device already known, just update its lastSeen timestamp
    val existing = discoveredMap[deviceId]
    if (existing != null) {
      discoveredMap[deviceId] = existing.copy(lastSeen = System.currentTimeMillis())
      updateDeviceList()
      return
    }

    try {
      val request = Request.Builder().url(locationUrl).build()
      val response = okHttpClient.newCall(request).execute()
      if (!response.isSuccessful) return
      val xmlContent = response.body?.string() ?: return

      val dbf = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
      }
      val db = dbf.newDocumentBuilder()
      val doc = db.parse(ByteArrayInputStream(xmlContent.toByteArray(Charsets.UTF_8)))
      doc.documentElement.normalize()

      val rootUrl = URL(locationUrl)
      val baseUrlNode = doc.getElementsByTagName("URLBase").item(0)
      val baseUrlString = baseUrlNode?.textContent?.trim() ?: "${rootUrl.protocol}://${rootUrl.host}:${rootUrl.port}"

      val deviceNodes = doc.getElementsByTagName("device")
      if (deviceNodes.length == 0) return

      for (i in 0 until deviceNodes.length) {
        val deviceNode = deviceNodes.item(i) as? Element ?: continue

        val deviceType = getXmlChildText(deviceNode, "deviceType") ?: ""
        val friendlyName = getXmlChildText(deviceNode, "friendlyName") ?: ""
        val manufacturer = getXmlChildText(deviceNode, "manufacturer")
        val modelName = getXmlChildText(deviceNode, "modelName")
        val udn = getXmlChildText(deviceNode, "UDN") ?: deviceId

        var avTransportUrl: String? = null
        var renderingControlUrl: String? = null
        var connectionManagerUrl: String? = null
        var avTransportEventSubUrl: String? = null
        var renderingControlEventSubUrl: String? = null

        val services = deviceNode.getElementsByTagName("service")
        for (j in 0 until services.length) {
          val service = services.item(j) as? Element ?: continue
          val serviceType = getXmlChildText(service, "serviceType") ?: ""
          val controlUrlRaw = getXmlChildText(service, "controlURL") ?: ""
          val eventSubUrlRaw = getXmlChildText(service, "eventSubURL") ?: ""

          val resolvedControlUrl = resolveUrl(baseUrlString, locationUrl, controlUrlRaw)
          val resolvedEventSubUrl = if (eventSubUrlRaw.isNotBlank()) resolveUrl(baseUrlString, locationUrl, eventSubUrlRaw) else null

          when {
            serviceType.contains("AVTransport") -> {
              avTransportUrl = resolvedControlUrl
              avTransportEventSubUrl = resolvedEventSubUrl
            }
            serviceType.contains("RenderingControl") -> {
              renderingControlUrl = resolvedControlUrl
              renderingControlEventSubUrl = resolvedEventSubUrl
            }
            serviceType.contains("ConnectionManager") -> {
              connectionManagerUrl = resolvedControlUrl
            }
          }
        }

        // Only add devices that expose genuine AVTransport renderer capabilities
        if (!avTransportUrl.isNullOrBlank() && friendlyName.isNotBlank()) {
          val cleanFriendlyName = friendlyName.trim()
          val uniqueId = udn.ifBlank { deviceId }

          val dlnaDevice =
            DlnaDevice(
              id = uniqueId,
              friendlyName = cleanFriendlyName,
              manufacturer = manufacturer?.trim(),
              modelName = modelName?.trim(),
              deviceType = deviceType.trim(),
              locationUrl = locationUrl,
              avTransportControlUrl = avTransportUrl,
              renderingControlUrl = renderingControlUrl,
              connectionManagerUrl = connectionManagerUrl,
              avTransportEventSubUrl = avTransportEventSubUrl,
              renderingControlEventSubUrl = renderingControlEventSubUrl,
            )

          discoveredMap[uniqueId] = dlnaDevice
          updateDeviceList()
        }
      }
    } catch (e: Exception) {
      Log.d(TAG, "Could not fetch or parse device XML at $locationUrl: ${e.message}")
    }
  }

  private fun getXmlChildText(parent: Element, tagName: String): String? {
    val nodeList = parent.childNodes
    for (i in 0 until nodeList.length) {
      val node = nodeList.item(i)
      if (node.nodeType == Node.ELEMENT_NODE && (node.nodeName == tagName || node.nodeName.endsWith(":$tagName"))) {
        return node.textContent?.trim()
      }
    }
    return null
  }

  private fun resolveUrl(baseUrl: String, locationUrl: String, relativeUrl: String): String {
    if (relativeUrl.startsWith("http://") || relativeUrl.startsWith("https://")) {
      return relativeUrl
    }
    return try {
      val base = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
      URL(URL(locationUrl), relativeUrl).toString()
    } catch (_: Exception) {
      if (relativeUrl.startsWith("/")) {
        val uri = URL(locationUrl)
        "${uri.protocol}://${uri.host}:${uri.port}$relativeUrl"
      } else {
        "$baseUrl/$relativeUrl"
      }
    }
  }

  private fun updateDeviceList() {
    val cutoff = System.currentTimeMillis() - 120_000 // 2 minutes retention
    discoveredMap.entries.removeIf { it.value.lastSeen < cutoff }
    _devices.update { discoveredMap.values.sortedBy { it.friendlyName } }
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

  private fun getArpConnectedIps(): Set<String> {
    val ips = mutableSetOf<String>()
    try {
      val file = File("/proc/net/arp")
      if (file.exists() && file.canRead()) {
        file.forEachLine { line ->
          val tokens = line.split("\\s+".toRegex())
          if (tokens.size >= 4 && tokens[0] != "IP" && tokens[0].contains(".")) {
            val ip = tokens[0]
            val flags = tokens[2]
            // flag 0x2 = complete ARP entry
            if (flags != "0x0") {
              ips.add(ip)
            }
          }
        }
      }
    } catch (_: Exception) {}
    return ips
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
    private const val TAG = "DlnaDeviceDiscovery"
  }
}

