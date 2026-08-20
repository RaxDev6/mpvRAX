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

enum class SeekingStyle(
  @StringRes val titleRes: Int,
  @StringRes val summaryRes: Int,
) {
  Popup(
    R.string.pref_player_seeking_style_popup_title,
    R.string.pref_player_seeking_style_popup_summary,
  ),
  MainScreen(
    R.string.pref_player_seeking_style_mainscreen_title,
    R.string.pref_player_seeking_style_mainscreen_summary,
  ),
}
