/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.preferences

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor

enum class SeekbarColorType {
  Solid,
  Gradient,
}

enum class SeekbarGradientDirection {
  Horizontal,
  Vertical,
}

data class SeekbarColorConfig(
  val colorType: SeekbarColorType = SeekbarColorType.Solid,
  val solidColor: Color? = null,
  val gradientStartColor: Color = Color(0xFF42A5F5),
  val gradientEndColor: Color = Color(0xFFE91E63),
  val gradientDirection: SeekbarGradientDirection = SeekbarGradientDirection.Horizontal,
  val applyToActive: Boolean = true,
  val applyToThumb: Boolean = true,
  val applyToBuffered: Boolean = false,
) {
  fun createActiveBrush(
    trackWidth: Float,
    trackHeight: Float,
    fallbackColor: Color,
  ): Brush {
    if (colorType == SeekbarColorType.Solid || !applyToActive) {
      return SolidColor(solidColor ?: fallbackColor)
    }
    return when (gradientDirection) {
      SeekbarGradientDirection.Horizontal ->
        Brush.horizontalGradient(
          colors = listOf(gradientStartColor, gradientEndColor),
          startX = 0f,
          endX = trackWidth.coerceAtLeast(1f),
        )
      SeekbarGradientDirection.Vertical ->
        Brush.verticalGradient(
          colors = listOf(gradientStartColor, gradientEndColor),
          startY = 0f,
          endY = trackHeight.coerceAtLeast(1f),
        )
    }
  }

  fun createThumbBrush(
    center: Offset,
    radius: Float,
    fallbackColor: Color,
  ): Brush {
    if (colorType == SeekbarColorType.Solid || !applyToThumb) {
      return SolidColor(solidColor ?: fallbackColor)
    }
    return when (gradientDirection) {
      SeekbarGradientDirection.Horizontal ->
        Brush.horizontalGradient(
          colors = listOf(gradientStartColor, gradientEndColor),
          startX = center.x - radius,
          endX = center.x + radius,
        )
      SeekbarGradientDirection.Vertical ->
        Brush.verticalGradient(
          colors = listOf(gradientStartColor, gradientEndColor),
          startY = center.y - radius,
          endY = center.y + radius,
        )
    }
  }

  fun createBufferedBrush(
    trackWidth: Float,
    trackHeight: Float,
    fallbackColor: Color,
  ): Brush {
    if (colorType == SeekbarColorType.Solid || !applyToBuffered) {
      return SolidColor(fallbackColor)
    }
    val alphaStart = gradientStartColor.copy(alpha = 0.45f)
    val alphaEnd = gradientEndColor.copy(alpha = 0.45f)
    return when (gradientDirection) {
      SeekbarGradientDirection.Horizontal ->
        Brush.horizontalGradient(
          colors = listOf(alphaStart, alphaEnd),
          startX = 0f,
          endX = trackWidth.coerceAtLeast(1f),
        )
      SeekbarGradientDirection.Vertical ->
        Brush.verticalGradient(
          colors = listOf(alphaStart, alphaEnd),
          startY = 0f,
          endY = trackHeight.coerceAtLeast(1f),
        )
    }
  }
}
