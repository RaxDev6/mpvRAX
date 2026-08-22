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
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.LruCache
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    private const val TAG = "MusicAppWidget"
    private const val REQUEST_CODE_CONTENT = 100
    private const val REQUEST_CODE_PLAY_PAUSE = 101
    private const val REQUEST_CODE_PREVIOUS = 102
    private const val REQUEST_CODE_NEXT = 103

    private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var lastAsyncArtPath: String? = null

    // In-memory cache for processed/rounded widget bitmaps (max 8 entries to stay very lightweight)
    private val roundedBitmapCache = object : LruCache<String, Bitmap>(8) {
      override fun sizeOf(key: String, value: Bitmap): Int = 1
    }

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

      // Retrieve Current Playback State & Metadata
      val rawTitle = PlaybackSession.propString["media-title"].value
        ?: PlaybackSession.getPropertyString("media-title")
      val rawArtist = PlaybackSession.propString["metadata/artist"].value
        ?: PlaybackSession.getPropertyString("metadata/artist")
        ?: PlaybackSession.propString["metadata/by-key/Artist"].value
      val sessionState = PlaybackSession.state.value
      val currentItem = sessionState.currentItem ?: PlaybackSession.queue.value.currentItem
      val currentPath = PlaybackSession.propString["path"].value
        ?: PlaybackSession.getPropertyString("path")
        ?: currentItem?.playableUri
        ?: currentItem?.originalUri

      val isServiceActive = MediaPlaybackService.isRunning()
      val hasTrack = !currentPath.isNullOrBlank() || currentItem != null || isServiceActive

      val presentation = AudioPresentationMetadataCache.peek(currentPath)
        ?: AudioPresentationMetadataCache.peek(currentItem?.playableUri)
        ?: AudioPresentationMetadataCache.peek(currentItem?.originalUri)
      val rawArtwork = MediaPlaybackService.thumbnail?.takeIf { !it.isRecycled } ?: presentation?.artwork?.takeIf { !it.isRecycled }

      // Asynchronous background artwork resolution if not yet cached
      val artLookupKey = currentPath ?: currentItem?.playableUri ?: currentItem?.originalUri
      if (rawArtwork == null && config.showArtwork && !artLookupKey.isNullOrBlank() && artLookupKey != lastAsyncArtPath) {
        lastAsyncArtPath = artLookupKey
        val targetPath = artLookupKey
        widgetScope.launch {
          val resolved = AudioPresentationMetadataCache.resolve(context, targetPath)
          if (resolved.artwork != null) {
            withContext(Dispatchers.Main) {
              updateAllWidgets(context)
            }
          }
        }
      }

      val isPlaying = (sessionState.phase in setOf(PlaybackPhase.READY, PlaybackPhase.BACKGROUND)) &&
        (PlaybackSession.propBoolean["pause"].value == false || (!sessionState.paused && PlaybackSession.propBoolean["pause"].value != true))

      val displayTitle = when {
        !rawTitle.isNullOrBlank() -> FileTypeUtils.stripExtension(rawTitle)
        !currentItem?.title.isNullOrBlank() -> FileTypeUtils.stripExtension(currentItem.title)
        !currentPath.isNullOrBlank() -> FileTypeUtils.stripExtension(currentPath.substringAfterLast('/'))
        else -> context.getString(R.string.player_unknown_video)
      }
      val displayArtist = rawArtist?.takeIf { it.isNotBlank() } ?: presentation?.artist ?: ""

      val positionSec = PlaybackSession.propInt["time-pos"].value ?: 0
      val durationSec = (PlaybackSession.propInt["duration"].value ?: 0).coerceAtLeast(1)
      val progress = ((positionSec.toFloat() / durationSec.toFloat()) * 1000).toInt().coerceIn(0, 1000)

      // Theme & Color Extraction
      val isSystemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
      val isDark = when (config.theme) {
        WidgetTheme.SYSTEM -> isSystemDark
        WidgetTheme.DARK -> true
        WidgetTheme.LIGHT -> false
      }

      // Material 3 Surface & Accent Colors
      var bgColor = if (isDark) 0xFF1E1B20.toInt() else 0xFFF3EDF7.toInt()
      var textColor = if (isDark) 0xFFE6E1E5.toInt() else 0xFF1D1B20.toInt()
      var textSecondaryColor = if (isDark) 0xB3CAC4D0.toInt() else 0x9949454E.toInt()
      var accentColor = if (isDark) 0xFFD0BCFF.toInt() else 0xFF6750A4.toInt()
      var onAccentColor = if (isDark) 0xFF381E72.toInt() else 0xFFFFFFFF.toInt()
      var artBgColor = if (isDark) 0x33D0BCFF else 0x226750A4

      if (config.dynamicBackground && rawArtwork != null) {
        runCatching {
          val palette = Palette.from(rawArtwork).maximumColorCount(16).generate()
          val dominant = palette.getDominantColor(0)
          val vibrant = palette.getVibrantColor(dominant)
          val darkMuted = palette.getDarkMutedColor(dominant)
          val lightMuted = palette.getLightMutedColor(dominant)

          if (isDark) {
            if (darkMuted != 0) bgColor = darkMuted
            if (vibrant != 0) {
              accentColor = vibrant
              onAccentColor = if (ColorUtils.calculateLuminance(vibrant) > 0.5) 0xFF1C1B1F.toInt() else 0xFFFFFFFF.toInt()
            }
            artBgColor = ColorUtils.setAlphaComponent(accentColor, 40)
          } else {
            if (lightMuted != 0) bgColor = lightMuted
            if (vibrant != 0) {
              accentColor = vibrant
              onAccentColor = if (ColorUtils.calculateLuminance(vibrant) > 0.5) 0xFF1C1B1F.toInt() else 0xFFFFFFFF.toInt()
            }
            artBgColor = ColorUtils.setAlphaComponent(accentColor, 35)
          }
        }
      }

      val alpha = ((config.opacityPercent.coerceIn(10, 100) / 100f) * 255).toInt()
      val finalBgColor = ColorUtils.setAlphaComponent(bgColor, alpha)

      val pendingFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
      } else {
        PendingIntent.FLAG_UPDATE_CURRENT
      }

      // App / Player Launch Intent (Always opens Audio section or Player directly)
      val contentIntent = if (hasTrack) {
        Intent(context, PlayerActivity::class.java).apply {
          action = MediaPlaybackService.ACTION_OPEN_PLAYER
          putExtra("is_audio", true)
          putExtra("media_library_audio", true)
          putExtra("internal_launch", true)
          putExtra("launch_source", "widget")
          putExtra("open_audio_player", true)
          currentItem?.let { item ->
            runCatching { Uri.parse(item.originalUri) }.getOrNull()?.let { putExtra("uri", it) }
            putExtra("title", item.title)
            putExtra("media_identifier", item.stableId)
          }
          flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
        }
      } else {
        Intent(context, MainActivity::class.java).apply {
          action = MainActivity.ACTION_OPEN_MUSIC
          putExtra("open_music_tab", true)
          flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
      }
      val contentPendingIntent = PendingIntent.getActivity(context, REQUEST_CODE_CONTENT, contentIntent, pendingFlag)

      // Play/Pause Action
      val playPauseIntent = Intent(context, MediaPlaybackService::class.java).apply {
        action = MediaPlaybackService.ACTION_NOTIFICATION_PLAY_PAUSE
      }
      val playPausePendingIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        PendingIntent.getForegroundService(context, REQUEST_CODE_PLAY_PAUSE, playPauseIntent, pendingFlag)
      } else {
        PendingIntent.getService(context, REQUEST_CODE_PLAY_PAUSE, playPauseIntent, pendingFlag)
      }

      // Previous Action
      val prevIntent = Intent(context, MediaPlaybackService::class.java).apply {
        action = MediaPlaybackService.ACTION_NOTIFICATION_PREVIOUS
      }
      val prevPendingIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        PendingIntent.getForegroundService(context, REQUEST_CODE_PREVIOUS, prevIntent, pendingFlag)
      } else {
        PendingIntent.getService(context, REQUEST_CODE_PREVIOUS, prevIntent, pendingFlag)
      }

      // Next Action
      val nextIntent = Intent(context, MediaPlaybackService::class.java).apply {
        action = MediaPlaybackService.ACTION_NOTIFICATION_NEXT
      }
      val nextPendingIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        PendingIntent.getForegroundService(context, REQUEST_CODE_NEXT, nextIntent, pendingFlag)
      } else {
        PendingIntent.getService(context, REQUEST_CODE_NEXT, nextIntent, pendingFlag)
      }

      // Helper function to bind state and listeners to a specific layout
      fun buildRemoteViews(layoutId: Int, artSizePx: Int, artCornerDp: Float): RemoteViews {
        val views = RemoteViews(context.packageName, layoutId)

        // Background dynamic color and alpha (preserves rounded corners)
        views.setInt(R.id.widget_bg_image, "setColorFilter", finalBgColor)

        // Artwork & Placeholder
        val scaledArtwork = if (config.showArtwork && rawArtwork != null) {
          getProcessedArtworkBitmap(rawArtwork, artSizePx, artCornerDp)
        } else {
          null
        }

        if (scaledArtwork != null) {
          views.setImageViewBitmap(R.id.widget_album_art, scaledArtwork)
          views.setViewVisibility(R.id.widget_album_art, View.VISIBLE)
          views.setViewVisibility(R.id.widget_art_bg, View.GONE)
        } else if (config.showArtwork) {
          views.setImageViewResource(R.id.widget_album_art, R.drawable.ic_widget_music_note)
          views.setInt(R.id.widget_album_art, "setColorFilter", accentColor)
          views.setInt(R.id.widget_art_bg, "setColorFilter", artBgColor)
          views.setViewVisibility(R.id.widget_album_art, View.VISIBLE)
          views.setViewVisibility(R.id.widget_art_bg, View.VISIBLE)
        } else {
          views.setViewVisibility(R.id.widget_album_art, View.GONE)
          views.setViewVisibility(R.id.widget_art_bg, View.GONE)
        }

        val isTiny = layoutId == R.layout.widget_music_player_tiny

        // Texts (Title & Artist)
        if (!isTiny) {
          views.setTextViewText(R.id.widget_title, displayTitle)
          views.setTextColor(R.id.widget_title, textColor)

          views.setTextViewText(R.id.widget_artist, displayArtist)
          views.setTextColor(R.id.widget_artist, textSecondaryColor)
          if (displayArtist.isBlank()) {
            views.setViewVisibility(R.id.widget_artist, View.GONE)
          } else {
            views.setViewVisibility(R.id.widget_artist, View.VISIBLE)
          }

          // Progress bar and timers
          if (config.showProgress && hasTrack) {
            views.setProgressBar(R.id.widget_progress, 1000, progress, false)
            views.setViewVisibility(R.id.widget_progress, View.VISIBLE)
            if (layoutId == R.layout.widget_music_player_large) {
              views.setViewVisibility(R.id.widget_progress_container, View.VISIBLE)
              views.setTextViewText(R.id.widget_time_current, formatTime(positionSec))
              views.setTextViewText(R.id.widget_time_total, formatTime(durationSec))
              views.setTextColor(R.id.widget_time_current, textSecondaryColor)
              views.setTextColor(R.id.widget_time_total, textSecondaryColor)
            }
          } else {
            views.setViewVisibility(R.id.widget_progress, View.GONE)
            if (layoutId == R.layout.widget_music_player_large) {
              views.setViewVisibility(R.id.widget_progress_container, View.GONE)
            }
          }

          // Previous / Next Buttons (for small, medium, and large layouts)
          val prevNextVisibility = if (config.showPrevNext) View.VISIBLE else View.GONE
          views.setViewVisibility(R.id.widget_btn_previous, prevNextVisibility)
          views.setViewVisibility(R.id.widget_btn_next, prevNextVisibility)
          views.setInt(R.id.widget_btn_previous, "setColorFilter", textColor)
          views.setInt(R.id.widget_btn_next, "setColorFilter", textColor)
          views.setOnClickPendingIntent(R.id.widget_btn_previous, prevPendingIntent)
          views.setOnClickPendingIntent(R.id.widget_btn_next, nextPendingIntent)
        }

        // Play / Pause Icon & Styling
        val playPauseIcon = if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
        views.setImageViewResource(R.id.widget_btn_play_pause, playPauseIcon)
        views.setInt(R.id.widget_btn_play_pause_bg, "setColorFilter", accentColor)
        views.setInt(R.id.widget_btn_play_pause, "setColorFilter", onAccentColor)
        views.setOnClickPendingIntent(R.id.widget_btn_play_pause, playPausePendingIntent)

        // Content Area Click Listeners (to open audio section or player reliably anywhere tapped)
        views.setOnClickPendingIntent(R.id.widget_root, contentPendingIntent)
        views.setOnClickPendingIntent(R.id.widget_bg_image, contentPendingIntent)
        views.setOnClickPendingIntent(R.id.widget_album_art, contentPendingIntent)
        views.setOnClickPendingIntent(R.id.widget_art_bg, contentPendingIntent)
        if (!isTiny) {
          views.setOnClickPendingIntent(R.id.widget_art_container, contentPendingIntent)
          views.setOnClickPendingIntent(R.id.widget_info_container, contentPendingIntent)
          views.setOnClickPendingIntent(R.id.widget_title, contentPendingIntent)
          views.setOnClickPendingIntent(R.id.widget_artist, contentPendingIntent)
        }

        return views
      }

      // Responsive RemoteViews on Android 12+ (API 31+)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val viewMapping = mapOf(
          SizeF(60f, 60f) to buildRemoteViews(R.layout.widget_music_player_tiny, artSizePx = 160, artCornerDp = 14f),
          SizeF(140f, 60f) to buildRemoteViews(R.layout.widget_music_player_small, artSizePx = 160, artCornerDp = 14f),
          SizeF(240f, 60f) to buildRemoteViews(R.layout.widget_music_player_medium, artSizePx = 200, artCornerDp = 16f),
          SizeF(180f, 120f) to buildRemoteViews(R.layout.widget_music_player_large, artSizePx = 256, artCornerDp = 18f),
        )
        appWidgetManager.updateAppWidget(appWidgetId, RemoteViews(viewMapping))
      } else {
        // Pre-Android 12 Dynamic Option-Based Selection
        val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)

        val (layoutId, artSize, artCorner) = when {
          minHeight >= 110 -> Triple(R.layout.widget_music_player_large, 256, 18f)
          minWidth in 1..150 && minHeight in 1..85 -> Triple(R.layout.widget_music_player_tiny, 160, 14f)
          minWidth in 1..240 -> Triple(R.layout.widget_music_player_small, 160, 14f)
          else -> Triple(R.layout.widget_music_player_medium, 200, 16f)
        }

        val remoteViews = buildRemoteViews(layoutId, artSize, artCorner)
        appWidgetManager.updateAppWidget(appWidgetId, remoteViews)
      }
    }

    private fun getProcessedArtworkBitmap(source: Bitmap, targetDimension: Int, cornerRadiusDp: Float): Bitmap {
      val key = "${source.hashCode()}_${targetDimension}_${cornerRadiusDp}"
      roundedBitmapCache.get(key)?.let { return it }

      val scaled = scaleCenterCropBitmap(source, targetDimension)
      val density = targetDimension / 64f // rough dp conversion factor
      val cornerRadiusPx = cornerRadiusDp * density.coerceAtLeast(1f)
      val rounded = getRoundedCornerBitmap(scaled, cornerRadiusPx)

      roundedBitmapCache.put(key, rounded)
      return rounded
    }

    private fun scaleCenterCropBitmap(bitmap: Bitmap, targetSize: Int): Bitmap {
      val width = bitmap.width
      val height = bitmap.height
      if (width <= 0 || height <= 0) return bitmap
      if (width == targetSize && height == targetSize) return bitmap

      val scale = targetSize.toFloat() / minOf(width, height)
      val scaledWidth = (scale * width).toInt().coerceAtLeast(1)
      val scaledHeight = (scale * height).toInt().coerceAtLeast(1)

      val scaled = Bitmap.createScaledBitmap(bitmap, scaledWidth, scaledHeight, true)
      val xOffset = ((scaledWidth - targetSize) / 2).coerceAtLeast(0)
      val yOffset = ((scaledHeight - targetSize) / 2).coerceAtLeast(0)

      return Bitmap.createBitmap(
        scaled,
        xOffset,
        yOffset,
        targetSize.coerceAtMost(scaledWidth - xOffset),
        targetSize.coerceAtMost(scaledHeight - yOffset),
      )
    }

    private fun getRoundedCornerBitmap(bitmap: Bitmap, cornerRadiusPx: Float): Bitmap {
      val output = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
      val canvas = Canvas(output)
      val paint = Paint(Paint.ANTI_ALIAS_FLAG)
      val rect = Rect(0, 0, bitmap.width, bitmap.height)
      val rectF = RectF(rect)

      canvas.drawRoundRect(rectF, cornerRadiusPx, cornerRadiusPx, paint)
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
