/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package app.gyrolet.mpvrx.ui.player

import android.graphics.Bitmap
import android.util.LruCache
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentSkipListMap

/**
 * Thread-safe, bounded memory cache for seekbar preview frames.
 * Uses per-source ConcurrentSkipListMap indices to query the nearest available cached frame
 * in O(log N) time without cross-media key collisions.
 */
class SeekPreviewCache(maxSizeKb: Int) {
  private val lruCache =
    object : LruCache<String, Bitmap>(maxSizeKb) {
      override fun sizeOf(
        key: String,
        value: Bitmap,
      ): Int {
        val bytes =
          try {
            value.allocationByteCount
          } catch (_: Exception) {
            value.byteCount
          }
        return (bytes / 1024).coerceAtLeast(1)
      }

      override fun entryRemoved(
        evicted: Boolean,
        key: String,
        oldValue: Bitmap?,
        newValue: Bitmap?,
      ) {
        if (evicted || newValue == null) {
          val parsed = parseKey(key) ?: return
          val (source, timeMs) = parsed
          sourceIndices[source]?.remove(timeMs)
        }
      }
    }

  private val sourceIndices = ConcurrentHashMap<String, ConcurrentSkipListMap<Long, String>>()

  private fun makeKey(
    source: String,
    timeMs: Long,
  ): String = "$source|$timeMs"

  private fun parseKey(key: String): Pair<String, Long>? {
    val idx = key.lastIndexOf('|')
    if (idx == -1) return null
    val source = key.substring(0, idx)
    val timeMs = key.substring(idx + 1).toLongOrNull() ?: return null
    return Pair(source, timeMs)
  }

  fun put(
    source: String,
    timeMs: Long,
    bitmap: Bitmap,
  ) {
    if (bitmap.isRecycled) return
    val key = makeKey(source, timeMs)
    val index = sourceIndices.computeIfAbsent(source) { ConcurrentSkipListMap() }
    index[timeMs] = key
    lruCache.put(key, bitmap)
  }

  fun getExact(
    source: String,
    timeMs: Long,
  ): Bitmap? {
    val key = makeKey(source, timeMs)
    val bitmap = lruCache.get(key)
    return if (bitmap != null && !bitmap.isRecycled) bitmap else null
  }

  fun getNearest(
    source: String,
    timeMs: Long,
    maxDistanceMs: Long = 10000L,
  ): Bitmap? {
    val index = sourceIndices[source] ?: return null
    val floor = index.floorEntry(timeMs)
    val ceiling = index.ceilingEntry(timeMs)

    var bestKey: String? = null
    var bestDistance = Long.MAX_VALUE

    if (floor != null) {
      val dist = timeMs - floor.key
      if (dist <= maxDistanceMs) {
        bestKey = floor.value
        bestDistance = dist
      }
    }

    if (ceiling != null) {
      val dist = ceiling.key - timeMs
      if (dist < bestDistance && dist <= maxDistanceMs) {
        bestKey = ceiling.value
      }
    }

    val candidate = bestKey?.let { lruCache.get(it) }
    return if (candidate != null && !candidate.isRecycled) candidate else null
  }

  fun getAnyForSource(source: String): Bitmap? {
    val index = sourceIndices[source] ?: return null
    for ((_, key) in index) {
      val bitmap = lruCache.get(key)
      if (bitmap != null && !bitmap.isRecycled) {
        return bitmap
      }
    }
    return null
  }

  fun evictSource(source: String) {
    val index = sourceIndices.remove(source) ?: return
    for ((_, key) in index) {
      lruCache.remove(key)
    }
  }

  fun evictAll() {
    lruCache.evictAll()
    sourceIndices.clear()
  }
}
