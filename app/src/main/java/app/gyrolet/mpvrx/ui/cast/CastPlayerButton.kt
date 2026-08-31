/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.cast

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.preferences.PlayerButton
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.theme.controlColor
import androidx.compose.ui.graphics.Color as ComposeColor

/** Custom Smart TV / DLNA cast button matching the app's player button style. */
@Composable
fun CastPlayerButton(
  hideBackground: Boolean,
  buttonSize: Dp,
) {
  var showPickerDialog by remember { mutableStateOf(false) }
  val controller = CastPlaybackController.instance
  val castState = controller?.castState?.collectAsState()?.value
  val castContentDescription = stringResource(app.gyrolet.mpvrx.R.string.ui_cast)
  val isConnected = castState?.isConnected == true

  Surface(
    shape = CircleShape,
    color =
      if (hideBackground) {
        ComposeColor.Transparent
      } else if (isConnected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
      } else {
        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.55f)
      },
    contentColor = if (isConnected) MaterialTheme.colorScheme.primary else if (hideBackground) controlColor else MaterialTheme.colorScheme.onSurface,
    border =
      if (hideBackground) {
        null
      } else {
        BorderStroke(
          1.dp,
          if (isConnected) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
        )
      },
    modifier =
      Modifier
        .size(buttonSize)
        .clickable {
          controller?.startDeviceDiscovery()
          showPickerDialog = true
        },
  ) {
    Box(contentAlignment = Alignment.Center) {
      Icon(
        imageVector = PlayerButton.CAST.icon,
        contentDescription = castContentDescription,
        tint = if (isConnected) MaterialTheme.colorScheme.primary else ComposeColor.Unspecified,
        modifier = Modifier.size(24.dp),
      )
    }
  }

  if (showPickerDialog && controller != null) {
    DlnaDevicePickerDialog(
      controller = controller,
      onDismiss = { showPickerDialog = false },
    )
  }
}

