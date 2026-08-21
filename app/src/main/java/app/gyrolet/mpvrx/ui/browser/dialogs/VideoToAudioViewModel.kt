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
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.gyrolet.mpvrx.domain.media.model.Video
import app.gyrolet.mpvrx.utils.media.AudioExtractionResult
import app.gyrolet.mpvrx.utils.media.AudioOutputFormat
import app.gyrolet.mpvrx.utils.media.AudioSaveLocation
import app.gyrolet.mpvrx.utils.media.DetectedAudioTrack
import app.gyrolet.mpvrx.utils.media.VideoToAudioExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class VideoToAudioUiState(
  val sourceVideos: List<Video> = emptyList(),
  val currentVideoIndex: Int = 0,
  val detectedTracks: List<DetectedAudioTrack> = emptyList(),
  val selectedTrackIndex: Int = -1,
  val selectedFormat: AudioOutputFormat = AudioOutputFormat.AUTO,
  val saveLocation: AudioSaveLocation = AudioSaveLocation.CURRENT_FOLDER,
  val isAnalyzing: Boolean = false,
  val isExtracting: Boolean = false,
  val progress: Float = 0f,
  val statusMessage: String = "",
  val lastResult: AudioExtractionResult? = null,
  val extractedResults: List<AudioExtractionResult> = emptyList(),
  val error: String? = null,
  val isComplete: Boolean = false,
) {
  val currentVideo: Video?
    get() = sourceVideos.getOrNull(currentVideoIndex) ?: sourceVideos.firstOrNull()

  val selectedTrack: DetectedAudioTrack?
    get() = detectedTracks.firstOrNull { it.trackIndex == selectedTrackIndex } ?: detectedTracks.firstOrNull()

  val isStreamCopy: Boolean
    get() = selectedTrack?.isStreamCopyCompatible(selectedFormat) ?: true

  val isBatch: Boolean
    get() = sourceVideos.size > 1
}

class VideoToAudioViewModel(
  application: Application,
) : AndroidViewModel(application) {

  private val _uiState = MutableStateFlow(VideoToAudioUiState())
  val uiState = _uiState.asStateFlow()

  private var extractionJob: Job? = null

  fun loadVideos(context: Context, videos: List<Video>) {
    val uniqueVideos = videos.distinctBy { it.id }.filter { !it.isAudio }
    if (uniqueVideos.isEmpty()) return

    extractionJob?.cancel()
    _uiState.update {
      it.copy(
        sourceVideos = uniqueVideos,
        currentVideoIndex = 0,
        detectedTracks = emptyList(),
        selectedTrackIndex = -1,
        isAnalyzing = true,
        isExtracting = false,
        progress = 0f,
        statusMessage = "Analyzing audio tracks...",
        lastResult = null,
        extractedResults = emptyList(),
        error = null,
        isComplete = false,
      )
    }

    viewModelScope.launch(Dispatchers.IO) {
      val firstVideo = uniqueVideos.first()
      val tracks = VideoToAudioExtractor.inspectAudioTracks(context, firstVideo.uri, firstVideo.displayName)
      _uiState.update {
        it.copy(
          detectedTracks = tracks,
          selectedTrackIndex = tracks.firstOrNull()?.trackIndex ?: -1,
          isAnalyzing = false,
          statusMessage = if (tracks.isEmpty()) "No audio tracks detected." else "",
        )
      }
    }
  }

  fun selectTrack(trackIndex: Int) {
    _uiState.update { it.copy(selectedTrackIndex = trackIndex) }
  }

  fun selectFormat(format: AudioOutputFormat) {
    _uiState.update { it.copy(selectedFormat = format) }
  }

  fun selectSaveLocation(location: AudioSaveLocation) {
    _uiState.update { it.copy(saveLocation = location) }
  }

  fun startExtraction(context: Context) {
    val state = _uiState.value
    val videos = state.sourceVideos
    if (videos.isEmpty()) return

    extractionJob?.cancel()
    extractionJob =
      viewModelScope.launch {
        _uiState.update {
          it.copy(
            isExtracting = true,
            progress = 0f,
            statusMessage = "Starting extraction...",
            error = null,
            isComplete = false,
            extractedResults = emptyList(),
            lastResult = null,
          )
        }

        val results = mutableListOf<AudioExtractionResult>()
        val total = videos.size

        for ((index, video) in videos.withIndex()) {
          _uiState.update {
            it.copy(
              currentVideoIndex = index,
              progress = index.toFloat() / total.toFloat(),
              statusMessage = if (total > 1) "Extracting (${index + 1}/$total): ${video.displayName}" else "Extracting audio...",
            )
          }

          val result =
            VideoToAudioExtractor.extractAudio(
              context = context,
              video = video,
              selectedTrackIndex = if (index == 0) state.selectedTrackIndex else -1,
              targetFormat = state.selectedFormat,
              saveLocation = state.saveLocation,
              onProgress = { progressVal, status ->
                val baseProgress = index.toFloat() / total.toFloat()
                val itemProgress = progressVal / total.toFloat()
                _uiState.update {
                  it.copy(
                    progress = baseProgress + itemProgress,
                    statusMessage = if (total > 1) "(${index + 1}/$total) $status" else status,
                  )
                }
              },
            )

          result.onSuccess { extractionResult ->
            results.add(extractionResult)
            _uiState.update {
              it.copy(
                lastResult = extractionResult,
                extractedResults = results.toList(),
              )
            }
          }.onFailure { error ->
            _uiState.update {
              it.copy(
                isExtracting = false,
                error = error.message ?: "Failed to extract audio from ${video.displayName}",
              )
            }
            return@launch
          }
        }

        _uiState.update {
          it.copy(
            isExtracting = false,
            progress = 1f,
            statusMessage = "Audio extracted successfully",
            isComplete = true,
          )
        }
      }
  }

  fun cancelExtraction() {
    extractionJob?.cancel()
    extractionJob = null
    _uiState.update {
      it.copy(
        isExtracting = false,
        progress = 0f,
        statusMessage = "Extraction cancelled",
      )
    }
  }

  fun reset() {
    cancelExtraction()
    _uiState.value = VideoToAudioUiState()
  }

  companion object {
    fun factory(application: Application): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
          return VideoToAudioViewModel(application) as T
        }
      }
  }
}
