/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components.sheets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.presentation.components.PlayerSheet
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.VideoAspect
import app.gyrolet.mpvrx.ui.theme.spacing

data class AspectRatio(
  val label: String,
  val ratio: Double,
  val isCustom: Boolean = false,
)

@Composable
fun AspectRatioSheet(
  activeAspect: VideoAspect,
  currentRatio: Double?,
  customRatios: List<AspectRatio>,
  onSelectAspect: (VideoAspect) -> Unit,
  onSelectCustomRatio: (Double) -> Unit,
  onAddCustomRatio: (String, Double) -> Unit,
  onDeleteCustomRatio: (AspectRatio) -> Unit,
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var showCustomInput by remember { mutableStateOf(activeAspect == VideoAspect.Custom) }

  PlayerSheet(onDismissRequest) {
    Column(
      modifier =
        modifier
          .verticalScroll(rememberScrollState())
          .padding(vertical = MaterialTheme.spacing.medium),
    ) {
      Text(
        text = stringResource(R.string.ui_aspect_ratio),
        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
        modifier =
          Modifier
            .padding(horizontal = MaterialTheme.spacing.medium)
            .padding(bottom = MaterialTheme.spacing.small),
      )

      val allAspectModes =
        listOf(
          VideoAspect.Original,
          VideoAspect.Fit,
          VideoAspect.Crop,
          VideoAspect.StretchVertical,
          VideoAspect.StretchHorizontal,
          VideoAspect.Ratio16_9,
          VideoAspect.Ratio4_3,
          VideoAspect.Cinemascope2_39,
          VideoAspect.Imax1_90,
          VideoAspect.Imax1_43,
          VideoAspect.Custom,
        )

      Column(modifier = Modifier.fillMaxWidth()) {
        allAspectModes.forEach { aspect ->
          val isSelected = aspect == activeAspect

          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .clickable {
                  if (aspect == VideoAspect.Custom) {
                    showCustomInput = true
                    onSelectAspect(VideoAspect.Custom)
                  } else {
                    showCustomInput = false
                    onSelectAspect(aspect)
                    onDismissRequest()
                  }
                }.padding(horizontal = MaterialTheme.spacing.medium, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            RadioButton(
              selected = isSelected,
              onClick = null,
              colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary),
            )
            Spacer(modifier = Modifier.width(16.dp))
            Text(
              text = stringResource(aspect.titleRes),
              style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
              ),
              color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
          }
        }
      }

      AnimatedVisibility(visible = showCustomInput || activeAspect == VideoAspect.Custom) {
        Column(modifier = Modifier.padding(top = MaterialTheme.spacing.small)) {
          if (customRatios.isNotEmpty()) {
            Text(
              text = stringResource(R.string.pref_gesture_double_tap_custom),
              style = MaterialTheme.typography.titleSmall,
              modifier =
                Modifier
                  .padding(horizontal = MaterialTheme.spacing.medium)
                  .padding(top = MaterialTheme.spacing.small),
            )

            LazyRow(
              modifier = Modifier.padding(horizontal = MaterialTheme.spacing.medium, vertical = 4.dp),
              horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
            ) {
              items(customRatios, key = { it.label }) { custom ->
                val isCustomSelected = currentRatio?.let { kotlin.math.abs(it - custom.ratio) < 0.01 } ?: false
                InputChip(
                  selected = isCustomSelected,
                  onClick = {
                    onSelectCustomRatio(custom.ratio)
                    onDismissRequest()
                  },
                  label = { Text(custom.label) },
                  leadingIcon = null,
                  trailingIcon = {
                    Icon(
                      Icons.RoundedFilled.Close,
                      null,
                      modifier = Modifier.clickable { onDeleteCustomRatio(custom) },
                    )
                  },
                  modifier = Modifier.animateItem(),
                )
              }
            }
          }

          AddCustomRatioRow(
            onAdd = { label, ratio ->
              onAddCustomRatio(label, ratio)
              onDismissRequest()
            },
            modifier = Modifier.padding(top = MaterialTheme.spacing.small),
          )
        }
      }
    }
  }
}

@Composable
private fun AddCustomRatioRow(
  onAdd: (String, Double) -> Unit,
  modifier: Modifier = Modifier,
) {
  var ratioInputText by remember { mutableStateOf("") }
  var errorMessage by remember { mutableStateOf<String?>(null) }
  val keyboardController = LocalSoftwareKeyboardController.current

  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .padding(horizontal = MaterialTheme.spacing.medium),
  ) {
    Text(
      text = "Enter Custom Ratio (e.g. 1.85, 2.39, 16:9)",
      style = MaterialTheme.typography.titleSmall,
      modifier = Modifier.padding(bottom = MaterialTheme.spacing.small),
    )

    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
      modifier = Modifier.fillMaxWidth(),
    ) {
      OutlinedTextField(
        value = ratioInputText,
        onValueChange = {
          ratioInputText = it
          errorMessage = null
        },
        label = { Text("Aspect Ratio") },
        isError = errorMessage != null,
        keyboardOptions =
          KeyboardOptions(
            keyboardType = KeyboardType.Ascii,
            imeAction = ImeAction.Done,
          ),
        keyboardActions =
          KeyboardActions(
            onDone = {
              val validRatio = parseAndValidateAspectRatio(ratioInputText)
              if (validRatio != null) {
                onAdd(ratioInputText.trim(), validRatio)
                ratioInputText = ""
                keyboardController?.hide()
              } else {
                errorMessage = "Invalid aspect ratio (e.g. 1.85 or 16:9)"
              }
            },
          ),
        modifier = Modifier.weight(1f),
        singleLine = true,
      )

      FilledTonalIconButton(
        onClick = {
          val validRatio = parseAndValidateAspectRatio(ratioInputText)
          if (validRatio != null) {
            onAdd(ratioInputText.trim(), validRatio)
            ratioInputText = ""
            keyboardController?.hide()
          } else {
            errorMessage = "Invalid aspect ratio (e.g. 1.85 or 16:9)"
          }
        },
      ) {
        Icon(
          Icons.RoundedFilled.Add,
          contentDescription = stringResource(R.string.ui_add),
        )
      }
    }

    errorMessage?.let { msg ->
      Text(
        text = msg,
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(start = MaterialTheme.spacing.small, top = 4.dp),
      )
    }
  }
}

fun parseAndValidateAspectRatio(input: String): Double? {
  val trimmed = input.trim()
  if (trimmed.isBlank()) return null
  if (trimmed.contains(":")) {
    val parts = trimmed.split(":", limit = 2)
    val w = parts[0].trim().toDoubleOrNull() ?: return null
    val h = parts[1].trim().toDoubleOrNull() ?: return null
    if (w <= 0.0 || h <= 0.0) return null
    val ratio = w / h
    return if (ratio in 0.1..10.0) ratio else null
  }
  val num = trimmed.toDoubleOrNull() ?: return null
  if (num <= 0.1 || num >= 10.0) return null
  return num
}
