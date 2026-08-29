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
  PreviewScrubbing(
    R.string.pref_player_seeking_style_preview_scrubbing_title,
    R.string.pref_player_seeking_style_preview_scrubbing_summary,
  ),
  DirectSeeking(
    R.string.pref_player_seeking_style_direct_seeking_title,
    R.string.pref_player_seeking_style_direct_seeking_summary,
  );

  companion object {
    fun fromString(value: String): SeekingStyle =
      when (value) {
        "Popup", "PreviewScrubbing" -> PreviewScrubbing
        "MainScreen", "DirectSeeking" -> DirectSeeking
        else -> PreviewScrubbing
      }
  }
}
