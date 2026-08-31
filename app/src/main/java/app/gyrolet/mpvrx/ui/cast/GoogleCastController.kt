/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.cast

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

data class GoogleCastState(
  val isConnected: Boolean = false,
  val isPlaying: Boolean = false,
  val isPaused: Boolean = false,
  val isBuffering: Boolean = false,
  val currentPositionMs: Long = 0L,
  val durationMs: Long = 0L,
  val volume: Double = 1.0,
  val isMuted: Boolean = false,
  val playbackRate: Float = 1.0f,
  val mediaSessionId: Long = 0L,
  val title: String = "",
)

/**
 * Pure Kotlin Google Cast V2 controller connecting directly to Chromecast / Android TV
 * over TLS (port 8009) without requiring Google Play Services or proprietary binary SDKs.
 * Supports Phone Hotspot topology and receiver-native playback rate controls.
 */
class GoogleCastController(
  private val host: String,
  private val port: Int = 8009,
) {
  private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
  private var socket: SSLSocket? = null
  private var outputStream: DataOutputStream? = null
  private var inputStream: DataInputStream? = null

  private val _state = MutableStateFlow(GoogleCastState())
  val state: StateFlow<GoogleCastState> = _state.asStateFlow()

  private val requestIdGenerator = AtomicInteger(1)
  private var mediaSessionId: Long = 0L
  private var transportId: String? = null
  private var heartbeatJob: Job? = null
  private var readerJob: Job? = null

  private val senderId = "client-${System.currentTimeMillis() % 10000}"

  suspend fun connect(): Boolean =
    withContext(Dispatchers.IO) {
      try {
        disconnect()

        val trustAllCerts =
          arrayOf<TrustManager>(
            object : X509TrustManager {
              override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
              override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
              override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
            },
          )

        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(null, trustAllCerts, SecureRandom())

        val rawSocket = sslContext.socketFactory.createSocket() as SSLSocket
        rawSocket.connect(InetSocketAddress(host, port), 5000)
        rawSocket.soTimeout = 15000
        rawSocket.startHandshake()

        socket = rawSocket
        outputStream = DataOutputStream(rawSocket.outputStream)
        inputStream = DataInputStream(rawSocket.inputStream)

        _state.update { it.copy(isConnected = true) }

        // Start reader loop
        readerJob = scope.launch { readLoop() }

        // Start heartbeat loop
        heartbeatJob = scope.launch { heartbeatLoop() }

        // Connect to receiver
        sendCastMessage(
          sourceId = senderId,
          destinationId = "receiver-0",
          namespace = NS_CONNECTION,
          payload = JSONObject().put("type", "CONNECT").toString(),
        )

        true
      } catch (e: Exception) {
        Log.w(TAG, "Failed to connect to Google Cast receiver at $host:$port", e)
        disconnect()
        false
      }
    }

  suspend fun launchDefaultMediaReceiver(): Boolean =
    withContext(Dispatchers.IO) {
      try {
        val reqId = requestIdGenerator.incrementAndGet()
        val launchPayload =
          JSONObject()
            .put("type", "LAUNCH")
            .put("appId", APP_DEFAULT_MEDIA_RECEIVER)
            .put("requestId", reqId)
            .toString()

        sendCastMessage(
          sourceId = senderId,
          destinationId = "receiver-0",
          namespace = NS_RECEIVER,
          payload = launchPayload,
        )

        // Wait for transportId to be resolved (up to 6 seconds)
        val startTime = System.currentTimeMillis()
        while (transportId == null && System.currentTimeMillis() - startTime < 6000 && scope.isActive) {
          delay(100)
        }

        val resolvedTransportId = transportId ?: return@withContext false

        // Connect to the launched media app session
        sendCastMessage(
          sourceId = senderId,
          destinationId = resolvedTransportId,
          namespace = NS_CONNECTION,
          payload = JSONObject().put("type", "CONNECT").toString(),
        )

        true
      } catch (e: Exception) {
        Log.w(TAG, "Failed to launch DefaultMediaReceiver on $host", e)
        false
      }
    }

  suspend fun loadMedia(
    mediaUrl: String,
    title: String,
    mimeType: String,
    positionMs: Long = 0L,
    playbackRate: Float = 1.0f,
  ): Boolean =
    withContext(Dispatchers.IO) {
      val target = transportId ?: return@withContext false
      try {
        val reqId = requestIdGenerator.incrementAndGet()
        val mediaObj =
          JSONObject()
            .put("contentId", mediaUrl)
            .put("streamType", "BUFFERED")
            .put("contentType", mimeType.ifBlank { "video/mp4" })
            .put(
              "metadata",
              JSONObject()
                .put("metadataType", 0)
                .put("title", title),
            )

        val loadPayload =
          JSONObject()
            .put("type", "LOAD")
            .put("requestId", reqId)
            .put("media", mediaObj)
            .put("autoplay", true)
            .put("currentTime", (positionMs / 1000.0).coerceAtLeast(0.0))
            .put("playbackRate", playbackRate.toDouble())
            .toString()

        sendCastMessage(
          sourceId = senderId,
          destinationId = target,
          namespace = NS_MEDIA,
          payload = loadPayload,
        )

        _state.update {
          it.copy(
            title = title,
            currentPositionMs = positionMs,
            playbackRate = playbackRate,
            isPlaying = true,
            isPaused = false,
          )
        }
        true
      } catch (e: Exception) {
        Log.w(TAG, "Failed to load media on Google Cast", e)
        false
      }
    }

  suspend fun play(): Boolean =
    withContext(Dispatchers.IO) {
      val target = transportId ?: return@withContext false
      val reqId = requestIdGenerator.incrementAndGet()
      val payload =
        JSONObject()
          .put("type", "PLAY")
          .put("requestId", reqId)
          .put("mediaSessionId", mediaSessionId)
          .toString()

      sendCastMessage(senderId, target, NS_MEDIA, payload)
      _state.update { it.copy(isPlaying = true, isPaused = false) }
      true
    }

  suspend fun pause(): Boolean =
    withContext(Dispatchers.IO) {
      val target = transportId ?: return@withContext false
      val reqId = requestIdGenerator.incrementAndGet()
      val payload =
        JSONObject()
          .put("type", "PAUSE")
          .put("requestId", reqId)
          .put("mediaSessionId", mediaSessionId)
          .toString()

      sendCastMessage(senderId, target, NS_MEDIA, payload)
      _state.update { it.copy(isPlaying = false, isPaused = true) }
      true
    }

  suspend fun stop(): Boolean =
    withContext(Dispatchers.IO) {
      val target = transportId ?: return@withContext false
      val reqId = requestIdGenerator.incrementAndGet()
      val payload =
        JSONObject()
          .put("type", "STOP")
          .put("requestId", reqId)
          .put("mediaSessionId", mediaSessionId)
          .toString()

      sendCastMessage(senderId, target, NS_MEDIA, payload)
      _state.update { it.copy(isPlaying = false, isPaused = false) }
      true
    }

  suspend fun seekTo(positionMs: Long): Boolean =
    withContext(Dispatchers.IO) {
      val target = transportId ?: return@withContext false
      val reqId = requestIdGenerator.incrementAndGet()
      val payload =
        JSONObject()
          .put("type", "SEEK")
          .put("requestId", reqId)
          .put("mediaSessionId", mediaSessionId)
          .put("currentTime", (positionMs / 1000.0).coerceAtLeast(0.0))
          .toString()

      sendCastMessage(senderId, target, NS_MEDIA, payload)
      _state.update { it.copy(currentPositionMs = positionMs) }
      true
    }

  suspend fun setVolume(volume0to1: Double): Boolean =
    withContext(Dispatchers.IO) {
      val reqId = requestIdGenerator.incrementAndGet()
      val payload =
        JSONObject()
          .put("type", "SET_VOLUME")
          .put("requestId", reqId)
          .put("volume", JSONObject().put("level", volume0to1.coerceIn(0.0, 1.0)))
          .toString()

      sendCastMessage(senderId, "receiver-0", NS_RECEIVER, payload)
      _state.update { it.copy(volume = volume0to1) }
      true
    }

  suspend fun setMute(muted: Boolean): Boolean =
    withContext(Dispatchers.IO) {
      val reqId = requestIdGenerator.incrementAndGet()
      val payload =
        JSONObject()
          .put("type", "SET_VOLUME")
          .put("requestId", reqId)
          .put("volume", JSONObject().put("muted", muted))
          .toString()

      sendCastMessage(senderId, "receiver-0", NS_RECEIVER, payload)
      _state.update { it.copy(isMuted = muted) }
      true
    }

  /**
   * Sets playback rate on Google Cast using standard SET_PLAYBACK_RATE media namespace command.
   */
  suspend fun setPlaybackRate(rate: Float): Boolean =
    withContext(Dispatchers.IO) {
      val target = transportId ?: return@withContext false
      val reqId = requestIdGenerator.incrementAndGet()
      val payload =
        JSONObject()
          .put("type", "SET_PLAYBACK_RATE")
          .put("requestId", reqId)
          .put("mediaSessionId", mediaSessionId)
          .put("playbackRate", rate.toDouble())
          .toString()

      sendCastMessage(senderId, target, NS_MEDIA, payload)
      _state.update { it.copy(playbackRate = rate) }
      true
    }

  fun disconnect() {
    heartbeatJob?.cancel()
    heartbeatJob = null
    readerJob?.cancel()
    readerJob = null

    runCatching {
      transportId?.let { target ->
        sendCastMessage(senderId, target, NS_CONNECTION, JSONObject().put("type", "CLOSE").toString())
      }
      sendCastMessage(senderId, "receiver-0", NS_CONNECTION, JSONObject().put("type", "CLOSE").toString())
    }

    runCatching { socket?.close() }
    socket = null
    outputStream = null
    inputStream = null
    transportId = null
    mediaSessionId = 0L
    _state.value = GoogleCastState()
  }

  private fun heartbeatLoop() {
    while (scope.isActive && socket?.isConnected == true) {
      try {
        Thread.sleep(5000)
        sendCastMessage(
          sourceId = senderId,
          destinationId = "transport-0",
          namespace = NS_HEARTBEAT,
          payload = JSONObject().put("type", "PING").toString(),
        )
      } catch (_: Exception) {
        break
      }
    }
  }

  private fun readLoop() {
    val inStream = inputStream ?: return
    while (scope.isActive && socket?.isConnected == true) {
      try {
        val length = inStream.readInt()
        if (length <= 0 || length > 65536) continue

        val buffer = ByteArray(length)
        inStream.readFully(buffer)
        handleCastPacket(buffer)
      } catch (_: Exception) {
        break
      }
    }
  }

  private fun handleCastPacket(data: ByteArray) {
    try {
      val msg = parseCastMessage(data) ?: return

      when (msg.namespace) {
        NS_HEARTBEAT -> {
          if (msg.payload.contains("\"PING\"")) {
            sendCastMessage(senderId, "transport-0", NS_HEARTBEAT, JSONObject().put("type", "PONG").toString())
          }
        }
        NS_RECEIVER -> {
          handleReceiverStatus(msg.payload)
        }
        NS_MEDIA -> {
          handleMediaStatus(msg.payload)
        }
      }
    } catch (e: Exception) {
      Log.d(TAG, "Error handling Cast packet: ${e.message}")
    }
  }

  private fun handleReceiverStatus(jsonStr: String) {
    runCatching {
      val json = JSONObject(jsonStr)
      val status = json.optJSONObject("status") ?: return
      val applications = status.optJSONArray("applications") ?: return

      for (i in 0 until applications.length()) {
        val app = applications.getJSONObject(i)
        val appId = app.optString("appId")
        if (appId == APP_DEFAULT_MEDIA_RECEIVER || appId.isNotBlank()) {
          val tId = app.optString("transportId")
          if (tId.isNotBlank()) {
            transportId = tId
          }
        }
      }

      val volumeObj = status.optJSONObject("volume")
      if (volumeObj != null) {
        val level = volumeObj.optDouble("level", 1.0)
        val muted = volumeObj.optBoolean("muted", false)
        _state.update { it.copy(volume = level, isMuted = muted) }
      }
    }
  }

  private fun handleMediaStatus(jsonStr: String) {
    runCatching {
      val json = JSONObject(jsonStr)
      val statusArr = json.optJSONArray("status") ?: return
      if (statusArr.length() == 0) return

      val status = statusArr.getJSONObject(0)
      mediaSessionId = status.optLong("mediaSessionId", mediaSessionId)

      val playerState = status.optString("playerState", "IDLE")
      val currentTimeSec = status.optDouble("currentTime", 0.0)
      val playbackRate = status.optDouble("playbackRate", 1.0).toFloat()

      val mediaObj = status.optJSONObject("media")
      val durationSec = mediaObj?.optDouble("duration", 0.0) ?: 0.0

      _state.update {
        it.copy(
          isPlaying = playerState == "PLAYING",
          isPaused = playerState == "PAUSED",
          isBuffering = playerState == "BUFFERING",
          currentPositionMs = (currentTimeSec * 1000.0).toLong(),
          durationMs = if (durationSec > 0.0) (durationSec * 1000.0).toLong() else it.durationMs,
          playbackRate = playbackRate,
          mediaSessionId = mediaSessionId,
        )
      }
    }
  }

  @Synchronized
  private fun sendCastMessage(
    sourceId: String,
    destinationId: String,
    namespace: String,
    payload: String,
  ) {
    val out = outputStream ?: return
    try {
      val packet = encodeCastMessage(sourceId, destinationId, namespace, payload)
      out.write(packet)
      out.flush()
    } catch (e: Exception) {
      Log.d(TAG, "Error sending Cast message: ${e.message}")
    }
  }

  private fun encodeCastMessage(
    sourceId: String,
    destinationId: String,
    namespace: String,
    jsonPayload: String,
  ): ByteArray {
    val baos = ByteArrayOutputStream()

    // Protobuf fields of CastMessage:
    // field 1: protocol_version = 0 (varint, tag = 8)
    baos.write(8); baos.write(0)

    // field 2: source_id (string, tag = 18)
    writeStringField(baos, 2, sourceId)

    // field 3: destination_id (string, tag = 26)
    writeStringField(baos, 3, destinationId)

    // field 4: namespace (string, tag = 34)
    writeStringField(baos, 4, namespace)

    // field 5: payload_type = 0 STRING (varint, tag = 40)
    baos.write(40); baos.write(0)

    // field 6: payload_utf8 (string, tag = 50)
    writeStringField(baos, 6, jsonPayload)

    val msgBytes = baos.toByteArray()
    val frameBaos = ByteArrayOutputStream()
    val dos = DataOutputStream(frameBaos)
    dos.writeInt(msgBytes.size)
    dos.write(msgBytes)
    dos.flush()
    return frameBaos.toByteArray()
  }

  private fun writeStringField(baos: ByteArrayOutputStream, fieldNumber: Int, text: String) {
    val bytes = text.toByteArray(Charsets.UTF_8)
    val tag = (fieldNumber shl 3) or 2
    baos.write(tag)
    writeVarint(baos, bytes.size)
    baos.write(bytes)
  }

  private fun writeVarint(baos: ByteArrayOutputStream, value: Int) {
    var v = value
    while ((v and 0x7F.inv()) != 0) {
      baos.write((v and 0x7F) or 0x80)
      v = v ushr 7
    }
    baos.write(v and 0x7F)
  }

  private data class ParsedCastMessage(
    val sourceId: String,
    val destinationId: String,
    val namespace: String,
    val payload: String,
  )

  private fun parseCastMessage(bytes: ByteArray): ParsedCastMessage? {
    return try {
      var offset = 0
      var sourceId = ""
      var destinationId = ""
      var namespace = ""
      var payload = ""

      while (offset < bytes.size) {
        val tagByte = bytes[offset++].toInt() and 0xFF
        val fieldNumber = tagByte ushr 3
        val wireType = tagByte and 0x07

        when (wireType) {
          0 -> { // Varint
            while (offset < bytes.size && (bytes[offset++].toInt() and 0x80) != 0) {}
          }
          2 -> { // Length-delimited (String)
            var length = 0
            var shift = 0
            while (offset < bytes.size) {
              val b = bytes[offset++].toInt() and 0xFF
              length = length or ((b and 0x7F) shl shift)
              if ((b and 0x80) == 0) break
              shift += 7
            }

            if (offset + length <= bytes.size) {
              val strVal = String(bytes, offset, length, Charsets.UTF_8)
              offset += length
              when (fieldNumber) {
                2 -> sourceId = strVal
                3 -> destinationId = strVal
                4 -> namespace = strVal
                6 -> payload = strVal
              }
            }
          }
          else -> break
        }
      }

      ParsedCastMessage(sourceId, destinationId, namespace, payload)
    } catch (_: Exception) {
      null
    }
  }

  companion object {
    private const val TAG = "GoogleCastController"

    const val APP_DEFAULT_MEDIA_RECEIVER = "CC1AD845"

    const val NS_CONNECTION = "urn:x-cast:com.google.cast.tp.connection"
    const val NS_HEARTBEAT = "urn:x-cast:com.google.cast.tp.heartbeat"
    const val NS_RECEIVER = "urn:x-cast:com.google.cast.receiver"
    const val NS_MEDIA = "urn:x-cast:com.google.cast.media"
  }
}
