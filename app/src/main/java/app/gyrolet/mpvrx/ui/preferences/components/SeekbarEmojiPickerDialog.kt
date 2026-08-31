/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.preferences.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import app.gyrolet.mpvrx.ui.icons.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.controls.components.drawSeekbarThumb
import java.text.BreakIterator

private val POPULAR_EMOJIS =
  listOf(
    // Sports
    "🏀", "⚽", "🏈", "🎾", "🏐", "🎯", "🎳",
    // Entertainment & Media
    "🎮", "🕹️", "🎵", "🎶", "🎧", "🎸", "🍿",
    // Energy, Fire, Stars
    "🔥", "⭐", "🌟", "✨", "💫", "⚡", "🚀",
    // Reactions & Faces
    "❤️", "💖", "😎", "😂", "🥳", "🐱", "🐶",
    // Food & Travel
    "🍕", "🍔", "🚗", "🏎️", "✈️", "🛸", "💎",
  )

fun extractFirstEmojiOrGrapheme(input: String): String {
  val trimmed = input.trim()
  if (trimmed.isEmpty()) return ""
  val iterator = BreakIterator.getCharacterInstance()
  iterator.setText(trimmed)
  val firstEnd = iterator.next()
  if (firstEnd != BreakIterator.DONE && firstEnd > 0) {
    return trimmed.substring(0, firstEnd)
  }
  return trimmed.take(1)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SeekbarEmojiPickerDialog(
  currentEmoji: String,
  onEmojiSelected: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  var selectedEmoji by remember { mutableStateOf(currentEmoji.ifBlank { "🏀" }) }
  var textInputValue by remember { mutableStateOf(currentEmoji.ifBlank { "🏀" }) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Box(
          modifier =
            Modifier
              .size(36.dp)
              .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = selectedEmoji.ifBlank { "🏀" },
            fontSize = 18.sp,
          )
        }
        Text(
          text = stringResource(R.string.pref_seekbar_custom_emoji_dialog_title),
          style = MaterialTheme.typography.titleLarge,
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
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Text(
          text = stringResource(R.string.pref_seekbar_dot_emoji_summary),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // ── Real-time Seekbar Track Preview Card ─────────────────────────
        Card(
          colors =
            CardDefaults.cardColors(
              containerColor = Color(0xFF16161A),
            ),
          shape = RoundedCornerShape(14.dp),
          border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = stringResource(R.string.pref_seekbar_custom_emoji_preview),
              style = MaterialTheme.typography.labelMedium,
              color = Color.White.copy(alpha = 0.7f),
            )

            val primaryColor = MaterialTheme.colorScheme.primary
            val previewEmoji = selectedEmoji.ifBlank { "🏀" }

            Canvas(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .height(32.dp),
            ) {
              val width = size.width
              val centerY = size.height / 2f
              val playedPx = width * 0.46f
              val strokeWidthPx = 3.2.dp.toPx()
              val thumbRadius = 7.5.dp.toPx()

              // Unplayed line
              drawLine(
                color = Color.White.copy(alpha = 0.28f),
                start = Offset(playedPx, centerY),
                end = Offset(width, centerY),
                strokeWidth = strokeWidthPx,
                cap = StrokeCap.Round,
              )

              // Played line
              drawLine(
                color = primaryColor,
                start = Offset(0f, centerY),
                end = Offset(playedPx, centerY),
                strokeWidth = strokeWidthPx,
                cap = StrokeCap.Round,
              )

              // Emoji Thumb
              drawSeekbarThumb(
                center = Offset(playedPx, centerY),
                radius = thumbRadius,
                color = primaryColor,
                useEmoji = true,
                emoji = previewEmoji,
              )
            }
          }
        }

        // ── Direct Keyboard Input / Paste Field ───────────────────────────
        OutlinedTextField(
          value = textInputValue,
          onValueChange = { input ->
            textInputValue = input
            val extracted = extractFirstEmojiOrGrapheme(input)
            if (extracted.isNotEmpty()) {
              selectedEmoji = extracted
            }
          },
          label = { Text(stringResource(R.string.pref_seekbar_custom_emoji_input_hint)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
          keyboardActions =
            KeyboardActions(
              onDone = {
                val extracted = extractFirstEmojiOrGrapheme(textInputValue)
                if (extracted.isNotEmpty()) {
                  selectedEmoji = extracted
                }
              },
            ),
          trailingIcon = {
            if (textInputValue.isNotBlank()) {
              IconButton(onClick = {
                textInputValue = ""
              }) {
                Icon(
                  Icons.RoundedFilled.Clear,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          },
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        // ── Popular Emojis Quick-Pick Grid ────────────────────────────────
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = stringResource(R.string.pref_seekbar_custom_emoji_popular),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
          )

          FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            POPULAR_EMOJIS.forEach { emoji ->
              val isSelected = selectedEmoji == emoji
              Box(
                modifier =
                  Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                      if (isSelected) MaterialTheme.colorScheme.primaryContainer
                      else MaterialTheme.colorScheme.surfaceContainerHighest,
                    )
                    .border(
                      width = if (isSelected) 2.dp else 1.dp,
                      color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                      shape = CircleShape,
                    )
                    .clickable {
                      selectedEmoji = emoji
                      textInputValue = emoji
                    },
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  text = emoji,
                  fontSize = 20.sp,
                )
              }
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(
        onClick = {
          val finalEmoji = extractFirstEmojiOrGrapheme(textInputValue).ifBlank {
            selectedEmoji.ifBlank { "🏀" }
          }
          onEmojiSelected(finalEmoji)
        },
      ) {
        Text(stringResource(R.string.generic_ok))
      }
    },
    dismissButton = {
      Row {
        TextButton(
          onClick = {
            selectedEmoji = "🏀"
            textInputValue = "🏀"
          },
        ) {
          Text(stringResource(R.string.generic_reset))
        }
        TextButton(onClick = onDismiss) {
          Text(stringResource(R.string.generic_cancel))
        }
      }
    },
    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    tonalElevation = 6.dp,
    shape = MaterialTheme.shapes.extraLarge,
  )
}
