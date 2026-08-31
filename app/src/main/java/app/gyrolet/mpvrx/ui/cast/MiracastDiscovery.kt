/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.cast

import android.content.Context
import android.hardware.display.DisplayManager
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.util.Log
import android.view.Display
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Discovers Miracast / Wi-Fi Display / Wireless Displays using Android's native DisplayManager
 * and Wi-Fi Direct (P2P) subsystem.
 */
class MiracastDiscovery(
  private val context: Context,
) {
  private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
  private val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
  private var p2pManager: WifiP2pManager? = null
  private var p2pChannel: WifiP2pManager.Channel? = null

  private val _devices = MutableStateFlow<List<CastDevice>>(emptyList())
  val devices: StateFlow<List<CastDevice>> = _devices.asStateFlow()

  private val _isSearching = MutableStateFlow(false)
  val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

  private val displayListener =
    object : DisplayManager.DisplayListener {
      override fun onDisplayAdded(displayId: Int) {
        updateDisplays()
      }

      override fun onDisplayRemoved(displayId: Int) {
        updateDisplays()
      }

      override fun onDisplayChanged(displayId: Int) {
        updateDisplays()
      }
    }

  fun startDiscovery() {
    _isSearching.value = true
    try {
      displayManager?.registerDisplayListener(displayListener, null)
    } catch (e: Exception) {
      Log.w(TAG, "Error registering DisplayListener", e)
    }

    try {
      p2pManager = context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
      p2pChannel = p2pManager?.initialize(context, context.mainLooper, null)
      p2pManager?.discoverPeers(p2pChannel, null)
    } catch (_: Exception) {}

    updateDisplays()
    _isSearching.value = false
  }

  fun refresh() {
    updateDisplays()
    try {
      p2pChannel?.let { channel ->
        p2pManager?.discoverPeers(channel, null)
      }
    } catch (_: Exception) {}
  }

  fun stopDiscovery() {
    try {
      displayManager?.unregisterDisplayListener(displayListener)
    } catch (_: Exception) {}
    _isSearching.value = false
  }

  private fun updateDisplays() {
    val displayList = mutableListOf<CastDevice>()
    val presentationDisplays =
      displayManager?.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION) ?: emptyArray()

    for (display in presentationDisplays) {
      val name = display.name.ifBlank { "Wireless Display (${display.displayId})" }
      displayList.add(
        CastDevice(
          id = "miracast:${display.displayId}",
          name = name,
          protocol = CastProtocol.MIRACAST,
          manufacturer = "Wi-Fi Display",
          modelName = "Miracast Display",
          miracastDevice = MiracastDeviceInfo(
            displayId = display.displayId,
            name = name,
            isConnected = true,
          ),
        ),
      )
    }

    // Always provide the system Wireless Display pairing entry
    displayList.add(
      CastDevice(
        id = "miracast:system_picker",
        name = "Connect to Wireless Display / Miracast...",
        protocol = CastProtocol.MIRACAST,
        manufacturer = "Miracast",
        modelName = "System Display Mirroring",
        miracastDevice = MiracastDeviceInfo(
          displayId = null,
          name = "Wireless Display",
          isConnected = false,
        ),
      ),
    )

    _devices.update { displayList }
  }

  companion object {
    private const val TAG = "MiracastDiscovery"
  }
}
