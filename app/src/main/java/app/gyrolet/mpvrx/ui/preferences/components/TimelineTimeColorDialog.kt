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
import androidx.compose.runtime.mutableStateOf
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
import app.gyrolet.mpvrx.preferences.PlayerPreferences
import app.gyrolet.mpvrx.preferences.SeekbarColorType
import app.gyrolet.mpvrx.preferences.SeekbarGradientDirection
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.presentation.components.TintedSliderItem
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons

private enum class TimelineTarget {
  START_TIME,
  SEEKBAR,
  END_TIME,
}

internal val PRESET_COLORS =
  listOf(
    0xFFFFFFFF.toInt(), // Pure White (Default)
    0xFFE0E0E0.toInt(), // Light Silver
    0xFFFFEB3B.toInt(), // Vivid Yellow
    0xFFFFD54F.toInt(), // Warm Gold
    0xFFFF9800.toInt(), // Vibrant Amber
    0xFFFF5722.toInt(), // Deep Orange
    0xFFE50914.toInt(), // Netflix Red
    0xFFF44336.toInt(), // Coral Red
    0xFFE91E63.toInt(), // Electric Pink
    0xFFAB47BC.toInt(), // Radiant Purple
    0xFF42A5F5.toInt(), // Sky Blue
    0xFF00E5FF.toInt(), // Neon Cyan
    0xFF00BFA5.toInt(), // Mint Teal
    0xFF66BB6A.toInt(), // Emerald Green
    0xFFCCFF00.toInt(), // Electric Lime
  )

internal fun argbColor(red: Int, green: Int, blue: Int): Int =
  (0xFF shl 24) or ((red and 0xFF) shl 16) or ((green and 0xFF) shl 8) or (blue and 0xFF)

internal fun toHexRgbString(colorInt: Int): String {
  val r = (colorInt shr 16 and 0xFF).toString(16).padStart(2, '0')
  val g = (colorInt shr 8 and 0xFF).toString(16).padStart(2, '0')
  val b = (colorInt and 0xFF).toString(16).padStart(2, '0')
  return "#$r$g$b".uppercase()
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TimelineTimeColorDialog(
  playerPreferences: PlayerPreferences,
  onDismiss: () -> Unit,
) {
  val startColorInt by playerPreferences.timelineStartTimeColor.collectAsState()
  val endColorInt by playerPreferences.timelineEndTimeColor.collectAsState()
  val seekbarColorInt by playerPreferences.seekbarProgressColor.collectAsState()
  val seekbarColorType by playerPreferences.seekbarColorType.collectAsState()
  val seekbarGradientStartColor by playerPreferences.seekbarGradientStartColor.collectAsState()
  val seekbarGradientEndColor by playerPreferences.seekbarGradientEndColor.collectAsState()
  val seekbarGradientDirection by playerPreferences.seekbarGradientDirection.collectAsState()
  val seekbarGradientApplyToActive by playerPreferences.seekbarGradientApplyToActive.collectAsState()
  val seekbarGradientApplyToThumb by playerPreferences.seekbarGradientApplyToThumb.collectAsState()
  val seekbarGradientApplyToBuffered by playerPreferences.seekbarGradientApplyToBuffered.collectAsState()

  var selectedTarget by remember { mutableStateOf(TimelineTarget.START_TIME) }
  var selectedGradientStop by remember { mutableIntStateOf(0) } // 0 = Start (Color 1), 1 = End (Color 2)

  val defaultThemeColorInt = MaterialTheme.colorScheme.primary.toArgb()
  val resolvedSeekbarColor = if (seekbarColorInt != 0) Color(seekbarColorInt) else MaterialTheme.colorScheme.primary

  val activeColor =
    when (selectedTarget) {
      TimelineTarget.START_TIME -> startColorInt
      TimelineTarget.SEEKBAR -> {
        if (seekbarColorType == SeekbarColorType.Gradient) {
          if (selectedGradientStop == 0) seekbarGradientStartColor else seekbarGradientEndColor
        } else {
          if (seekbarColorInt != 0) seekbarColorInt else defaultThemeColorInt
        }
      }
      TimelineTarget.END_TIME -> endColorInt
    }
  val activeRed = activeColor.red
  val activeGreen = activeColor.green
  val activeBlue = activeColor.blue

  fun updateActiveColor(newColorInt: Int) {
    when (selectedTarget) {
      TimelineTarget.START_TIME -> playerPreferences.timelineStartTimeColor.set(newColorInt)
      TimelineTarget.SEEKBAR -> {
        if (seekbarColorType == SeekbarColorType.Gradient) {
          if (selectedGradientStop == 0) {
            playerPreferences.seekbarGradientStartColor.set(newColorInt)
          } else {
            playerPreferences.seekbarGradientEndColor.set(newColorInt)
          }
        } else {
          playerPreferences.seekbarProgressColor.set(newColorInt)
        }
      }
      TimelineTarget.END_TIME -> playerPreferences.timelineEndTimeColor.set(newColorInt)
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
            text = stringResource(R.string.pref_timeline_time_text_color_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
          )
        }
        TextButton(
          onClick = {
            playerPreferences.timelineStartTimeColor.set(0xFFFFFFFF.toInt())
            playerPreferences.seekbarProgressColor.set(0)
            playerPreferences.timelineEndTimeColor.set(0xFFFFFFFF.toInt())
            playerPreferences.seekbarColorType.set(SeekbarColorType.Solid)
            playerPreferences.seekbarGradientStartColor.set(0xFF42A5F5.toInt())
            playerPreferences.seekbarGradientEndColor.set(0xFFE91E63.toInt())
            playerPreferences.seekbarGradientDirection.set(SeekbarGradientDirection.Horizontal)
            playerPreferences.seekbarGradientApplyToActive.set(true)
            playerPreferences.seekbarGradientApplyToThumb.set(true)
            playerPreferences.seekbarGradientApplyToBuffered.set(false)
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
          text = stringResource(R.string.pref_timeline_time_text_color_summary),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // ── Live Timeline & Seekbar Preview ─────────────────────────────────
        Card(
          colors =
            CardDefaults.cardColors(
              containerColor = Color(0xFF16161A),
            ),
          shape = RoundedCornerShape(14.dp),
          border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "01:23",
                color = Color(startColorInt),
                style =
                  MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                  ),
              )

              Box(
                modifier =
                  Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp)
                    .height(16.dp),
                contentAlignment = Alignment.CenterStart,
              ) {
                // Background unplayed track
                Box(
                  modifier =
                    Modifier
                      .fillMaxWidth()
                      .height(4.dp)
                      .background(Color.White.copy(alpha = 0.25f), RoundedCornerShape(2.dp)),
                )
                // Played progress bar
                if (seekbarColorType == SeekbarColorType.Gradient) {
                  Box(
                    modifier =
                      Modifier
                        .fillMaxWidth(0.42f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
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
                } else {
                  Box(
                    modifier =
                      Modifier
                        .fillMaxWidth(0.42f)
                        .height(4.dp)
                        .background(resolvedSeekbarColor, RoundedCornerShape(2.dp)),
                  )
                }
              }

              Text(
                text = "-04:56",
                color = Color(endColorInt),
                style =
                  MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                  ),
              )
            }
          }
        }

        // ── Target Switcher (Start Time vs Seekbar vs End Time) ──────────────
        SingleChoiceSegmentedButtonRow(
          modifier = Modifier.fillMaxWidth(),
        ) {
          SegmentedButton(
            selected = selectedTarget == TimelineTarget.START_TIME,
            onClick = { selectedTarget = TimelineTarget.START_TIME },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3),
            icon = {
              Box(
                modifier =
                  Modifier
                    .size(10.dp)
                    .background(Color(startColorInt), CircleShape)
                    .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape),
              )
            },
          ) {
            Text(stringResource(R.string.pref_timeline_start_time_color_label), fontSize = 12.sp)
          }

          SegmentedButton(
            selected = selectedTarget == TimelineTarget.SEEKBAR,
            onClick = { selectedTarget = TimelineTarget.SEEKBAR },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3),
            icon = {
              Box(
                modifier =
                  Modifier
                    .size(10.dp)
                    .background(
                      if (seekbarColorType == SeekbarColorType.Gradient) Color(seekbarGradientStartColor) else resolvedSeekbarColor,
                      CircleShape,
                    ).border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape),
              )
            },
          ) {
            Text(stringResource(R.string.pref_timeline_seekbar_color_label), fontSize = 12.sp)
          }

          SegmentedButton(
            selected = selectedTarget == TimelineTarget.END_TIME,
            onClick = { selectedTarget = TimelineTarget.END_TIME },
            shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3),
            icon = {
              Box(
                modifier =
                  Modifier
                    .size(10.dp)
                    .background(Color(endColorInt), CircleShape)
                    .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape),
              )
            },
          ) {
            Text(stringResource(R.string.pref_timeline_end_time_color_label), fontSize = 12.sp)
          }
        }

        // ── Seekbar Specific Controls (Solid vs Gradient) ───────────────────
        if (selectedTarget == TimelineTarget.SEEKBAR) {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = stringResource(R.string.pref_seekbar_color_type_title),
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
              SegmentedButton(
                selected = seekbarColorType == SeekbarColorType.Solid,
                onClick = { playerPreferences.seekbarColorType.set(SeekbarColorType.Solid) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
              ) {
                Text(stringResource(R.string.pref_seekbar_color_type_solid))
              }
              SegmentedButton(
                selected = seekbarColorType == SeekbarColorType.Gradient,
                onClick = { playerPreferences.seekbarColorType.set(SeekbarColorType.Gradient) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
              ) {
                Text(stringResource(R.string.pref_seekbar_color_type_gradient))
              }
            }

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
                    onClick = { playerPreferences.seekbarGradientDirection.set(SeekbarGradientDirection.Horizontal) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                  ) {
                    Text(stringResource(R.string.pref_seekbar_gradient_direction_horizontal))
                  }
                  SegmentedButton(
                    selected = seekbarGradientDirection == SeekbarGradientDirection.Vertical,
                    onClick = { playerPreferences.seekbarGradientDirection.set(SeekbarGradientDirection.Vertical) },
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
                      .clickable { playerPreferences.seekbarGradientApplyToActive.set(!seekbarGradientApplyToActive) },
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Checkbox(
                    checked = seekbarGradientApplyToActive,
                    onCheckedChange = { playerPreferences.seekbarGradientApplyToActive.set(it) },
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
                      .clickable { playerPreferences.seekbarGradientApplyToThumb.set(!seekbarGradientApplyToThumb) },
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Checkbox(
                    checked = seekbarGradientApplyToThumb,
                    onCheckedChange = { playerPreferences.seekbarGradientApplyToThumb.set(it) },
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
                      .clickable { playerPreferences.seekbarGradientApplyToBuffered.set(!seekbarGradientApplyToBuffered) },
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Checkbox(
                    checked = seekbarGradientApplyToBuffered,
                    onCheckedChange = { playerPreferences.seekbarGradientApplyToBuffered.set(it) },
                  )
                  Text(
                    text = stringResource(R.string.pref_seekbar_gradient_apply_buffered),
                    style = MaterialTheme.typography.bodyMedium,
                  )
                }
              }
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
              if (selectedTarget == TimelineTarget.SEEKBAR && seekbarColorType == SeekbarColorType.Solid && seekbarColorInt != 0) {
                SuggestionChip(
                  onClick = { playerPreferences.seekbarProgressColor.set(0) },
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
            playerPreferences.timelineStartTimeColor.set(0xFFFFFFFF.toInt())
            playerPreferences.seekbarProgressColor.set(0)
            playerPreferences.timelineEndTimeColor.set(0xFFFFFFFF.toInt())
            playerPreferences.seekbarColorType.set(SeekbarColorType.Solid)
            playerPreferences.seekbarGradientStartColor.set(0xFF42A5F5.toInt())
            playerPreferences.seekbarGradientEndColor.set(0xFFE91E63.toInt())
            playerPreferences.seekbarGradientDirection.set(SeekbarGradientDirection.Horizontal)
            playerPreferences.seekbarGradientApplyToActive.set(true)
            playerPreferences.seekbarGradientApplyToThumb.set(true)
            playerPreferences.seekbarGradientApplyToBuffered.set(false)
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
