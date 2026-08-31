/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.cast

import java.util.Locale
import kotlin.math.abs

object DlnaMetadata {
  fun buildDidlLiteXml(
    title: String,
    mediaUrl: String,
    mimeType: String,
    durationMs: Long = 0L,
    sizeBytes: Long = -1L,
    creator: String? = null,
    albumArtUri: String? = null,
  ): String {
    val escapedTitle = escapeXml(title.ifBlank { "Media" })
    val escapedUrl = escapeXml(mediaUrl)
    val escapedMime = escapeXml(mimeType.ifBlank { "video/mp4" })
    val isAudio = mimeType.startsWith("audio/")

    val upnpClass = if (isAudio) "object.item.audioItem.musicTrack" else "object.item.videoItem.movie"
    val durationAttr = if (durationMs > 0L) " duration=\"${formatDuration(durationMs)}\"" else ""
    val sizeAttr = if (sizeBytes > 0L) " size=\"$sizeBytes\"" else ""
    val protocolInfo = "http-get:*:$escapedMime:DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000"

    val creatorTag = if (!creator.isNullOrBlank()) "<dc:creator>${escapeXml(creator)}</dc:creator>" else ""
    val albumArtTag = if (!albumArtUri.isNullOrBlank()) "<upnp:albumArtURI>${escapeXml(albumArtUri)}</upnp:albumArtURI>" else ""

    return """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/" xmlns:dlna="urn:schemas-dlna-org:metadata-1-0/" xmlns:sec="http://www.sec.co.kr/"><item id="0" parentID="-1" restricted="1"><dc:title>$escapedTitle</dc:title>$creatorTag<upnp:class>$upnpClass</upnp:class>$albumArtTag<res$durationAttr$sizeAttr protocolInfo="$protocolInfo">$escapedUrl</res></item></DIDL-Lite>"""
  }

  fun formatDuration(durationMs: Long): String {
    val totalSeconds = abs(durationMs / 1000).toInt()
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    val millis = (abs(durationMs) % 1000).toInt()
    return String.format(Locale.ROOT, "%02d:%02d:%02d.%03d", hours, minutes, seconds, millis)
  }

  fun escapeXml(input: String): String =
    input
      .replace("&", "&amp;")
      .replace("<", "&lt;")
      .replace(">", "&gt;")
      .replace("\"", "&quot;")
      .replace("'", "&apos;")
}

