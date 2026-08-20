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
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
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
      .connectTimeout(5, TimeUnit.SECONDS)
      .readTimeout(5, TimeUnit.SECONDS)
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
          launch { listenForSsdp() }
          searchSsdp()
        } catch (e: Exception) {
          Log.w(TAG, "Error in DLNA discovery", e)
        } finally {
          _isSearching.value = false
        }
      }
  }

  fun refresh() {
    scope.launch {
      searchSsdp()
    }
  }

  fun stopDiscovery() {
    discoveryJob?.cancel()
    discoveryJob = null
    releaseMulticastLock()
    _isSearching.value = false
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

  private suspend fun searchSsdp() {
    val searchTargets =
      listOf(
        "urn:schemas-upnp-org:device:MediaRenderer:1",
        "upnp:rootdevice",
      )

    withContext(Dispatchers.IO) {
      for (st in searchTargets) {
        val ssdpQuery =
          "M-SEARCH * HTTP/1.1\r\n" +
            "HOST: 239.255.255.250:1900\r\n" +
            "MAN: \"ssdp:discover\"\r\n" +
            "MX: 3\r\n" +
            "ST: $st\r\n" +
            "\r\n"

        val bytes = ssdpQuery.toByteArray(Charsets.UTF_8)
        runCatching {
          val multicastGroup = InetAddress.getByName("239.255.255.250")
          DatagramSocket().use { socket ->
            socket.broadcast = true
            socket.soTimeout = 2000
            val packet = DatagramPacket(bytes, bytes.size, multicastGroup, 1900)
            socket.send(packet)

            val receiveData = ByteArray(2048)
            val startTime = System.currentTimeMillis()
            while (System.currentTimeMillis() - startTime < 3000) {
              val receivePacket = DatagramPacket(receiveData, receiveData.size)
              try {
                socket.receive(receivePacket)
                val response = String(receivePacket.data, 0, receivePacket.length, Charsets.UTF_8)
                parseSsdpHeader(response)
              } catch (e: Exception) {
                // Timeout or socket closed
                break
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

          val buffer = ByteArray(2048)
          while (scope.isActive) {
            try {
              val packet = DatagramPacket(buffer, buffer.size)
              socket.receive(packet)
              val message = String(packet.data, 0, packet.length, Charsets.UTF_8)
              if (message.contains("NOTIFY") || message.contains("HTTP/1.1 200 OK")) {
                parseSsdpHeader(message)
              }
            } catch (e: Exception) {
              // Timeout loop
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
    if (discoveredMap.containsKey(deviceId)) {
      discoveredMap[deviceId]?.let { existing ->
        discoveredMap[deviceId] = existing.copy(lastSeen = System.currentTimeMillis())
      }
      updateDeviceList()
      return
    }

    try {
      val request = Request.Builder().url(locationUrl).build()
      val response = okHttpClient.newCall(request).execute()
      if (!response.isSuccessful) return
      val xmlContent = response.body?.string() ?: return

      val dbf = DocumentBuilderFactory.newInstance()
      dbf.isNamespaceAware = true
      val db = dbf.newDocumentBuilder()
      val doc = db.parse(ByteArrayInputStream(xmlContent.toByteArray(Charsets.UTF_8)))
      doc.documentElement.normalize()

      val rootUrl = URL(locationUrl)
      val baseUrlNode = doc.getElementsByTagName("URLBase").item(0)
      val baseUrlString = baseUrlNode?.textContent?.trim() ?: "${rootUrl.protocol}://${rootUrl.host}:${rootUrl.port}"

      val deviceNode = doc.getElementsByTagName("device").item(0) as? Element ?: return
      val deviceType = getXmlChildText(deviceNode, "deviceType") ?: ""
      val friendlyName = getXmlChildText(deviceNode, "friendlyName") ?: ""
      val manufacturer = getXmlChildText(deviceNode, "manufacturer")
      val modelName = getXmlChildText(deviceNode, "modelName")

      // Only add devices that are MediaRenderers or contain AVTransport service
      var avTransportUrl: String? = null
      var renderingControlUrl: String? = null
      var connectionManagerUrl: String? = null

      val services = doc.getElementsByTagName("service")
      for (i in 0 until services.length) {
        val service = services.item(i) as? Element ?: continue
        val serviceType = getXmlChildText(service, "serviceType") ?: ""
        val controlUrlRaw = getXmlChildText(service, "controlURL") ?: ""

        val resolvedControlUrl = resolveUrl(baseUrlString, locationUrl, controlUrlRaw)

        when {
          serviceType.contains("AVTransport") -> avTransportUrl = resolvedControlUrl
          serviceType.contains("RenderingControl") -> renderingControlUrl = resolvedControlUrl
          serviceType.contains("ConnectionManager") -> connectionManagerUrl = resolvedControlUrl
        }
      }

      if (!avTransportUrl.isNullOrBlank() && friendlyName.isNotBlank()) {
        val dlnaDevice =
          DlnaDevice(
            id = deviceId,
            friendlyName = friendlyName,
            manufacturer = manufacturer,
            modelName = modelName,
            locationUrl = locationUrl,
            avTransportControlUrl = avTransportUrl,
            renderingControlUrl = renderingControlUrl,
            connectionManagerUrl = connectionManagerUrl,
          )
        discoveredMap[deviceId] = dlnaDevice
        updateDeviceList()
      }
    } catch (e: Exception) {
      Log.d(TAG, "Could not fetch or parse device XML at $locationUrl", e)
    }
  }

  private fun getXmlChildText(parent: Element, tagName: String): String? {
    val nodeList = parent.getElementsByTagName(tagName)
    if (nodeList.length > 0) {
      return nodeList.item(0).textContent?.trim()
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
    } catch (e: Exception) {
      if (relativeUrl.startsWith("/")) {
        val uri = URL(locationUrl)
        "${uri.protocol}://${uri.host}:${uri.port}$relativeUrl"
      } else {
        "$baseUrl/$relativeUrl"
      }
    }
  }

  private fun updateDeviceList() {
    val cutoff = System.currentTimeMillis() - 120_000 // Remove devices not seen in 2 minutes
    discoveredMap.entries.removeIf { it.value.lastSeen < cutoff }
    _devices.update { discoveredMap.values.sortedBy { it.friendlyName } }
  }

  companion object {
    private const val TAG = "DlnaDeviceDiscovery"
  }
}
