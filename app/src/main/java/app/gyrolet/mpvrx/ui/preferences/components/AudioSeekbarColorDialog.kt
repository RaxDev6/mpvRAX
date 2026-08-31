/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.preferences.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.blue
import androidx.core.graphics.green
import androidx.core.graphics.red
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.AudioPreferences
import app.gyrolet.mpvrx.preferences.SeekbarColorType
import app.gyrolet.mpvrx.preferences.SeekbarGradientDirection
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.presentation.components.TintedSliderItem
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AudioSeekbarColorDialog(
  audioPreferences: AudioPreferences,
  onDismiss: () -> Unit,
) {
  val seekbarColorInt by audioPreferences.audioSeekbarProgressColor.collectAsState()
  val seekbarColorType by audioPreferences.audioSeekbarColorType.collectAsState()
  val seekbarGradientStartColor by audioPreferences.audioSeekbarGradientStartColor.collectAsState()
  val seekbarGradientEndColor by audioPreferences.audioSeekbarGradientEndColor.collectAsState()
  val seekbarGradientDirection by audioPreferences.audioSeekbarGradientDirection.collectAsState()
  val seekbarGradientApplyToActive by audioPreferences.audioSeekbarGradientApplyToActive.collectAsState()
  val seekbarGradientApplyToThumb by audioPreferences.audioSeekbarGradientApplyToThumb.collectAsState()
  val seekbarGradientApplyToBuffered by audioPreferences.audioSeekbarGradientApplyToBuffered.collectAsState()

  var selectedGradientStop by remember { mutableIntStateOf(0) } // 0 = Start (Color 1), 1 = End (Color 2)

  val defaultThemeColorInt = MaterialTheme.colorScheme.primary.toArgb()
  val resolvedSeekbarColor = if (seekbarColorInt != 0) Color(seekbarColorInt) else MaterialTheme.colorScheme.primary

  val activeColor =
    if (seekbarColorType == SeekbarColorType.Gradient) {
      if (selectedGradientStop == 0) seekbarGradientStartColor else seekbarGradientEndColor
    } else {
      if (seekbarColorInt != 0) seekbarColorInt else defaultThemeColorInt
    }

  val activeRed = activeColor.red
  val activeGreen = activeColor.green
  val activeBlue = activeColor.blue

  fun updateActiveColor(newColorInt: Int) {
    if (seekbarColorType == SeekbarColorType.Gradient) {
      if (selectedGradientStop == 0) {
        audioPreferences.audioSeekbarGradientStartColor.set(newColorInt)
      } else {
        audioPreferences.audioSeekbarGradientEndColor.set(newColorInt)
      }
    } else {
      audioPreferences.audioSeekbarProgressColor.set(newColorInt)
    }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.weight(1f, fill = false),
        ) {
          Icon(
            Icons.RoundedFilled.Palette,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = stringResource(R.string.pref_audio_seekbar_color_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
          )
        }
        TextButton(
          onClick = {
            audioPreferences.audioSeekbarProgressColor.set(0)
            audioPreferences.audioSeekbarColorType.set(SeekbarColorType.Solid)
            audioPreferences.audioSeekbarGradientStartColor.set(0xFFFF5722.toInt())
            audioPreferences.audioSeekbarGradientEndColor.set(0xFFE91E63.toInt())
            audioPreferences.audioSeekbarGradientDirection.set(SeekbarGradientDirection.Horizontal)
            audioPreferences.audioSeekbarGradientApplyToActive.set(true)
            audioPreferences.audioSeekbarGradientApplyToThumb.set(true)
            audioPreferences.audioSeekbarGradientApplyToBuffered.set(false)
          },
        ) {
          Icon(
            Icons.RoundedFilled.Refresh,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Spacer(Modifier.width(4.dp))
          Text(stringResource(R.string.generic_reset), fontSize = 12.sp)
        }
      }
    },
    text = {
      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Text(
          text = stringResource(R.string.pref_audio_seekbar_color_summary),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // ── Color Type Selector (Solid Color vs Gradient) ───────────────────
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = stringResource(R.string.pref_seekbar_color_type_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
          )
          SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
              selected = seekbarColorType == SeekbarColorType.Solid,
              onClick = { audioPreferences.audioSeekbarColorType.set(SeekbarColorType.Solid) },
              shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
            ) {
              Text(stringResource(R.string.pref_seekbar_color_type_solid))
            }
            SegmentedButton(
              selected = seekbarColorType == SeekbarColorType.Gradient,
              onClick = { audioPreferences.audioSeekbarColorType.set(SeekbarColorType.Gradient) },
              shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
            ) {
              Text(stringResource(R.string.pref_seekbar_color_type_gradient))
            }
          }
        }

        // ── Gradient Controls (When Gradient selected) ──────────────────────
        if (seekbarColorType == SeekbarColorType.Gradient) {
          // Color 1 vs Color 2 Stop Selectors
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            FilterChip(
              selected = selectedGradientStop == 0,
              onClick = { selectedGradientStop = 0 },
              label = { Text(stringResource(R.string.pref_seekbar_gradient_start_color)) },
              leadingIcon = {
                Box(
                  modifier =
                    Modifier
                      .size(14.dp)
                      .background(Color(seekbarGradientStartColor), CircleShape)
                      .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape),
                )
              },
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
            )

            Text(
              text = "────────",
              color = MaterialTheme.colorScheme.outlineVariant,
              fontWeight = FontWeight.Bold,
            )

            FilterChip(
              selected = selectedGradientStop == 1,
              onClick = { selectedGradientStop = 1 },
              label = { Text(stringResource(R.string.pref_seekbar_gradient_end_color)) },
              leadingIcon = {
                Box(
                  modifier =
                    Modifier
                      .size(14.dp)
                      .background(Color(seekbarGradientEndColor), CircleShape)
                      .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape),
                )
              },
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
            )
          }

          // Gradient Direction Selector
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = stringResource(R.string.pref_seekbar_gradient_direction_title),
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
              SegmentedButton(
                selected = seekbarGradientDirection == SeekbarGradientDirection.Horizontal,
                onClick = { audioPreferences.audioSeekbarGradientDirection.set(SeekbarGradientDirection.Horizontal) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
              ) {
                Text(stringResource(R.string.pref_seekbar_gradient_direction_horizontal))
              }
              SegmentedButton(
                selected = seekbarGradientDirection == SeekbarGradientDirection.Vertical,
                onClick = { audioPreferences.audioSeekbarGradientDirection.set(SeekbarGradientDirection.Vertical) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
              ) {
                Text(stringResource(R.string.pref_seekbar_gradient_direction_vertical))
              }
            }
          }

          // Gradient Preview Card
          Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF16161A)),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Text(
                text = stringResource(R.string.pref_seekbar_gradient_preview),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Box(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .height(16.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                      if (seekbarGradientDirection == SeekbarGradientDirection.Horizontal) {
                        Brush.horizontalGradient(
                          listOf(Color(seekbarGradientStartColor), Color(seekbarGradientEndColor)),
                        )
                      } else {
                        Brush.verticalGradient(
                          listOf(Color(seekbarGradientStartColor), Color(seekbarGradientEndColor)),
                        )
                      },
                    ),
              )
              Text(
                text = "${toHexRgbString(seekbarGradientStartColor)}  →  ${toHexRgbString(seekbarGradientEndColor)}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          // Target Options Checkboxes
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clickable { audioPreferences.audioSeekbarGradientApplyToActive.set(!seekbarGradientApplyToActive) },
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Checkbox(
                checked = seekbarGradientApplyToActive,
                onCheckedChange = { audioPreferences.audioSeekbarGradientApplyToActive.set(it) },
              )
              Text(
                text = stringResource(R.string.pref_seekbar_gradient_apply_active),
                style = MaterialTheme.typography.bodyMedium,
              )
            }
            Row(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clickable { audioPreferences.audioSeekbarGradientApplyToThumb.set(!seekbarGradientApplyToThumb) },
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Checkbox(
                checked = seekbarGradientApplyToThumb,
                onCheckedChange = { audioPreferences.audioSeekbarGradientApplyToThumb.set(it) },
              )
              Text(
                text = stringResource(R.string.pref_seekbar_gradient_apply_thumb),
                style = MaterialTheme.typography.bodyMedium,
              )
            }
            Row(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clickable { audioPreferences.audioSeekbarGradientApplyToBuffered.set(!seekbarGradientApplyToBuffered) },
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Checkbox(
                checked = seekbarGradientApplyToBuffered,
                onCheckedChange = { audioPreferences.audioSeekbarGradientApplyToBuffered.set(it) },
              )
              Text(
                text = stringResource(R.string.pref_seekbar_gradient_apply_buffered),
                style = MaterialTheme.typography.bodyMedium,
              )
            }
          }
        }

        // ── Quick Palette Presets ───────────────────────────────────────────
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = stringResource(R.string.pref_timeline_time_color_presets),
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
            )
            Row(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              if (seekbarColorType == SeekbarColorType.Solid && seekbarColorInt != 0) {
                SuggestionChip(
                  onClick = { audioPreferences.audioSeekbarProgressColor.set(0) },
                  label = { Text(stringResource(R.string.pref_timeline_color_theme_default), fontSize = 11.sp) },
                  colors = SuggestionChipDefaults.suggestionChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                )
              }
              Text(
                text = toHexRgbString(activeColor),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            PRESET_COLORS.forEach { colorInt ->
              val isSelected = (activeColor and 0x00FFFFFF) == (colorInt and 0x00FFFFFF)
              Box(
                modifier =
                  Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(colorInt))
                    .border(
                      width = if (isSelected) 3.dp else 1.dp,
                      color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.25f),
                      shape = CircleShape,
                    ).clickable { updateActiveColor(colorInt) },
                contentAlignment = Alignment.Center,
              ) {
                if (isSelected) {
                  Box(
                    modifier =
                      Modifier
                        .size(8.dp)
                        .background(if (colorInt == 0xFFFFFFFF.toInt()) Color.Black else Color.White, CircleShape),
                  )
                }
              }
            }
          }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        // ── RGB Sliders ─────────────────────────────────────────────────────
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            text = stringResource(R.string.pref_timeline_time_color_custom),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
          )

          TintedSliderItem(
            label = stringResource(R.string.player_sheets_sub_color_red),
            value = activeRed,
            valueText = activeRed.toString(),
            onChange = { newRed -> updateActiveColor(argbColor(newRed, activeGreen, activeBlue)) },
            max = 255,
            tint = Color.Red,
          )

          TintedSliderItem(
            label = stringResource(R.string.player_sheets_sub_color_green),
            value = activeGreen,
            valueText = activeGreen.toString(),
            onChange = { newGreen -> updateActiveColor(argbColor(activeRed, newGreen, activeBlue)) },
            max = 255,
            tint = Color.Green,
          )

          TintedSliderItem(
            label = stringResource(R.string.player_sheets_sub_color_blue),
            value = activeBlue,
            valueText = activeBlue.toString(),
            onChange = { newBlue -> updateActiveColor(argbColor(activeRed, activeGreen, newBlue)) },
            max = 255,
            tint = Color.Blue,
          )
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.generic_ok))
      }
    },
    dismissButton = {
      Row {
        TextButton(
          onClick = {
            audioPreferences.audioSeekbarProgressColor.set(0)
            audioPreferences.audioSeekbarColorType.set(SeekbarColorType.Solid)
            audioPreferences.audioSeekbarGradientStartColor.set(0xFFFF5722.toInt())
            audioPreferences.audioSeekbarGradientEndColor.set(0xFFE91E63.toInt())
            audioPreferences.audioSeekbarGradientDirection.set(SeekbarGradientDirection.Horizontal)
            audioPreferences.audioSeekbarGradientApplyToActive.set(true)
            audioPreferences.audioSeekbarGradientApplyToThumb.set(true)
            audioPreferences.audioSeekbarGradientApplyToBuffered.set(false)
          },
        ) {
          Text(stringResource(R.string.generic_reset))
        }
        TextButton(onClick = onDismiss) {
          Text(stringResource(R.string.generic_cancel))
        }
      }
    },
    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    tonalElevation = 6.dp,
    shape = MaterialTheme.shapes.extraLarge,
  )
}
