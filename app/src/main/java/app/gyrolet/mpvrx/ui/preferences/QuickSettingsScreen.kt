/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.preferences

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.ContextCompat
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.AudioPreferences
import app.gyrolet.mpvrx.preferences.PlayerPreferences
import app.gyrolet.mpvrx.preferences.SeekingStyle
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.presentation.Screen
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.PlaybackSession
import app.gyrolet.mpvrx.ui.player.PlayerOrientation
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.formatSpeed
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.toFixed
import app.gyrolet.mpvrx.ui.preferences.components.SwitchPreference
import app.gyrolet.mpvrx.ui.utils.LocalBackStack
import app.gyrolet.mpvrx.ui.utils.LocalShowSettingsBackArrow
import app.gyrolet.mpvrx.ui.utils.popSafely
import kotlinx.serialization.Serializable
import me.zhanghai.compose.preference.ListPreference
import me.zhanghai.compose.preference.Preference
import me.zhanghai.compose.preference.ProvidePreferenceLocals
import me.zhanghai.compose.preference.SliderPreference
import org.koin.compose.koinInject
import kotlin.math.roundToInt

@Serializable
object QuickSettingsScreen : Screen {
  @OptIn(ExperimentalMaterial3Api::class)
  @Composable
  override fun Content() {
    val backstack = LocalBackStack.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val preferences = koinInject<PlayerPreferences>()
    val audioPreferences = koinInject<AudioPreferences>()
    val notificationPermissionLauncher =
      rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
      ) { _ -> }
    var showVideoMiniPlayerDependencyDialog by remember { mutableStateOf(false) }

    Scaffold(
      topBar = {
        TopAppBar(
          title = {
            Text(
              text = stringResource(id = R.string.pref_section_quick_settings),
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
          rememberSettingsSearchList(QuickSettingsScreen, MaterialTheme.colorScheme.primary)
        LazyColumn(
          state = settingsListState,
          modifier =
            Modifier
              .fillMaxSize()
              .padding(padding)
              .then(settingsHighlight),
        ) {
          // 🎬 Video Player Section
          item {
            PreferenceSectionHeader(
              title = stringResource(R.string.pref_video_player_header),
              modifier = Modifier.settingsSearchTarget(R.string.pref_player),
            )
          }

          item {
            PreferenceCard {
              // 1. Orientation
              val orientation by preferences.orientation.collectAsState()
              ListPreference(
                modifier = Modifier.settingsSearchTarget(R.string.pref_player_orientation),
                value = orientation,
                onValueChange = preferences.orientation::set,
                values = PlayerOrientation.entries,
                valueToText = { AnnotatedString(resources.getString(it.titleRes)) },
                title = { Text(stringResource(R.string.pref_player_orientation)) },
                summary = { Text(stringResource(orientation.titleRes), color = MaterialTheme.colorScheme.outline) },
              )

              PreferenceDivider()

              // 2. Speed Dialer
              Preference(
                modifier = Modifier.settingsSearchTarget(R.string.pref_speed_dialer_title),
                title = { Text(stringResource(R.string.pref_speed_dialer_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_speed_dialer_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onClick = { backstack.add(SpeedDialerScreen) },
              )

              PreferenceDivider()

              // 3. Default Playback Speed
              val defaultSpeed by preferences.defaultSpeed.collectAsState()
              val snappedSpeed = remember(defaultSpeed) { ((defaultSpeed * 20).roundToInt() / 20f).coerceIn(PlayerPreferences.MIN_SPEED, PlayerPreferences.MAX_SPEED) }
              SliderPreference(
                modifier = Modifier.settingsSearchTarget(R.string.pref_default_playback_speed_title),
                value = snappedSpeed,
                onValueChange = { preferences.defaultSpeed.set(((it * 20).roundToInt() / 20f).toFixed(2)) },
                title = { Text(stringResource(R.string.pref_default_playback_speed_title)) },
                valueRange = PlayerPreferences.MIN_SPEED..PlayerPreferences.MAX_SPEED,
                summary = {
                  Text(
                    formatSpeed(snappedSpeed),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onSliderValueChange = { preferences.defaultSpeed.set(((it * 20).roundToInt() / 20f).toFixed(2)) },
                sliderValue = snappedSpeed,
              )

              PreferenceDivider()

              // 4. Auto Background Video Playback
              val videoBackgroundPlayback by preferences.videoBackgroundPlayback.collectAsState()
              SwitchPreference(
                modifier = Modifier.settingsSearchTarget(R.string.pref_video_background_playback_title),
                value = videoBackgroundPlayback,
                onValueChange = { enabled ->
                  preferences.videoBackgroundPlayback.set(enabled)
                  if (!enabled) {
                    preferences.enableVideoMiniPlayer.set(false)
                    showVideoMiniPlayerDependencyDialog = false
                  }
                  if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                  ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                  }
                },
                title = { Text(stringResource(R.string.pref_video_background_playback_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_video_background_playback_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              // 5. Auto Picture-in-Picture
              val autoPiPOnNavigation by preferences.autoPiPOnNavigation.collectAsState()
              SwitchPreference(
                modifier = Modifier.settingsSearchTarget(R.string.pref_auto_pip_title),
                value = autoPiPOnNavigation,
                onValueChange = preferences.autoPiPOnNavigation::set,
                title = { Text(stringResource(R.string.pref_auto_pip_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_auto_pip_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              // 6. Seeking Style
              val seekingStyle by preferences.seekingStyle.collectAsState()
              ListPreference(
                modifier = Modifier.settingsSearchTarget(R.string.pref_player_seeking_style_title),
                value = seekingStyle,
                onValueChange = preferences.seekingStyle::set,
                values = SeekingStyle.entries,
                valueToText = { AnnotatedString(resources.getString(it.titleRes)) },
                title = { Text(stringResource(R.string.pref_player_seeking_style_title)) },
                summary = { Text(stringResource(seekingStyle.summaryRes), color = MaterialTheme.colorScheme.outline) },
              )

              PreferenceDivider()

              // Horizontal Swipe Seek Sensitivity
              val horizontalSwipeSeekSensitivity by preferences.horizontalSwipeSeekSensitivity.collectAsState()
              val horizontalSwipeSeekSensitivityFloat = horizontalSwipeSeekSensitivity.toFloat()
              SliderPreference(
                modifier = Modifier.settingsSearchTarget(R.string.pref_player_gestures_horizontal_swipe_seek_sensitivity),
                value = horizontalSwipeSeekSensitivityFloat,
                onValueChange = { preferences.horizontalSwipeSeekSensitivity.set(it.roundToInt().coerceIn(1, 100)) },
                title = { Text(stringResource(R.string.pref_player_gestures_horizontal_swipe_seek_sensitivity)) },
                valueRange = 1f..100f,
                summary = {
                  Text(
                    stringResource(R.string.pref_player_gestures_horizontal_swipe_seek_sensitivity_summary_format, horizontalSwipeSeekSensitivity),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onSliderValueChange = { preferences.horizontalSwipeSeekSensitivity.set(it.roundToInt().coerceIn(1, 100)) },
                sliderValue = horizontalSwipeSeekSensitivityFloat,
              )

              PreferenceDivider()

              // 7. Seekbar Style – Video
              Preference(
                modifier = Modifier.settingsSearchTarget(R.string.pref_seekbar_style_video_title),
                title = { Text(stringResource(R.string.pref_seekbar_style_video_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_layout_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onClick = {
                  SettingsSearchNavigation.open(
                    SearchablePreference(
                      titleRes = R.string.pref_section_seekbar_style,
                      category = "Appearance",
                      screen = PlayerControlsPreferencesScreen,
                    )
                  )
                  backstack.add(PlayerControlsPreferencesScreen)
                },
              )

              PreferenceDivider()

              // 8. Audio Pitch Correction
              val audioPitchCorrection by audioPreferences.audioPitchCorrection.collectAsState()
              SwitchPreference(
                modifier = Modifier.settingsSearchTarget(R.string.pref_audio_pitch_correction_title),
                value = audioPitchCorrection,
                onValueChange = { newValue ->
                  audioPreferences.audioPitchCorrection.set(newValue)
                  PlaybackSession.setPropertyBoolean("audio-pitch-correction", newValue)
                },
                title = { Text(stringResource(R.string.pref_audio_pitch_correction_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_audio_pitch_correction_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )
            }
          }

          // 🎵 Audio Player Section
          item {
            PreferenceSectionHeader(
              title = stringResource(R.string.pref_audio_player_header),
              modifier = Modifier.settingsSearchTarget(R.string.pref_audio),
            )
          }

          item {
            PreferenceCard {
              // 1. Auto Background Audio Playback
              val audioBackgroundPlayback by audioPreferences.audioBackgroundPlayback.collectAsState()
              SwitchPreference(
                modifier = Modifier.settingsSearchTarget(R.string.pref_audio_background_playback_title),
                value = audioBackgroundPlayback,
                onValueChange = { enabled ->
                  audioPreferences.audioBackgroundPlayback.set(enabled)
                  if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                      PackageManager.PERMISSION_GRANTED
                    ) {
                      notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                  }
                },
                title = { Text(stringResource(R.string.pref_audio_background_playback_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_audio_background_playback_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              // 2. Audio Mini Player
              val enableAudioMiniPlayer by audioPreferences.enableAudioMiniPlayer.collectAsState()
              SwitchPreference(
                modifier = Modifier.settingsSearchTarget(R.string.pref_enable_audio_mini_player_title),
                value = enableAudioMiniPlayer,
                onValueChange = { enabled ->
                  audioPreferences.enableAudioMiniPlayer.set(enabled)
                },
                title = { Text(stringResource(R.string.pref_enable_audio_mini_player_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_enable_audio_mini_player_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              // 3. Seekbar Style – Audio
              Preference(
                modifier = Modifier.settingsSearchTarget(R.string.pref_audio_seekbar_style_title),
                title = { Text(stringResource(R.string.pref_audio_seekbar_style_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_audio_seekbar_style_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onClick = {
                  SettingsSearchNavigation.open(
                    SearchablePreference(
                      titleRes = R.string.pref_audio_seekbar_style_title,
                      category = "Audio",
                      screen = AudioPreferencesScreen,
                    )
                  )
                  backstack.add(AudioPreferencesScreen)
                },
              )

              PreferenceDivider()

              // 4. Audio Pitch Correction
              val audioPitchCorrectionAudio by audioPreferences.audioPitchCorrection.collectAsState()
              SwitchPreference(
                modifier = Modifier.settingsSearchTarget(R.string.pref_audio_pitch_correction_title),
                value = audioPitchCorrectionAudio,
                onValueChange = { newValue ->
                  audioPreferences.audioPitchCorrection.set(newValue)
                  PlaybackSession.setPropertyBoolean("audio-pitch-correction", newValue)
                },
                title = { Text(stringResource(R.string.pref_audio_pitch_correction_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_audio_pitch_correction_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )
            }
          }

          // 🔗 Other Useful Settings Section
          item {
            PreferenceSectionHeader(
              title = stringResource(R.string.pref_other_useful_settings_header),
            )
          }

          item {
            PreferenceCard {
              // 1. Auto Picture-in-Picture
              val autoPiPOnNavigationOther by preferences.autoPiPOnNavigation.collectAsState()
              SwitchPreference(
                modifier = Modifier.settingsSearchTarget(R.string.pref_auto_pip_title),
                value = autoPiPOnNavigationOther,
                onValueChange = preferences.autoPiPOnNavigation::set,
                title = { Text(stringResource(R.string.pref_auto_pip_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_auto_pip_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              // 2. YouTube-DLP Streaming
              Preference(
                modifier = Modifier.settingsSearchTarget(R.string.pref_ytdlp_streaming_title),
                title = { Text(stringResource(R.string.pref_ytdlp_streaming_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_ytdlp_streaming_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onClick = { backstack.add(YtdlpSettingsScreen) },
              )
            }
          }
        }
      }
    }

    if (showVideoMiniPlayerDependencyDialog) {
      AlertDialog(
        onDismissRequest = { showVideoMiniPlayerDependencyDialog = false },
        title = { Text(stringResource(R.string.pref_video_mini_player_dependency_title)) },
        text = { Text(stringResource(R.string.pref_video_mini_player_dependency_message)) },
        confirmButton = {
          TextButton(
            onClick = {
              audioPreferences.backgroundPlayback.set(true)
              preferences.enableVideoMiniPlayer.set(true)
              showVideoMiniPlayerDependencyDialog = false
              if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
              ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
              }
            },
          ) {
            Text(stringResource(R.string.pref_video_mini_player_dependency_confirm))
          }
        },
        dismissButton = {
          TextButton(
            onClick = {
              preferences.enableVideoMiniPlayer.set(false)
              showVideoMiniPlayerDependencyDialog = false
            },
          ) {
            Text(stringResource(R.string.generic_cancel))
          }
        },
      )
    }
  }
}
