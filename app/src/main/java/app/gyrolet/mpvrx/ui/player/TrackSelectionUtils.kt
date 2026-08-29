/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player


internal fun getTrackSelectionId(property: String): Int =
  runCatching {
    val str = PlaybackSession.getPropertyString(property)
    val directId = str?.toIntOrNull()
    if (directId != null && directId > 0) return directId
    if (str == "no" || str == "0") return 0

    val targetType =
      when (property) {
        "aid" -> "audio"
        "sid" -> "sub"
        "secondary-sid" -> "sub"
        "vid" -> "video"
        else -> null
      } ?: return 0

    val count = PlaybackSession.getPropertyInt("track-list/count") ?: 0
    for (i in 0 until count) {
      val type = PlaybackSession.getPropertyString("track-list/$i/type")
      if (type == targetType) {
        val selected = PlaybackSession.getPropertyBoolean("track-list/$i/selected") ?: false
        if (selected) {
          val id = PlaybackSession.getPropertyInt("track-list/$i/id") ?: 0
          if (id > 0) return id
        }
      }
    }
    0
  }.getOrDefault(0)

internal fun setTrackSelectionId(
  property: String,
  id: Int?,
) {
  val value = id?.takeIf { it > 0 }?.toString() ?: "no"
  PlaybackSession.setPropertyString(property, value)
}
