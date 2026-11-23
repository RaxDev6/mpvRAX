/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components.sheets

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.player.TrackNode
import app.gyrolet.mpvrx.ui.theme.spacing
<<<<<<< HEAD

=======
import app.gyrolet.mpvrx.ui.theme.AppMotion
import app.gyrolet.mpvrx.ui.liquidglass.LocalPlayerGlassSurfaceActive
import app.gyrolet.mpvrx.ui.liquidglass.playerGlassContainerColor

/**
 * Shared Material 3 Expressive state colors for player selection sheets.
 * No background panel behind whole option groups; each selectable row owns its surface.
 * A frosted sheet keeps its existing transparency without stacking another blur layer.
 */
@Composable
internal fun playerSheetSelectionColor(
  selected: Boolean,
  frosted: Boolean = LocalPlayerGlassSurfaceActive.current,
): Color {
  val colors = MaterialTheme.colorScheme
  val color = when {
    selected -> colors.secondaryContainer
    frosted -> colors.surfaceContainerLow
    else -> colors.surfaceContainerHigh
  }
  return playerGlassContainerColor(color, selected = selected, frosted = frosted)
}

/** Every player option gets its own animated Material 3 state surface. */
@Composable
internal fun animatedPlayerSheetSelectionColorState(
  selected: Boolean,
  frosted: Boolean = LocalPlayerGlassSurfaceActive.current,
  label: String = "playerOptionSelection",
  pressed: Boolean = false,
  enabled: Boolean = true,
): State<Color> {
  val reduceMotion = AppMotion.playerReducedMotion()
  val baseColor = playerSheetSelectionColor(selected, frosted)
  return animateColorAsState(
    targetValue = if (pressed && enabled) {
      androidx.compose.ui.graphics.lerp(baseColor, MaterialTheme.colorScheme.primary, 0.10f)
    } else {
      baseColor
    },
    animationSpec = if (reduceMotion) snap() else AppMotion.Effect.Color,
    label = label,
  )
}

@Composable
internal fun animatedPlayerSheetSelectionColor(
  selected: Boolean,
  frosted: Boolean = LocalPlayerGlassSurfaceActive.current,
  label: String = "playerOptionSelection",
  pressed: Boolean = false,
  enabled: Boolean = true,
): Color = animatedPlayerSheetSelectionColorState(selected, frosted, label, pressed, enabled).value

/**
 * Draws the animated selection background directly in the draw phase,
 * avoiding recomposition of children during selection color animations.
 */
@Composable
internal fun Modifier.animatedPlayerSheetBackground(
  selected: Boolean,
  shape: Shape = MaterialTheme.shapes.medium,
  frosted: Boolean = LocalPlayerGlassSurfaceActive.current,
  label: String = "playerOptionSelection",
): Modifier {
  val colorState = animatedPlayerSheetSelectionColorState(selected, frosted, label)
  return this
    .clip(shape)
    .drawBehind {
      drawRect(colorState.value)
    }
}

data class TrackBadge(
  val text: String,
  val emphasized: Boolean = false,
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TrackBadgeFlow(
  badges: List<TrackBadge>,
  selected: Boolean,
  modifier: Modifier = Modifier,
) {
  if (badges.isEmpty()) return
  FlowRow(
    modifier = modifier,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    badges.forEach { badge ->
      val containerColor =
        when {
          badge.emphasized -> MaterialTheme.colorScheme.primary
          selected -> MaterialTheme.colorScheme.primaryContainer
          else -> MaterialTheme.colorScheme.surfaceContainerHighest
        }
      val contentColor =
        when {
          badge.emphasized -> MaterialTheme.colorScheme.onPrimary
          selected -> MaterialTheme.colorScheme.onPrimaryContainer
          else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
      Surface(
        shape = MaterialTheme.shapes.small,
        color = containerColor,
        contentColor = contentColor,
      ) {
        Text(
          text = badge.text,
          style = MaterialTheme.typography.labelSmallEmphasized,
          modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
>>>>>>> 08462e111 (fix(ui): restore player glass panels and stabilize dialog actions)
@Composable
fun AddTrackRow(
  title: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  actions: @Composable RowScope.() -> Unit = {},
) {
  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .clickable(onClick = onClick)
        .height(56.dp)
        .padding(horizontal = MaterialTheme.spacing.medium),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller),
  ) {
    Icon(
      Icons.RoundedFilled.Add,
      contentDescription = null,
      modifier = Modifier.size(24.dp),
    )
    Text(
      text = title,
      style = MaterialTheme.typography.bodyLarge,
      modifier = Modifier.weight(1f),
    )
    Row(
      horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      actions()
    }
  }
}

@Composable
fun getTrackTitle(track: TrackNode): String {
  val title = track.effectiveTitle
  val lang = track.effectiveLang
  val hasTitle = !title.isNullOrBlank()
  val hasLang = !lang.isNullOrBlank()

  if (track.isSubtitle && track.external == true && !hasTitle && !hasLang && track.externalFilename != null) {
    val decoded = Uri.decode(track.externalFilename)
    val fileName = decoded.substringAfterLast("/")
    return stringResource(R.string.player_sheets_track_title_wo_lang, track.id, fileName)
  }

  return when {
    hasTitle && hasLang ->
      stringResource(
        R.string.player_sheets_track_title_w_lang,
        track.id,
        title,
        lang,
      )
    hasTitle -> stringResource(R.string.player_sheets_track_title_wo_lang, track.id, title)
    hasLang -> stringResource(R.string.player_sheets_track_lang_wo_title, track.id, lang)
    !track.codecDesc.isNullOrBlank() -> stringResource(R.string.player_sheets_track_title_wo_lang, track.id, track.codecDesc)
    track.isSubtitle -> stringResource(R.string.player_sheets_chapter_title_substitute_subtitle, track.id)
    track.isAudio -> stringResource(R.string.player_sheets_chapter_title_substitute_audio, track.id)
    else -> ""
  }
}
