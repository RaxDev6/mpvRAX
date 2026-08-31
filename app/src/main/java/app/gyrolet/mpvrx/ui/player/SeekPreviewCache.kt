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
 * Uses generation and per-source ConcurrentSkipListMap indices to query the nearest available cached frame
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
          val (genSource, timeMs) = parsed
          sourceIndices[genSource]?.remove(timeMs)
        }
      }
    }

  private val sourceIndices = ConcurrentHashMap<String, ConcurrentSkipListMap<Long, String>>()

  private fun makeGenSourceKey(generation: Long, source: String): String = "$generation|$source"

  private fun makeKey(
    generation: Long,
    source: String,
    timeMs: Long,
  ): String = "$generation|$source|$timeMs"

  private fun parseKey(key: String): Pair<String, Long>? {
    val idx = key.lastIndexOf('|')
    if (idx == -1) return null
    val genSource = key.substring(0, idx)
    val timeMs = key.substring(idx + 1).toLongOrNull() ?: return null
    return Pair(genSource, timeMs)
  }

  fun put(
    generation: Long,
    source: String,
    timeMs: Long,
    bitmap: Bitmap,
  ) {
    if (bitmap.isRecycled) return
    val key = makeKey(generation, source, timeMs)
    val genSource = makeGenSourceKey(generation, source)
    val index = sourceIndices.computeIfAbsent(genSource) { ConcurrentSkipListMap() }
    index[timeMs] = key
    lruCache.put(key, bitmap)
  }

  fun put(
    source: String,
    timeMs: Long,
    bitmap: Bitmap,
  ) {
    put(0L, source, timeMs, bitmap)
  }

  fun getExact(
    generation: Long,
    source: String,
    timeMs: Long,
  ): Bitmap? {
    val key = makeKey(generation, source, timeMs)
    val bitmap = lruCache.get(key)
    return if (bitmap != null && !bitmap.isRecycled) bitmap else null
  }

  fun getExact(
    source: String,
    timeMs: Long,
  ): Bitmap? = getExact(0L, source, timeMs)

  fun getNearest(
    generation: Long,
    source: String,
    timeMs: Long,
    maxDistanceMs: Long = 500L,
  ): Bitmap? {
    val genSource = makeGenSourceKey(generation, source)
    val index = sourceIndices[genSource] ?: return null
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

  fun getNearest(
    source: String,
    timeMs: Long,
    maxDistanceMs: Long = 500L,
  ): Bitmap? = getNearest(0L, source, timeMs, maxDistanceMs)

  fun evictSource(source: String) {
    val keysToRemove = mutableListOf<String>()
    sourceIndices.keys.forEach { genSource ->
      if (genSource.endsWith("|$source") || genSource == source) {
        keysToRemove.add(genSource)
      }
    }
    keysToRemove.forEach { genSource ->
      val index = sourceIndices.remove(genSource) ?: return@forEach
      for ((_, key) in index) {
        lruCache.remove(key)
      }
    }
  }

  fun evictGeneration(generation: Long) {
    val prefix = "$generation|"
    val keysToRemove = sourceIndices.keys.filter { it.startsWith(prefix) }
    keysToRemove.forEach { genSource ->
      val index = sourceIndices.remove(genSource) ?: return@forEach
      for ((_, key) in index) {
        lruCache.remove(key)
      }
    }
  }

  fun evictAll() {
    lruCache.evictAll()
    sourceIndices.clear()
  }
}
