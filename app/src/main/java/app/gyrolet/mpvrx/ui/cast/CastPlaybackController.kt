/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.cast

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkRequest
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
import java.util.Locale

data class CastMediaSnapshot(
  val source: Uri,
  val title: String,
  val mimeType: String?,
  val durationMs: Long,
  val positionMs: Long,
  val isPlaying: Boolean,
)

/**
 * Unified casting controller coordinating:
 * - DLNA / UPnP MediaRenderer casting
 * - Google Cast / Chromecast casting
 * - Miracast / Wi-Fi Display mirroring & presentation routing
 */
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

  private val discovery = UnifiedCastDiscovery(activity.applicationContext)
  val discoveredDevices: StateFlow<List<CastDevice>> = discovery.devices
  val isSearchingDevices: StateFlow<Boolean> = discovery.isSearching

  private var activeDevice: CastDevice? = null
  private var dlnaPlayer: DlnaPlayerController? = null
  private var googleCastPlayer: GoogleCastController? = null
  private var miracastPlayer: MiracastController? = null

  private var localWasPlaying = false
  private var lastRemotePositionMs = 0L
  private var remoteWasPlaying = false
  private var transferredByThisController = false
  private var positionPollingJob: Job? = null
  private var googleCastSyncJob: Job? = null
  private var volumeDebounceJob: Job? = null
  private var consecutivePollErrors = 0
  private var networkCallback: ConnectivityManager.NetworkCallback? = null

  init {
    miracastPlayer = MiracastController(
      activity = activity,
      onLocalPlayPause = { play ->
        if (play) {
          _castState.update { it.copy(isPlaying = true, isPaused = false) }
        } else {
          _castState.update { it.copy(isPlaying = false, isPaused = true) }
        }
      },
      onLocalSeek = { posMs ->
        _castState.update { it.copy(currentPosition = posMs) }
      },
      onLocalSpeed = { speed ->
        _castState.update { it.copy(playbackSpeed = speed) }
      },
      notifyUser = notifyUser,
    )
  }

  fun start() {
    discovery.startDiscovery()
    registerNetworkMonitor()
  }

  fun startDeviceDiscovery() {
    discovery.startDiscovery()
    registerNetworkMonitor()
  }

  fun refreshDeviceDiscovery() {
    discovery.refresh()
  }

  fun release() {
    unregisterNetworkMonitor()
    stopPositionPolling()
    googleCastSyncJob?.cancel()
    volumeDebounceJob?.cancel()
    discovery.stopDiscovery()
    miracastPlayer?.release()
    if (activeDevice != null) {
      disconnect()
    }
    scope.cancel()
    if (instance === this) {
      instance = null
    }
  }

  fun connectToDevice(device: CastDevice) {
    when (device.protocol) {
      CastProtocol.GOOGLE_CAST -> connectToGoogleCast(device)
      CastProtocol.DLNA -> connectToDlna(device)
      CastProtocol.MIRACAST -> connectToMiracast(device)
    }
  }

  private fun connectToGoogleCast(device: CastDevice) {
    scope.launch {
      val snapshot = currentMedia()
      if (snapshot == null) {
        notifyUser("Media is not ready to cast")
        return@launch
      }

      _castState.update {
        it.copy(
          isConnecting = true,
          protocol = CastProtocol.GOOGLE_CAST,
          deviceName = device.name,
          deviceManufacturer = device.manufacturer ?: "Google Cast",
          errorMessage = null,
        )
      }

      notifyUser("Connecting to ${device.name} (Google Cast)...")

      val host = device.hostIp ?: "127.0.0.1"
      val port = device.port ?: 8009
      val contentUrl = resolveContentUrl(snapshot, host)
      if (contentUrl == null) {
        _castState.update { it.copy(isConnecting = false) }
        notifyUser("Cannot stream media over local network to this device")
        return@launch
      }

      val castController = GoogleCastController(host = host, port = port)
      val connected = castController.connect()
      if (!connected) {
        _castState.update { it.copy(isConnecting = false, errorMessage = "Failed to connect to Google Cast") }
        notifyUser("Could not connect to ${device.name}")
        return@launch
      }

      val appLaunched = castController.launchDefaultMediaReceiver()
      if (!appLaunched) {
        castController.disconnect()
        _castState.update { it.copy(isConnecting = false, errorMessage = "Failed to launch media player on TV") }
        notifyUser("Could not start player on ${device.name}")
        return@launch
      }

      val contentType = snapshot.mimeType ?: inferMimeType(snapshot.source)
      val mediaLoaded = castController.loadMedia(
        mediaUrl = contentUrl,
        title = snapshot.title,
        mimeType = contentType,
        positionMs = snapshot.positionMs,
      )

      if (!mediaLoaded) {
        castController.disconnect()
        CastMediaServer.stop()
        _castState.update { it.copy(isConnecting = false, errorMessage = "Failed to load media on TV") }
        notifyUser("Failed to play media on ${device.name}")
        return@launch
      }

      activeDevice = device
      googleCastPlayer = castController
      localWasPlaying = snapshot.isPlaying
      lastRemotePositionMs = snapshot.positionMs
      remoteWasPlaying = snapshot.isPlaying
      transferredByThisController = true

      _castState.update {
        it.copy(
          isConnected = true,
          isConnecting = false,
          protocol = CastProtocol.GOOGLE_CAST,
          deviceName = device.name,
          deviceManufacturer = device.manufacturer ?: "Google Cast",
          title = snapshot.title,
          duration = snapshot.durationMs.coerceAtLeast(0L),
          currentPosition = snapshot.positionMs.coerceAtLeast(0L),
          isPlaying = true,
          isPaused = false,
          playbackSpeed = 1.0f,
          isSpeedControlSupported = true,
          mediaSourceUrl = contentUrl,
        )
      }

      pauseLocal()
      startGoogleCastSync()
      openRemoteController()
      notifyUser("Playing on ${device.name}")
    }
  }

  private fun connectToDlna(device: CastDevice) {
    val dlna = device.dlnaDevice ?: DlnaDevice(
      id = device.id,
      friendlyName = device.name,
      manufacturer = device.manufacturer,
      modelName = device.modelName,
      locationUrl = "http://${device.hostIp}:${device.port ?: 80}/",
      avTransportControlUrl = "http://${device.hostIp}:${device.port ?: 80}/AVTransport/control",
    )

    scope.launch {
      val snapshot = currentMedia()
      if (snapshot == null) {
        notifyUser("Media is not ready to cast")
        return@launch
      }

      _castState.update {
        it.copy(
          isConnecting = true,
          protocol = CastProtocol.DLNA,
          deviceName = device.name,
          deviceManufacturer = device.manufacturer ?: device.modelName,
          errorMessage = null,
        )
      }

      notifyUser("Connecting to ${device.name} (DLNA)...")

      val contentUrl = resolveContentUrl(snapshot, dlna.hostIp)
      if (contentUrl == null) {
        _castState.update { it.copy(isConnecting = false) }
        notifyUser("Cannot stream media over local network to this device")
        return@launch
      }

      val player = DlnaPlayerController(dlna)
      val contentType = snapshot.mimeType ?: inferMimeType(snapshot.source)

      val uriSetSuccess =
        player.setAvTransportUri(
          mediaUrl = contentUrl,
          title = snapshot.title,
          mimeType = contentType,
          durationMs = snapshot.durationMs,
        )

      if (!uriSetSuccess) {
        CastMediaServer.stop()
        _castState.update { it.copy(isConnecting = false, errorMessage = "Failed to send media to TV") }
        notifyUser("Failed to send media to ${device.name}")
        return@launch
      }

      if (snapshot.positionMs > 1000L) {
        player.seekTo(snapshot.positionMs)
      }

      player.play("1")

      activeDevice = device
      dlnaPlayer = player
      consecutivePollErrors = 0
      localWasPlaying = snapshot.isPlaying
      lastRemotePositionMs = snapshot.positionMs
      remoteWasPlaying = snapshot.isPlaying
      transferredByThisController = true

      _castState.update {
        it.copy(
          isConnected = true,
          isConnecting = false,
          protocol = CastProtocol.DLNA,
          deviceName = device.name,
          deviceManufacturer = device.manufacturer ?: device.modelName,
          title = snapshot.title,
          duration = snapshot.durationMs.coerceAtLeast(0L),
          currentPosition = snapshot.positionMs.coerceAtLeast(0L),
          isPlaying = true,
          isPaused = false,
          playbackSpeed = 1.0f,
          isSpeedControlSupported = true,
          mediaSourceUrl = contentUrl,
        )
      }

      pauseLocal()
      startPositionPolling()
      openRemoteController()
      notifyUser("Playing on ${device.name}")
    }
  }

  private fun connectToMiracast(device: CastDevice) {
    activeDevice = device
    miracastPlayer?.connectToDevice(device)
    _castState.update {
      it.copy(
        protocol = CastProtocol.MIRACAST,
        deviceName = device.name,
        deviceManufacturer = "Wi-Fi Display",
        title = currentMedia()?.title ?: "Display Mirroring",
      )
    }
  }

  fun play() {
    when (castState.value.protocol) {
      CastProtocol.GOOGLE_CAST -> {
        scope.launch { googleCastPlayer?.play() }
      }
      CastProtocol.DLNA -> {
        val player = dlnaPlayer ?: return
        scope.launch {
          val speedStr = formatSpeed(castState.value.playbackSpeed)
          player.play(speedStr)
          _castState.update { it.copy(isPlaying = true, isPaused = false) }
        }
      }
      CastProtocol.MIRACAST -> {
        miracastPlayer?.play()
      }
      null -> {}
    }
  }

  fun pause() {
    when (castState.value.protocol) {
      CastProtocol.GOOGLE_CAST -> {
        scope.launch { googleCastPlayer?.pause() }
      }
      CastProtocol.DLNA -> {
        val player = dlnaPlayer ?: return
        scope.launch {
          player.pause()
          _castState.update { it.copy(isPlaying = false, isPaused = true) }
        }
      }
      CastProtocol.MIRACAST -> {
        miracastPlayer?.pause()
      }
      null -> {}
    }
  }

  fun seekTo(positionMs: Long) {
    val target = positionMs.coerceAtLeast(0L)
    when (castState.value.protocol) {
      CastProtocol.GOOGLE_CAST -> {
        scope.launch { googleCastPlayer?.seekTo(target) }
      }
      CastProtocol.DLNA -> {
        val player = dlnaPlayer ?: return
        scope.launch {
          player.seekTo(target)
          _castState.update { it.copy(currentPosition = target) }
        }
      }
      CastProtocol.MIRACAST -> {
        miracastPlayer?.seekTo(target)
      }
      null -> {}
    }
  }

  fun setVolume(volume: Double) {
    volumeDebounceJob?.cancel()
    volumeDebounceJob =
      scope.launch {
        delay(150)
        when (castState.value.protocol) {
          CastProtocol.GOOGLE_CAST -> {
            googleCastPlayer?.setVolume(volume)
          }
          CastProtocol.DLNA -> {
            val volInt = (volume.coerceIn(0.0, 1.0) * 100).toInt()
            dlnaPlayer?.setVolume(volInt)
            _castState.update { it.copy(volume = volume.coerceIn(0.0, 1.0)) }
          }
          else -> {}
        }
      }
  }

  fun setMute(mute: Boolean) {
    when (castState.value.protocol) {
      CastProtocol.GOOGLE_CAST -> {
        scope.launch { googleCastPlayer?.setMute(mute) }
      }
      CastProtocol.DLNA -> {
        val player = dlnaPlayer ?: return
        scope.launch {
          player.setMute(mute)
          _castState.update { it.copy(isMuted = mute) }
        }
      }
      else -> {}
    }
  }

  fun toggleMute() {
    setMute(!_castState.value.isMuted)
  }

  /**
   * Sets playback speed on the remote target depending on its protocol:
   * - Google Cast: Uses standard media namespace SET_PLAYBACK_RATE
   * - DLNA: Uses AVTransport Play(Speed) with fault detection
   * - Miracast: Adjusts local player playback rate
   */
  fun setPlaybackSpeed(speed: Float) {
    when (castState.value.protocol) {
      CastProtocol.GOOGLE_CAST -> {
        scope.launch {
          val success = googleCastPlayer?.setPlaybackRate(speed) == true
          if (success) {
            _castState.update { it.copy(playbackSpeed = speed, isSpeedControlSupported = true) }
          } else {
            _castState.update { it.copy(playbackSpeed = 1.0f, isSpeedControlSupported = false) }
            notifyUser("Speed control not supported by ${activeDevice?.name ?: "Chromecast"}")
          }
        }
      }
      CastProtocol.DLNA -> {
        val player = dlnaPlayer ?: return
        scope.launch {
          val speedStr = formatSpeed(speed)
          val result = player.setPlaySpeed(speedStr)
          if (result.isSuccess) {
            _castState.update { it.copy(playbackSpeed = speed, isSpeedControlSupported = true) }
          } else {
            _castState.update { it.copy(playbackSpeed = 1.0f, isSpeedControlSupported = false) }
            notifyUser("Playback speed control is not supported by ${activeDevice?.name ?: "this TV"}")
          }
        }
      }
      CastProtocol.MIRACAST -> {
        miracastPlayer?.setPlaybackSpeed(speed)
        _castState.update { it.copy(playbackSpeed = speed) }
      }
      null -> {}
    }
  }

  fun disconnect() {
    scope.launch {
      stopPositionPolling()
      googleCastSyncJob?.cancel()
      googleCastSyncJob = null

      when (castState.value.protocol) {
        CastProtocol.GOOGLE_CAST -> {
          googleCastPlayer?.disconnect()
          googleCastPlayer = null
        }
        CastProtocol.DLNA -> {
          dlnaPlayer?.stop()
          dlnaPlayer = null
        }
        CastProtocol.MIRACAST -> {
          miracastPlayer?.disconnect()
        }
        null -> {}
      }

      CastMediaServer.stop()

      if (transferredByThisController) {
        restoreLocal(
          lastRemotePositionMs,
          remoteWasPlaying || localWasPlaying,
        )
      }

      transferredByThisController = false
      activeDevice = null
      _castState.value = CastSessionState()
      notifyUser("Casting disconnected")
    }
  }

  fun openRemoteController() {
    activity.startActivity(Intent(activity, CastRemoteControllerActivity::class.java))
  }

  private fun startGoogleCastSync() {
    googleCastSyncJob?.cancel()
    val castPlayer = googleCastPlayer ?: return

    googleCastSyncJob =
      scope.launch {
        castPlayer.state.collect { castState ->
          if (castState.isConnected) {
            lastRemotePositionMs = castState.currentPositionMs
            remoteWasPlaying = castState.isPlaying
            _castState.update {
              it.copy(
                isPlaying = castState.isPlaying,
                isPaused = castState.isPaused,
                isBuffering = castState.isBuffering,
                currentPosition = castState.currentPositionMs,
                duration = if (castState.durationMs > 0) castState.durationMs else it.duration,
                volume = castState.volume,
                isMuted = castState.isMuted,
                playbackSpeed = castState.playbackRate,
              )
            }
          }
        }
      }
  }

  private fun startPositionPolling() {
    stopPositionPolling()
    consecutivePollErrors = 0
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
        consecutivePollErrors = 0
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
        consecutivePollErrors = 0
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
        consecutivePollErrors = 0
        val volumeDouble = (volInt / 100.0).coerceIn(0.0, 1.0)
        _castState.update { it.copy(volume = volumeDouble) }
      }

      val mute = player.getMute()
      if (mute != null) {
        _castState.update { it.copy(isMuted = mute) }
      }
    } catch (e: Exception) {
      consecutivePollErrors++
      Log.w(TAG, "Error polling DLNA renderer state ($consecutivePollErrors errors)", e)
      if (consecutivePollErrors >= 5 && activeDevice != null) {
        Log.w(TAG, "Renderer unreachable after 5 consecutive polls. Disconnecting...")
        disconnect()
      }
    }
  }

  private fun resolveContentUrl(snapshot: CastMediaSnapshot, targetDeviceHostIp: String?): String? {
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
        targetDeviceHostIp = targetDeviceHostIp,
      )
    }
    return null
  }

  private fun inferMimeType(uri: Uri): String {
    activity.contentResolver.getType(uri)?.let { return it }
    val extension = MimeTypeMap.getFileExtensionFromUrl(uri.toString())
    return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension.lowercase()) ?: "video/mp4"
  }

  private fun formatSpeed(speed: Float): String {
    return when {
      speed == 1.0f -> "1"
      speed == 0.5f -> "1/2"
      speed == 2.0f -> "2"
      speed % 1.0f == 0f -> speed.toInt().toString()
      else -> String.format(Locale.ROOT, "%.2f", speed).trimEnd('0').trimEnd('.')
    }
  }

  private fun registerNetworkMonitor() {
    if (networkCallback != null) return
    try {
      val cm = activity.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
      val request = NetworkRequest.Builder().build()
      val cb = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
          discovery.refresh()
        }

        override fun onLost(network: Network) {
          discovery.refresh()
        }
      }
      cm.registerNetworkCallback(request, cb)
      networkCallback = cb
    } catch (e: Exception) {
      Log.w(TAG, "Could not register NetworkCallback", e)
    }
  }

  private fun unregisterNetworkMonitor() {
    try {
      val cm = activity.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
      networkCallback?.let { cm?.unregisterNetworkCallback(it) }
      networkCallback = null
    } catch (_: Exception) {}
  }

  companion object {
    const val TAG = "CastPlaybackController"

    @Volatile
    var instance: CastPlaybackController? = null
  }
}


