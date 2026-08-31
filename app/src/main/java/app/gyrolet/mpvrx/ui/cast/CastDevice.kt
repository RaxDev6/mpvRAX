/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.cast

data class CastDevice(
  val id: String,
  val name: String,
  val protocol: CastProtocol,
  val hostIp: String? = null,
  val port: Int? = null,
  val manufacturer: String? = null,
  val modelName: String? = null,
  val dlnaDevice: DlnaDevice? = null,
  val googleCastDevice: GoogleCastDeviceInfo? = null,
  val miracastDevice: MiracastDeviceInfo? = null,
  val lastSeen: Long = System.currentTimeMillis(),
)

data class GoogleCastDeviceInfo(
  val host: String,
  val port: Int = 8009,
  val friendlyName: String,
  val model: String? = null,
  val id: String,
  val dialUrl: String? = null,
)

data class MiracastDeviceInfo(
  val displayId: Int? = null,
  val name: String,
  val deviceAddress: String? = null,
  val isConnected: Boolean = false,
)
