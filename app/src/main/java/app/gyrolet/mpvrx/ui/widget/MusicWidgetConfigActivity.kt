/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.theme.MpvrxTheme

class MusicWidgetConfigActivity : ComponentActivity() {

  private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

  @OptIn(ExperimentalMaterial3Api::class)
  override fun onCreate(savedInstanceState: Bundle?) {
    enableEdgeToEdge()
    super.onCreate(savedInstanceState)

    setResult(Activity.RESULT_CANCELED)

    appWidgetId = intent?.extras?.getInt(
      AppWidgetManager.EXTRA_APPWIDGET_ID,
      AppWidgetManager.INVALID_APPWIDGET_ID,
    ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

    if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
      finish()
      return
    }

    val initialConfig = MusicWidgetPreferences.getConfig(this, appWidgetId)

    setContent {
      MpvrxTheme {
        var config by remember { mutableStateOf(initialConfig) }

        Scaffold(
          topBar = {
            TopAppBar(
              title = { Text(stringResource(R.string.widget_config_title)) },
              navigationIcon = {
                IconButton(onClick = { finish() }) {
                  Icon(imageVector = Icons.RoundedFilled.Close, contentDescription = "Close")
                }
              },
              actions = {
                IconButton(onClick = { saveAndFinish(config) }) {
                  Icon(imageVector = Icons.RoundedFilled.Check, contentDescription = stringResource(R.string.widget_config_save))
                }
              }
            )
          },
          bottomBar = {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
            ) {
              Button(
                onClick = { saveAndFinish(config) },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(26.dp)
              ) {
                Text(stringResource(R.string.widget_config_save), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
              }
            }
          }
        ) { innerPadding ->
          Column(
            modifier = Modifier
              .fillMaxSize()
              .padding(innerPadding)
              .verticalScroll(rememberScrollState())
              .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
          ) {
            // 1. Live Interactive Preview
            Text(
              text = "Live Preview",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )

            WidgetLivePreviewCard(config = config)

            Spacer(modifier = Modifier.height(8.dp))

            // 2. Theme Picker
            Text(
              text = stringResource(R.string.widget_config_theme),
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              WidgetThemeOption(
                title = stringResource(R.string.widget_config_theme_system),
                selected = config.theme == WidgetTheme.SYSTEM,
                modifier = Modifier.weight(1f),
                onClick = { config = config.copy(theme = WidgetTheme.SYSTEM) }
              )
              WidgetThemeOption(
                title = stringResource(R.string.widget_config_theme_dark),
                selected = config.theme == WidgetTheme.DARK,
                modifier = Modifier.weight(1f),
                onClick = { config = config.copy(theme = WidgetTheme.DARK) }
              )
              WidgetThemeOption(
                title = stringResource(R.string.widget_config_theme_light),
                selected = config.theme == WidgetTheme.LIGHT,
                modifier = Modifier.weight(1f),
                onClick = { config = config.copy(theme = WidgetTheme.LIGHT) }
              )
            }

            // 3. Customization Toggles
            Card(
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
              shape = RoundedCornerShape(16.dp)
            ) {
              Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Show Artwork
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Text(stringResource(R.string.widget_config_artwork), style = MaterialTheme.typography.bodyLarge)
                  Switch(
                    checked = config.showArtwork,
                    onCheckedChange = { config = config.copy(showArtwork = it) }
                  )
                }

                // Dynamic Artwork Background
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Text(stringResource(R.string.widget_config_dynamic_bg), style = MaterialTheme.typography.bodyLarge)
                  Switch(
                    checked = config.dynamicBackground,
                    onCheckedChange = { config = config.copy(dynamicBackground = it) }
                  )
                }

                // Show Prev/Next Controls
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Text(stringResource(R.string.widget_config_show_prev_next), style = MaterialTheme.typography.bodyLarge)
                  Switch(
                    checked = config.showPrevNext,
                    onCheckedChange = { config = config.copy(showPrevNext = it) }
                  )
                }

                // Show Progress Bar
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Text(stringResource(R.string.widget_config_show_progress), style = MaterialTheme.typography.bodyLarge)
                  Switch(
                    checked = config.showProgress,
                    onCheckedChange = { config = config.copy(showProgress = it) }
                  )
                }

                // Background Opacity
                Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                  ) {
                    Text(stringResource(R.string.widget_config_opacity), style = MaterialTheme.typography.bodyLarge)
                    Text("${config.opacityPercent}%", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                  }
                  Slider(
                    value = config.opacityPercent.toFloat(),
                    onValueChange = { config = config.copy(opacityPercent = it.toInt()) },
                    valueRange = 20f..100f,
                    steps = 8
                  )
                }
              }
            }

            Spacer(modifier = Modifier.height(60.dp))
          }
        }
      }
    }
  }

  private fun saveAndFinish(config: MusicWidgetConfig) {
    MusicWidgetPreferences.saveConfig(this, appWidgetId, config)
    val appWidgetManager = AppWidgetManager.getInstance(this)
    if (appWidgetManager != null) {
      MusicAppWidgetProvider.updateWidget(this, appWidgetManager, appWidgetId)
    }

    val resultValue = Intent().apply {
      putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
    }
    setResult(Activity.RESULT_OK, resultValue)
    finish()
  }
}

@Composable
private fun WidgetThemeOption(
  title: String,
  selected: Boolean,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  val containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
  val contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface

  Card(
    shape = RoundedCornerShape(12.dp),
    colors = CardDefaults.cardColors(containerColor = containerColor),
    modifier = modifier
      .clickable(onClick = onClick)
      .height(44.dp)
  ) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      Text(
        text = title,
        color = contentColor,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
      )
    }
  }
}

@Composable
private fun WidgetLivePreviewCard(config: MusicWidgetConfig) {
  val isDark = when (config.theme) {
    WidgetTheme.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
    WidgetTheme.DARK -> true
    WidgetTheme.LIGHT -> false
  }

  val baseBg = if (isDark) Color(0xFF1E1B20) else Color(0xFFF3EDF7)
  val alpha = config.opacityPercent / 100f
  val bgColor = baseBg.copy(alpha = alpha)
  val textColor = if (isDark) Color(0xFFE6E1E5) else Color(0xFF1D1B20)
  val textSecondaryColor = if (isDark) Color(0xB3CAC4D0) else Color(0x9949454E)
  val accentColor = if (isDark) Color(0xFFD0BCFF) else Color(0xFF6750A4)
  val onAccentColor = if (isDark) Color(0xFF381E72) else Color(0xFFFFFFFF)
  val artBgColor = accentColor.copy(alpha = if (isDark) 0.2f else 0.15f)

  Card(
    shape = RoundedCornerShape(config.cornerRadiusDp.dp),
    colors = CardDefaults.cardColors(containerColor = bgColor),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    modifier = Modifier
      .fillMaxWidth()
      .height(96.dp)
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .align(Alignment.CenterStart),
        verticalAlignment = Alignment.CenterVertically
      ) {
        if (config.showArtwork) {
          Box(
            modifier = Modifier
              .size(56.dp)
              .clip(RoundedCornerShape(16.dp))
              .background(artBgColor),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = Icons.RoundedFilled.Audiotrack,
              contentDescription = null,
              tint = accentColor,
              modifier = Modifier.size(28.dp)
            )
          }
          Spacer(modifier = Modifier.width(14.dp))
        }

        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.Center
        ) {
          Text(
            text = "Sample Melody",
            color = textColor,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1
          )
          Text(
            text = "Aurora Artist",
            color = textSecondaryColor,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1
          )
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
          if (config.showPrevNext) {
            Icon(
              imageVector = Icons.RoundedFilled.SkipPrevious,
              contentDescription = null,
              tint = textColor,
              modifier = Modifier.size(36.dp).padding(4.dp)
            )
          }

          Box(
            modifier = Modifier
              .size(44.dp)
              .clip(CircleShape)
              .background(accentColor),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = Icons.RoundedFilled.PlayArrow,
              contentDescription = null,
              tint = onAccentColor,
              modifier = Modifier.size(26.dp)
            )
          }

          if (config.showPrevNext) {
            Icon(
              imageVector = Icons.RoundedFilled.SkipNext,
              contentDescription = null,
              tint = textColor,
              modifier = Modifier.size(36.dp).padding(4.dp)
            )
          }
        }
      }

      if (config.showProgress) {
        LinearProgressIndicator(
          progress = { 0.45f },
          modifier = Modifier
            .fillMaxWidth()
            .height(3.dp)
            .align(Alignment.BottomCenter),
          color = accentColor,
          trackColor = textSecondaryColor.copy(alpha = 0.2f),
        )
      }
    }
  }
}
