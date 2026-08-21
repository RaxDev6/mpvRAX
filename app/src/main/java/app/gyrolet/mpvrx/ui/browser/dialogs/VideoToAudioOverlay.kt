/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.browser.dialogs

import android.app.Application
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.domain.media.model.Video
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.theme.AppShapeScale
import app.gyrolet.mpvrx.utils.media.AudioOutputFormat
import app.gyrolet.mpvrx.utils.media.AudioSaveLocation
import app.gyrolet.mpvrx.utils.media.MediaUtils
import java.io.File
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VideoToAudioOverlay(
  isOpen: Boolean,
  videos: List<Video>,
  onDismiss: () -> Unit,
) {
  if (!isOpen) return
  if (videos.isEmpty()) return

  val context = LocalContext.current
  val application = context.applicationContext as Application
  val viewModel: VideoToAudioViewModel =
    viewModel(
      key = "video_to_audio_dialog",
      factory = VideoToAudioViewModel.factory(application),
    )
  val state by viewModel.uiState.collectAsState()

  LaunchedEffect(videos.map { it.id to it.uri }) {
    viewModel.loadVideos(context, videos)
  }

  fun close() {
    viewModel.reset()
    onDismiss()
  }

  BackHandler(enabled = true) {
    if (state.isExtracting) {
      viewModel.cancelExtraction()
    }
    close()
  }

  AlertDialog(
    onDismissRequest = {
      if (!state.isExtracting) {
        close()
      }
    },
    title = {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          Icons.RoundedFilled.Audiotrack,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(28.dp),
        )
        Text(
          text = stringResource(R.string.video_to_audio_title),
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.Bold,
        )
      }
    },
    text = {
      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        // Target Video / Batch Info Card
        ElevatedCard(
          modifier = Modifier.fillMaxWidth(),
          shape = AppShapeScale.medium,
          colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
          Column(modifier = Modifier.padding(14.dp)) {
            Text(
              text =
                if (state.isBatch) {
                  "${state.sourceVideos.size} videos selected"
                } else {
                  state.currentVideo?.displayName ?: "Video"
                },
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            state.currentVideo?.let { v ->
              if (!state.isBatch && v.sizeFormatted.isNotBlank()) {
                Text(
                  text = "${v.sizeFormatted} • ${v.durationFormatted}",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }

        // State Content
        when {
          state.isAnalyzing -> {
            Row(
              modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
              horizontalArrangement = Arrangement.Center,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              CircularProgressIndicator(modifier = Modifier.size(32.dp))
              Spacer(modifier = Modifier.width(16.dp))
              Text(
                text = "Analyzing audio tracks...",
                style = MaterialTheme.typography.bodyMedium,
              )
            }
          }

          state.isExtracting -> {
            Column(
              modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              LinearProgressIndicator(
                progress = { state.progress },
                modifier = Modifier.fillMaxWidth(),
              )
              Text(
                text = state.statusMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }

          state.isComplete -> {
            Column(
              modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  Icons.RoundedFilled.CheckCircle,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(24.dp),
                )
                Text(
                  text = stringResource(R.string.video_to_audio_success),
                  style = MaterialTheme.typography.titleMedium,
                  color = MaterialTheme.colorScheme.primary,
                  fontWeight = FontWeight.Bold,
                )
              }

              state.lastResult?.let { res ->
                val sizeMb = res.sizeBytes / (1024.0 * 1024.0)
                val sizeFormatted = String.format(Locale.US, "%.1f MB", sizeMb)
                Text(
                  text = "${res.file.name} ($sizeFormatted)",
                  style = MaterialTheme.typography.bodyMedium,
                  fontWeight = FontWeight.Medium,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }

          state.error != null -> {
            ElevatedCard(
              modifier = Modifier.fillMaxWidth(),
              shape = AppShapeScale.medium,
              colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            ) {
              Column(modifier = Modifier.padding(14.dp)) {
                Text(
                  text = stringResource(R.string.video_to_audio_failed),
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.onErrorContainer,
                  fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                  text = state.error ?: "Unknown error",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onErrorContainer,
                )
              }
            }
          }

          state.detectedTracks.isEmpty() -> {
            ElevatedCard(
              modifier = Modifier.fillMaxWidth(),
              shape = AppShapeScale.medium,
              colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
              Column(modifier = Modifier.padding(14.dp)) {
                Text(
                  text = stringResource(R.string.video_to_audio_no_audio),
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }

          else -> {
            // Audio Track Selector (if multiple tracks detected)
            if (state.detectedTracks.size > 1) {
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                  text = stringResource(R.string.video_to_audio_select_track),
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.primary,
                )
                state.detectedTracks.forEach { track ->
                  Row(
                    modifier =
                      Modifier
                        .fillMaxWidth()
                        .clip(AppShapeScale.small)
                        .clickable { viewModel.selectTrack(track.trackIndex) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    RadioButton(
                      selected = state.selectedTrackIndex == track.trackIndex,
                      onClick = { viewModel.selectTrack(track.trackIndex) },
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                      text = track.displayTitle,
                      style = MaterialTheme.typography.bodyMedium,
                      fontWeight = if (state.selectedTrackIndex == track.trackIndex) FontWeight.Bold else FontWeight.Normal,
                    )
                  }
                }
              }
            } else if (state.detectedTracks.isNotEmpty()) {
              state.detectedTracks.firstOrNull()?.let { track ->
                Text(
                  text = "Detected audio: ${track.displayTitle}",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }

            // Output Format Selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(
                text = stringResource(R.string.video_to_audio_output_format),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
              )
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                AudioOutputFormat.entries.forEach { format ->
                  FilterChip(
                    selected = state.selectedFormat == format,
                    onClick = { viewModel.selectFormat(format) },
                    label = { Text(format.displayName) },
                  )
                }
              }
            }

            // Stream Copy Badge
            Box(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clip(AppShapeScale.small)
                  .background(
                    if (state.isStreamCopy) {
                      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    } else {
                      MaterialTheme.colorScheme.surfaceVariant
                    },
                  ).padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
              Text(
                text =
                  if (state.isStreamCopy) {
                    stringResource(R.string.video_to_audio_stream_copy)
                  } else {
                    stringResource(R.string.video_to_audio_reencode)
                  },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color =
                  if (state.isStreamCopy) {
                    MaterialTheme.colorScheme.primary
                  } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                  },
              )
            }

            // Save Location Selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(
                text = stringResource(R.string.video_to_audio_save_to),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
              )
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                FilterChip(
                  selected = state.saveLocation == AudioSaveLocation.CURRENT_FOLDER,
                  onClick = { viewModel.selectSaveLocation(AudioSaveLocation.CURRENT_FOLDER) },
                  label = { Text("Current Folder") },
                )
                FilterChip(
                  selected = state.saveLocation == AudioSaveLocation.MUSIC_FOLDER,
                  onClick = { viewModel.selectSaveLocation(AudioSaveLocation.MUSIC_FOLDER) },
                  label = { Text("Music Folder") },
                )
              }
            }
          }
        }
      }
    },
    confirmButton = {
      when {
        state.isComplete -> {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Play Button
            state.lastResult?.let { res ->
              OutlinedButton(
                onClick = {
                  MediaUtils.playFile(res.file.absolutePath, context, "video_to_audio")
                  close()
                },
              ) {
                Icon(
                  Icons.RoundedFilled.PlayArrow,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.video_to_audio_play))
              }

              // Share Button
              OutlinedButton(
                onClick = {
                  val shareUri =
                    try {
                      FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.provider",
                        res.file,
                      )
                    } catch (_: Exception) {
                      res.uri
                    }
                  val shareIntent =
                    Intent(Intent.ACTION_SEND).apply {
                      type = "audio/*"
                      putExtra(Intent.EXTRA_STREAM, shareUri)
                      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                  context.startActivity(Intent.createChooser(shareIntent, "Share Audio"))
                },
              ) {
                Icon(
                  Icons.RoundedFilled.Share,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.video_to_audio_share))
              }
            }

            Button(onClick = { close() }) {
              Text(stringResource(R.string.generic_ok))
            }
          }
        }

        state.isExtracting -> {
          OutlinedButton(
            onClick = { viewModel.cancelExtraction() },
          ) {
            Text(stringResource(R.string.generic_cancel))
          }
        }

        state.error != null -> {
          Button(onClick = { viewModel.startExtraction(context) }) {
            Text("Retry")
          }
        }

        state.detectedTracks.isNotEmpty() && !state.isAnalyzing -> {
          Button(
            onClick = { viewModel.startExtraction(context) },
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
          ) {
            Icon(
              Icons.RoundedFilled.Audiotrack,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.video_to_audio_extract))
          }
        }

        else -> {
          // Closed / Empty state
          TextButton(onClick = { close() }) {
            Text(stringResource(R.string.generic_cancel))
          }
        }
      }
    },
    dismissButton = {
      if (!state.isComplete && !state.isExtracting && (state.detectedTracks.isNotEmpty() || state.error != null)) {
        TextButton(onClick = { close() }) {
          Text(stringResource(R.string.generic_cancel))
        }
      }
    },
  )
}
