/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.browser.components

import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.domain.media.model.Video
import app.gyrolet.mpvrx.ui.theme.AppShapeScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

object VideoQualityCache {
  private val cache = ConcurrentHashMap<String, String>()

  fun getQualityLabel(video: Video): String? {
    if (video.isAudio) return null
    return cache[video.path] ?: parseQuality(video)?.also { cache[video.path] = it }
  }

  fun putQualityLabel(path: String, quality: String) {
    if (path.isNotBlank() && quality.isNotBlank()) {
      cache[path] = quality
    }
  }

  fun parseQuality(video: Video): String? {
    val w = video.width
    val h = video.height
    if (w > 0 && h > 0) {
      return formatQuality(w, h)
    }

    val rawRes = video.resolution.substringBefore("@").trim()
    if (rawRes.isNotBlank() && rawRes != "--") {
      if (rawRes.contains("x", ignoreCase = true)) {
        val parts = rawRes.split("x", "X")
        val parsedW = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: 0
        val parsedH = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 0
        if (parsedW > 0 && parsedH > 0) {
          return formatQuality(parsedW, parsedH)
        }
      }
      val heightOnly = rawRes.removeSuffix("p").removeSuffix("P").toIntOrNull()
      if (heightOnly != null && heightOnly > 0) {
        return formatQualityFromHeight(heightOnly)
      }
    }
    return null
  }

  fun formatQuality(width: Int, height: Int): String? {
    if (width <= 0 || height <= 0) return null
    val shortSide = minOf(width, height)
    val longSide = maxOf(width, height)
    return when {
      longSide >= 7000 || shortSide >= 3800 -> "8K"
      longSide >= 3600 || shortSide >= 2000 -> "4K"
      longSide >= 2300 || shortSide >= 1300 -> "1440p"
      longSide >= 1650 || shortSide >= 900 -> "1080p"
      longSide >= 1100 || shortSide >= 650 -> "720p"
      longSide >= 700 || shortSide >= 420 -> "480p"
      longSide >= 500 || shortSide >= 300 -> "360p"
      longSide >= 320 || shortSide >= 200 -> "240p"
      shortSide in 1..199 -> "144p"
      else -> null
    }
  }

  fun formatQualityFromHeight(height: Int): String? {
    if (height <= 0) return null
    return when {
      height >= 3800 -> "8K"
      height >= 2000 -> "4K"
      height >= 1300 -> "1440p"
      height >= 900 -> "1080p"
      height >= 650 -> "720p"
      height >= 420 -> "480p"
      height >= 300 -> "360p"
      height >= 200 -> "240p"
      else -> "144p"
    }
  }

  fun invalidate(path: String) {
    cache.remove(path)
  }
}

/**
 * Reusable video quality badge displayed at the top-right corner of video thumbnails.
 */
@Composable
fun VideoQualityBadge(
  qualityLabel: String?,
  modifier: Modifier = Modifier,
) {
  if (qualityLabel.isNullOrBlank()) return

  Box(
    modifier =
      modifier
        .padding(6.dp)
        .clip(AppShapeScale.extraSmall)
        .background(Color.Black.copy(alpha = 0.65f))
        .padding(horizontal = 6.dp, vertical = 2.dp),
  ) {
    Text(
      text = qualityLabel,
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
      color = Color.White,
      maxLines = 1,
    )
  }
}

/**
 * Convenience VideoQualityBadge overload for Video entities.
 */
@Composable
fun VideoQualityBadge(
  video: Video?,
  modifier: Modifier = Modifier,
) {
  if (video == null || video.isAudio) return

  val context = LocalContext.current
  var qualityLabel by remember(video.path, video.width, video.height, video.resolution, video.dateModified) {
    mutableStateOf(VideoQualityCache.getQualityLabel(video))
  }

  LaunchedEffect(video.path, video.width, video.height, video.resolution, video.dateModified) {
    if (qualityLabel == null && video.path.isNotBlank() && !video.path.startsWith("http")) {
      val resolved = withContext(Dispatchers.IO) {
        runCatching {
          val retriever = MediaMetadataRetriever()
          if (video.path.startsWith("content://")) {
            retriever.setDataSource(context, Uri.parse(video.path))
          } else {
            retriever.setDataSource(video.path)
          }
          val wStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
          val hStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
          val rotStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
          retriever.release()
          val rawW = wStr?.toIntOrNull() ?: 0
          val rawH = hStr?.toIntOrNull() ?: 0
          val rot = rotStr?.toIntOrNull() ?: 0
          val (w, h) = if (rot == 90 || rot == 270) Pair(rawH, rawW) else Pair(rawW, rawH)
          val q = VideoQualityCache.formatQuality(w, h)
          if (q != null) {
            VideoQualityCache.putQualityLabel(video.path, q)
          }
          q
        }.getOrNull()
      }
      if (resolved != null) {
        qualityLabel = resolved
      }
    }
  }

  VideoQualityBadge(qualityLabel = qualityLabel, modifier = modifier)
}
