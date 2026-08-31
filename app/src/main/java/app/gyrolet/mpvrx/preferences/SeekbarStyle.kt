/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.preferences

import androidx.annotation.StringRes
import app.gyrolet.mpvrx.R

enum class SeekbarStyle(
  @StringRes val titleRes: Int,
  val supportsDotEmoji: Boolean = true,
) {
  Normal(R.string.seekbar_style_normal, supportsDotEmoji = true),
  Standard(R.string.seekbar_style_standard, supportsDotEmoji = false),
  Thick(R.string.seekbar_style_thick, supportsDotEmoji = false),
  WaveDot(R.string.seekbar_style_wave_dot, supportsDotEmoji = true),
  Glassmorphism(R.string.seekbar_style_glassmorphism, supportsDotEmoji = true),
}
