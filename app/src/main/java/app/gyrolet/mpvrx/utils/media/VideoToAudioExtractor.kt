/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.utils.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import app.gyrolet.mpvrx.domain.media.model.Video
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.coroutineContext

enum class AudioOutputFormat(
  val extension: String,
  val mimeType: String,
  val displayName: String,
) {
  AUTO("", "", "Auto (Original Codec)"),
  M4A("m4a", "audio/mp4a-latm", "AAC (.m4a)"),
  MP3("mp3", "audio/mpeg", "MP3 (.mp3)"),
  OPUS("opus", "audio/opus", "Opus (.opus)"),
  FLAC("flac", "audio/flac", "FLAC (.flac)"),
  WAV("wav", "audio/x-wav", "WAV (.wav)");
}

enum class AudioSaveLocation {
  CURRENT_FOLDER,
  MUSIC_FOLDER,
}

data class DetectedAudioTrack(
  val trackIndex: Int,
  val mimeType: String,
  val codecName: String,
  val channels: Int,
  val sampleRate: Int,
  val bitrate: Long,
  val language: String,
  val title: String,
) {
  val displayTitle: String
    get() {
      val parts = mutableListOf<String>()
      if (title.isNotBlank()) parts.add(title)
      if (language.isNotBlank() && language != "und") parts.add(language.uppercase(Locale.ROOT))
      parts.add(codecName)
      if (channels > 0) {
        parts.add(
          when (channels) {
            1 -> "Mono"
            2 -> "Stereo"
            6 -> "5.1"
            8 -> "7.1"
            else -> "${channels}ch"
          },
        )
      }
      if (sampleRate > 0) parts.add("${sampleRate / 1000} kHz")
      if (bitrate > 0) parts.add("${bitrate / 1000} kbps")
      return parts.joinToString(" • ")
    }

  fun isStreamCopyCompatible(targetFormat: AudioOutputFormat): Boolean {
    return when (targetFormat) {
      AudioOutputFormat.AUTO -> true
      AudioOutputFormat.M4A ->
        mimeType.contains("mp4a", ignoreCase = true) || mimeType.contains("aac", ignoreCase = true)
      AudioOutputFormat.MP3 ->
        mimeType.contains("mpeg", ignoreCase = true) || mimeType.contains("mp3", ignoreCase = true)
      AudioOutputFormat.OPUS ->
        mimeType.contains("opus", ignoreCase = true) || mimeType.contains("vorbis", ignoreCase = true)
      AudioOutputFormat.FLAC ->
        mimeType.contains("flac", ignoreCase = true)
      AudioOutputFormat.WAV ->
        mimeType.contains("raw", ignoreCase = true) || mimeType.contains("pcm", ignoreCase = true)
    }
  }

  fun resolveAutoExtension(): String {
    return when {
      mimeType.contains("mp4a", ignoreCase = true) || mimeType.contains("aac", ignoreCase = true) -> "m4a"
      mimeType.contains("opus", ignoreCase = true) -> "opus"
      mimeType.contains("vorbis", ignoreCase = true) -> "ogg"
      mimeType.contains("mpeg", ignoreCase = true) || mimeType.contains("mp3", ignoreCase = true) -> "mp3"
      mimeType.contains("flac", ignoreCase = true) -> "flac"
      mimeType.contains("pcm", ignoreCase = true) || mimeType.contains("raw", ignoreCase = true) -> "wav"
      else -> "m4a"
    }
  }
}

data class AudioExtractionResult(
  val file: File,
  val uri: Uri,
  val sizeBytes: Long,
  val format: AudioOutputFormat,
  val isStreamCopied: Boolean,
)

object VideoToAudioExtractor {

  /**
   * Inspect audio tracks present in a given video URI.
   */
  suspend fun inspectAudioTracks(
    context: Context,
    uri: Uri,
    fileName: String = "",
  ): List<DetectedAudioTrack> =
    withContext(Dispatchers.IO) {
      val tracks = mutableListOf<DetectedAudioTrack>()
      val extractor = MediaExtractor()
      try {
        extractor.setDataSource(context, uri, null)
        val trackCount = extractor.trackCount

        // Also query MediaInfo for friendly stream titles/languages if possible
        val mediaInfoData = runCatching { MediaInfoOps.getMediaInfo(context, uri, fileName).getOrNull() }.getOrNull()
        val mediaInfoAudioStreams = mediaInfoData?.audioStreams.orEmpty()

        var audioIndexCounter = 0
        for (i in 0 until trackCount) {
          val format = extractor.getTrackFormat(i)
          val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
          if (mime.startsWith("audio/")) {
            val channels =
              if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
              } else {
                2
              }
            val sampleRate =
              if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
              } else {
                44100
              }
            val bitrate =
              if (format.containsKey(MediaFormat.KEY_BIT_RATE)) {
                format.getInteger(MediaFormat.KEY_BIT_RATE).toLong()
              } else {
                0L
              }
            val lang = if (format.containsKey(MediaFormat.KEY_LANGUAGE)) format.getString(MediaFormat.KEY_LANGUAGE) ?: "" else ""

            val miStream = mediaInfoAudioStreams.getOrNull(audioIndexCounter)
            val title = miStream?.title?.takeIf { it.isNotBlank() } ?: ""
            val resolvedLang = miStream?.language?.takeIf { it.isNotBlank() } ?: lang

            val codecFriendlyName =
              when {
                miStream?.format?.isNotBlank() == true -> miStream.format
                mime.contains("mp4a", ignoreCase = true) || mime.contains("aac", ignoreCase = true) -> "AAC"
                mime.contains("opus", ignoreCase = true) -> "Opus"
                mime.contains("vorbis", ignoreCase = true) -> "Vorbis"
                mime.contains("mpeg", ignoreCase = true) || mime.contains("mp3", ignoreCase = true) -> "MP3"
                mime.contains("flac", ignoreCase = true) -> "FLAC"
                mime.contains("ac3", ignoreCase = true) || mime.contains("eac3", ignoreCase = true) -> "Dolby Digital"
                mime.contains("dts", ignoreCase = true) -> "DTS"
                mime.contains("pcm", ignoreCase = true) || mime.contains("raw", ignoreCase = true) -> "PCM WAV"
                else -> mime.substringAfter("audio/").uppercase(Locale.ROOT)
              }

            tracks.add(
              DetectedAudioTrack(
                trackIndex = i,
                mimeType = mime,
                codecName = codecFriendlyName,
                channels = channels,
                sampleRate = sampleRate,
                bitrate = bitrate,
                language = resolvedLang,
                title = title,
              ),
            )
            audioIndexCounter++
          }
        }
      } catch (e: Exception) {
        // Fallback: empty list
      } finally {
        extractor.release()
      }
      tracks
    }

  /**
   * Extract audio from video to target audio format and save location.
   */
  suspend fun extractAudio(
    context: Context,
    video: Video,
    selectedTrackIndex: Int = -1,
    targetFormat: AudioOutputFormat = AudioOutputFormat.AUTO,
    saveLocation: AudioSaveLocation = AudioSaveLocation.CURRENT_FOLDER,
    onProgress: (Float, String) -> Unit = { _, _ -> },
  ): Result<AudioExtractionResult> =
    withContext(Dispatchers.IO) {
      runCatching {
        val tracks = inspectAudioTracks(context, video.uri, video.displayName)
        if (tracks.isEmpty()) {
          throw IllegalStateException("No audio track detected in video file.")
        }

        val track =
          if (selectedTrackIndex >= 0) {
            tracks.firstOrNull { it.trackIndex == selectedTrackIndex } ?: tracks.first()
          } else {
            tracks.first()
          }

        val isStreamCopy = track.isStreamCopyCompatible(targetFormat)
        val resolvedExtension =
          if (targetFormat == AudioOutputFormat.AUTO) {
            track.resolveAutoExtension()
          } else {
            targetFormat.extension
          }

        val outputDir = resolveOutputDirectory(video, saveLocation)
        val finalOutputFile = generateUniqueOutputFile(outputDir, video.displayName, resolvedExtension)

        val tempFile = File(context.cacheDir, "audio_extract_${UUID.randomUUID()}.$resolvedExtension")

        try {
          if (isStreamCopy && canStreamCopyMux(track.mimeType, resolvedExtension)) {
            onProgress(0.1f, "Remuxing audio stream (Stream Copy)...")
            streamCopyAudio(
              context = context,
              uri = video.uri,
              trackIndex = track.trackIndex,
              outputFile = tempFile,
              extension = resolvedExtension,
              durationMs = video.duration,
              onProgress = onProgress,
            )
          } else if (resolvedExtension.equals("wav", ignoreCase = true)) {
            onProgress(0.1f, "Decoding audio to WAV...")
            decodeToWav(
              context = context,
              uri = video.uri,
              trackIndex = track.trackIndex,
              outputFile = tempFile,
              durationMs = video.duration,
              onProgress = onProgress,
            )
          } else {
            onProgress(0.1f, "Transcoding audio to ${resolvedExtension.uppercase(Locale.ROOT)}...")
            transcodeToM4a(
              context = context,
              uri = video.uri,
              trackIndex = track.trackIndex,
              outputFile = tempFile,
              durationMs = video.duration,
              onProgress = onProgress,
            )
          }

          onProgress(0.95f, "Saving audio file...")
          tempFile.copyTo(finalOutputFile, overwrite = true)
          tempFile.delete()

          var scannedUri: Uri = Uri.fromFile(finalOutputFile)
          MediaScannerConnection.scanFile(
            context,
            arrayOf(finalOutputFile.absolutePath),
            arrayOf("audio/*"),
          ) { _, uri ->
            if (uri != null) {
              scannedUri = uri
            }
          }

          MediaLibraryEvents.notifyChanged()

          onProgress(1f, "Audio extracted successfully")

          AudioExtractionResult(
            file = finalOutputFile,
            uri = scannedUri,
            sizeBytes = finalOutputFile.length(),
            format = targetFormat,
            isStreamCopied = isStreamCopy,
          )
        } catch (e: Exception) {
          tempFile.delete()
          throw e
        }
      }
    }

  private fun canStreamCopyMux(mimeType: String, extension: String): Boolean {
    val mime = mimeType.lowercase(Locale.ROOT)
    val ext = extension.lowercase(Locale.ROOT)
    return when {
      ext == "m4a" || ext == "aac" -> mime.contains("mp4a") || mime.contains("aac")
      ext == "opus" || ext == "webm" || ext == "ogg" -> mime.contains("opus") || mime.contains("vorbis")
      ext == "mp3" -> mime.contains("mpeg") || mime.contains("mp3")
      ext == "flac" -> mime.contains("flac")
      else -> false
    }
  }

  private suspend fun streamCopyAudio(
    context: Context,
    uri: Uri,
    trackIndex: Int,
    outputFile: File,
    extension: String,
    durationMs: Long,
    onProgress: (Float, String) -> Unit,
  ) {
    val extractor = MediaExtractor()
    try {
      extractor.setDataSource(context, uri, null)
      extractor.selectTrack(trackIndex)
      val format = extractor.getTrackFormat(trackIndex)

      val ext = extension.lowercase(Locale.ROOT)
      val isWebm = ext == "opus" || ext == "webm" || ext == "ogg"

      val muxer =
        MediaMuxer(
          outputFile.absolutePath,
          if (isWebm) {
            MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM
          } else {
            MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
          },
        )

      try {
        val muxerTrackIndex = muxer.addTrack(format)
        muxer.start()

        val maxBufferSize =
          if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
            format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(256 * 1024)
          } else {
            1024 * 1024
          }

        val buffer = ByteBuffer.allocate(maxBufferSize)
        val bufferInfo = MediaCodec.BufferInfo()
        val totalDurationUs = (if (durationMs > 0) durationMs * 1000L else 1_000_000L).toFloat()

        var lastProgressUpdate = System.currentTimeMillis()

        while (coroutineContext.isActive) {
          val sampleSize = extractor.readSampleData(buffer, 0)
          if (sampleSize < 0) break

          bufferInfo.offset = 0
          bufferInfo.size = sampleSize
          bufferInfo.presentationTimeUs = extractor.sampleTime
          bufferInfo.flags = extractor.sampleFlags

          muxer.writeSampleData(muxerTrackIndex, buffer, bufferInfo)

          val now = System.currentTimeMillis()
          if (now - lastProgressUpdate > 100) {
            val progress = (bufferInfo.presentationTimeUs / totalDurationUs).coerceIn(0.1f, 0.9f)
            onProgress(progress, "Extracting audio stream (Stream Copy)...")
            lastProgressUpdate = now
          }

          extractor.advance()
        }

        muxer.stop()
      } finally {
        muxer.release()
      }
    } finally {
      extractor.release()
    }
  }

  private suspend fun decodeToWav(
    context: Context,
    uri: Uri,
    trackIndex: Int,
    outputFile: File,
    durationMs: Long,
    onProgress: (Float, String) -> Unit,
  ) {
    val extractor = MediaExtractor()
    extractor.setDataSource(context, uri, null)
    extractor.selectTrack(trackIndex)
    val inputFormat = extractor.getTrackFormat(trackIndex)
    val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: "audio/mp4a-latm"

    val decoder = MediaCodec.createDecoderByType(mime)
    decoder.configure(inputFormat, null, null, 0)
    decoder.start()

    var sampleRate =
      if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
        inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
      } else {
        44100
      }
    var channelCount =
      if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
        inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
      } else {
        2
      }
    val bitsPerSample = 16

    val fos = FileOutputStream(outputFile)
    val emptyHeader = ByteArray(44)
    fos.write(emptyHeader)

    var totalPcmBytes = 0L
    val bufferInfo = MediaCodec.BufferInfo()
    val totalDurationUs = (if (durationMs > 0) durationMs * 1000L else 1_000_000L).toFloat()
    var isExtractorDone = false
    val timeoutUs = 10_000L
    var lastProgressUpdate = System.currentTimeMillis()

    try {
      while (coroutineContext.isActive) {
        if (!isExtractorDone) {
          val inputBufferIndex = decoder.dequeueInputBuffer(timeoutUs)
          if (inputBufferIndex >= 0) {
            val inputBuffer = decoder.getInputBuffer(inputBufferIndex)
            if (inputBuffer != null) {
              val sampleSize = extractor.readSampleData(inputBuffer, 0)
              if (sampleSize < 0) {
                decoder.queueInputBuffer(inputBufferIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                isExtractorDone = true
              } else {
                decoder.queueInputBuffer(
                  inputBufferIndex,
                  0,
                  sampleSize,
                  extractor.sampleTime,
                  extractor.sampleFlags,
                )
                extractor.advance()
              }
            }
          }
        }

        val outputBufferIndex = decoder.dequeueOutputBuffer(bufferInfo, timeoutUs)
        if (outputBufferIndex >= 0) {
          val outputBuffer = decoder.getOutputBuffer(outputBufferIndex)
          if (outputBuffer != null && bufferInfo.size > 0) {
            outputBuffer.position(bufferInfo.offset)
            outputBuffer.limit(bufferInfo.offset + bufferInfo.size)
            val chunk = ByteArray(bufferInfo.size)
            outputBuffer.get(chunk)
            fos.write(chunk)
            totalPcmBytes += bufferInfo.size
          }
          decoder.releaseOutputBuffer(outputBufferIndex, false)

          val now = System.currentTimeMillis()
          if (now - lastProgressUpdate > 100) {
            val progress = (bufferInfo.presentationTimeUs / totalDurationUs).coerceIn(0.1f, 0.9f)
            onProgress(progress, "Decoding audio to WAV...")
            lastProgressUpdate = now
          }

          if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
            break
          }
        } else if (outputBufferIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
          val newFormat = decoder.outputFormat
          if (newFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
            sampleRate = newFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
          }
          if (newFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
            channelCount = newFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
          }
        }
      }
    } finally {
      fos.flush()
      fos.close()
      decoder.stop()
      decoder.release()
      extractor.release()
    }

    writeWavHeader(outputFile, totalPcmBytes, sampleRate, channelCount, bitsPerSample)
  }

  private suspend fun transcodeToM4a(
    context: Context,
    uri: Uri,
    trackIndex: Int,
    outputFile: File,
    durationMs: Long,
    onProgress: (Float, String) -> Unit,
  ) {
    val extractor = MediaExtractor()
    extractor.setDataSource(context, uri, null)
    extractor.selectTrack(trackIndex)
    val inputFormat = extractor.getTrackFormat(trackIndex)
    val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: "audio/mp4a-latm"

    val decoder = MediaCodec.createDecoderByType(mime)
    decoder.configure(inputFormat, null, null, 0)
    decoder.start()

    val sampleRate =
      if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
        inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
      } else {
        44100
      }
    val channelCount =
      if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
        inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
      } else {
        2
      }
    val bitrate = 192_000

    val aacMime = "audio/mp4a-latm"
    val aacFormat = MediaFormat.createAudioFormat(aacMime, sampleRate, channelCount).apply {
      setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
      setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
      setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
    }

    val encoder = MediaCodec.createEncoderByType(aacMime)
    encoder.configure(aacFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
    encoder.start()

    val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    var muxerTrackIndex = -1
    var isMuxerStarted = false

    val decBufferInfo = MediaCodec.BufferInfo()
    val encBufferInfo = MediaCodec.BufferInfo()
    val totalDurationUs = (if (durationMs > 0) durationMs * 1000L else 1_000_000L).toFloat()
    var isExtractorDone = false
    var isDecoderDone = false
    var isEncoderDone = false
    val timeoutUs = 10_000L
    var lastProgressUpdate = System.currentTimeMillis()

    try {
      while (coroutineContext.isActive && !isEncoderDone) {
        if (!isExtractorDone) {
          val decInputIndex = decoder.dequeueInputBuffer(timeoutUs)
          if (decInputIndex >= 0) {
            val decInputBuffer = decoder.getInputBuffer(decInputIndex)
            if (decInputBuffer != null) {
              val sampleSize = extractor.readSampleData(decInputBuffer, 0)
              if (sampleSize < 0) {
                decoder.queueInputBuffer(decInputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                isExtractorDone = true
              } else {
                decoder.queueInputBuffer(decInputIndex, 0, sampleSize, extractor.sampleTime, extractor.sampleFlags)
                extractor.advance()
              }
            }
          }
        }

        if (!isDecoderDone) {
          val decOutputIndex = decoder.dequeueOutputBuffer(decBufferInfo, timeoutUs)
          if (decOutputIndex >= 0) {
            val decOutputBuffer = decoder.getOutputBuffer(decOutputIndex)
            if (decOutputBuffer != null && decBufferInfo.size > 0) {
              val encInputIndex = encoder.dequeueInputBuffer(timeoutUs)
              if (encInputIndex >= 0) {
                val encInputBuffer = encoder.getInputBuffer(encInputIndex)
                if (encInputBuffer != null) {
                  encInputBuffer.clear()
                  decOutputBuffer.position(decBufferInfo.offset)
                  decOutputBuffer.limit(decBufferInfo.offset + decBufferInfo.size)
                  encInputBuffer.put(decOutputBuffer)
                  encoder.queueInputBuffer(
                    encInputIndex,
                    0,
                    decBufferInfo.size,
                    decBufferInfo.presentationTimeUs,
                    if ((decBufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                      MediaCodec.BUFFER_FLAG_END_OF_STREAM
                    } else {
                      0
                    },
                  )
                }
              }
            }

            if ((decBufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
              isDecoderDone = true
            }
            decoder.releaseOutputBuffer(decOutputIndex, false)
          }
        }

        val encOutputIndex = encoder.dequeueOutputBuffer(encBufferInfo, timeoutUs)
        if (encOutputIndex >= 0) {
          val encOutputBuffer = encoder.getOutputBuffer(encOutputIndex)
          if (encOutputBuffer != null) {
            if ((encBufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
              encBufferInfo.size = 0
            }

            if (encBufferInfo.size > 0 && isMuxerStarted) {
              encOutputBuffer.position(encBufferInfo.offset)
              encOutputBuffer.limit(encBufferInfo.offset + encBufferInfo.size)
              muxer.writeSampleData(muxerTrackIndex, encOutputBuffer, encBufferInfo)

              val now = System.currentTimeMillis()
              if (now - lastProgressUpdate > 100) {
                val progress = (encBufferInfo.presentationTimeUs / totalDurationUs).coerceIn(0.1f, 0.9f)
                onProgress(progress, "Encoding AAC audio...")
                lastProgressUpdate = now
              }
            }

            if ((encBufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
              isEncoderDone = true
            }
          }
          encoder.releaseOutputBuffer(encOutputIndex, false)
        } else if (encOutputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
          if (!isMuxerStarted) {
            muxerTrackIndex = muxer.addTrack(encoder.outputFormat)
            muxer.start()
            isMuxerStarted = true
          }
        }
      }
    } finally {
      if (isMuxerStarted) {
        runCatching { muxer.stop() }
      }
      muxer.release()
      decoder.stop()
      decoder.release()
      encoder.stop()
      encoder.release()
      extractor.release()
    }
  }

  private fun writeWavHeader(
    file: File,
    pcmDataLength: Long,
    sampleRate: Int,
    channels: Int,
    bitsPerSample: Int,
  ) {
    val totalDataLen = pcmDataLength + 36
    val byteRate = (sampleRate * channels * bitsPerSample / 8).toLong()
    val header = ByteBuffer.allocate(44).apply {
      order(ByteOrder.LITTLE_ENDIAN)
      put("RIFF".toByteArray())
      putInt(totalDataLen.toInt())
      put("WAVE".toByteArray())
      put("fmt ".toByteArray())
      putInt(16)
      putShort(1.toShort())
      putShort(channels.toShort())
      putInt(sampleRate)
      putInt(byteRate.toInt())
      putShort((channels * bitsPerSample / 8).toShort())
      putShort(bitsPerSample.toShort())
      put("data".toByteArray())
      putInt(pcmDataLength.toInt())
    }

    RandomAccessFile(file, "rw").use { raf ->
      raf.seek(0)
      raf.write(header.array())
    }
  }

  private fun resolveOutputDirectory(video: Video, location: AudioSaveLocation): File {
    if (location == AudioSaveLocation.CURRENT_FOLDER && video.path.isNotBlank()) {
      val parent = File(video.path).parentFile
      if (parent != null && parent.exists() && parent.canWrite()) {
        return parent
      }
    }
    val musicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
    val appMusicDir = File(musicDir, "mpvRax")
    if (!appMusicDir.exists()) {
      appMusicDir.mkdirs()
    }
    return if (appMusicDir.exists() && appMusicDir.canWrite()) appMusicDir else musicDir
  }

  private fun generateUniqueOutputFile(directory: File, displayName: String, extension: String): File {
    val baseName =
      displayName
        .substringBeforeLast(".")
        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        .trim()
        .ifBlank { "Audio" }

    var candidate = File(directory, "$baseName.$extension")
    var counter = 1
    while (candidate.exists()) {
      candidate = File(directory, "$baseName ($counter).$extension")
      counter++
    }
    return candidate
  }
}
