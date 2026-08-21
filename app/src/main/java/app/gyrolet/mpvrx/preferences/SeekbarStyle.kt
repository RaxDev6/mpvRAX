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
) {
  Timeline(R.string.seekbar_style_timeline),
  Normal(R.string.seekbar_style_normal),
  Wavy(R.string.seekbar_style_wavy),
  Standard(R.string.seekbar_style_normal),
  Thick(R.string.seekbar_style_normal),
  Slim(R.string.seekbar_style_normal),
}
