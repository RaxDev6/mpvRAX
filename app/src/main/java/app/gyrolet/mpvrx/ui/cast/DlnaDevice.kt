/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.cast

data class DlnaDevice(
  val id: String, // Unique device ID (USN / UDN or location)
  val friendlyName: String,
  val manufacturer: String? = null,
  val modelName: String? = null,
  val locationUrl: String,
  val avTransportControlUrl: String,
  val renderingControlUrl: String? = null,
  val connectionManagerUrl: String? = null,
  val lastSeen: Long = System.currentTimeMillis(),
)
