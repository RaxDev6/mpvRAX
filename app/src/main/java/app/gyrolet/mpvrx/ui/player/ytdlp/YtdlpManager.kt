/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.ytdlp

import android.content.Context
import android.system.Os
import android.util.Log
import app.gyrolet.mpvrx.preferences.SubtitlesPreferences
import app.gyrolet.mpvrx.preferences.YtdlPreferences
import app.gyrolet.mpvrx.ui.player.PlaybackSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

enum class YtdlpChannel(
  val displayName: String,
  val downloadUrl: String,
) {
  STABLE("Stable", "https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp"),
  NIGHTLY("Nightly", "https://github.com/yt-dlp/yt-dlp-nightly-builds/releases/latest/download/yt-dlp"),
  MASTER("Master", "https://github.com/yt-dlp/yt-dlp-master-builds/releases/latest/download/yt-dlp"),
}

object YtdlpManager {
  private const val TAG = "YtdlpManager"
  private const val YTDL_DIR = "ytdl"

  private val httpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(30, TimeUnit.SECONDS)
      .readTimeout(60, TimeUnit.SECONDS)
      .followRedirects(true)
      .followSslRedirects(true)
      .build()
  }

  // Lua patterns (ytdl_hook `exclude` syntax, `|`-separated) for direct media/manifest
  // URLs that must skip yt-dlp and go straight to mpv/ffmpeg's native demuxers. `%.`
  // escapes the dot in a Lua pattern; each entry matches the extension anywhere in the URL
  // so tokenized query strings (…/index.m3u8?token=…) are still excluded.
  private const val DIRECT_MEDIA_EXCLUDE =
    "%.m3u8|%.m3u|%.mpd|%.mp4|%.m4v|%.mkv|%.webm|%.ts|%.m2ts|%.mov|%.avi|" +
      "%.flv|%.wmv|%.mp3|%.m4a|%.aac|%.flac|%.wav|%.ogg|%.opus"

  fun getYtdlDir(context: Context): File = File(context.filesDir, YTDL_DIR).apply { if (!exists()) mkdirs() }

  fun getExecutablePath(context: Context): String =
    File(context.applicationInfo.nativeLibraryDir, "libytdl.so").absolutePath

  suspend fun copyAssets(context: Context) =
    withContext(Dispatchers.IO) {
      val ytdlDir = getYtdlDir(context)

      // Clean up old potentially problematic scripts from multiple possible locations
      listOf("youtube-dl", "youtube-dl.sh").forEach { name ->
        File(context.filesDir, name).delete()
        File(ytdlDir, name).delete()
      }

      // Files to copy from assets/ytdl/ to filesDir/ytdl/
      val ytdlFiles = arrayOf("setup.py", "wrapper", "python313.zip")
      for (name in ytdlFiles) {
        copyAssetFile(context, "ytdl/$name", File(ytdlDir, name))
      }

      // cacert.pem goes to filesDir/
      copyAssetFile(context, "cacert.pem", File(context.filesDir, "cacert.pem"))

      // Set executable permission on wrapper (just in case it's used)
      File(ytdlDir, "wrapper").setExecutable(true)
    }

  private fun copyAssetFile(
    context: Context,
    assetPath: String,
    outFile: File,
  ): Boolean {
    return try {
      context.assets.open(assetPath).use { input ->
        val size = input.available().toLong()
        if (outFile.exists() && outFile.length() == size) {
          Log.v(TAG, "Skipping copy: $assetPath (exists same size)")
          return true
        }
        FileOutputStream(outFile).use { output ->
          input.copyTo(output)
        }
        Log.d(TAG, "Copied asset: $assetPath")
        true
      }
    } catch (e: IOException) {
      Log.e(TAG, "Failed to copy asset: $assetPath", e)
      false
    }
  }

  fun setupMpvOptions(
    context: Context,
    ytdlPreferences: YtdlPreferences,
    subtitlesPreferences: SubtitlesPreferences,
  ) {
    val nativeLibDir = context.applicationInfo.nativeLibraryDir
    val ytdlBinaryPath = File(nativeLibDir, "libytdl.so").absolutePath
    val ytdlDir = getYtdlDir(context).absolutePath
    val ytDlpScriptPath = File(ytdlDir, "yt-dlp").absolutePath
    val pythonPath = File(nativeLibDir, "libpython.so").absolutePath

    // Set environment variables for the subprocesses started by libmpv
    try {
      Os.setenv("YTDL_PYTHON", pythonPath, true)
      Os.setenv("YTDL_SCRIPT", ytDlpScriptPath, true)
      Os.setenv("PYTHONHOME", ytdlDir, true)
      // Include both the zip and the directory itself in PYTHONPATH
      // Also include nativeLibDir for potential .so modules
      Os.setenv("PYTHONPATH", "$ytdlDir/python313.zip:$ytdlDir:$nativeLibDir", true)
      Os.setenv("SSL_CERT_FILE", File(context.filesDir, "cacert.pem").absolutePath, true)

      // Add nativeLibDir to PATH so scripts can find our bridge if they search PATH
      val currentPath = runCatching { Os.getenv("PATH") }.getOrNull()
      val newPath = if (currentPath.isNullOrBlank()) nativeLibDir else "$nativeLibDir:$currentPath"
      Os.setenv("PATH", newPath, true)

      // Set LD_LIBRARY_PATH for the subprocess to find libpython.so's dependencies
      val currentLd = runCatching { Os.getenv("LD_LIBRARY_PATH") }.getOrNull()
      val newLd = if (currentLd.isNullOrBlank()) nativeLibDir else "$nativeLibDir:$currentLd"
      Os.setenv("LD_LIBRARY_PATH", newLd, true)

      Log.d(TAG, "Environment variables set for ytdl bridge")
    } catch (e: Exception) {
      Log.e(TAG, "Failed to set environment variables", e)
    }

    // Check if yt-dlp actually exists. If not, log a warning.
    val ytDlpFile = File(ytdlDir, "yt-dlp")
    if (!ytDlpFile.exists()) {
      Log.w(TAG, "yt-dlp not found in ${ytDlpFile.absolutePath}. Subprocess will fail until installed.")
    }

    val settings = YtdlpOptionSettings.fromPreferences(ytdlPreferences, subtitlesPreferences)
    val resolvedOptions = YtdlpOptionsBuilder.build(settings)
    val ua = ytdlPreferences.customUserAgent.get().ifBlank { YtdlpOptionsBuilder.DEFAULT_USER_AGENT }
    // Keep mpv's delay-loaded all-format path enabled for every audio preference. Disabling it for
    // the default Auto mode was a post-v1.4.1 regression: split video/audio URLs then depended on a
    // single eagerly selected result and some supported sites failed before mpv could choose tracks.
    val allFormats = "yes"

    // Create script-opts/ytdl_hook.conf to ensure the script picks up our bridge
    // This is the most reliable way to override ytdl_hook options
    try {
      val scriptOptsDir = File(context.filesDir, "script-opts")
      if (!scriptOptsDir.exists()) scriptOptsDir.mkdirs()
      val ytdlConf = File(scriptOptsDir, "ytdl_hook.conf")
      val confContent =
        """
        ytdl_path=$ytdlBinaryPath
        all_formats=$allFormats
        exclude=$DIRECT_MEDIA_EXCLUDE
        """.trimIndent()
      ytdlConf.writeText(confContent)
      Log.d(TAG, "Created ytdl_hook.conf at ${ytdlConf.absolutePath}")
    } catch (e: Exception) {
      Log.e(TAG, "Failed to create ytdl_hook.conf", e)
    }

    // Apply options to MPV core
    PlaybackSession.setOptionString("ytdl", "yes")
    PlaybackSession.setOptionString("ytdl-path", ytdlBinaryPath)

    // Use script-opts-append for runtime flexibility
    PlaybackSession.setOptionString("script-opts-append", "ytdl_hook-path=$ytdlBinaryPath")
    PlaybackSession.setOptionString("script-opts-append", "ytdl_hook-ytdl_path=$ytdlBinaryPath")
    PlaybackSession.setOptionString("script-opts-append", "ytdl_hook-all_formats=$allFormats")
    // Skip yt-dlp for direct media/manifest URLs (.m3u8/.mpd/.mp4/.ts/...). Without this,
    // ytdl_hook intercepts every http(s) URL and routes it through yt-dlp's generic
    // extractor, which chokes on tokenized HLS/CDN links — so mpv never falls back to
    // ffmpeg's native HLS demuxer and playback fails (while MX Player/VLC play it fine).
    PlaybackSession.setOptionString("script-opts-append", "ytdl_hook-exclude=$DIRECT_MEDIA_EXCLUDE")

    // Always derive this from typed preferences so newly added format controls cannot
    // be shadowed by an older cached generated string.
    val ytdlFormat = resolvedOptions.format
    if (ytdlFormat.isNotBlank()) {
      PlaybackSession.setOptionString("ytdl-format", ytdlFormat)
    }

    // Global User-Agent to avoid blocks at the network level
    PlaybackSession.setOptionString("user-agent", ua)

    Log.d(TAG, "Setting ytdl-format to: $ytdlFormat")
    Log.d(TAG, "Setting ytdl-raw-options to: ${resolvedOptions.rawOptions}")
    PlaybackSession.setOptionString("ytdl-raw-options", resolvedOptions.rawOptions)
    PlaybackSession.setOptionString("script-opts-append", "ytdl_hook-user_agent=\"$ua\"")

    Log.d(TAG, "MPV ytdl options set. Binary: $ytdlBinaryPath")
  }

  suspend fun downloadYtdlp(
    context: Context,
    channel: YtdlpChannel = YtdlpChannel.STABLE,
    onProgress: ((progressPercent: Float, statusText: String) -> Unit)? = null,
    onLog: (String) -> Unit = {},
  ): Boolean =
    withContext(Dispatchers.IO) {
      copyAssets(context)

      val ytdlDir = getYtdlDir(context)
      val tempFile = File(ytdlDir, "yt-dlp.tmp")
      val targetFile = File(ytdlDir, "yt-dlp")

      onLog("Fetching ${channel.displayName} build from ${channel.downloadUrl}...\n")
      onProgress?.invoke(0f, "Connecting to GitHub releases...")

      try {
        val request =
          Request.Builder()
            .url(channel.downloadUrl)
            .header(
              "User-Agent",
              "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
            ).header("Accept", "*/*")
            .build()

        val response = httpClient.newCall(request).execute()
        if (!response.isSuccessful) {
          val errorMsg = "HTTP ${response.code} ${response.message}"
          onLog("Download failed: $errorMsg\n")
          Log.e(TAG, "Download failed: $errorMsg")
          return@withContext false
        }

        val body =
          response.body ?: run {
            onLog("Download failed: empty response body\n")
            return@withContext false
          }

        val contentLength = body.contentLength()
        val inputStream = body.byteStream()

        if (tempFile.exists()) tempFile.delete()

        FileOutputStream(tempFile).use { outputStream ->
          val buffer = ByteArray(32 * 1024)
          var bytesRead: Int
          var totalRead: Long = 0
          var lastReportTime = 0L

          while (inputStream.read(buffer).also { bytesRead = it } != -1) {
            outputStream.write(buffer, 0, bytesRead)
            totalRead += bytesRead

            val now = System.currentTimeMillis()
            if (now - lastReportTime >= 200 || (contentLength > 0 && totalRead == contentLength)) {
              lastReportTime = now
              val percent =
                if (contentLength > 0) {
                  (totalRead.toFloat() / contentLength.toFloat()) * 100f
                } else {
                  -1f
                }
              val mbRead = totalRead / (1024f * 1024f)
              val status =
                if (contentLength > 0) {
                  val mbTotal = contentLength / (1024f * 1024f)
                  String.format(
                    java.util.Locale.US,
                    "Downloading: %.1f MB / %.1f MB (%.0f%%)",
                    mbRead,
                    mbTotal,
                    percent,
                  )
                } else {
                  String.format(java.util.Locale.US, "Downloading: %.1f MB", mbRead)
                }
              onProgress?.invoke(percent, status)
            }
          }
          outputStream.flush()
        }

        // Validate downloaded payload size (yt-dlp is > 1MB)
        if (tempFile.length() < 1024 * 1024) {
          val sizeErr = "Downloaded file too small (${tempFile.length()} bytes), download aborted."
          onLog("$sizeErr\n")
          tempFile.delete()
          return@withContext false
        }

        // Atomic replacement
        if (targetFile.exists()) {
          targetFile.delete()
        }
        if (!tempFile.renameTo(targetFile)) {
          tempFile.copyTo(targetFile, overwrite = true)
          tempFile.delete()
        }

        try {
          targetFile.setReadable(true, false)
          targetFile.setWritable(true, true)
        } catch (_: Exception) {}

        onLog("Validating yt-dlp ${channel.displayName} installation...\n")
        onProgress?.invoke(100f, "Verifying engine...")

        val version = getInstalledVersion(context)
        if (version != null) {
          onLog("yt-dlp ${channel.displayName} installed successfully! Version: $version\n")
        } else {
          onLog("yt-dlp ${channel.displayName} engine installed successfully.\n")
        }

        true
      } catch (e: Exception) {
        onLog("Installation error: ${e.message}\n")
        Log.e(TAG, "Failed to download yt-dlp", e)
        if (tempFile.exists()) tempFile.delete()
        false
      }
    }

  suspend fun getInstalledVersion(context: Context): String? =
    withContext(Dispatchers.IO) {
      try {
        val ytdlDir = getYtdlDir(context)
        val ytDlp = File(ytdlDir, "yt-dlp")
        if (!ytDlp.exists()) return@withContext null

        val pythonBinary = getExecutablePath(context)
        val command = listOf(pythonBinary, ytDlp.absolutePath, "--version")

        val processBuilder =
          ProcessBuilder(command)
            .directory(ytdlDir)
            .redirectErrorStream(true)

        val env = processBuilder.environment()
        val nativeLibDir = context.applicationInfo.nativeLibraryDir
        env.remove("YTDL_SCRIPT")
        env["YTDL_PYTHON"] = File(nativeLibDir, "libpython.so").absolutePath
        env["PYTHONHOME"] = ytdlDir.absolutePath
        env["PYTHONPATH"] = "${ytdlDir.absolutePath}/python313.zip"
        env["SSL_CERT_FILE"] = File(context.filesDir, "cacert.pem").absolutePath
        env["LD_LIBRARY_PATH"] = nativeLibDir

        val process = processBuilder.start()
        val reader = BufferedReader(InputStreamReader(process.inputStream))
        val output = reader.readLine()?.trim()
        val exited = process.waitFor(5, TimeUnit.SECONDS)
        if (exited && process.exitValue() == 0 && !output.isNullOrBlank()) {
          output
        } else {
          null
        }
      } catch (e: Exception) {
        Log.e(TAG, "Failed to inspect yt-dlp version", e)
        null
      }
    }

  suspend fun runInstall(
    context: Context,
    onProgress: ((progressPercent: Float, statusText: String) -> Unit)? = null,
    onLog: (String) -> Unit = {},
  ): Boolean = downloadYtdlp(context, YtdlpChannel.STABLE, onProgress, onLog)

  suspend fun runUpdate(
    context: Context,
    onProgress: ((progressPercent: Float, statusText: String) -> Unit)? = null,
    onLog: (String) -> Unit = {},
  ): Boolean = downloadYtdlp(context, YtdlpChannel.STABLE, onProgress, onLog)

  suspend fun runUpdateToNightly(
    context: Context,
    onProgress: ((progressPercent: Float, statusText: String) -> Unit)? = null,
    onLog: (String) -> Unit = {},
  ): Boolean = downloadYtdlp(context, YtdlpChannel.NIGHTLY, onProgress, onLog)
}

