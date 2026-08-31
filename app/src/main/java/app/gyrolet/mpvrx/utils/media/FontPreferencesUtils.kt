/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.utils.media

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.util.Log
import com.github.k1rakishou.fsaf.FileManager
import com.yubyf.truetypeparser.TTFFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** Copies font files from the selected directory to the app's internal storage. */
@SuppressLint("UseKtx")
fun copyFontsFromDirectory(
  context: Context,
  fileManager: FileManager,
  uriString: String,
): Int {
  return runCatching {
    val destinationPath = context.filesDir.path + "/fonts"
    val destinationDir = fileManager.fromPath(destinationPath)
    var copiedCount = 0

    if (!fileManager.exists(destinationDir)) {
      File(destinationPath).mkdirs()
    }

    val sourceDir = fileManager.fromUri(Uri.parse(uriString))
    if (sourceDir != null && fileManager.exists(sourceDir)) {
      fileManager.listFiles(sourceDir).forEach { file ->
        if (fileManager.isFile(file)) {
          val fileName = fileManager.getName(file)
          if (fileName.lowercase(Locale.ROOT).matches(".*\\.(ttf|otf|ttc)$".toRegex())) {
            val inputStream = fileManager.getInputStream(file) ?: return@forEach
            val outputFile = File(destinationPath, fileName)
            outputFile.outputStream().use { outputStream ->
              inputStream.use { it.copyTo(outputStream) }
            }
            copiedCount++
          }
        }
      }
    }
    copiedCount
  }.onFailure { e ->
    Log.e("SubtitlesPreferences", "Error copying fonts", e)
  }.getOrDefault(0)
}

// getSimplifiedPathFromUri is defined in AdvancedPreferencesScreen.kt within this package.

/** Ensures bundled app fonts are exported to the internal fonts directory for mpv & subtitles. */
fun ensureBundledAppFontsExported(context: Context) {
  val destinationDir = File(context.filesDir, "fonts")
  if (!destinationDir.exists()) {
    destinationDir.mkdirs()
  }
  val fontMap =
    mapOf(
      "Poppins-Regular.ttf" to app.gyrolet.mpvrx.R.font.font_poppins_regular,
      "Poppins-Bold.ttf" to app.gyrolet.mpvrx.R.font.font_poppins_bold,
      "Inter-Regular.ttf" to app.gyrolet.mpvrx.R.font.font_inter,
      "RobotoFlex-Regular.ttf" to app.gyrolet.mpvrx.R.font.roboto_flex,
      "NunitoSans-Regular.ttf" to app.gyrolet.mpvrx.R.font.font_nunito_sans,
      "PlusJakartaSans-Regular.ttf" to app.gyrolet.mpvrx.R.font.font_plus_jakarta_sans,
      "GoogleSansRounded-Regular.ttf" to app.gyrolet.mpvrx.R.font.gflex_variable,
    )
  for ((filename, resId) in fontMap) {
    val targetFile = File(destinationDir, filename)
    if (!targetFile.exists() || targetFile.length() == 0L) {
      runCatching {
        context.resources.openRawResource(resId).use { input ->
          targetFile.outputStream().use { output ->
            input.copyTo(output)
          }
        }
      }
    }
  }
}

/** Imports a custom font file (.ttf / .otf) from Uri into internal fonts storage. */
suspend fun importCustomFontFile(
  context: Context,
  uri: Uri,
): CustomFontEntry? =
  withContext(Dispatchers.IO) {
    runCatching {
      val destinationDir = File(context.filesDir, "fonts")
      if (!destinationDir.exists()) destinationDir.mkdirs()

      val contentResolver = context.contentResolver
      var displayName = "custom_font_${System.currentTimeMillis()}.ttf"
      contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
          val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
          if (nameIndex != -1) {
            val name = cursor.getString(nameIndex)
            if (!name.isNullOrBlank()) displayName = name
          }
        }
      }
      if (!displayName.lowercase(Locale.ROOT).matches(".*\\.(ttf|otf|ttc)$".toRegex())) {
        displayName = "$displayName.ttf"
      }

      val outputFile = File(destinationDir, displayName)
      contentResolver.openInputStream(uri)?.use { input ->
        outputFile.outputStream().use { output ->
          input.copyTo(output)
        }
      }

      val familyName =
        runCatching {
          outputFile.inputStream().use { input ->
            TTFFile.open(input).families.values.firstOrNull()
          }
        }.getOrNull() ?: displayName.substringBeforeLast('.')

      CustomFontEntry(familyName = familyName, file = outputFile)
    }.getOrNull()
  }

/** Represents a custom font discovered in the app's internal fonts directory. */
data class CustomFontEntry(
  val familyName: String,
  val file: File,
)

/**
 * Loads custom fonts (family name + file) from the app's internal fonts directory for previews.
 * Returns one entry per family name (first match kept if duplicates exist).
 */
suspend fun loadCustomFontEntries(context: Context): List<CustomFontEntry> =
  withContext(Dispatchers.IO) {
    ensureBundledAppFontsExported(context)
    val fontsDir = File(context.filesDir, "fonts")
    if (!fontsDir.exists()) return@withContext emptyList()

    val fontFiles =
      fontsDir
        .listFiles()
        ?.filter { it.isFile && it.name.lowercase(Locale.ROOT).matches(".*\\.(ttf|otf|ttc)$".toRegex()) }
        .orEmpty()

    val entries = mutableListOf<CustomFontEntry>()
    val seenFamilies = mutableSetOf<String>()

    for (fontFile in fontFiles) {
      val familyName =
        runCatching {
          fontFile.inputStream().use { input ->
            TTFFile
              .open(input)
              .families
              .values
              .firstOrNull()
          }
        }.getOrNull()

      if (!familyName.isNullOrBlank() && seenFamilies.add(familyName)) {
        entries += CustomFontEntry(familyName, fontFile)
      }
    }

    entries.sortedBy { it.familyName }
  }
