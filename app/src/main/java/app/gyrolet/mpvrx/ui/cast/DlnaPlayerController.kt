/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.cast

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory

data class DlnaPositionInfo(
  val trackDurationMs: Long = 0L,
  val relTimeMs: Long = 0L,
)

data class DlnaTransportInfo(
  val state: String = "STOPPED", // PLAYING, PAUSED_PLAYBACK, STOPPED, TRANSITIONING
  val status: String = "OK",
)

class DlnaPlayerController(
  private val device: DlnaDevice,
) {
  private val client =
    OkHttpClient.Builder()
      .connectTimeout(5, TimeUnit.SECONDS)
      .readTimeout(5, TimeUnit.SECONDS)
      .writeTimeout(5, TimeUnit.SECONDS)
      .build()

  private val mediaTypeXml = "text/xml; charset=\"utf-8\"".toMediaType()

  suspend fun setAvTransportUri(
    mediaUrl: String,
    title: String,
    mimeType: String,
    durationMs: Long = 0L,
  ): Boolean =
    withContext(Dispatchers.IO) {
      val didlLite = DlnaMetadata.buildDidlLiteXml(title, mediaUrl, mimeType, durationMs)
      val escapedDidl = DlnaMetadata.buildDidlLiteXml(title, mediaUrl, mimeType, durationMs)
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

      val soapBody =
        """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
  <s:Body>
    <u:SetAVTransportURI xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
      <InstanceID>0</InstanceID>
      <CurrentURI>${escapeXmlText(mediaUrl)}</CurrentURI>
      <CurrentURIMetaData>$escapedDidl</CurrentURIMetaData>
    </u:SetAVTransportURI>
  </s:Body>
</s:Envelope>"""

      executeSoapAction(
        controlUrl = device.avTransportControlUrl,
        soapAction = "urn:schemas-upnp-org:service:AVTransport:1#SetAVTransportURI",
        soapBody = soapBody,
      )
    }

  suspend fun play(): Boolean =
    withContext(Dispatchers.IO) {
      val soapBody =
        """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
  <s:Body>
    <u:Play xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
      <InstanceID>0</InstanceID>
      <Speed>1</Speed>
    </u:Play>
  </s:Body>
</s:Envelope>"""

      executeSoapAction(
        controlUrl = device.avTransportControlUrl,
        soapAction = "urn:schemas-upnp-org:service:AVTransport:1#Play",
        soapBody = soapBody,
      )
    }

  suspend fun pause(): Boolean =
    withContext(Dispatchers.IO) {
      val soapBody =
        """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
  <s:Body>
    <u:Pause xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
      <InstanceID>0</InstanceID>
    </u:Pause>
  </s:Body>
</s:Envelope>"""

      executeSoapAction(
        controlUrl = device.avTransportControlUrl,
        soapAction = "urn:schemas-upnp-org:service:AVTransport:1#Pause",
        soapBody = soapBody,
      )
    }

  suspend fun stop(): Boolean =
    withContext(Dispatchers.IO) {
      val soapBody =
        """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
  <s:Body>
    <u:Stop xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
      <InstanceID>0</InstanceID>
    </u:Stop>
  </s:Body>
</s:Envelope>"""

      executeSoapAction(
        controlUrl = device.avTransportControlUrl,
        soapAction = "urn:schemas-upnp-org:service:AVTransport:1#Stop",
        soapBody = soapBody,
      )
    }

  suspend fun seekTo(positionMs: Long): Boolean =
    withContext(Dispatchers.IO) {
      val targetTime = formatHhMmSs(positionMs)
      val soapBody =
        """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
  <s:Body>
    <u:Seek xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
      <InstanceID>0</InstanceID>
      <Unit>REL_TIME</Unit>
      <Target>$targetTime</Target>
    </u:Seek>
  </s:Body>
</s:Envelope>"""

      executeSoapAction(
        controlUrl = device.avTransportControlUrl,
        soapAction = "urn:schemas-upnp-org:service:AVTransport:1#Seek",
        soapBody = soapBody,
      )
    }

  suspend fun getPositionInfo(): DlnaPositionInfo? =
    withContext(Dispatchers.IO) {
      val soapBody =
        """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
  <s:Body>
    <u:GetPositionInfo xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
      <InstanceID>0</InstanceID>
    </u:GetPositionInfo>
  </s:Body>
</s:Envelope>"""

      val responseXml =
        executeSoapRequest(
          controlUrl = device.avTransportControlUrl,
          soapAction = "urn:schemas-upnp-org:service:AVTransport:1#GetPositionInfo",
          soapBody = soapBody,
        ) ?: return@withContext null

      try {
        val trackDurationStr = extractXmlTag(responseXml, "TrackDuration") ?: "00:00:00"
        val relTimeStr = extractXmlTag(responseXml, "RelTime") ?: "00:00:00"

        DlnaPositionInfo(
          trackDurationMs = parseHhMmSsToMs(trackDurationStr),
          relTimeMs = parseHhMmSsToMs(relTimeStr),
        )
      } catch (e: Exception) {
        Log.w(TAG, "Error parsing GetPositionInfo XML", e)
        null
      }
    }

  suspend fun getTransportInfo(): DlnaTransportInfo? =
    withContext(Dispatchers.IO) {
      val soapBody =
        """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
  <s:Body>
    <u:GetTransportInfo xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
      <InstanceID>0</InstanceID>
    </u:GetTransportInfo>
  </s:Body>
</s:Envelope>"""

      val responseXml =
        executeSoapRequest(
          controlUrl = device.avTransportControlUrl,
          soapAction = "urn:schemas-upnp-org:service:AVTransport:1#GetTransportInfo",
          soapBody = soapBody,
        ) ?: return@withContext null

      try {
        val state = extractXmlTag(responseXml, "CurrentTransportState") ?: "STOPPED"
        val status = extractXmlTag(responseXml, "CurrentTransportStatus") ?: "OK"
        DlnaTransportInfo(state = state, status = status)
      } catch (e: Exception) {
        Log.w(TAG, "Error parsing GetTransportInfo XML", e)
        null
      }
    }

  suspend fun setVolume(volume0to100: Int): Boolean =
    withContext(Dispatchers.IO) {
      val controlUrl = device.renderingControlUrl ?: return@withContext false
      val desired = volume0to100.coerceIn(0, 100)
      val soapBody =
        """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
  <s:Body>
    <u:SetVolume xmlns:u="urn:schemas-upnp-org:service:RenderingControl:1">
      <InstanceID>0</InstanceID>
      <Channel>Master</Channel>
      <DesiredVolume>$desired</DesiredVolume>
    </u:SetVolume>
  </s:Body>
</s:Envelope>"""

      executeSoapAction(
        controlUrl = controlUrl,
        soapAction = "urn:schemas-upnp-org:service:RenderingControl:1#SetVolume",
        soapBody = soapBody,
      )
    }

  suspend fun getVolume(): Int? =
    withContext(Dispatchers.IO) {
      val controlUrl = device.renderingControlUrl ?: return@withContext null
      val soapBody =
        """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
  <s:Body>
    <u:GetVolume xmlns:u="urn:schemas-upnp-org:service:RenderingControl:1">
      <InstanceID>0</InstanceID>
      <Channel>Master</Channel>
    </u:GetVolume>
  </s:Body>
</s:Envelope>"""

      val responseXml =
        executeSoapRequest(
          controlUrl = controlUrl,
          soapAction = "urn:schemas-upnp-org:service:RenderingControl:1#GetVolume",
          soapBody = soapBody,
        ) ?: return@withContext null

      extractXmlTag(responseXml, "CurrentVolume")?.toIntOrNull()
    }

  private fun executeSoapAction(
    controlUrl: String,
    soapAction: String,
    soapBody: String,
  ): Boolean {
    val response = executeSoapRequest(controlUrl, soapAction, soapBody)
    return response != null && !response.contains("Fault")
  }

  private fun executeSoapRequest(
    controlUrl: String,
    soapAction: String,
    soapBody: String,
  ): String? {
    return try {
      val request =
        Request.Builder()
          .url(controlUrl)
          .addHeader("SOAPAction", "\"$soapAction\"")
          .post(soapBody.toRequestBody(mediaTypeXml))
          .build()

      val response = client.newCall(request).execute()
      response.body?.string()
    } catch (e: Exception) {
      Log.w(TAG, "SOAP request failed: $soapAction at $controlUrl", e)
      null
    }
  }

  private fun extractXmlTag(xml: String, tagName: String): String? {
    val openTag = "<$tagName>"
    val closeTag = "</$tagName>"
    val startIndex = xml.indexOf(openTag)
    if (startIndex != -1) {
      val endIndex = xml.indexOf(closeTag, startIndex + openTag.length)
      if (endIndex != -1) {
        return xml.substring(startIndex + openTag.length, endIndex).trim()
      }
    }
    return try {
      val dbf = DocumentBuilderFactory.newInstance()
      dbf.isNamespaceAware = false
      val doc = dbf.newDocumentBuilder().parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
      val nodes = doc.getElementsByTagName(tagName)
      if (nodes.length > 0) nodes.item(0).textContent?.trim() else null
    } catch (e: Exception) {
      null
    }
  }

  private fun formatHhMmSs(timeMs: Long): String {
    val totalSeconds = (timeMs / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.ROOT, "%02d:%02d:%02d", hours, minutes, seconds)
  }

  private fun parseHhMmSsToMs(timeStr: String): Long {
    val parts = timeStr.split(":", limit = 3)
    if (parts.size != 3) return 0L
    val hours = parts[0].toLongOrNull() ?: 0L
    val minutes = parts[1].toLongOrNull() ?: 0L
    val secondsWithMs = parts[2].toDoubleOrNull() ?: 0.0
    return (hours * 3600 + minutes * 60 + secondsWithMs).toLong() * 1000L
  }

  private fun escapeXmlText(text: String): String =
    text
      .replace("&", "&amp;")
      .replace("<", "&lt;")
      .replace(">", "&gt;")
      .replace("\"", "&quot;")

  companion object {
    private const val TAG = "DlnaPlayerController"
  }
}
