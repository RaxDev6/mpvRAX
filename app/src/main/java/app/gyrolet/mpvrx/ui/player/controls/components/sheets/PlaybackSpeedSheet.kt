/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.PlayerPreferences
import app.gyrolet.mpvrx.presentation.components.PlayerSheet
import app.gyrolet.mpvrx.presentation.components.RepeatingIconButton
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.theme.spacing
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

@Composable
fun PlaybackSpeedSheet(
  speed: Float,
  speedPresets: List<Float>,
  onSpeedChange: (Float) -> Unit,
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var showCustomSpeedDialog by remember { mutableStateOf(false) }
  val presetsListState = rememberLazyListState()

  // Auto-scroll to selected preset on open or speed change if off-screen
  LaunchedEffect(speedPresets, speed) {
    val activeIndex = speedPresets.indexOfFirst { abs(it - speed) < 0.01f }
    if (activeIndex >= 0) {
      val layoutInfo = presetsListState.layoutInfo
      val isFullyVisible =
        layoutInfo.visibleItemsInfo.any {
          it.index == activeIndex &&
            it.offset >= layoutInfo.viewportStartOffset &&
            (it.offset + it.size) <= layoutInfo.viewportEndOffset
        }
      if (!isFullyVisible) {
        presetsListState.animateScrollToItem(activeIndex)
      }
    }
  }

  PlayerSheet(onDismissRequest = onDismissRequest) {
    Column(
      modifier =
        modifier
          .fillMaxWidth()
          .padding(vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      // Speed Label and Value (clickable for custom speed input)
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.spacing.medium),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.player_sheets_speed_slider_label),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Surface(
          modifier =
            Modifier
              .clip(RoundedCornerShape(8.dp))
              .clickable { showCustomSpeedDialog = true }
              .padding(horizontal = 4.dp, vertical = 2.dp),
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
          shape = RoundedCornerShape(8.dp),
        ) {
          Text(
            text = formatSpeed(speed),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
          )
        }
      }

      // Continuous Slider and [-] / [+] Stepping Buttons (0.1x to 16.0x)
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.spacing.medium),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
      ) {
        RepeatingIconButton(
          onClick = {
            val step = if (speed > 4.0f) 0.5f else if (speed > 2.0f) 0.25f else 0.05f
            val newSpeed = ((speed - step) * 100).roundToInt() / 100f
            onSpeedChange(newSpeed.coerceIn(PlayerPreferences.MIN_SPEED, PlayerPreferences.MAX_SPEED))
          },
          modifier = Modifier.size(36.dp),
        ) {
          Icon(Icons.RoundedFilled.Remove, null, modifier = Modifier.size(20.dp))
        }

        Slider(
          value = speed.coerceIn(PlayerPreferences.MIN_SPEED, PlayerPreferences.MAX_SPEED),
          onValueChange = {
            val snapped = ((it * 20).roundToInt() / 20f).coerceIn(PlayerPreferences.MIN_SPEED, PlayerPreferences.MAX_SPEED)
            onSpeedChange(snapped)
          },
          valueRange = PlayerPreferences.MIN_SPEED..PlayerPreferences.MAX_SPEED,
          modifier = Modifier.weight(1f),
        )

        RepeatingIconButton(
          onClick = {
            val step = if (speed >= 4.0f) 0.5f else if (speed >= 2.0f) 0.25f else 0.05f
            val newSpeed = ((speed + step) * 100).roundToInt() / 100f
            onSpeedChange(newSpeed.coerceIn(PlayerPreferences.MIN_SPEED, PlayerPreferences.MAX_SPEED))
          },
          modifier = Modifier.size(36.dp),
        ) {
          Icon(Icons.RoundedFilled.Add, null, modifier = Modifier.size(20.dp))
        }
      }

      // Speed Dialer Preset Buttons (Single Horizontally Scrollable Row showing 4 boxes at a time)
      if (speedPresets.isNotEmpty()) {
        BoxWithConstraints(
          modifier = Modifier.fillMaxWidth(),
        ) {
          val horizontalPadding = MaterialTheme.spacing.medium
          val itemSpacing = 8.dp
          val visibleCount = 4
          val totalGaps = itemSpacing * (visibleCount - 1)
          val totalPadding = horizontalPadding * 2
          val itemWidth = ((maxWidth - totalPadding - totalGaps) / visibleCount).coerceAtLeast(48.dp)

          LazyRow(
            state = presetsListState,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = horizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(itemSpacing),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            items(speedPresets, key = { it }) { presetSpeed ->
              val isSelected = abs(presetSpeed - speed) < 0.01f
              SpeedPresetButton(
                speed = presetSpeed,
                isSelected = isSelected,
                onClick = { onSpeedChange(presetSpeed) },
                modifier = Modifier.width(itemWidth),
              )
            }
          }
        }
      }
    }
  }

  // Custom Speed Dialog for exact values (e.g. 0.13x, 3.27x, 15.75x)
  if (showCustomSpeedDialog) {
    var textValue by remember { mutableStateOf(((speed * 100).roundToInt() / 100f).toString()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val applySpeed = {
      val parsed = textValue.trim().toFloatOrNull()
      if (parsed == null) {
        errorMessage = "Please enter a valid number"
      } else if (parsed < PlayerPreferences.MIN_SPEED || parsed > PlayerPreferences.MAX_SPEED) {
        errorMessage = "Speed must be between ${PlayerPreferences.MIN_SPEED}x and ${PlayerPreferences.MAX_SPEED}x"
      } else {
        onSpeedChange(((parsed * 100).roundToInt() / 100f))
        showCustomSpeedDialog = false
      }
    }

    AlertDialog(
      onDismissRequest = { showCustomSpeedDialog = false },
      title = { Text(stringResource(R.string.pref_speed_dialer_enter_custom_speed)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "Enter any speed between ${PlayerPreferences.MIN_SPEED}x and ${PlayerPreferences.MAX_SPEED}x",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            value = textValue,
            onValueChange = {
              textValue = it
              errorMessage = null
            },
            singleLine = true,
            isError = errorMessage != null,
            supportingText = errorMessage?.let { { Text(it, color = MaterialTheme.colorScheme.error) } },
            keyboardOptions =
              KeyboardOptions(
                keyboardType = KeyboardType.Decimal,
                imeAction = ImeAction.Done,
              ),
            keyboardActions = KeyboardActions(onDone = { applySpeed() }),
            modifier = Modifier.fillMaxWidth(),
            suffix = { Text("x") },
          )
        }
      },
      confirmButton = {
        TextButton(onClick = applySpeed) {
          Text(stringResource(R.string.pref_speed_dialer_apply_speed))
        }
      },
      dismissButton = {
        TextButton(onClick = { showCustomSpeedDialog = false }) {
          Text(stringResource(R.string.generic_cancel))
        }
      },
    )
  }
}

@Composable
fun SpeedPresetButton(
  speed: Float,
  isSelected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(12.dp)
  val backgroundColor =
    if (isSelected) {
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
    } else {
      MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f)
    }
  val borderColor =
    if (isSelected) {
      MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
    } else {
      MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    }
  val textColor =
    if (isSelected) {
      MaterialTheme.colorScheme.primary
    } else {
      MaterialTheme.colorScheme.onSurface
    }
  val fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium

  Box(
    modifier =
      modifier
        .height(38.dp)
        .clip(shape)
        .background(backgroundColor)
        .border(BorderStroke(1.dp, borderColor), shape)
        .clickable(onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = formatSpeed(speed),
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = fontWeight,
      color = textColor,
      maxLines = 1,
    )
  }
}

fun formatSpeed(speed: Float): String {
  val rounded = (speed * 100).roundToInt() / 100f
  return if (rounded % 1f == 0f) {
    if (rounded >= 10f) "${rounded.toInt()}x" else "${rounded.toInt()}.0x"
  } else if ((rounded * 10) % 1f == 0f) {
    "${(rounded * 10).roundToInt() / 10f}x"
  } else {
    "${rounded}x"
  }
}

fun Float.toFixed(precision: Int = 1): Float {
  val factor = 10.0f.pow(precision)
  return (this * factor).roundToInt() / factor
}
