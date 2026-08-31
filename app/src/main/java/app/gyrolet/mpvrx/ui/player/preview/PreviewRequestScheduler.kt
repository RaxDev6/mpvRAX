/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.preview

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import app.gyrolet.mpvrx.ui.player.SeekPreviewCache
import app.gyrolet.mpvrx.ui.player.SeekThumbnailExtractor
import `is`.xyz.mpv.FastThumbnails
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

/**
 * Dedicated, production-quality request scheduler and coordinator for YouTube-style preview scrubbing.
 *
 * Guarantees:
 * 1. UI pointer movement is never blocked waiting for frame extraction.
 * 2. Request coalescing: intermediate skipped frames are dropped without decoding during fast scrub.
 * 3. Latest-Request-Wins: out-of-order decoding results never replace a newer scrub target.
 * 4. Media-Generation Tokens: stale frames from previous videos are rejected and invalidated.
 * 5. Bounded Cache + Directional Prefetching: nearby frames are pre-cached off the UI thread.
 */
class PreviewRequestScheduler(
  private val scope: CoroutineScope,
  private val extractor: SeekThumbnailExtractor,
  private val cache: SeekPreviewCache,
) {
  data class FrameRequest(
    val generation: Long,
    val requestId: Long,
    val source: String,
    val positionSeconds: Float,
    val durationSeconds: Float,
    val bucket: Int,
    val bucketTimeSeconds: Float,
    val headers: Map<String, String>?,
  )

  private val workerDispatcher = Dispatchers.Default.limitedParallelism(1)
  private val prefetchDispatcher = Dispatchers.IO.limitedParallelism(1)
  private val requestIdGenerator = AtomicLong(0L)
  private val activeRequestId = AtomicLong(0L)
  private val lastDeliveredRequestId = AtomicLong(0L)
  @Volatile
  private var currentGeneration: Long = 0L

  private val requestLock = Any()
  private var pendingRequest: FrameRequest? = null
  private var workerJob: Job? = null
  private var prefetchJob: Job? = null

  private val failureCooldownMs = 1500L
  private val failureCacheMax = 64
  private val failureTimestamps = ConcurrentHashMap<String, Long>()

  private var frameCallback: ((generation: Long, requestId: Long, bucket: Int, bitmap: Bitmap) -> Unit)? = null

  fun setFrameCallback(callback: (generation: Long, requestId: Long, bucket: Int, bitmap: Bitmap) -> Unit) {
    this.frameCallback = callback
  }

  fun onMediaChanged(newGeneration: Long) {
    synchronized(requestLock) {
      currentGeneration = newGeneration
      pendingRequest = null
    }
    prefetchJob?.cancel()
    prefetchJob = null
    workerJob?.cancel()
    workerJob = null
    requestIdGenerator.set(0L)
    activeRequestId.set(0L)
    lastDeliveredRequestId.set(0L)
    failureTimestamps.clear()
    cache.evictGeneration(newGeneration)
  }

  fun requestFrame(
    generation: Long,
    source: String,
    positionSeconds: Float,
    durationSeconds: Float,
    headers: Map<String, String>? = null,
    scrubDirection: Int = 0,
  ): Bitmap? {
    if (generation != currentGeneration || source.isBlank()) {
      return null
    }

    val clampedPosition =
      if (durationSeconds > 0f) {
        positionSeconds.coerceIn(0f, durationSeconds)
      } else {
        positionSeconds.coerceAtLeast(0f)
      }

    val bucket = calculateBucket(clampedPosition, durationSeconds)
    val bucketTime = calculateBucketTime(bucket, durationSeconds)
    val timeMs = (bucketTime * 1000f).toLong()

    // 1. Instant exact cache hit
    val exactBitmap = cache.getExact(generation, source, timeMs)
    if (exactBitmap != null && !exactBitmap.isRecycled) {
      scheduleSettlingPrefetch(generation, source, bucket, durationSeconds, scrubDirection, headers)
      return exactBitmap
    }

    // 2. Proximity cache hit (any nearest available frame in current media generation for fluid continuity while decoding)
    val nearestBitmap = cache.getNearest(generation, source, timeMs, maxDistanceMs = Long.MAX_VALUE)

    // Check failure cooldown
    val failureKey = makeCacheKey(generation, source, bucket)
    val recentlyFailed =
      failureTimestamps[failureKey]?.let { failedAt ->
        SystemClock.elapsedRealtime() - failedAt < failureCooldownMs
      } == true

    if (!recentlyFailed) {
      val reqId = requestIdGenerator.incrementAndGet()
      activeRequestId.set(reqId)

      // Cancel any ongoing prefetch immediately so interactive decoding takes exclusive priority
      prefetchJob?.cancel()
      prefetchJob = null

      val request =
        FrameRequest(
          generation = generation,
          requestId = reqId,
          source = source,
          positionSeconds = clampedPosition,
          durationSeconds = durationSeconds,
          bucket = bucket,
          bucketTimeSeconds = bucketTime,
          headers = headers,
        )

      synchronized(requestLock) {
        pendingRequest = request
      }
      ensureWorker()
    }

    return nearestBitmap
  }

  private fun ensureWorker() {
    if (workerJob?.isActive == true) return

    workerJob =
      scope.launch(workerDispatcher) {
        while (isActive) {
          val request =
            synchronized(requestLock) {
              pendingRequest.also { pendingRequest = null }
            } ?: break

          // If media changed, discard request
          if (request.generation != currentGeneration) {
            continue
          }

          val timeMs = (request.bucketTimeSeconds * 1000f).toLong()
          val cached = cache.getExact(request.generation, request.source, timeMs)
          val bitmap =
            if (cached != null && !cached.isRecycled) {
              cached
            } else {
              decodeFrame(request)
            }

          if (bitmap != null && !bitmap.isRecycled) {
            // Strict Latest-Request-Wins: deliver if newer than any previously delivered frame
            var currentDelivered = lastDeliveredRequestId.get()
            while (request.requestId > currentDelivered) {
              if (lastDeliveredRequestId.compareAndSet(currentDelivered, request.requestId)) {
                if (request.generation == currentGeneration) {
                  frameCallback?.invoke(request.generation, request.requestId, request.bucket, bitmap)
                  val hasPending = synchronized(requestLock) { pendingRequest != null }
                  if (!hasPending) {
                    scheduleSettlingPrefetch(
                      request.generation,
                      request.source,
                      request.bucket,
                      request.durationSeconds,
                      0,
                      request.headers,
                    )
                  }
                }
                break
              }
              currentDelivered = lastDeliveredRequestId.get()
            }
          }
        }
      }
  }

  private suspend fun decodeFrame(request: FrameRequest): Bitmap? {
    // Pre-decode check: cancel early if obsolete media generation
    if (request.generation != currentGeneration) {
      return null
    }

    val isNetwork = isNetworkSource(request.source)
    val timeoutMs = if (isNetwork) 2500L else 1200L
    val failureKey = makeCacheKey(request.generation, request.source, request.bucket)
    val timeMs = (request.bucketTimeSeconds * 1000f).toLong()

    val bitmap =
      withTimeoutOrNull(timeoutMs) {
        try {
          extractor.getFrame(
            source = request.source,
            timeSeconds = request.bucketTimeSeconds,
            targetSize = THUMBNAIL_MAX_SIZE,
            headers = request.headers,
          ) ?: FastThumbnails.generateAsync(
            request.source,
            request.bucketTimeSeconds.toDouble(),
            THUMBNAIL_MAX_SIZE,
            useHwDec = false,
          )
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
          throw cancellation
        } catch (e: Exception) {
          Log.w(TAG, "Frame decode error at ${request.bucketTimeSeconds}s: ${e.message}")
          null
        }
      }

    if (bitmap != null && !bitmap.isRecycled) {
      cache.put(request.generation, request.source, timeMs, bitmap)
      failureTimestamps.remove(failureKey)
    } else {
      if (failureTimestamps.size >= failureCacheMax) {
        failureTimestamps.clear()
      }
      failureTimestamps[failureKey] = SystemClock.elapsedRealtime()
    }

    return bitmap
  }

  fun warmup(
    generation: Long,
    source: String,
    positionSeconds: Float,
    durationSeconds: Float,
    headers: Map<String, String>? = null,
  ) {
    if (generation != currentGeneration || source.isBlank()) return

    val clampedPosition =
      if (durationSeconds > 0f) positionSeconds.coerceIn(0f, durationSeconds) else positionSeconds.coerceAtLeast(0f)
    val bucket = calculateBucket(clampedPosition, durationSeconds)
    val bucketTime = calculateBucketTime(bucket, durationSeconds)
    val timeMs = (bucketTime * 1000f).toLong()

    val cached = cache.getExact(generation, source, timeMs)
    if (cached != null && !cached.isRecycled) {
      frameCallback?.invoke(generation, activeRequestId.get(), bucket, cached)
      scheduleSettlingPrefetch(generation, source, bucket, durationSeconds, 1, headers)
      return
    }

    scope.launch(workerDispatcher) {
      if (!isActive || generation != currentGeneration) return@launch
      val reqId = activeRequestId.get()
      val req =
        FrameRequest(
          generation = generation,
          requestId = reqId,
          source = source,
          positionSeconds = clampedPosition,
          durationSeconds = durationSeconds,
          bucket = bucket,
          bucketTimeSeconds = bucketTime,
          headers = headers,
        )
      val bitmap = decodeFrame(req)
      if (bitmap != null && !bitmap.isRecycled) {
        if (generation == currentGeneration) {
          frameCallback?.invoke(generation, reqId, bucket, bitmap)
          scheduleSettlingPrefetch(generation, source, bucket, durationSeconds, 1, headers)
        }
      }
    }
  }

  private fun scheduleSettlingPrefetch(
    generation: Long,
    source: String,
    centerBucket: Int,
    durationSeconds: Float,
    scrubDirection: Int,
    headers: Map<String, String>?,
  ) {
    if (generation != currentGeneration || source.isBlank()) return

    val isNetwork = isNetworkSource(source)
    val offsets =
      if (isNetwork) {
        if (scrubDirection >= 0) intArrayOf(1, 2, -1, 3, 4) else intArrayOf(-1, -2, 1, -3, -4)
      } else {
        if (scrubDirection >= 0) {
          intArrayOf(1, 2, 3, 4, -1, 5, 6, -2, 7, 8, 9, 10, -3)
        } else {
          intArrayOf(-1, -2, -3, -4, 1, -5, -6, 2, -7, -8, -9, -10, 3)
        }
      }

    val currentReqId = activeRequestId.get()

    prefetchJob?.cancel()
    prefetchJob =
      scope.launch(prefetchDispatcher) {
        // Debounce so active dragging never contends with background prefetching
        delay(80)
        if (!isActive || generation != currentGeneration || currentReqId != activeRequestId.get()) return@launch

        for (offset in offsets) {
          if (!isActive || generation != currentGeneration || currentReqId != activeRequestId.get()) break
          val hasPending = synchronized(requestLock) { pendingRequest != null }
          if (hasPending) break

          val targetBucket = centerBucket + offset
          if (targetBucket < 0) continue

          val targetTime = calculateBucketTime(targetBucket, durationSeconds)
          if (durationSeconds > 0f && targetTime > durationSeconds) continue

          val timeMs = (targetTime * 1000f).toLong()
          if (cache.getExact(generation, source, timeMs) != null) continue

          val failureKey = makeCacheKey(generation, source, targetBucket)
          if (failureTimestamps.containsKey(failureKey)) continue

          if (isNetwork) {
            delay(100)
          }

          val req =
            FrameRequest(
              generation = generation,
              requestId = currentReqId,
              source = source,
              positionSeconds = targetTime,
              durationSeconds = durationSeconds,
              bucket = targetBucket,
              bucketTimeSeconds = targetTime,
              headers = headers,
            )

          decodeFrame(req)
          yield()
        }
      }
  }

  fun cancel() {
    prefetchJob?.cancel()
    prefetchJob = null
    workerJob?.cancel()
    workerJob = null
    activeRequestId.set(requestIdGenerator.incrementAndGet())
    synchronized(requestLock) {
      pendingRequest = null
    }
  }

  fun calculateBucketsPerSecond(durationSeconds: Float): Float =
    when {
      durationSeconds <= 0f -> 5f
      durationSeconds <= 10f -> 10f      // Ultra-short video: 10 frames/sec (0.1s interval)
      durationSeconds <= 600f -> 10f     // <= 10 min: 10 frames/sec (0.1s interval)
      durationSeconds <= 1800f -> 8f     // <= 30 min: 8 frames/sec (0.125s interval)
      durationSeconds <= 3600f -> 5f     // <= 1 hour: 5 frames/sec (0.2s interval)
      durationSeconds <= 7200f -> 4f     // <= 2 hours: 4 frames/sec (0.25s interval)
      durationSeconds <= 14400f -> 2f    // <= 4 hours: 2 frames/sec (0.5s interval)
      else -> 1f                         // > 4 hours: 1 frame/sec (1.0s interval)
    }

  fun calculateBucket(
    positionSeconds: Float,
    durationSeconds: Float,
  ): Int {
    val rate = calculateBucketsPerSecond(durationSeconds)
    return (positionSeconds * rate).roundToInt().coerceAtLeast(0)
  }

  fun calculateBucketTime(
    bucket: Int,
    durationSeconds: Float,
  ): Float {
    val rate = calculateBucketsPerSecond(durationSeconds)
    val rawTime = bucket / rate
    return if (durationSeconds > 0f) {
      rawTime.coerceIn(0f, (durationSeconds - 0.05f).coerceAtLeast(0f))
    } else {
      rawTime.coerceAtLeast(0f)
    }
  }

  private fun makeCacheKey(generation: Long, source: String, bucket: Int): String =
    "$generation|$source|$bucket|$THUMBNAIL_MAX_SIZE"

  private fun isNetworkSource(source: String): Boolean =
    source.startsWith("http://", ignoreCase = true) || source.startsWith("https://", ignoreCase = true)

  companion object {
    private const val TAG = "PreviewRequestScheduler"
    const val THUMBNAIL_MAX_SIZE = 320
  }
}
