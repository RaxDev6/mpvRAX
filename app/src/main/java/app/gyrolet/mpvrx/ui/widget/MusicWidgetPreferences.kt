/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.widget

import android.content.Context
import android.content.SharedPreferences

enum class WidgetTheme {
  SYSTEM,
  DARK,
  LIGHT,
}

data class MusicWidgetConfig(
  val theme: WidgetTheme = WidgetTheme.SYSTEM,
  val showArtwork: Boolean = true,
  val dynamicBackground: Boolean = true,
  val opacityPercent: Int = 90,
  val cornerRadiusDp: Int = 24,
  val showPrevNext: Boolean = true,
  val showProgress: Boolean = true,
)

object MusicWidgetPreferences {
  private const val PREFS_NAME = "mpvrax_music_widget_prefs"
  private const val KEY_THEME = "widget_theme_"
  private const val KEY_SHOW_ARTWORK = "widget_artwork_"
  private const val KEY_DYNAMIC_BG = "widget_dynamic_bg_"
  private const val KEY_OPACITY = "widget_opacity_"
  private const val KEY_CORNER_RADIUS = "widget_corner_radius_"
  private const val KEY_SHOW_PREV_NEXT = "widget_show_prev_next_"
  private const val KEY_SHOW_PROGRESS = "widget_show_progress_"

  private fun getPrefs(context: Context): SharedPreferences =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  fun getConfig(context: Context, appWidgetId: Int): MusicWidgetConfig {
    val prefs = getPrefs(context)
    val themeName = prefs.getString(KEY_THEME + appWidgetId, WidgetTheme.SYSTEM.name)
    val theme = runCatching { WidgetTheme.valueOf(themeName ?: WidgetTheme.SYSTEM.name) }.getOrDefault(WidgetTheme.SYSTEM)
    val showArtwork = prefs.getBoolean(KEY_SHOW_ARTWORK + appWidgetId, true)
    val dynamicBackground = prefs.getBoolean(KEY_DYNAMIC_BG + appWidgetId, true)
    val opacityPercent = prefs.getInt(KEY_OPACITY + appWidgetId, 90)
    val cornerRadiusDp = prefs.getInt(KEY_CORNER_RADIUS + appWidgetId, 24)
    val showPrevNext = prefs.getBoolean(KEY_SHOW_PREV_NEXT + appWidgetId, true)
    val showProgress = prefs.getBoolean(KEY_SHOW_PROGRESS + appWidgetId, true)

    return MusicWidgetConfig(
      theme = theme,
      showArtwork = showArtwork,
      dynamicBackground = dynamicBackground,
      opacityPercent = opacityPercent,
      cornerRadiusDp = cornerRadiusDp,
      showPrevNext = showPrevNext,
      showProgress = showProgress,
    )
  }

  fun saveConfig(context: Context, appWidgetId: Int, config: MusicWidgetConfig) {
    getPrefs(context).edit()
      .putString(KEY_THEME + appWidgetId, config.theme.name)
      .putBoolean(KEY_SHOW_ARTWORK + appWidgetId, config.showArtwork)
      .putBoolean(KEY_DYNAMIC_BG + appWidgetId, config.dynamicBackground)
      .putInt(KEY_OPACITY + appWidgetId, config.opacityPercent)
      .putInt(KEY_CORNER_RADIUS + appWidgetId, config.cornerRadiusDp)
      .putBoolean(KEY_SHOW_PREV_NEXT + appWidgetId, config.showPrevNext)
      .putBoolean(KEY_SHOW_PROGRESS + appWidgetId, config.showProgress)
      .apply()
  }

  fun deleteConfig(context: Context, appWidgetId: Int) {
    getPrefs(context).edit()
      .remove(KEY_THEME + appWidgetId)
      .remove(KEY_SHOW_ARTWORK + appWidgetId)
      .remove(KEY_DYNAMIC_BG + appWidgetId)
      .remove(KEY_OPACITY + appWidgetId)
      .remove(KEY_CORNER_RADIUS + appWidgetId)
      .remove(KEY_SHOW_PREV_NEXT + appWidgetId)
      .remove(KEY_SHOW_PROGRESS + appWidgetId)
      .apply()
  }
}
