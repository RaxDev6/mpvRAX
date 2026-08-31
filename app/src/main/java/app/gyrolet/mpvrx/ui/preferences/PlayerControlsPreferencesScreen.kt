/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.preferences

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.draw.clip
import app.gyrolet.mpvrx.preferences.SeekbarColorType
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.AppearancePreferences
import app.gyrolet.mpvrx.preferences.PlayerButton
import app.gyrolet.mpvrx.preferences.PlayerClockFormat
import app.gyrolet.mpvrx.preferences.PlayerPreferences
import app.gyrolet.mpvrx.preferences.PortraitPlaybackControlsPosition
import app.gyrolet.mpvrx.preferences.SeekbarColorConfig
import app.gyrolet.mpvrx.preferences.SeekbarStyle
import app.gyrolet.mpvrx.preferences.SeekingStyle
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.presentation.Screen
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.controls.components.SeekbarStyleLivePreview
import app.gyrolet.mpvrx.ui.preferences.components.PlayerButtonChip
import app.gyrolet.mpvrx.ui.preferences.components.SwitchPreference
import app.gyrolet.mpvrx.ui.utils.LocalBackStack
import app.gyrolet.mpvrx.ui.utils.LocalShowSettingsBackArrow
import app.gyrolet.mpvrx.ui.utils.popSafely
import kotlinx.serialization.Serializable
import me.zhanghai.compose.preference.ListPreference
import me.zhanghai.compose.preference.ProvidePreferenceLocals
import org.koin.compose.koinInject

// Enum to identify which region we are editing
@Serializable
enum class ControlRegion {
  TOP_RIGHT,
  BOTTOM_RIGHT,
  BOTTOM_LEFT,
  PORTRAIT_BOTTOM,
}

@Serializable
object PlayerControlsPreferencesScreen : Screen {
  @OptIn(ExperimentalMaterial3Api::class)
  @Composable
  override fun Content() {
    val backstack = LocalBackStack.current
    val appearancePrefs = koinInject<AppearancePreferences>()
    val playerPrefs = koinInject<PlayerPreferences>()

    // Get the current state for all four regions
    val topRState by appearancePrefs.topRightControls.collectAsState()
    val bottomRState by appearancePrefs.bottomRightControls.collectAsState()
    val bottomLState by appearancePrefs.bottomLeftControls.collectAsState()
    val portraitBottomState by appearancePrefs.portraitBottomControls.collectAsState()

    val topRightButtons =
      remember(topRState) {
        appearancePrefs.parseButtons(topRState, mutableSetOf())
      }

    val bottomRightButtons =
      remember(bottomRState) {
        appearancePrefs.parseButtons(bottomRState, mutableSetOf())
      }

    val bottomLeftButtons =
      remember(bottomLState) {
        appearancePrefs.parseButtons(bottomLState, mutableSetOf())
      }

    val portraitBottomButtons =
      remember(portraitBottomState) {
        appearancePrefs.parseButtons(portraitBottomState, mutableSetOf())
      }

    Scaffold(
      topBar = {
        TopAppBar(
          title = {
            Text(
              text = stringResource(id = R.string.pref_layout_title),
              style = MaterialTheme.typography.headlineSmall,
              fontWeight = FontWeight.ExtraBold,
              color = MaterialTheme.colorScheme.primary,
            )
          },
          navigationIcon = {
            if (LocalShowSettingsBackArrow.current) {
              IconButton(onClick = { backstack.popSafely() }) {
                Icon(
                  Icons.RoundedFilled.ArrowBack,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.secondary,
                )
              }
            }
          },
        )
      },
    ) { padding ->
      ProvidePreferenceLocals {
        val (settingsListState, settingsHighlight) =
          rememberSettingsSearchList(PlayerControlsPreferencesScreen, MaterialTheme.colorScheme.primary)
        LazyColumn(
          state = settingsListState,
          modifier =
            Modifier
              .fillMaxSize()
              .padding(padding)
              .then(settingsHighlight),
        ) {
          // Landscape Controls Section
          item {
            PreferenceSectionHeader(
              title = stringResource(R.string.pref_section_landscape_controls),
              modifier = Modifier.settingsSearchTarget(R.string.pref_layout_title),
            )
          }

          item {
            PreferenceCard {
              PreferenceCategoryWithEditButton(
                modifier = Modifier.settingsSearchTarget(R.string.pref_layout_top_right_controls),
                title = stringResource(id = R.string.pref_layout_top_right_controls),
                onClick = {
                  backstack.add(ControlLayoutEditorScreen(ControlRegion.TOP_RIGHT))
                },
              )
              PreferenceIconSummary(buttons = topRightButtons)

              PreferenceDivider()

              PreferenceCategoryWithEditButton(
                modifier = Modifier.settingsSearchTarget(R.string.pref_layout_bottom_right_controls),
                title = stringResource(id = R.string.pref_layout_bottom_right_controls),
                onClick = {
                  backstack.add(ControlLayoutEditorScreen(ControlRegion.BOTTOM_RIGHT))
                },
              )
              PreferenceIconSummary(buttons = bottomRightButtons)

              PreferenceDivider()

              PreferenceCategoryWithEditButton(
                modifier = Modifier.settingsSearchTarget(R.string.pref_layout_bottom_left_controls),
                title = stringResource(id = R.string.pref_layout_bottom_left_controls),
                onClick = {
                  backstack.add(ControlLayoutEditorScreen(ControlRegion.BOTTOM_LEFT))
                },
              )
              PreferenceIconSummary(buttons = bottomLeftButtons)
            }
          }

          // Portrait Controls Section
          item {
            PreferenceSectionHeader(title = stringResource(R.string.pref_section_portrait_controls))
          }

          item {
            PreferenceCard {
              PreferenceCategoryWithEditButton(
                modifier = Modifier.settingsSearchTarget(R.string.pref_layout_portrait_bottom_controls),
                title = stringResource(id = R.string.pref_layout_portrait_bottom_controls),
                onClick = {
                  backstack.add(ControlLayoutEditorScreen(ControlRegion.PORTRAIT_BOTTOM))
                },
              )
              PreferenceIconSummary(buttons = portraitBottomButtons)
            }
          }

          // Seekbar Section
          item {
            PreferenceSectionHeader(title = stringResource(R.string.pref_section_seekbar_style))
          }

          item {
            val seekbarStyle by appearancePrefs.seekbarStyle.collectAsState()
            val useWavySeekbar by playerPrefs.useWavySeekbar.collectAsState()
            val useSeekbarEmoji by appearancePrefs.useSeekbarEmoji.collectAsState()
            val seekbarEmoji by appearancePrefs.seekbarEmoji.collectAsState()
            val seekbarColorInt by playerPrefs.seekbarProgressColor.collectAsState()
            val seekbarColorType by playerPrefs.seekbarColorType.collectAsState()
            val seekbarGradientStartColor by playerPrefs.seekbarGradientStartColor.collectAsState()
            val seekbarGradientEndColor by playerPrefs.seekbarGradientEndColor.collectAsState()
            val seekbarGradientDirection by playerPrefs.seekbarGradientDirection.collectAsState()
            val seekbarGradientApplyToActive by playerPrefs.seekbarGradientApplyToActive.collectAsState()
            val seekbarGradientApplyToThumb by playerPrefs.seekbarGradientApplyToThumb.collectAsState()
            val seekbarGradientApplyToBuffered by playerPrefs.seekbarGradientApplyToBuffered.collectAsState()

            val videoColorConfig =
              remember(
                seekbarColorType,
                seekbarColorInt,
                seekbarGradientStartColor,
                seekbarGradientEndColor,
                seekbarGradientDirection,
                seekbarGradientApplyToActive,
                seekbarGradientApplyToThumb,
                seekbarGradientApplyToBuffered,
              ) {
                SeekbarColorConfig(
                  colorType = seekbarColorType,
                  solidColor = if (seekbarColorInt != 0) Color(seekbarColorInt) else null,
                  gradientStartColor = Color(seekbarGradientStartColor),
                  gradientEndColor = Color(seekbarGradientEndColor),
                  gradientDirection = seekbarGradientDirection,
                  applyToActive = seekbarGradientApplyToActive,
                  applyToThumb = seekbarGradientApplyToThumb,
                  applyToBuffered = seekbarGradientApplyToBuffered,
                )
              }

            val displayedStyles = remember {
              listOf(
                SeekbarStyle.Normal,
                SeekbarStyle.Standard,
                SeekbarStyle.Thick,
                SeekbarStyle.WaveDot,
                SeekbarStyle.Glassmorphism,
              )
            }
            PreferenceCard {
              displayedStyles.forEachIndexed { index, style ->
                ListItem(
                  headlineContent = {
                    Text(text = stringResource(style.titleRes))
                  },
                  supportingContent = {
                    SeekbarStyleLivePreview(
                      style = style,
                      useWavySeekbar = true,
                      useSeekbarEmoji = if (style.supportsDotEmoji) useSeekbarEmoji else false,
                      seekbarEmoji = seekbarEmoji,
                      colorConfig = videoColorConfig,
                      modifier =
                        Modifier
                          .fillMaxWidth()
                          .padding(top = 6.dp, bottom = 2.dp),
                    )
                  },
                  trailingContent = {
                    RadioButton(
                      selected = seekbarStyle == style,
                      onClick = null,
                    )
                  },
                  colors =
                    androidx.compose.material3.ListItemDefaults.colors(
                      containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                  modifier =
                    Modifier
                      .clickable { appearancePrefs.seekbarStyle.set(style) },
                )
                if (index < displayedStyles.size - 1) {
                  PreferenceDivider()
                }
              }

              PreferenceDivider()

              val isEmojiSupported = seekbarStyle.supportsDotEmoji
              SwitchPreference(
                modifier = Modifier.settingsSearchTarget(R.string.pref_seekbar_dot_emoji_title),
                value = useSeekbarEmoji && isEmojiSupported,
                enabled = isEmojiSupported,
                onValueChange = { appearancePrefs.useSeekbarEmoji.set(it) },
                title = { Text(stringResource(R.string.pref_seekbar_dot_emoji_title)) },
                summary = {
                  Text(
                    if (!isEmojiSupported) {
                      stringResource(R.string.pref_seekbar_dot_emoji_unsupported_summary)
                    } else if (useSeekbarEmoji) {
                      stringResource(R.string.pref_seekbar_dot_emoji_enabled_summary, seekbarEmoji)
                    } else {
                      stringResource(R.string.pref_seekbar_dot_emoji_disabled_summary)
                    },
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              if (useSeekbarEmoji && isEmojiSupported) {
                PreferenceDivider()

                var showEmojiPickerDialog by remember { mutableStateOf(false) }

                me.zhanghai.compose.preference.Preference(
                  modifier = Modifier.settingsSearchTarget(R.string.pref_seekbar_choose_emoji_title),
                  title = { Text(stringResource(R.string.pref_seekbar_choose_emoji_title)) },
                  summary = {
                    Text(
                      stringResource(R.string.pref_seekbar_selected_emoji_summary, seekbarEmoji),
                      color = MaterialTheme.colorScheme.outline,
                    )
                  },
                  icon = {
                    Box(
                      modifier =
                        Modifier
                          .size(32.dp)
                          .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                          .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                      contentAlignment = Alignment.Center,
                    ) {
                      Text(
                        text = seekbarEmoji,
                        fontSize = 18.sp,
                      )
                    }
                  },
                  onClick = { showEmojiPickerDialog = true },
                )

                if (showEmojiPickerDialog) {
                  app.gyrolet.mpvrx.ui.preferences.components.SeekbarEmojiPickerDialog(
                    currentEmoji = seekbarEmoji,
                    onEmojiSelected = { selected ->
                      appearancePrefs.seekbarEmoji.set(selected)
                      showEmojiPickerDialog = false
                    },
                    onDismiss = { showEmojiPickerDialog = false },
                  )
                }
              }

              PreferenceDivider()

              var showTimelineColorDialog by remember { mutableStateOf(false) }
              val startTimeColor by playerPrefs.timelineStartTimeColor.collectAsState()
              val endTimeColor by playerPrefs.timelineEndTimeColor.collectAsState()
              val resolvedSeekbarColor = if (seekbarColorInt != 0) Color(seekbarColorInt) else MaterialTheme.colorScheme.primary

              me.zhanghai.compose.preference.Preference(
                modifier = Modifier.settingsSearchTarget(R.string.pref_timeline_time_text_color_title),
                title = { Text(stringResource(R.string.pref_timeline_time_text_color_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_timeline_time_text_color_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                icon = {
                  Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Box(
                      modifier =
                        Modifier
                          .size(16.dp)
                          .background(Color(startTimeColor), CircleShape)
                          .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                    )
                    if (seekbarColorType == SeekbarColorType.Gradient) {
                      Box(
                        modifier =
                          Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(
                              androidx.compose.ui.graphics.Brush.horizontalGradient(
                                listOf(Color(seekbarGradientStartColor), Color(seekbarGradientEndColor)),
                              ),
                            ).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                      )
                    } else {
                      Box(
                        modifier =
                          Modifier
                            .size(16.dp)
                            .background(resolvedSeekbarColor, CircleShape)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                      )
                    }
                    Box(
                      modifier =
                        Modifier
                          .size(16.dp)
                          .background(Color(endTimeColor), CircleShape)
                          .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                    )
                  }
                },
                onClick = { showTimelineColorDialog = true },
              )

              if (showTimelineColorDialog) {
                app.gyrolet.mpvrx.ui.preferences.components.TimelineTimeColorDialog(
                  playerPreferences = playerPrefs,
                  onDismiss = { showTimelineColorDialog = false },
                )
              }

              PreferenceDivider()

              val seekingStyle by playerPrefs.seekingStyle.collectAsState()
              ListPreference(
                modifier = Modifier.settingsSearchTarget(R.string.pref_player_seeking_style_title),
                value = seekingStyle,
                onValueChange = playerPrefs.seekingStyle::set,
                values = SeekingStyle.entries,
                valueToText = { AnnotatedString(stringResource(it.titleRes)) },
                title = { Text(stringResource(R.string.pref_player_seeking_style_title)) },
                summary = { Text(stringResource(seekingStyle.summaryRes), color = MaterialTheme.colorScheme.outline) },
              )
            }
          }

          // Appearance Section
          item {
            PreferenceSectionHeader(title = stringResource(R.string.pref_section_player_controls_appearance))
          }

          item {
            val hidePlayerButtonsBackground by appearancePrefs.hidePlayerButtonsBackground.collectAsState()
            val portraitPlaybackControlsPosition by
              appearancePrefs.portraitPlaybackControlsPosition.collectAsState()
            val playerTimeToDisappear by playerPrefs.playerTimeToDisappear.collectAsState()
            val clockFormat by playerPrefs.clockFormat.collectAsState()
            val predefinedTimeValues = listOf(500, 1000, 1500, 2000, 2500, 3000, 3500, 4000, 4500, 5000)
            val isCustomTimeValue = !predefinedTimeValues.contains(playerTimeToDisappear)

            var showCustomTimeDialog by remember { mutableStateOf(false) }
            var customTimeValue by remember { mutableStateOf("") }

            PreferenceCard {
              ListPreference(
                value = portraitPlaybackControlsPosition,
                onValueChange = { appearancePrefs.portraitPlaybackControlsPosition.set(it) },
                values = PortraitPlaybackControlsPosition.entries,
                valueToText = { AnnotatedString(it.displayName) },
                title = {
                  Text(
                    androidx.compose.ui.res
                      .stringResource(app.gyrolet.mpvrx.R.string.ui_portrait_playback_buttons),
                  )
                },
                summary = { Text(portraitPlaybackControlsPosition.displayName) },
              )

              PreferenceDivider()

              SwitchPreference(
                modifier = Modifier.settingsSearchTarget(R.string.pref_appearance_hide_player_buttons_background_title),
                value = hidePlayerButtonsBackground,
                onValueChange = { appearancePrefs.hidePlayerButtonsBackground.set(it) },
                title = {
                  Text(
                    text = stringResource(id = R.string.pref_appearance_hide_player_buttons_background_title),
                  )
                },
                summary = {
                  Text(
                    text = stringResource(id = R.string.pref_appearance_hide_player_buttons_background_summary),
                  )
                },
              )

              PreferenceDivider()

              ListPreference(
                modifier = Modifier.settingsSearchTarget(R.string.pref_player_display_hide_player_control_time),
                value = if (isCustomTimeValue) -1 else playerTimeToDisappear,
                onValueChange = { newValue ->
                  if (newValue == -1) {
                    customTimeValue = playerTimeToDisappear.toString()
                    showCustomTimeDialog = true
                  } else {
                    playerPrefs.playerTimeToDisappear.set(newValue)
                  }
                },
                values = predefinedTimeValues + listOf(-1),
                valueToText = { value ->
                  if (value == -1) {
                    AnnotatedString(stringResource(R.string.pref_gesture_double_tap_custom))
                  } else {
                    AnnotatedString(stringResource(R.string.pref_time_ms_summary, value))
                  }
                },
                title = { Text(text = stringResource(R.string.pref_player_display_hide_player_control_time)) },
                summary = {
                  Text(
                    text =
                      if (isCustomTimeValue) {
                        stringResource(R.string.pref_custom_time_summary_format, playerTimeToDisappear)
                      } else {
                        stringResource(R.string.pref_time_ms_summary, playerTimeToDisappear)
                      },
                  )
                },
              )

              PreferenceDivider()

              ListPreference(
                value = clockFormat,
                onValueChange = { playerPrefs.clockFormat.set(it) },
                values = PlayerClockFormat.entries,
                valueToText = { AnnotatedString(it.displayName) },
                title = {
                  Text(
                    androidx.compose.ui.res
                      .stringResource(app.gyrolet.mpvrx.R.string.ui_time_network_clock),
                  )
                },
                summary = { Text(clockFormat.displayName) },
              )
            }

            if (showCustomTimeDialog) {
              AlertDialog(
                onDismissRequest = { showCustomTimeDialog = false },
                title = { Text(text = stringResource(R.string.pref_player_display_hide_player_control_time)) },
                text = {
                  Column(
                    modifier =
                      Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                  ) {
                    Text(
                      text = stringResource(R.string.pref_custom_time_dialog_text),
                      modifier = Modifier.padding(bottom = 8.dp),
                    )
                    OutlinedTextField(
                      value = customTimeValue,
                      onValueChange = { customTimeValue = it },
                      label = { Text(stringResource(R.string.pref_custom_time_label)) },
                      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                      modifier = Modifier.fillMaxWidth(),
                      singleLine = true,
                    )
                  }
                },
                confirmButton = {
                  TextButton(
                    onClick = {
                      val value = customTimeValue.toIntOrNull()
                      if (value != null && value in 100..1000000000000) {
                        playerPrefs.playerTimeToDisappear.set(value)
                        showCustomTimeDialog = false
                      }
                    },
                  ) {
                    Text(stringResource(R.string.generic_ok))
                  }
                },
                dismissButton = {
                  TextButton(onClick = { showCustomTimeDialog = false }) {
                    Text(stringResource(R.string.generic_cancel))
                  }
                },
              )
            }
          }
        }
      }
    }
  }

  /**
   * Custom composable for the category header with an Edit button.
   */
  @Composable
  private fun PreferenceCategoryWithEditButton(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
  ) {
    Row(
      modifier =
        modifier
          .fillMaxWidth()
          .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
      // Apply padding to Row - minimal padding for tighter appearance
      verticalAlignment = Alignment.CenterVertically, // Align items vertically
    ) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.weight(1f), // Text takes all available space, pushing button to end
      )
      IconButton(onClick = onClick) {
        Icon(
          imageVector = Icons.RoundedFilled.Edit,
          contentDescription = stringResource(R.string.pref_edit_region_content_desc, title),
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }

  /**
   * Custom composable to show a row of icons for the summary.
   */
  @OptIn(ExperimentalLayoutApi::class)
  @Composable
  private fun PreferenceIconSummary(buttons: List<PlayerButton>) {
    FlowRow(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 8.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp), // Increased spacing
      verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
      if (buttons.isEmpty()) {
        Text(
          stringResource(R.string.pref_none),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.outline,
        )
      } else {
        buttons.forEach { button ->
          // Use the chip in "preview mode" (no badge, enabled=true but no onClick)
          PlayerButtonChip(
            button = button,
            enabled = true,
            onClick = null,
            badgeIcon = null,
            badgeColor = null,
          )
        }
      }
    }
  }
}
