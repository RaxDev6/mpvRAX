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
import android.net.ConnectivityManager
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import fi.iki.elonen.NanoHTTPD
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.UUID

/**
 * High-performance embedded HTTP media server for DLNA/UPnP streaming over local Wi-Fi and Phone Hotspot.
 */
internal class CastMediaServer private constructor(
  private val appContext: Context,
  private val source: Uri,
  private val mimeType: String,
  private val contentLength: Long,
  private val token: String,
) : NanoHTTPD("0.0.0.0", 0) {

  override fun serve(session: IHTTPSession): Response {
    if (session.uri != "/$token" && session.uri != "/media/$token") {
      return textResponse(Response.Status.NOT_FOUND, "Not found")
    }

    if (session.method == Method.OPTIONS) {
      return newFixedLengthResponse(Response.Status.NO_CONTENT, mimeType, "").apply {
        addDlnaHeaders(this, contentLength)
      }
    }

    if (session.method != Method.GET && session.method != Method.HEAD) {
      return textResponse(Response.Status.METHOD_NOT_ALLOWED, "Method not allowed")
    }

    return runCatching {
      val range = session.headers["range"]
      if (range != null && range.startsWith("bytes=") && contentLength > 0L) {
        serveRange(session, range)
      } else {
        serveFull(session)
      }
    }.getOrElse { error ->
      Log.e(TAG, "Failed to serve DLNA Cast media", error)
      textResponse(Response.Status.INTERNAL_ERROR, "Unable to read media")
    }
  }

  private fun serveFull(session: IHTTPSession): Response {
    if (session.method == Method.HEAD) {
      return newFixedLengthResponse(Response.Status.OK, mimeType, "").apply {
        addDlnaHeaders(this, contentLength)
      }
    }

    val input = openAt(0L, contentLength) ?: return textResponse(Response.Status.NOT_FOUND, "Media unavailable")
    val response =
      if (contentLength > 0L) {
        newFixedLengthResponse(Response.Status.OK, mimeType, input, contentLength)
      } else {
        newChunkedResponse(Response.Status.OK, mimeType, input)
      }

    addDlnaHeaders(response, contentLength)
    return response
  }

  private fun serveRange(
    session: IHTTPSession,
    rangeHeader: String,
  ): Response {
    val value = rangeHeader.removePrefix("bytes=").substringBefore(',')
    val parts = value.split('-', limit = 2)
    val startText = parts.getOrElse(0) { "" }
    val endText = parts.getOrElse(1) { "" }

    val start =
      if (startText.isBlank()) {
        val suffix = endText.toLongOrNull() ?: return rangeNotSatisfiable()
        (contentLength - suffix).coerceAtLeast(0L)
      } else {
        startText.toLongOrNull() ?: return rangeNotSatisfiable()
      }

    val end =
      if (startText.isBlank()) {
        contentLength - 1L
      } else {
        (endText.toLongOrNull() ?: (contentLength - 1L)).coerceAtMost(contentLength - 1L)
      }

    if (start !in 0 until contentLength || end < start) return rangeNotSatisfiable()
    val length = end - start + 1L

    if (session.method == Method.HEAD) {
      return newFixedLengthResponse(Response.Status.PARTIAL_CONTENT, mimeType, "").apply {
        addDlnaHeaders(this, length)
        addHeader("Content-Range", "bytes $start-$end/$contentLength")
      }
    }

    val input = openAt(start, length) ?: return textResponse(Response.Status.NOT_FOUND, "Media unavailable")
    val response = newFixedLengthResponse(Response.Status.PARTIAL_CONTENT, mimeType, input, length)
    addDlnaHeaders(response, length)
    response.addHeader("Content-Range", "bytes $start-$end/$contentLength")
    return response
  }

  private fun openAt(offset: Long, maxBytes: Long): InputStream? {
    val streamHolder: CloseableStreamHolder =
      if (source.scheme == "file") {
        val path = source.path ?: return null
        val file = File(path)
        if (!file.exists()) return null
        val fis = FileInputStream(file)
        if (offset > 0L) fis.channel.position(offset)
        CloseableStreamHolder(fis, null)
      } else {
        val descriptor = appContext.contentResolver.openAssetFileDescriptor(source, "r") ?: return null
        val input = descriptor.createInputStream()
        var remaining = offset
        while (remaining > 0L) {
          val skipped = input.skip(remaining)
          if (skipped <= 0L) {
            input.close()
            descriptor.close()
            return null
          }
          remaining -= skipped
        }
        CloseableStreamHolder(input, descriptor)
      }

    return BoundedInputStream(streamHolder.input, maxBytes, streamHolder)
  }

  private class CloseableStreamHolder(
    val input: InputStream,
    val descriptor: android.content.res.AssetFileDescriptor?,
  ) {
    fun close() {
      runCatching { input.close() }
      runCatching { descriptor?.close() }
    }
  }

  private class BoundedInputStream(
    private val wrapped: InputStream,
    private val limit: Long,
    private val holder: CloseableStreamHolder,
  ) : FilterInputStream(wrapped) {
    private var bytesRead: Long = 0L

    override fun read(): Int {
      if (limit > 0 && bytesRead >= limit) return -1
      val b = super.read()
      if (b != -1) bytesRead++
      return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
      if (limit > 0 && bytesRead >= limit) return -1
      val maxToRead = if (limit > 0) (limit - bytesRead).coerceAtMost(len.toLong()).toInt() else len
      val count = super.read(b, off, maxToRead)
      if (count > 0) bytesRead += count
      return count
    }

    override fun close() {
      holder.close()
    }
  }

  private fun addDlnaHeaders(response: Response, length: Long) {
    response.addHeader("Accept-Ranges", "bytes")
    response.addHeader("transferMode.dlna.org", "Streaming")
    response.addHeader("contentFeatures.dlna.org", "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000")
    response.addHeader("realTimeInfo.dlna.org", "DLNA.ORG_TLSt=0")
    response.addHeader("Access-Control-Allow-Origin", "*")
    response.addHeader("Access-Control-Allow-Methods", "GET, HEAD, OPTIONS")
    response.addHeader("Access-Control-Allow-Headers", "Range, Content-Type, transferMode.dlna.org, getcontentFeatures.dlna.org")
    response.addHeader("Access-Control-Expose-Headers", "Content-Range, Accept-Ranges, Content-Length, Content-Type, transferMode.dlna.org, contentFeatures.dlna.org")
    if (length > 0L) {
      response.addHeader("Content-Length", length.toString())
    }
  }

  private fun rangeNotSatisfiable(): Response =
    textResponse(Response.Status.RANGE_NOT_SATISFIABLE, "Range not satisfiable").apply {
      addHeader("Content-Range", "bytes */$contentLength")
    }

  private fun textResponse(
    status: Response.IStatus,
    message: String,
  ): Response =
    newFixedLengthResponse(status, MIME_PLAINTEXT, message).apply {
      addHeader("Access-Control-Allow-Origin", "*")
    }

  companion object {
    private const val TAG = "CastMediaServer"

    @Volatile private var active: CastMediaServer? = null

    @Synchronized
    fun expose(
      context: Context,
      source: Uri,
      mimeType: String,
      targetDeviceHostIp: String? = null,
    ): String? {
      stop()
      val host = runCatching { findBestHostAddress(context, targetDeviceHostIp) }.getOrNull() ?: return null
      val token = UUID.randomUUID().toString().replace("-", "")
      val server =
        CastMediaServer(
          appContext = context.applicationContext,
          source = source,
          mimeType = mimeType,
          contentLength = runCatching { queryLength(context, source) }.getOrDefault(-1L),
          token = token,
        )
      return runCatching {
        server.start(SOCKET_READ_TIMEOUT, false)
        active = server
        "http://$host:${server.listeningPort}/media/$token"
      }.onFailure { error ->
        Log.e(TAG, "Unable to start Cast media server", error)
        server.stop()
      }.getOrNull()
    }

    @Synchronized
    fun stop() {
      active?.stop()
      active = null
    }

    private fun queryLength(
      context: Context,
      uri: Uri,
    ): Long {
      if (uri.scheme == "file") {
        val path = uri.path ?: return -1L
        val file = File(path)
        if (file.exists()) return file.length()
      }
      context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { descriptor ->
        if (descriptor.length >= 0L) return descriptor.length
      }
      return context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getLong(0) else -1L
      } ?: -1L
    }

    /**
     * Determines the exact local IPv4 address reachable by the target TV.
     * Prioritizes matching the target TV's /24 subnet on active network interfaces
     * (especially crucial for phone hotspot / softap interfaces).
     */
    private fun findBestHostAddress(
      context: Context,
      targetDeviceHostIp: String?,
    ): String? {
      val interfaces =
        runCatching {
          NetworkInterface.getNetworkInterfaces()?.asSequence()?.filter {
            it.isUp && !it.isLoopback && it.inetAddresses.hasMoreElements()
          }?.toList() ?: emptyList()
        }.getOrDefault(emptyList())

      val allIpv4s = mutableListOf<Pair<NetworkInterface, Inet4Address>>()
      for (iface in interfaces) {
        for (addr in iface.inetAddresses) {
          if (addr is Inet4Address && !addr.isLoopbackAddress) {
            allIpv4s.add(iface to addr)
          }
        }
      }

      // 1. Exact subnet match with target TV IP (e.g. 192.168.43.150 -> match 192.168.43.x)
      if (!targetDeviceHostIp.isNullOrBlank()) {
        val targetParts = targetDeviceHostIp.split(".")
        if (targetParts.size == 4) {
          val targetPrefix = "${targetParts[0]}.${targetParts[1]}.${targetParts[2]}."
          val matched = allIpv4s.firstOrNull { (_, addr) ->
            addr.hostAddress?.startsWith(targetPrefix) == true
          }
          if (matched != null) return matched.second.hostAddress
        }
      }

      // 2. Prefer known Hotspot / SoftAP / Wi-Fi interfaces
      val hotspotIfaceMatch = allIpv4s.firstOrNull { (iface, addr) ->
        val name = iface.name.lowercase()
        val isHotspotName = name.startsWith("ap") || name.startsWith("softap") || name.startsWith("wlan") ||
          name.startsWith("swlan") || name.startsWith("rndis") || name.startsWith("tether") || name.startsWith("p2p")
        isHotspotName && (addr.isSiteLocalAddress || isPrivateIpv4(addr.hostAddress))
      }
      if (hotspotIfaceMatch != null) return hotspotIfaceMatch.second.hostAddress

      // 3. Fallback to active ConnectivityManager site-local address
      val connectivity = context.getSystemService(ConnectivityManager::class.java)
      val linkProp = connectivity?.getLinkProperties(connectivity.activeNetwork)
      val cmAddress = linkProp?.linkAddresses?.asSequence()
        ?.map { it.address }
        ?.filterIsInstance<Inet4Address>()
        ?.firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
        ?.hostAddress
      if (cmAddress != null) return cmAddress

      // 4. Any private non-loopback IPv4 address
      return allIpv4s.firstOrNull { (_, addr) -> isPrivateIpv4(addr.hostAddress) }?.second?.hostAddress
        ?: allIpv4s.firstOrNull()?.second?.hostAddress
    }

    private fun isPrivateIpv4(ip: String?): Boolean {
      if (ip == null) return false
      return ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.") || ip.startsWith("169.254.")
    }
  }
}

