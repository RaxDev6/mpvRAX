/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.utils.media

import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import app.gyrolet.mpvrx.R

object AudioEffectHelper {
  private const val TAG = "AudioEffectHelper"

  /**
   * Attempts to launch the system/OEM native audio-effect or equalizer control panel.
   */
  fun openSystemEqualizer(context: Context, audioSessionId: Int = 0) {
    val intents = listOf(
      Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
        putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId)
        putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
        putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
      },
      Intent("android.media.action.OPEN_AUDIO_EFFECT_CONTROL_PANEL").apply {
        putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId)
        putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
        putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
      }
    )

    for (intent in intents) {
      if (tryLaunchIntent(context, intent)) {
        return
      }
    }

    Toast.makeText(
      context,
      context.getString(R.string.system_equalizer_not_available),
      Toast.LENGTH_SHORT
    ).show()
  }

  /**
   * Attempts to launch native/vendor Sound Effects or Audio Effects panel.
   */
  fun openSoundEffects(context: Context, audioSessionId: Int = 0) {
    val candidates = listOf<Intent>(
      Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
        putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId)
        putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
        putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
      },
      Intent("android.media.action.OPEN_AUDIO_EFFECT_CONTROL_PANEL").apply {
        putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId)
        putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
        putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
      },
      Intent().apply {
        setClassName("com.vivo.audiotuning", "com.vivo.audiotuning.AudioTuningActivity")
      },
      Intent().apply {
        setClassName("com.vivo.setting", "com.vivo.setting.sound.SoundEffectActivity")
      },
      Intent().apply {
        setClassName("com.miui.securitycenter", "com.miui.audiofx.activity.AudioEqualizerActivity")
      },
      Intent().apply {
        setClassName("com.miui.audiofx", "com.miui.audiofx.ui.AudioFxActivity")
      },
      Intent().apply {
        setClassName("com.sec.android.app.soundalive", "com.sec.android.app.soundalive.activity.SoundAliveMainActivity")
      },
      Intent("com.sec.android.app.soundalive.PASSTHROUGH"),
      Intent().apply {
        setClassName("com.dolby.dap.paramcb", "com.dolby.dap.paramcb.MainActivity")
      },
      Intent(Settings.ACTION_SOUND_SETTINGS)
    )

    for (intent in candidates) {
      if (tryLaunchIntent(context, intent)) {
        return
      }
    }

    Toast.makeText(
      context,
      context.getString(R.string.sound_effects_not_available),
      Toast.LENGTH_SHORT
    ).show()
  }

  private fun tryLaunchIntent(context: Context, intent: Intent): Boolean {
    return try {
      if (intent.resolveActivity(context.packageManager) != null) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
      } else {
        false
      }
    } catch (e: Exception) {
      Log.w(TAG, "Failed to launch intent: ${intent.action} / ${intent.component}", e)
      false
    }
  }
}
