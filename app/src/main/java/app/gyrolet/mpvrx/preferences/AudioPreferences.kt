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
import app.gyrolet.mpvrx.preferences.preference.PreferenceStore
import app.gyrolet.mpvrx.preferences.preference.getEnum

class AudioPreferences(
  preferenceStore: PreferenceStore,
) {
  val preferredLanguages = preferenceStore.getString("audio_preferred_languages")
  val defaultAudioDelay = preferenceStore.getInt("audio_delay_default")
  val pickerPath = preferenceStore.getString("audio_picker_path")
  val audioPitchCorrection = preferenceStore.getBoolean("audio_pitch_correction", true)
  val audioChannels = preferenceStore.getEnum("audio_channels", AudioChannels.AutoSafe)
  val volumeBoostCap = preferenceStore.getInt("audio_volume_boost_cap", 100)
  val backgroundPlayback = preferenceStore.getBoolean("auto_background_video_playback", false)
  /** Audio-player-only background playback. */
  val audioBackgroundPlayback = preferenceStore.getBoolean("auto_background_audio_playback", false)
  val volumeNormalization = preferenceStore.getBoolean("audio_volume_normalization", false)
  val drcEnabled = preferenceStore.getBoolean("audio_drc_enabled", false)
  val showAudioVisualizer = preferenceStore.getBoolean("show_audio_visualizer", true)
  val audioVisualizerStyle = preferenceStore.getEnum("audio_visualizer_style", AudioVisualizerStyle.Blob)
  val audioOrientation = preferenceStore.getEnum("audio_player_orientation", AudioPlayerOrientation.Auto)
  val audioAmbientMode = preferenceStore.getBoolean("audio_ambient_mode", true)
  val audioSeekbarStyle = preferenceStore.getEnum("audio_seekbar_style", AudioSeekbarStyle.Timeline)
  val includeVideoAudios = preferenceStore.getBoolean("include_video_audios", false)
  val enabledMusicTabs = preferenceStore.getStringSet(
    "enabled_music_tabs",
    setOf("SONGS", "ALBUMS", "ARTISTS", "PLAYLISTS", "FOLDERS"),
  )
  val musicTabOrder = preferenceStore.getObject(
    key = "music_tab_order",
    defaultValue = listOf("SONGS", "ALBUMS", "ARTISTS", "PLAYLISTS", "FOLDERS"),
    serializer = { list -> list.joinToString(",") },
    deserializer = { str ->
      val parsed = str.split(",").map { it.trim() }.filter { it.isNotEmpty() }
      val missing = listOf("SONGS", "ALBUMS", "ARTISTS", "PLAYLISTS", "FOLDERS") - parsed.toSet()
      parsed + missing
    },
  )

  init {
    val legacyVolumeBoost = preferenceStore.getInt("audio_volume_boost_cap", 30)
    if (legacyVolumeBoost.isSet() && legacyVolumeBoost.get() == 30) {
      legacyVolumeBoost.set(100)
    }
    val legacyAudioBackground = preferenceStore.getBoolean("audio_player_background_playback", false)
    if (legacyAudioBackground.isSet()) {
      if (!audioBackgroundPlayback.isSet()) {
        audioBackgroundPlayback.set(legacyAudioBackground.get())
      }
      legacyAudioBackground.delete()
    }
    val legacyScreenLockPlayback = preferenceStore.getBoolean("play_audio_after_screen_lock", false)
    if (legacyScreenLockPlayback.isSet()) {
      if (legacyScreenLockPlayback.get() && !audioBackgroundPlayback.isSet()) {
        audioBackgroundPlayback.set(true)
      }
      legacyScreenLockPlayback.delete()
    }
  }
}

enum class AudioPlayerOrientation(
  @StringRes val titleRes: Int,
) {
  Auto(R.string.pref_audio_channels_auto),
  Portrait(R.string.pref_player_orientation_portrait),
  Landscape(R.string.pref_player_orientation_landscape),
}

enum class AudioVisualizerStyle(
  @StringRes val title: Int,
) {
  Blob(R.string.pref_audio_visualizer_style_blob),
  Galaxy(R.string.pref_audio_visualizer_style_galaxy),
  Cuboid(R.string.pref_audio_visualizer_style_cuboid),
  Particle(R.string.pref_audio_visualizer_style_particle),
}


enum class AudioChannels(
  @StringRes val title: Int,
  val property: String,
  val value: String,
) {
  /** Let mpv prefer the source layout when the output device reports that it is supported. */
  Auto(R.string.pref_audio_channels_auto, "audio-channels", "auto"),
  /** Use the system-preferred layout and safely fall back to stereo. This is mpv's default. */
  AutoSafe(R.string.pref_audio_channels_auto_safe, "audio-channels", "auto-safe"),
  Mono(R.string.pref_audio_channels_mono, "audio-channels", "mono"),
  Stereo(R.string.pref_audio_channels_stereo, "audio-channels", "stereo"),
  ReverseStereo(R.string.pref_audio_channels_stereo_reversed, "af", "pan=[stereo|c0=c1|c1=c0]"),
}

enum class AudioSeekbarStyle(
  @StringRes val titleRes: Int,
) {
  Timeline(R.string.seekbar_style_timeline),
  Normal(R.string.seekbar_style_normal),
  Standard(R.string.seekbar_style_standard),
  Wavy(R.string.seekbar_style_wavy),
  Thick(R.string.seekbar_style_thick),
  Slim(R.string.seekbar_style_slim),
}

