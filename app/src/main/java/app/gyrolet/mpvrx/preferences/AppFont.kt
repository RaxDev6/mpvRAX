/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.preferences

enum class AppFont(
  val title: String,
  val previewText: String = "The quick brown fox jumps over the lazy dog",
) {
  SystemDefault("System Default"),
  ReferenceFont("Reference Font"),
  Inter("Inter"),
  Poppins("Poppins"),
  Roboto("Roboto"),
  NunitoSans("Nunito Sans"),
  PlusJakartaSans("Plus Jakarta Sans"),
  Custom("Custom Font"),
}
