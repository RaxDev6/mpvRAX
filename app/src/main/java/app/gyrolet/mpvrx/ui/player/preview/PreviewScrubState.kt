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
import androidx.compose.runtime.Immutable

/**
 * Authoritative state for YouTube-style timeline preview scrubbing.
 * Encapsulates the normalized timeline coordinate shared between the seek head,
 * pointer, timestamp, and floating preview popup.
 */
@Immutable
data class PreviewScrubState(
  val isScrubbing: Boolean = false,
  val positionSeconds: Float = 0f,
  val durationSeconds: Float = 0f,
  val normalizedProgress: Float = 0f,
  val bitmap: Bitmap? = null,
  val isLoading: Boolean = false,
  val generation: Long = 0L,
) {
  val hasValidFrame: Boolean
    get() = bitmap != null && !bitmap.isRecycled

  companion object {
    val Idle = PreviewScrubState()

    /**
     * Calculates the normalized progress (0.0 to 1.0) from pointer X relative to track width.
     */
    fun calculateProgress(pointerX: Float, trackWidthPx: Float): Float {
      if (trackWidthPx <= 0f) return 0f
      return (pointerX / trackWidthPx).coerceIn(0f, 1f)
    }

    /**
     * Calculates the target media timestamp in seconds from normalized progress.
     */
    fun calculateTargetTime(progress: Float, durationSeconds: Float): Float {
      if (durationSeconds <= 0f) return 0f
      return (progress * durationSeconds).coerceIn(0f, durationSeconds)
    }

    /**
     * Calculates the horizontal translation (X offset) for the floating preview popup,
     * centering it over the pointer/seek head and strictly clamping it within the screen container.
     */
    fun calculateClampedPopupTranslationX(
      progress: Float,
      trackOffsetX: Float,
      trackWidthPx: Float,
      previewWidthPx: Float,
      containerWidthPx: Float,
    ): Float {
      val effectiveTrackWidth = if (trackWidthPx > 0f) trackWidthPx else containerWidthPx
      val pointerXPx = trackOffsetX + (progress.coerceIn(0f, 1f) * effectiveTrackWidth)
      val targetXPx = pointerXPx - (previewWidthPx / 2f)
      val maxOffsetPx = (containerWidthPx - previewWidthPx).coerceAtLeast(0f)
      return targetXPx.coerceIn(0f, maxOffsetPx)
    }
  }
}
