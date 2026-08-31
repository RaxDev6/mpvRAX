/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.cast

enum class CastProtocol(
  val displayName: String,
  val supportsDirectMedia: Boolean,
  val supportsRemoteControl: Boolean,
) {
  DLNA(
    displayName = "DLNA Renderer",
    supportsDirectMedia = true,
    supportsRemoteControl = true,
  ),
  GOOGLE_CAST(
    displayName = "Google Cast",
    supportsDirectMedia = true,
    supportsRemoteControl = true,
  ),
  MIRACAST(
    displayName = "Miracast / Wi-Fi Display",
    supportsDirectMedia = false,
    supportsRemoteControl = false,
  ),
}
