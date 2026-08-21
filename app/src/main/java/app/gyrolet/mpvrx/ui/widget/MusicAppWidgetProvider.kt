/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import app.gyrolet.mpvrx.MainActivity
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.ui.player.AudioPresentationMetadataCache
import app.gyrolet.mpvrx.ui.player.MediaPlaybackService
import app.gyrolet.mpvrx.ui.player.PlaybackPhase
import app.gyrolet.mpvrx.ui.player.PlaybackSession
import app.gyrolet.mpvrx.ui.player.PlayerActivity
import app.gyrolet.mpvrx.utils.storage.FileTypeUtils
import java.util.Locale

class MusicAppWidgetProvider : AppWidgetProvider() {

  override fun onUpdate(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetIds: IntArray,
  ) {
    for (appWidgetId in appWidgetIds) {
      updateWidget(context, appWidgetManager, appWidgetId)
    }
  }

  override fun onAppWidgetOptionsChanged(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetId: Int,
    newOptions: Bundle,
  ) {
    updateWidget(context, appWidgetManager, appWidgetId)
  }

  override fun onDeleted(context: Context, appWidgetIds: IntArray) {
    for (appWidgetId in appWidgetIds) {
      MusicWidgetPreferences.deleteConfig(context, appWidgetId)
    }
  }

  companion object {
    private const val MAX_ARTWORK_DIMENSION = 200

    fun updateAllWidgets(context: Context) {
      val appWidgetManager = AppWidgetManager.getInstance(context) ?: return
      val componentName = ComponentName(context, MusicAppWidgetProvider::class.java)
      val appWidgetIds = runCatching { appWidgetManager.getAppWidgetIds(componentName) }.getOrNull() ?: return
      for (appWidgetId in appWidgetIds) {
        updateWidget(context, appWidgetManager, appWidgetId)
      }
    }

    fun updateWidget(
      context: Context,
      appWidgetManager: AppWidgetManager,
      appWidgetId: Int,
    ) {
      val config = MusicWidgetPreferences.getConfig(context, appWidgetId)
      val options = appWidgetManager.getAppWidgetOptions(appWidgetId)

      val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
      val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)

      val layoutId = when {
        minHeight >= 110 -> R.layout.widget_music_player_large
        minWidth in 1..220 -> R.layout.widget_music_player_small
        else -> R.layout.widget_music_player_medium
      }

      val remoteViews = RemoteViews(context.packageName, layoutId)

      // 1. Retrieve Current Playback Information
      val rawTitle = PlaybackSession.propString["media-title"].value
        ?: PlaybackSession.getPropertyString("media-title")
      val rawArtist = PlaybackSession.propString["metadata/artist"].value
        ?: PlaybackSession.getPropertyString("metadata/artist")
        ?: PlaybackSession.propString["metadata/by-key/Artist"].value
      val currentPath = PlaybackSession.propString["path"].value
        ?: PlaybackSession.getPropertyString("path")

      val presentation = AudioPresentationMetadataCache.peek(currentPath)
      val rawArtwork = MediaPlaybackService.thumbnail ?: presentation?.artwork

      val isPlaying = PlaybackSession.state.value.phase == PlaybackPhase.READY &&
        PlaybackSession.state.value.paused.not()

      val displayTitle = when {
        !rawTitle.isNullOrBlank() -> FileTypeUtils.stripExtension(rawTitle)
        !currentPath.isNullOrBlank() -> FileTypeUtils.stripExtension(currentPath.substringAfterLast('/'))
        else -> context.getString(R.string.player_unknown_video)
      }
      val displayArtist = rawArtist ?: presentation?.artist ?: ""

      val positionSec = PlaybackSession.propInt["time-pos"].value ?: 0
      val durationSec = (PlaybackSession.propInt["duration"].value ?: 0).coerceAtLeast(1)
      val progress = ((positionSec.toFloat() / durationSec.toFloat()) * 1000).toInt().coerceIn(0, 1000)

      // 2. Set Metadata Texts
      remoteViews.setTextViewText(R.id.widget_title, displayTitle)
      remoteViews.setTextViewText(R.id.widget_artist, displayArtist)
      if (layoutId == R.layout.widget_music_player_large) {
        remoteViews.setTextViewText(R.id.widget_time_current, formatTime(positionSec))
        remoteViews.setTextViewText(R.id.widget_time_total, formatTime(durationSec))
      }

      // 3. Process Artwork and Dynamic Colors
      val scaledArtwork = if (config.showArtwork && rawArtwork != null) {
        getRoundedCornerBitmap(scaleDownBitmap(rawArtwork, MAX_ARTWORK_DIMENSION), 16f)
      } else {
        null
      }

      if (scaledArtwork != null) {
        remoteViews.setImageViewBitmap(R.id.widget_album_art, scaledArtwork)
        remoteViews.setViewVisibility(R.id.widget_album_art, View.VISIBLE)
      } else if (config.showArtwork) {
        remoteViews.setImageViewResource(R.id.widget_album_art, R.drawable.ic_widget_music_note)
        remoteViews.setViewVisibility(R.id.widget_album_art, View.VISIBLE)
      } else {
        remoteViews.setViewVisibility(R.id.widget_album_art, View.GONE)
      }

      // 4. Determine Colors (Theme & Dynamic Background)
      val isSystemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
      val isDark = when (config.theme) {
        WidgetTheme.SYSTEM -> isSystemDark
        WidgetTheme.DARK -> true
        WidgetTheme.LIGHT -> false
      }

      var bgColor = if (isDark) 0xFF1C1B1F.toInt() else 0xFFFDF8FD.toInt()
      var textColor = if (isDark) 0xFFFFFFFF.toInt() else 0xFF1C1B1F.toInt()
      var textSecondaryColor = if (isDark) 0xB3FFFFFF.toInt() else 0x991C1B1F.toInt()
      var accentColor = if (isDark) 0xFFD0BCFF.toInt() else 0xFF6750A4.toInt()

      if (config.dynamicBackground && rawArtwork != null) {
        runCatching {
          val palette = Palette.from(rawArtwork).maximumColorCount(16).generate()
          val dominant = palette.getDominantColor(0)
          val vibrant = palette.getVibrantColor(dominant)
          val darkMuted = palette.getDarkMutedColor(dominant)

          if (isDark) {
            if (darkMuted != 0) bgColor = darkMuted
            if (vibrant != 0) accentColor = vibrant
          } else {
            val lightMuted = palette.getLightMutedColor(dominant)
            if (lightMuted != 0) bgColor = lightMuted
            if (vibrant != 0) accentColor = vibrant
          }
        }
      }

      val alpha = ((config.opacityPercent.coerceIn(10, 100) / 100f) * 255).toInt()
      val finalBgColor = ColorUtils.setAlphaComponent(bgColor, alpha)

      remoteViews.setInt(R.id.widget_root, "setBackgroundColor", finalBgColor)
      remoteViews.setTextColor(R.id.widget_title, textColor)
      remoteViews.setTextColor(R.id.widget_artist, textSecondaryColor)

      // 5. Update Progress Bar
      if (config.showProgress) {
        remoteViews.setProgressBar(R.id.widget_progress, 1000, progress, false)
        remoteViews.setViewVisibility(R.id.widget_progress, View.VISIBLE)
        if (layoutId == R.layout.widget_music_player_large) {
          remoteViews.setViewVisibility(R.id.widget_progress_container, View.VISIBLE)
          remoteViews.setTextColor(R.id.widget_time_current, textSecondaryColor)
          remoteViews.setTextColor(R.id.widget_time_total, textSecondaryColor)
        }
      } else {
        remoteViews.setViewVisibility(R.id.widget_progress, View.GONE)
        if (layoutId == R.layout.widget_music_player_large) {
          remoteViews.setViewVisibility(R.id.widget_progress_container, View.GONE)
        }
      }

      // 6. Play / Pause State Icon & Colors
      val playPauseIcon = if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
      remoteViews.setImageViewResource(R.id.widget_btn_play_pause, playPauseIcon)
      remoteViews.setInt(R.id.widget_btn_play_pause, "setColorFilter", accentColor)

      if (layoutId != R.layout.widget_music_player_small) {
        val prevNextVisibility = if (config.showPrevNext) View.VISIBLE else View.GONE
        remoteViews.setViewVisibility(R.id.widget_btn_previous, prevNextVisibility)
        remoteViews.setViewVisibility(R.id.widget_btn_next, prevNextVisibility)
        remoteViews.setInt(R.id.widget_btn_previous, "setColorFilter", textColor)
        remoteViews.setInt(R.id.widget_btn_next, "setColorFilter", textColor)
      }

      if (layoutId == R.layout.widget_music_player_large) {
        remoteViews.setInt(R.id.widget_btn_shuffle, "setColorFilter", textSecondaryColor)
        remoteViews.setInt(R.id.widget_btn_repeat, "setColorFilter", textSecondaryColor)
      }

      // 7. Pending Intents
      val flag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
      } else {
        PendingIntent.FLAG_UPDATE_CURRENT
      }

      // Play/Pause Action
      val playPauseIntent = Intent(context, MediaPlaybackService::class.java).apply {
        action = MediaPlaybackService.ACTION_NOTIFICATION_PLAY_PAUSE
      }
      val playPausePendingIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        PendingIntent.getForegroundService(context, 101, playPauseIntent, flag)
      } else {
        PendingIntent.getService(context, 101, playPauseIntent, flag)
      }
      remoteViews.setOnClickPendingIntent(R.id.widget_btn_play_pause, playPausePendingIntent)

      // Previous Action
      if (layoutId != R.layout.widget_music_player_small) {
        val prevIntent = Intent(context, MediaPlaybackService::class.java).apply {
          action = MediaPlaybackService.ACTION_NOTIFICATION_PREVIOUS
        }
        val prevPendingIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          PendingIntent.getForegroundService(context, 102, prevIntent, flag)
        } else {
          PendingIntent.getService(context, 102, prevIntent, flag)
        }
        remoteViews.setOnClickPendingIntent(R.id.widget_btn_previous, prevPendingIntent)

        // Next Action
        val nextIntent = Intent(context, MediaPlaybackService::class.java).apply {
          action = MediaPlaybackService.ACTION_NOTIFICATION_NEXT
        }
        val nextPendingIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          PendingIntent.getForegroundService(context, 103, nextIntent, flag)
        } else {
          PendingIntent.getService(context, 103, nextIntent, flag)
        }
        remoteViews.setOnClickPendingIntent(R.id.widget_btn_next, nextPendingIntent)
      }

      // Widget Body Click -> Open PlayerActivity (or MainActivity)
      val contentIntent = if (PlaybackSession.isInitialized && !currentPath.isNullOrBlank()) {
        Intent(context, PlayerActivity::class.java).apply {
          flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
      } else {
        Intent(context, MainActivity::class.java).apply {
          flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        }
      }
      val contentPendingIntent = PendingIntent.getActivity(context, 100, contentIntent, flag)
      remoteViews.setOnClickPendingIntent(R.id.widget_root, contentPendingIntent)

      // Apply to widget
      appWidgetManager.updateAppWidget(appWidgetId, remoteViews)
    }

    private fun scaleDownBitmap(bitmap: Bitmap, maxDimension: Int): Bitmap {
      val width = bitmap.width
      val height = bitmap.height
      if (width <= maxDimension && height <= maxDimension) return bitmap

      val ratio = width.toFloat() / height.toFloat()
      val targetWidth = if (ratio > 1) maxDimension else (maxDimension * ratio).toInt()
      val targetHeight = if (ratio > 1) (maxDimension / ratio).toInt() else maxDimension

      return Bitmap.createScaledBitmap(bitmap, targetWidth.coerceAtLeast(1), targetHeight.coerceAtLeast(1), true)
    }

    private fun getRoundedCornerBitmap(bitmap: Bitmap, cornerRadiusDp: Float): Bitmap {
      val output = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
      val canvas = Canvas(output)
      val paint = Paint(Paint.ANTI_ALIAS_FLAG)
      val rect = Rect(0, 0, bitmap.width, bitmap.height)
      val rectF = RectF(rect)

      canvas.drawRoundRect(rectF, cornerRadiusDp, cornerRadiusDp, paint)
      paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
      canvas.drawBitmap(bitmap, rect, rect, paint)
      return output
    }

    private fun formatTime(seconds: Int): String {
      if (seconds <= 0) return "0:00"
      val m = seconds / 60
      val s = seconds % 60
      return String.format(Locale.US, "%d:%02d", m, s)
    }
  }
}
