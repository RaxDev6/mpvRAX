/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.cast

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gyrolet.mpvrx.ui.icons.AppIcon
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import java.util.Locale
import kotlin.math.abs

@Composable
fun CastRemoteControllerScreen(
  castState: CastSessionState,
  controller: CastPlaybackController,
  onBackClick: () -> Unit,
  onStopCasting: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var showSpeedDialog by remember { mutableStateOf(false) }
  var showMediaInfoDialog by remember { mutableStateOf(false) }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            colors =
              listOf(
                Color.Black.copy(alpha = 0.88f),
                Color.Black.copy(alpha = 0.96f),
              ),
          ),
        ),
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .windowInsetsPadding(WindowInsets.safeDrawing)
          .padding(horizontal = 24.dp, vertical = 16.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = onBackClick, modifier = Modifier.align(Alignment.CenterVertically)) {
          Icon(
            Icons.RoundedFilled.KeyboardArrowDown,
            contentDescription = "Close",
            tint = Color.White,
            modifier = Modifier.size(32.dp),
          )
        }
        Spacer(modifier = Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(
            text = "PLAYING ON (${castState.protocolLabel.uppercase()})",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.5f),
            fontSize = 9.sp,
            letterSpacing = 1.2.sp,
          )
          Text(
            text = castState.deviceName ?: "Smart TV",
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Spacer(modifier = Modifier.weight(1f))
        IconButton(onClick = onStopCasting) {
          Icon(
            Icons.RoundedFilled.Cast,
            contentDescription = "Stop Casting",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(28.dp),
          )
        }
      }

      Spacer(modifier = Modifier.height(28.dp))

      Column(
        modifier = Modifier.weight(1f).fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
      ) {
        Text(
          text = castState.title.ifBlank { "Media" },
          style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
          color = Color.White,
          maxLines = 2,
          textAlign = TextAlign.Center,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(32.dp))

        CastSeekBar(castState = castState, controller = controller)

        Spacer(modifier = Modifier.height(28.dp))

        CastPlaybackControls(castState = castState, controller = controller)

        Spacer(modifier = Modifier.height(32.dp))

        CastOptionsRow(
          currentSpeed = castState.playbackSpeed,
          onShowSpeed = { showSpeedDialog = true },
          onShowMediaInfo = { showMediaInfoDialog = true },
        )
      }

      Spacer(modifier = Modifier.height(16.dp))

      CastVolumeSlider(castState = castState, controller = controller)
    }
  }

  if (showSpeedDialog) {
    CastSpeedDialog(
      currentSpeed = castState.playbackSpeed,
      isSpeedSupported = castState.isSpeedControlSupported,
      onSpeedChange = { controller.setPlaybackSpeed(it) },
      onDismiss = { showSpeedDialog = false },
    )
  }

  if (showMediaInfoDialog) {
    CastMediaInfoDialog(
      castState = castState,
      onDismiss = { showMediaInfoDialog = false },
    )
  }
}

@Composable
private fun CastSeekBar(
  castState: CastSessionState,
  controller: CastPlaybackController,
) {
  var seekDragPosition by remember { mutableFloatStateOf(-1f) }

  val displayPosition = if (seekDragPosition >= 0f) seekDragPosition else castState.currentPosition.toFloat()
  val duration = castState.duration.toFloat().coerceAtLeast(1f)

  Slider(
    value = displayPosition.coerceIn(0f, duration),
    onValueChange = { seekDragPosition = it },
    onValueChangeFinished = {
      controller.seekTo(seekDragPosition.toLong())
      seekDragPosition = -1f
    },
    valueRange = 0f..duration,
    colors =
      SliderDefaults.colors(
        thumbColor = MaterialTheme.colorScheme.primary,
        activeTrackColor = MaterialTheme.colorScheme.primary,
        inactiveTrackColor = Color.White.copy(alpha = 0.2f),
      ),
    modifier = Modifier.fillMaxWidth(),
  )

  Row(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(formatCastTime(displayPosition.toLong()), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
    Text(
      formatCastTime((duration - displayPosition).toLong().coerceAtLeast(0)),
      color = Color.White.copy(alpha = 0.6f),
      fontSize = 12.sp,
    )
  }
}

@Composable
private fun CastPlaybackControls(
  castState: CastSessionState,
  controller: CastPlaybackController,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    IconButton(onClick = {
      controller.seekTo((castState.currentPosition - 10_000).coerceAtLeast(0))
    }, modifier = Modifier.size(56.dp)) {
      Icon(
        Icons.RoundedFilled.FastRewind,
        contentDescription = "Rewind 10s",
        tint = Color.White,
        modifier = Modifier.size(32.dp),
      )
    }

    Spacer(modifier = Modifier.width(32.dp))

    Box(
      modifier =
        Modifier
          .size(72.dp)
          .clip(CircleShape)
          .background(MaterialTheme.colorScheme.primary)
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = { if (castState.isPlaying) controller.pause() else controller.play() },
          ),
      contentAlignment = Alignment.Center,
    ) {
      if (castState.isBuffering) {
        CircularProgressIndicator(modifier = Modifier.size(40.dp), color = Color.White, strokeWidth = 3.dp)
      } else {
        Icon(
          imageVector = if (castState.isPlaying) Icons.RoundedFilled.Pause else Icons.RoundedFilled.PlayArrow,
          contentDescription = if (castState.isPlaying) "Pause" else "Play",
          tint = Color.White,
          modifier = Modifier.size(36.dp),
        )
      }
    }

    Spacer(modifier = Modifier.width(32.dp))

    IconButton(onClick = {
      controller.seekTo((castState.currentPosition + 30_000).coerceAtMost(castState.duration))
    }, modifier = Modifier.size(56.dp)) {
      Icon(
        Icons.RoundedFilled.FastForward,
        contentDescription = "Forward 30s",
        tint = Color.White,
        modifier = Modifier.size(32.dp),
      )
    }
  }
}

@Composable
private fun CastOptionsRow(
  currentSpeed: Float,
  onShowSpeed: () -> Unit,
  onShowMediaInfo: () -> Unit,
) {
  Row(
    modifier =
      Modifier
        .clip(RoundedCornerShape(50))
        .background(Color.White.copy(alpha = 0.1f))
        .padding(vertical = 4.dp, horizontal = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    CastOptionButton(
      icon = Icons.RoundedFilled.Speed,
      label = if (currentSpeed == 1.0f) "Speed" else "${currentSpeed}x",
      onClick = onShowSpeed,
    )
    CastOptionButton(
      icon = Icons.RoundedFilled.Info,
      label = "Details",
      onClick = onShowMediaInfo,
    )
  }
}

@Composable
private fun CastOptionButton(
  icon: AppIcon,
  label: String,
  onClick: () -> Unit,
) {
  IconButton(onClick = onClick) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        tint = Color.White.copy(alpha = 0.85f),
        modifier = Modifier.size(22.dp),
      )
      Spacer(modifier = Modifier.height(2.dp))
      Text(label, color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp)
    }
  }
}

@Composable
private fun CastVolumeSlider(
  castState: CastSessionState,
  controller: CastPlaybackController,
) {
  var volumeSliderValue by remember(castState.volume) { mutableFloatStateOf(castState.volume.toFloat()) }

  Row(
    modifier = Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    IconButton(
      onClick = { controller.toggleMute() },
      modifier = Modifier.size(32.dp),
    ) {
      Icon(
        imageVector =
          if (castState.isMuted || volumeSliderValue <= 0f) {
            Icons.RoundedFilled.VolumeOff
          } else if (volumeSliderValue < 0.5f) {
            Icons.RoundedFilled.VolumeDown
          } else {
            Icons.RoundedFilled.VolumeUp
          },
        contentDescription = "Volume / Mute",
        tint = if (castState.isMuted) MaterialTheme.colorScheme.error else Color.White.copy(alpha = 0.7f),
        modifier = Modifier.size(24.dp),
      )
    }
    Slider(
      value = if (castState.isMuted) 0f else volumeSliderValue,
      onValueChange = { newValue ->
        volumeSliderValue = newValue
        if (castState.isMuted) controller.setMute(false)
        controller.setVolume(newValue.toDouble())
      },
      valueRange = 0f..1f,
      colors =
        SliderDefaults.colors(
          thumbColor = MaterialTheme.colorScheme.primary,
          activeTrackColor = MaterialTheme.colorScheme.primary,
          inactiveTrackColor = Color.White.copy(alpha = 0.2f),
        ),
      modifier = Modifier.weight(1f),
    )
    Text(
      text = if (castState.isMuted) "Muted" else "${(volumeSliderValue * 100).toInt()}%",
      color = Color.White.copy(alpha = 0.6f),
      fontSize = 12.sp,
      modifier = Modifier.width(42.dp),
    )
  }
}

@Composable
private fun CastSpeedDialog(
  currentSpeed: Float,
  isSpeedSupported: Boolean,
  onSpeedChange: (Float) -> Unit,
  onDismiss: () -> Unit,
) {
  val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Remote Playback Speed") },
    text = {
      Column {
        if (!isSpeedSupported) {
          Text(
            text = "Note: Playback speed control was rejected or is unsupported by this TV / protocol.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(bottom = 8.dp),
          )
        }
        speeds.forEach { speed ->
          val isSelected = speed == currentSpeed
          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .clickable {
                  onSpeedChange(speed)
                  onDismiss()
                }.padding(vertical = 10.dp, horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            RadioButton(
              selected = isSelected,
              onClick = null,
              colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary),
            )
            Spacer(modifier = Modifier.width(16.dp))
            Text(
              text = if (speed == 1.0f) "1.0x (Normal)" else "${speed}x",
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
        }
      }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
private fun CastMediaInfoDialog(
  castState: CastSessionState,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Casting Session Info") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        InfoRow(label = "Target TV", value = castState.deviceName ?: "Unknown")
        if (!castState.deviceManufacturer.isNullOrBlank()) {
          InfoRow(label = "Manufacturer", value = castState.deviceManufacturer)
        }
        InfoRow(label = "Title", value = castState.title)
        InfoRow(label = "Duration", value = formatCastTime(castState.duration))
        InfoRow(
          label = "Position",
          value = "${formatCastTime(castState.currentPosition)} / ${formatCastTime(castState.duration)}",
        )
        InfoRow(
          label = "Playback Speed",
          value = if (castState.playbackSpeed == 1.0f) "1.0x" else "${castState.playbackSpeed}x",
        )
        InfoRow(
          label = "Protocol",
          value = castState.protocolLabel,
        )
      }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
  )
}

@Composable
private fun InfoRow(label: String, value: String) {
  Row(modifier = Modifier.fillMaxWidth()) {
    Text(
      text = "$label: ",
      style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
      color = MaterialTheme.colorScheme.onSurface,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

private fun formatCastTime(timeMs: Long): String {
  val totalSeconds = abs(timeMs / 1000).toInt()
  val hours = totalSeconds / 3600
  val minutes = (totalSeconds % 3600) / 60
  val seconds = totalSeconds % 60
  return if (hours > 0) {
    String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
  } else {
    String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
  }
}

