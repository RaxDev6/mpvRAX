/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.cast

import android.content.Intent
import android.net.Uri
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.appcompat.app.AppCompatActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CastMediaSnapshot(
  val source: Uri,
  val title: String,
  val mimeType: String?,
  val durationMs: Long,
  val positionMs: Long,
  val isPlaying: Boolean,
)

class CastPlaybackController(
  private val activity: AppCompatActivity,
  private val currentMedia: () -> CastMediaSnapshot?,
  private val pauseLocal: () -> Unit,
  private val restoreLocal: (positionMs: Long, play: Boolean) -> Unit,
  private val notifyUser: (String) -> Unit,
) {
  init {
    instance = this
  }

  private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
  private val _castState = MutableStateFlow(CastSessionState())
  val castState: StateFlow<CastSessionState> = _castState.asStateFlow()

  private val discovery = DlnaDeviceDiscovery(activity.applicationContext)
  val discoveredDevices: StateFlow<List<DlnaDevice>> = discovery.devices
  val isSearchingDevices: StateFlow<Boolean> = discovery.isSearching

  private var activeDevice: DlnaDevice? = null
  private var dlnaPlayer: DlnaPlayerController? = null

  private var localWasPlaying = false
  private var lastRemotePositionMs = 0L
  private var remoteWasPlaying = false
  private var transferredByThisController = false
  private var positionPollingJob: Job? = null
  private var volumeDebounceJob: Job? = null

  fun start() {
    discovery.startDiscovery()
  }

  fun startDeviceDiscovery() {
    discovery.startDiscovery()
  }

  fun refreshDeviceDiscovery() {
    discovery.refresh()
  }

  fun release() {
    stopPositionPolling()
    volumeDebounceJob?.cancel()
    discovery.stopDiscovery()
    if (activeDevice != null) {
      disconnect()
    }
    scope.cancel()
    if (instance === this) {
      instance = null
    }
  }

  fun connectToDevice(device: DlnaDevice) {
    scope.launch {
      val snapshot = currentMedia()
      if (snapshot == null) {
        notifyUser("Media is not ready to cast")
        return@launch
      }

      val contentUrl = resolveContentUrl(snapshot)
      if (contentUrl == null) {
        notifyUser("This media source cannot be reached by the Smart TV")
        return@launch
      }

      activeDevice = device
      val player = DlnaPlayerController(device)
      dlnaPlayer = player

      val contentType = snapshot.mimeType ?: inferMimeType(snapshot.source)

      notifyUser("Connecting to ${device.friendlyName}...")

      val uriSetSuccess =
        player.setAvTransportUri(
          mediaUrl = contentUrl,
          title = snapshot.title,
          mimeType = contentType,
          durationMs = snapshot.durationMs,
        )

      if (!uriSetSuccess) {
        CastMediaServer.stop()
        activeDevice = null
        dlnaPlayer = null
        notifyUser("Failed to send media to ${device.friendlyName}")
        return@launch
      }

      // Seek to current position before play if position > 0
      if (snapshot.positionMs > 1000L) {
        player.seekTo(snapshot.positionMs)
      }

      player.play()

      localWasPlaying = snapshot.isPlaying
      lastRemotePositionMs = snapshot.positionMs
      remoteWasPlaying = snapshot.isPlaying
      transferredByThisController = true

      _castState.update {
        it.copy(
          isConnected = true,
          deviceName = device.friendlyName,
          title = snapshot.title,
          duration = snapshot.durationMs.coerceAtLeast(0L),
          currentPosition = snapshot.positionMs.coerceAtLeast(0L),
          isPlaying = true,
          isPaused = false,
        )
      }

      pauseLocal()
      startPositionPolling()
      openRemoteController()
    }
  }

  fun play() {
    val player = dlnaPlayer ?: return
    scope.launch {
      player.play()
      _castState.update { it.copy(isPlaying = true, isPaused = false) }
    }
  }

  fun pause() {
    val player = dlnaPlayer ?: return
    scope.launch {
      player.pause()
      _castState.update { it.copy(isPlaying = false, isPaused = true) }
    }
  }

  fun seekTo(positionMs: Long) {
    val player = dlnaPlayer ?: return
    scope.launch {
      player.seekTo(positionMs.coerceAtLeast(0L))
      _castState.update { it.copy(currentPosition = positionMs.coerceAtLeast(0L)) }
    }
  }

  fun setVolume(volume: Double) {
    val player = dlnaPlayer ?: return
    volumeDebounceJob?.cancel()
    volumeDebounceJob =
      scope.launch {
        delay(200)
        val volInt = (volume.coerceIn(0.0, 1.0) * 100).toInt()
        player.setVolume(volInt)
        _castState.update { it.copy(volume = volume.coerceIn(0.0, 1.0)) }
      }
  }

  fun setPlaybackSpeed(speed: Float) {
    // Basic DLNA AVTransport does not universally support arbitrary speed, store in UI state
    _castState.update { it.copy(playbackSpeed = speed) }
  }

  fun disconnect() {
    scope.launch {
      stopPositionPolling()
      dlnaPlayer?.stop()
      CastMediaServer.stop()

      if (transferredByThisController) {
        restoreLocal(
          lastRemotePositionMs,
          remoteWasPlaying || localWasPlaying,
        )
      }

      transferredByThisController = false
      activeDevice = null
      dlnaPlayer = null
      _castState.value = CastSessionState()
      notifyUser("Casting disconnected")
    }
  }

  fun openRemoteController() {
    activity.startActivity(Intent(activity, CastRemoteControllerActivity::class.java))
  }

  private fun startPositionPolling() {
    stopPositionPolling()
    positionPollingJob =
      scope.launch {
        while (true) {
          delay(1_000)
          updatePositionFromRemote()
        }
      }
  }

  private fun stopPositionPolling() {
    positionPollingJob?.cancel()
    positionPollingJob = null
  }

  private suspend fun updatePositionFromRemote() {
    val player = dlnaPlayer ?: return
    try {
      val posInfo = player.getPositionInfo()
      if (posInfo != null) {
        if (posInfo.relTimeMs >= 0L) {
          lastRemotePositionMs = posInfo.relTimeMs
          _castState.update {
            it.copy(
              currentPosition = posInfo.relTimeMs,
              duration = if (posInfo.trackDurationMs > 0L) posInfo.trackDurationMs else it.duration,
            )
          }
        }
      }

      val transportInfo = player.getTransportInfo()
      if (transportInfo != null) {
        val stateUpper = transportInfo.state.uppercase()
        val isPlaying = stateUpper == "PLAYING"
        val isPaused = stateUpper == "PAUSED_PLAYBACK" || stateUpper == "PAUSED"
        val isBuffering = stateUpper == "TRANSITIONING"

        remoteWasPlaying = isPlaying
        _castState.update {
          it.copy(
            isPlaying = isPlaying,
            isPaused = isPaused,
            isBuffering = isBuffering,
          )
        }
      }

      val volInt = player.getVolume()
      if (volInt != null) {
        val volumeDouble = (volInt / 100.0).coerceIn(0.0, 1.0)
        _castState.update { it.copy(volume = volumeDouble) }
      }
    } catch (e: Exception) {
      Log.w(TAG, "Error polling DLNA position info", e)
    }
  }

  private fun resolveContentUrl(snapshot: CastMediaSnapshot): String? {
    val scheme = snapshot.source.scheme?.lowercase()
    if (scheme == "http" || scheme == "https") {
      val host = snapshot.source.host.orEmpty()
      if (host != "127.0.0.1" && host != "localhost" && host != "0.0.0.0") {
        return snapshot.source.toString()
      }
      return null
    }
    if (scheme == "content" || scheme == "file") {
      return CastMediaServer.expose(
        context = activity,
        source = snapshot.source,
        mimeType = snapshot.mimeType ?: inferMimeType(snapshot.source),
      )
    }
    return null
  }

  private fun inferMimeType(uri: Uri): String {
    activity.contentResolver.getType(uri)?.let { return it }
    val extension = MimeTypeMap.getFileExtensionFromUrl(uri.toString())
    return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension.lowercase()) ?: "video/mp4"
  }

  companion object {
    const val TAG = "CastPlaybackController"

    @Volatile
    var instance: CastPlaybackController? = null
  }
}
