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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Unified multi-protocol discovery engine orchestrating:
 * - DLNA / UPnP MediaRenderer Discovery
 * - Google Cast / Chromecast mDNS & DIAL Discovery
 * - Miracast / Wi-Fi Display Discovery
 */
class UnifiedCastDiscovery(
  private val context: Context,
) {
  private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

  val dlnaDiscovery = DlnaDeviceDiscovery(context)
  val googleCastDiscovery = GoogleCastDiscovery(context)
  val miracastDiscovery = MiracastDiscovery(context)

  val isSearching: StateFlow<Boolean> =
    combine(
      dlnaDiscovery.isSearching,
      googleCastDiscovery.isSearching,
      miracastDiscovery.isSearching,
    ) { dlnaSearching, castSearching, miracastSearching ->
      dlnaSearching || castSearching || miracastSearching
    }.stateIn(scope, SharingStarted.Eagerly, false)

  val devices: StateFlow<List<CastDevice>> =
    combine(
      dlnaDiscovery.devices,
      googleCastDiscovery.devices,
      miracastDiscovery.devices,
    ) { dlnaList, googleCastList, miracastList ->
      val combined = mutableListOf<CastDevice>()

      // 1. Google Cast devices
      combined.addAll(googleCastList)

      // 2. DLNA devices (map DlnaDevice to CastDevice)
      for (dlna in dlnaList) {
        combined.add(
          CastDevice(
            id = dlna.id,
            name = dlna.friendlyName,
            protocol = CastProtocol.DLNA,
            hostIp = dlna.hostIp,
            manufacturer = dlna.manufacturer,
            modelName = dlna.modelName,
            dlnaDevice = dlna,
            lastSeen = dlna.lastSeen,
          ),
        )
      }

      // 3. Miracast devices
      combined.addAll(miracastList)

      // Deduplicate by hostIp / id if identical, prioritizing direct media renderers
      val seenIps = mutableSetOf<String>()
      val result = mutableListOf<CastDevice>()

      for (device in combined) {
        val ip = device.hostIp
        if (ip.isNullOrBlank()) {
          result.add(device)
        } else {
          val key = "$ip:${device.protocol}"
          if (seenIps.add(key)) {
            result.add(device)
          }
        }
      }

      result.sortedWith(
        compareBy<CastDevice> {
          when (it.protocol) {
            CastProtocol.GOOGLE_CAST -> 0
            CastProtocol.DLNA -> 1
            CastProtocol.MIRACAST -> 2
          }
        }.thenBy { it.name },
      )
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

  fun startDiscovery() {
    dlnaDiscovery.startDiscovery()
    googleCastDiscovery.startDiscovery()
    miracastDiscovery.startDiscovery()
  }

  fun refresh() {
    dlnaDiscovery.refresh()
    googleCastDiscovery.refresh()
    miracastDiscovery.refresh()
  }

  fun stopDiscovery() {
    dlnaDiscovery.stopDiscovery()
    googleCastDiscovery.stopDiscovery()
    miracastDiscovery.stopDiscovery()
  }
}
