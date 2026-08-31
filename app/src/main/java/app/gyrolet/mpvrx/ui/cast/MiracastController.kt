/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.cast

import android.app.Activity
import android.app.Presentation
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.widget.FrameLayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MiracastState(
  val isConnected: Boolean = false,
  val isConnecting: Boolean = false,
  val displayName: String? = null,
  val displayId: Int? = null,
)

/**
 * Manages Miracast / Wi-Fi Display wireless display mirroring and secondary presentation routing.
 */
class MiracastController(
  private val activity: Activity,
  private val onLocalPlayPause: (play: Boolean) -> Unit,
  private val onLocalSeek: (positionMs: Long) -> Unit,
  private val onLocalSpeed: (speed: Float) -> Unit,
  private val notifyUser: (String) -> Unit,
) {
  private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
  private val displayManager = activity.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager

  private val _state = MutableStateFlow(MiracastState())
  val state: StateFlow<MiracastState> = _state.asStateFlow()

  private var activePresentation: Presentation? = null

  private val displayListener =
    object : DisplayManager.DisplayListener {
      override fun onDisplayAdded(displayId: Int) {
        checkConnectedDisplays()
      }

      override fun onDisplayRemoved(displayId: Int) {
        if (_state.value.displayId == displayId) {
          disconnect()
          notifyUser("Wireless display disconnected")
        }
      }

      override fun onDisplayChanged(displayId: Int) {
        checkConnectedDisplays()
      }
    }

  init {
    try {
      displayManager?.registerDisplayListener(displayListener, null)
    } catch (_: Exception) {}
  }

  fun connectToDevice(device: CastDevice) {
    val displayId = device.miracastDevice?.displayId

    if (displayId != null) {
      val display = displayManager?.getDisplay(displayId)
      if (display != null) {
        attachToDisplay(display)
        return
      }
    }

    // Launch system Miracast / Wi-Fi Display picker dialog
    openWirelessDisplaySettings()
  }

  fun openWirelessDisplaySettings() {
    val intentActions =
      listOf(
        "android.settings.WIFI_DISPLAY_SETTINGS",
        Settings.ACTION_CAST_SETTINGS,
        "com.samsung.wfd.LAUNCH_WFD_PICKER_DLG",
        Settings.ACTION_DISPLAY_SETTINGS,
      )

    for (action in intentActions) {
      try {
        val intent = Intent(action).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (intent.resolveActivity(activity.packageManager) != null) {
          activity.startActivity(intent)
          notifyUser("Select your TV in Wireless Display settings")
          _state.update { it.copy(isConnecting = true) }
          return
        }
      } catch (_: Exception) {}
    }

    notifyUser("Miracast / Cast settings could not be opened on this device")
  }

  private fun checkConnectedDisplays() {
    val displays = displayManager?.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION) ?: emptyArray()
    if (displays.isNotEmpty()) {
      val targetDisplay = displays.first()
      attachToDisplay(targetDisplay)
    }
  }

  private fun attachToDisplay(display: Display) {
    try {
      activePresentation?.dismiss()

      val presentation =
        object : Presentation(activity, display) {
          override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            val container = FrameLayout(context).apply {
              setBackgroundColor(android.graphics.Color.BLACK)
            }
            setContentView(container)
          }
        }

      presentation.show()
      activePresentation = presentation

      _state.update {
        it.copy(
          isConnected = true,
          isConnecting = false,
          displayName = display.name,
          displayId = display.displayId,
        )
      }
      notifyUser("Connected to Miracast: ${display.name}")
    } catch (e: Exception) {
      Log.w(TAG, "Error attaching Presentation to wireless display", e)
      _state.update { it.copy(isConnected = true, isConnecting = false, displayName = display.name, displayId = display.displayId) }
    }
  }

  fun play() {
    onLocalPlayPause(true)
  }

  fun pause() {
    onLocalPlayPause(false)
  }

  fun seekTo(positionMs: Long) {
    onLocalSeek(positionMs)
  }

  fun setPlaybackSpeed(speed: Float) {
    onLocalSpeed(speed)
  }

  fun disconnect() {
    try {
      activePresentation?.dismiss()
      activePresentation = null
    } catch (_: Exception) {}

    _state.value = MiracastState()
  }

  fun release() {
    try {
      displayManager?.unregisterDisplayListener(displayListener)
    } catch (_: Exception) {}
    disconnect()
  }

  companion object {
    private const val TAG = "MiracastController"
  }
}
