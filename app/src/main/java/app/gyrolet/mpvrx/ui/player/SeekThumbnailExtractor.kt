/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.Log
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * High-performance hardware-accelerated video frame extractor for seekbar previews.
 * Maintains a persistent, reusable MediaMetadataRetriever session for the active media source
 * to eliminate per-frame connection handshakes and header parsing latency.
 */
class SeekThumbnailExtractor(
  private val context: Context,
) {
  private val lock = ReentrantLock()
  private var currentSource: String? = null
  private var currentHeadersHash: Int = 0
  private var retriever: MediaMetadataRetriever? = null
  private var cachedRotation: Int = 0

  fun getFrame(
    source: String,
    timeSeconds: Float,
    targetSize: Int,
    headers: Map<String, String>? = null,
  ): Bitmap? {
    val headersHash = headers?.hashCode() ?: 0
    lock.withLock {
      val r = getOrCreateRetrieverLocked(source, headers, headersHash) ?: return null
      val timeUs = (timeSeconds.coerceAtLeast(0f) * 1_000_000L).toLong()

      return try {
        var raw =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            // Priority 1: High-speed hardware scaled keyframe decoding (OPTION_CLOSEST_SYNC) - near instant (~5-10ms)
            runCatching {
              r.getScaledFrameAtTime(
                timeUs,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                targetSize,
                targetSize,
              )
            }.getOrNull()
              // Priority 2: Scaled previous sync frame if closest sync is not returned
              ?: runCatching {
                r.getScaledFrameAtTime(
                  timeUs,
                  MediaMetadataRetriever.OPTION_PREVIOUS_SYNC,
                  targetSize,
                  targetSize,
                )
              }.getOrNull()
              // Priority 3: Scaled next sync frame
              ?: runCatching {
                r.getScaledFrameAtTime(
                  timeUs,
                  MediaMetadataRetriever.OPTION_NEXT_SYNC,
                  targetSize,
                  targetSize,
                )
              }.getOrNull()
              // Priority 4: Full frame at time with sync
              ?: runCatching {
                r.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
              }.getOrNull()
              // Priority 5: Fallback to exact frame if sync is not available
              ?: runCatching {
                r.getScaledFrameAtTime(
                  timeUs,
                  MediaMetadataRetriever.OPTION_CLOSEST,
                  targetSize,
                  targetSize,
                )
              }.getOrNull()
              ?: r.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
          } else {
            runCatching {
              r.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }.getOrNull()
              ?: runCatching {
                r.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_PREVIOUS_SYNC)
              }.getOrNull()
              ?: r.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
          }

        if (raw != null) {
          val width = raw.width
          val height = raw.height
          if (width > targetSize || height > targetSize) {
            val scale = Math.min(targetSize.toFloat() / width, targetSize.toFloat() / height)
            val dstWidth = (width * scale).toInt().coerceAtLeast(1)
            val dstHeight = (height * scale).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(raw, dstWidth, dstHeight, true)
            if (scaled !== raw) {
              raw.recycle()
              raw = scaled
            }
          }

          if (cachedRotation != 0) {
            val matrix = Matrix().apply { postRotate(cachedRotation.toFloat()) }
            val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
            if (rotated !== raw) raw.recycle()
            rotated
          } else {
            raw
          }
        } else {
          null
        }
      } catch (e: Exception) {
        Log.w(TAG, "Failed extracting frame at ${timeSeconds}s from $source: ${e.message}")
        // If native retriever got into an invalid state, reset it
        if (e is IllegalStateException || e is RuntimeException) {
          releaseLocked()
        }
        null
      }
    }
  }

  private fun getOrCreateRetrieverLocked(
    source: String,
    headers: Map<String, String>?,
    headersHash: Int,
  ): MediaMetadataRetriever? {
    if (source == currentSource && headersHash == currentHeadersHash && retriever != null) {
      return retriever
    }

    releaseLocked()
    currentSource = source
    currentHeadersHash = headersHash

    return try {
      val r = MediaMetadataRetriever()
      when {
        source.startsWith("content://", ignoreCase = true) -> {
          r.setDataSource(context, Uri.parse(source))
        }
        source.startsWith("file://", ignoreCase = true) -> {
          val parsedPath = Uri.parse(source).path ?: source.removePrefix("file://")
          r.setDataSource(parsedPath)
        }
        source.startsWith("http://", ignoreCase = true) || source.startsWith("https://", ignoreCase = true) -> {
          val customHeaders = headers.orEmpty()
          val reqHeaders = HashMap<String, String>()
          reqHeaders["User-Agent"] = PlaybackHttpHeaders.userAgent(customHeaders) ?: "Mozilla/5.0 (Android) mpvRx"
          customHeaders.forEach { (k, v) -> if (!reqHeaders.containsKey(k)) reqHeaders[k] = v }
          r.setDataSource(source, reqHeaders)
        }
        else -> {
          r.setDataSource(source)
        }
      }
      cachedRotation =
        runCatching {
          r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()
        }.getOrNull() ?: 0
      retriever = r
      r
    } catch (e: Exception) {
      Log.w(TAG, "Failed initializing MediaMetadataRetriever for $source: ${e.message}")
      releaseLocked()
      null
    }
  }

  fun release() {
    lock.withLock {
      releaseLocked()
    }
  }

  private fun releaseLocked() {
    val r = retriever
    retriever = null
    currentSource = null
    currentHeadersHash = 0
    cachedRotation = 0
    if (r != null) {
      try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          r.close()
        } else {
          r.release()
        }
      } catch (_: Exception) {}
    }
  }

  private companion object {
    const val TAG = "SeekThumbnailExtractor"
  }
}
