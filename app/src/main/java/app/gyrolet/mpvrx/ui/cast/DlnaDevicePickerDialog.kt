/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.cast

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons

@Composable
fun DlnaDevicePickerDialog(
  controller: CastPlaybackController,
  onDismiss: () -> Unit,
) {
  val castState by controller.castState.collectAsState()
  val devices by controller.discoveredDevices.collectAsState()
  val isSearching by controller.isSearchingDevices.collectAsState()

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(24.dp),
    title = {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = Icons.RoundedFilled.Cast,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(24.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
          text = "Cast to TV",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        )
        Spacer(modifier = Modifier.weight(1f))
        if (isSearching) {
          CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.primary,
          )
        } else {
          IconButton(
            onClick = { controller.refreshDeviceDiscovery() },
            modifier = Modifier.size(32.dp),
          ) {
            Icon(
              imageVector = Icons.RoundedFilled.Refresh,
              contentDescription = "Refresh Devices",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }
    },
    text = {
      Column(modifier = Modifier.fillMaxWidth()) {
        if (castState.isConnected) {
          Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.RoundedFilled.Cast,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
              )
              Spacer(modifier = Modifier.width(12.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Connected to ${castState.deviceName ?: "TV"}",
                  style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = "${castState.protocolLabel} • Tap below to control or disconnect",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
          ) {
            TextButton(onClick = {
              controller.openRemoteController()
              onDismiss()
            }) {
              Text("Remote Control")
            }
            Spacer(modifier = Modifier.width(8.dp))
            TextButton(
              onClick = {
                controller.disconnect()
                onDismiss()
              },
            ) {
              Text("Disconnect", color = MaterialTheme.colorScheme.error)
            }
          }
          HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        } else if (castState.isConnecting) {
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
              )
              Spacer(modifier = Modifier.width(12.dp))
              Text(
                text = "Connecting to ${castState.deviceName ?: "TV"} (${castState.protocolLabel})...",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
          }
        }

        Text(
          text = "Available TVs & Receivers",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(bottom = 8.dp),
        )

        if (devices.isEmpty()) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Icon(
              imageVector = Icons.RoundedFilled.Cast,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
              modifier = Modifier.size(40.dp),
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
              text = if (isSearching) "Searching for TVs (Google Cast, DLNA, Miracast)..." else "No TVs or Receivers found",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = "Tip: Connect your TV to this phone's Wi-Fi hotspot, or ensure both devices are on the same Wi-Fi network.",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
              fontSize = 11.sp,
              textAlign = TextAlign.Center,
              modifier = Modifier.padding(horizontal = 12.dp),
            )
          }
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxWidth().height((devices.size * 68).coerceAtMost(280).dp),
          ) {
            items(devices, key = { "${it.protocol}:${it.id}" }) { device ->
              Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                shape = RoundedCornerShape(12.dp),
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clickable {
                      controller.connectToDevice(device)
                      onDismiss()
                    },
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(
                    imageVector = Icons.RoundedFilled.Cast,
                    contentDescription = null,
                    tint = when (device.protocol) {
                      CastProtocol.GOOGLE_CAST -> MaterialTheme.colorScheme.primary
                      CastProtocol.DLNA -> MaterialTheme.colorScheme.tertiary
                      CastProtocol.MIRACAST -> MaterialTheme.colorScheme.secondary
                    },
                    modifier = Modifier.size(24.dp),
                  )
                  Spacer(modifier = Modifier.width(12.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                      Text(
                        text = device.name,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f, fill = false),
                      )
                      Spacer(modifier = Modifier.width(6.dp))
                      ProtocolBadge(device.protocol)
                    }

                    val details = listOfNotNull(
                      device.manufacturer,
                      device.modelName,
                      if (!device.hostIp.isNullOrBlank()) "(${device.hostIp})" else null,
                    ).joinToString(" ")
                    if (details.isNotBlank()) {
                      Text(
                        text = details,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp,
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text("Close")
      }
    },
  )
}

@Composable
private fun ProtocolBadge(protocol: CastProtocol) {
  val (label, bg, fg) = when (protocol) {
    CastProtocol.GOOGLE_CAST -> Triple(
      "Google Cast",
      MaterialTheme.colorScheme.primaryContainer,
      MaterialTheme.colorScheme.onPrimaryContainer,
    )
    CastProtocol.DLNA -> Triple(
      "DLNA",
      MaterialTheme.colorScheme.tertiaryContainer,
      MaterialTheme.colorScheme.onTertiaryContainer,
    )
    CastProtocol.MIRACAST -> Triple(
      "Miracast",
      MaterialTheme.colorScheme.secondaryContainer,
      MaterialTheme.colorScheme.onSecondaryContainer,
    )
  }

  Surface(
    shape = RoundedCornerShape(4.dp),
    color = bg.copy(alpha = 0.7f),
    modifier = Modifier.padding(start = 4.dp),
  ) {
    Text(
      text = label,
      color = fg,
      fontSize = 9.sp,
      fontWeight = FontWeight.Bold,
      modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
    )
  }
}


