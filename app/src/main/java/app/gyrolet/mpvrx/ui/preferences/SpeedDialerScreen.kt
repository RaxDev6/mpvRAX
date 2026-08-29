/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.preferences

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.preferences.PlayerPreferences
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.presentation.Screen
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.controls.components.sheets.formatSpeed
import app.gyrolet.mpvrx.ui.utils.LocalBackStack
import app.gyrolet.mpvrx.ui.utils.LocalShowSettingsBackArrow
import app.gyrolet.mpvrx.ui.utils.popSafely
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlin.math.abs
import kotlin.math.roundToInt

@Serializable
object SpeedDialerScreen : Screen {
  @OptIn(ExperimentalMaterial3Api::class)
  @Composable
  override fun Content() {
    val backstack = LocalBackStack.current
    val preferences = koinInject<PlayerPreferences>()
    val speedPresets by preferences.speedPresets.collectAsState()

    var showAddDialog by remember { mutableStateOf(false) }
    var showRestoreDialog by remember { mutableStateOf(false) }

    val lazyListState = rememberLazyListState()
    val settingsHighlight =
      rememberSettingsSearchHighlight(SpeedDialerScreen, lazyListState, MaterialTheme.colorScheme.primary)

    val NON_PRESET_ITEMS_BEFORE = 2 // Header + Action bar
    val reorderState =
      rememberReorderableLazyListState(lazyListState) { from, to ->
        val fromIdx = (from.index - NON_PRESET_ITEMS_BEFORE).coerceIn(0, speedPresets.lastIndex)
        val toIdx = (to.index - NON_PRESET_ITEMS_BEFORE).coerceIn(0, speedPresets.lastIndex)
        val list = speedPresets.toMutableList()
        val moved = list.removeAt(fromIdx)
        list.add(toIdx.coerceIn(0, list.size), moved)
        preferences.speedPresets.set(list)
      }

    Scaffold(
      topBar = {
        TopAppBar(
          title = {
            Text(
              modifier = Modifier.settingsSearchTarget(R.string.pref_speed_dialer_title),
              text = stringResource(R.string.pref_speed_dialer_title),
              style = MaterialTheme.typography.headlineSmall,
              fontWeight = FontWeight.ExtraBold,
              color = MaterialTheme.colorScheme.primary,
            )
          },
          navigationIcon = {
            if (LocalShowSettingsBackArrow.current) {
              IconButton(onClick = { backstack.popSafely() }) {
                Icon(
                  Icons.RoundedFilled.ArrowBack,
                  contentDescription = stringResource(R.string.back),
                  tint = MaterialTheme.colorScheme.secondary,
                )
              }
            }
          },
        )
      },
    ) { padding ->
      LazyColumn(
        state = lazyListState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = 32.dp),
        modifier =
          Modifier
            .fillMaxSize()
            .then(settingsHighlight),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        // Description Header
        item {
          Text(
            text = stringResource(R.string.pref_speed_dialer_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
          )
        }

        // Action Toolbar: Add Speed, Sort, Restore Defaults
        item {
          Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Button(
              onClick = { showAddDialog = true },
              modifier = Modifier.weight(1.2f),
            ) {
              Icon(
                Icons.RoundedFilled.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp).padding(end = 4.dp),
              )
              Text(stringResource(R.string.pref_speed_dialer_add_preset))
            }

            OutlinedButton(
              onClick = {
                val sorted = speedPresets.sorted()
                preferences.speedPresets.set(sorted)
              },
              modifier = Modifier.weight(1f),
            ) {
              Text(stringResource(R.string.pref_speed_dialer_sort_ascending))
            }

            OutlinedButton(
              onClick = { showRestoreDialog = true },
              modifier = Modifier.weight(1f),
            ) {
              Text(stringResource(R.string.generic_reset))
            }
          }
        }

        // Preset Items
        itemsIndexed(
          items = speedPresets,
          key = { _, speed -> speed },
        ) { index, speed ->
          ReorderableItem(reorderState, key = speed) { isDragging ->
            val elevation by animateFloatAsState(
              targetValue = if (isDragging) 8f else 0f,
              animationSpec = spring(stiffness = Spring.StiffnessMedium),
              label = "elevation",
            )

            Card(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .shadow(elevation.dp, RoundedCornerShape(16.dp)),
              shape = RoundedCornerShape(16.dp),
              colors =
                CardDefaults.cardColors(
                  containerColor =
                    if (isDragging) {
                      MaterialTheme.colorScheme.surfaceContainerHigh
                    } else {
                      MaterialTheme.colorScheme.surfaceContainerLow
                    },
                ),
            ) {
              Row(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                // Drag Handle
                Icon(
                  Icons.RoundedFilled.DragHandle,
                  contentDescription = stringResource(R.string.ui_drag_to_reorder),
                  modifier =
                    Modifier
                      .draggableHandle()
                      .padding(8.dp),
                  tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )

                // Speed Text
                Text(
                  text = formatSpeed(speed),
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.weight(1f).padding(start = 8.dp),
                )

                // Move Up
                IconButton(
                  onClick = {
                    if (index > 0) {
                      val list = speedPresets.toMutableList()
                      val item = list.removeAt(index)
                      list.add(index - 1, item)
                      preferences.speedPresets.set(list)
                    }
                  },
                  enabled = index > 0,
                ) {
                  Icon(
                    Icons.RoundedFilled.ExpandLess,
                    contentDescription = "Move Up",
                    tint =
                      if (index > 0) {
                        MaterialTheme.colorScheme.onSurface
                      } else {
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.38f)
                      },
                  )
                }

                // Move Down
                IconButton(
                  onClick = {
                    if (index < speedPresets.lastIndex) {
                      val list = speedPresets.toMutableList()
                      val item = list.removeAt(index)
                      list.add(index + 1, item)
                      preferences.speedPresets.set(list)
                    }
                  },
                  enabled = index < speedPresets.lastIndex,
                ) {
                  Icon(
                    Icons.RoundedFilled.ExpandMore,
                    contentDescription = "Move Down",
                    tint =
                      if (index < speedPresets.lastIndex) {
                        MaterialTheme.colorScheme.onSurface
                      } else {
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.38f)
                      },
                  )
                }

                // Remove Button
                IconButton(
                  onClick = {
                    val list = speedPresets.toMutableList()
                    list.removeAt(index)
                    preferences.speedPresets.set(list)
                  },
                ) {
                  Icon(
                    Icons.RoundedFilled.Delete,
                    contentDescription = stringResource(R.string.ui_remove),
                    tint = MaterialTheme.colorScheme.error,
                  )
                }
              }
            }
          }
        }
      }
    }

    // Add Speed Dialog
    if (showAddDialog) {
      var inputSpeedText by remember { mutableStateOf("") }
      var errorMessage by remember { mutableStateOf<String?>(null) }

      val onAddSpeed = {
        val trimmed = inputSpeedText.trim()
        val parsed = trimmed.toFloatOrNull()
        if (parsed == null) {
          errorMessage = "Please enter a valid speed value"
        } else if (parsed < PlayerPreferences.MIN_SPEED || parsed > PlayerPreferences.MAX_SPEED) {
          errorMessage = "Speed must be between ${PlayerPreferences.MIN_SPEED}× and ${PlayerPreferences.MAX_SPEED}×"
        } else {
          val rounded = ((parsed * 100).roundToInt() / 100f)
          if (speedPresets.any { abs(it - rounded) < 0.001f }) {
            errorMessage = "This speed preset already exists"
          } else {
            val list = speedPresets.toMutableList()
            list.add(rounded)
            preferences.speedPresets.set(list)
            showAddDialog = false
          }
        }
      }

      AlertDialog(
        onDismissRequest = { showAddDialog = false },
        title = { Text(stringResource(R.string.pref_speed_dialer_add_dialog_title)) },
        text = {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = stringResource(R.string.pref_speed_dialer_add_dialog_desc),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
              value = inputSpeedText,
              onValueChange = {
                inputSpeedText = it
                errorMessage = null
              },
              placeholder = { Text("e.g. 1.35, 16.0") },
              singleLine = true,
              isError = errorMessage != null,
              supportingText = errorMessage?.let { { Text(it, color = MaterialTheme.colorScheme.error) } },
              keyboardOptions =
                KeyboardOptions(
                  keyboardType = KeyboardType.Decimal,
                  imeAction = ImeAction.Done,
                ),
              keyboardActions = KeyboardActions(onDone = { onAddSpeed() }),
              modifier = Modifier.fillMaxWidth(),
              suffix = { Text("×") },
            )
          }
        },
        confirmButton = {
          TextButton(onClick = onAddSpeed) {
            Text(stringResource(R.string.ui_add))
          }
        },
        dismissButton = {
          TextButton(onClick = { showAddDialog = false }) {
            Text(stringResource(R.string.generic_cancel))
          }
        },
      )
    }

    // Restore Defaults Confirmation Dialog
    if (showRestoreDialog) {
      AlertDialog(
        onDismissRequest = { showRestoreDialog = false },
        title = { Text(stringResource(R.string.pref_speed_dialer_restore_defaults)) },
        text = {
          Text("Are you sure you want to restore the default speed presets (0.25× to 8.0×)?")
        },
        confirmButton = {
          TextButton(
            onClick = {
              preferences.speedPresets.set(PlayerPreferences.DEFAULT_SPEED_PRESETS)
              showRestoreDialog = false
            },
          ) {
            Text(stringResource(R.string.generic_reset))
          }
        },
        dismissButton = {
          TextButton(onClick = { showRestoreDialog = false }) {
            Text(stringResource(R.string.generic_cancel))
          }
        },
      )
    }
  }
}
