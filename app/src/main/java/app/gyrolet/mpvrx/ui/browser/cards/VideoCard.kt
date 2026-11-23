/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.browser.cards

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.gyrolet.mpvrx.R
import app.gyrolet.mpvrx.domain.media.model.Video
import app.gyrolet.mpvrx.domain.thumbnail.ThumbnailRepository
import app.gyrolet.mpvrx.preferences.AppearancePreferences
import app.gyrolet.mpvrx.preferences.BrowserPreferences
import app.gyrolet.mpvrx.preferences.preference.collectAsState
import app.gyrolet.mpvrx.ui.browser.components.VideoQualityBadge
import app.gyrolet.mpvrx.ui.icons.Icon
import app.gyrolet.mpvrx.ui.icons.Icons
import app.gyrolet.mpvrx.ui.theme.AppShapeScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import kotlin.math.roundToInt

@Immutable
data class VideoCardUiConfig(
  val unlimitedNameLines: Boolean,
  val showThumbnails: Boolean,
  val showSizeChip: Boolean,
  val showResolutionChip: Boolean,
  val showFramerateInResolution: Boolean,
  val showProgressBar: Boolean,
  val showDateChip: Boolean,
  val showUnplayedOldVideoLabel: Boolean,
  val unplayedOldVideoDays: Int,
  val showExtensionField: Boolean = true,
  val showDurationField: Boolean = true,
  val centerGridTitles: Boolean = false,
)

@Composable
fun VideoCard(
  video: Video,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  isRecentlyPlayed: Boolean = false,
  onLongClick: (() -> Unit)? = null,
  isSelected: Boolean = false,
  progressPercentage: Float? = null,
  isOldAndUnplayed: Boolean = false,
  isWatched: Boolean = false,
  onThumbClick: () -> Unit = {},
  isGridMode: Boolean = false,
  gridColumns: Int = 1,
  thumbnailWidthPx: Int? = null,
  thumbnailHeightPx: Int? = null,
  showSubtitleIndicator: Boolean = true,
  overrideShowSizeChip: Boolean? = null,
  overrideShowResolutionChip: Boolean? = null,
  useFolderNameStyle: Boolean = false,
  allowThumbnailGeneration: Boolean = true,
  allowThumbnailLoading: Boolean = true,
  uiConfig: VideoCardUiConfig? = null,
) {
  val appearancePreferences = koinInject<AppearancePreferences>()
  val browserPreferences = koinInject<BrowserPreferences>()

  val unlimitedNameLines by appearancePreferences.unlimitedNameLines.collectAsState()
  val showVideoThumbnails by browserPreferences.showVideoThumbnails.collectAsState()
  val showSizeChipPref by browserPreferences.showSizeChip.collectAsState()
  val showResolutionChipPref by browserPreferences.showResolutionChip.collectAsState()
  val showFramerateInResolutionConfig by browserPreferences.showFramerateInResolution.collectAsState()
  val showProgressBarConfig by browserPreferences.showProgressBar.collectAsState()
  val showDateChipConfig by browserPreferences.showDateChip.collectAsState()
  val showUnplayedOldVideoLabelConfig by appearancePreferences.showUnplayedOldVideoLabel.collectAsState()
  val unplayedOldVideoDaysConfig by appearancePreferences.unplayedOldVideoDays.collectAsState()
  val showExtensionField by browserPreferences.showExtensionField.collectAsState()
  val showDurationFieldConfig by browserPreferences.showDurationField.collectAsState()
  val centerGridTitles by browserPreferences.centerGridTitles.collectAsState()

  val resolvedUiConfig =
    uiConfig ?: remember(
      unlimitedNameLines,
      showVideoThumbnails,
      showSizeChipPref,
      showResolutionChipPref,
      showFramerateInResolutionConfig,
      showProgressBarConfig,
      showDateChipConfig,
      showUnplayedOldVideoLabelConfig,
      unplayedOldVideoDaysConfig,
      showExtensionField,
      showDurationFieldConfig,
      centerGridTitles,
    ) {
      VideoCardUiConfig(
        unlimitedNameLines = unlimitedNameLines,
        showThumbnails = showVideoThumbnails,
        showSizeChip = showSizeChipPref,
        showResolutionChip = showResolutionChipPref,
        showFramerateInResolution = showFramerateInResolutionConfig,
        showProgressBar = showProgressBarConfig,
        showDateChip = showDateChipConfig,
        showUnplayedOldVideoLabel = showUnplayedOldVideoLabelConfig,
        unplayedOldVideoDays = unplayedOldVideoDaysConfig,
        showExtensionField = showExtensionField,
        showDurationField = showDurationFieldConfig,
        centerGridTitles = centerGridTitles,
      )
    }
  val maxLines = if (resolvedUiConfig.unlimitedNameLines) Int.MAX_VALUE else 2

  val showThumbnails = resolvedUiConfig.showThumbnails
  val thumbnailQuality by browserPreferences.thumbnailQuality.collectAsState()
  val showFramerateInResolution = resolvedUiConfig.showFramerateInResolution
  val showProgressBar = resolvedUiConfig.showProgressBar
  val showDateChip = resolvedUiConfig.showDateChip
  val showUnplayedOldVideoLabel = resolvedUiConfig.showUnplayedOldVideoLabel
  val unplayedOldVideoDays = resolvedUiConfig.unplayedOldVideoDays
  val showDurationField = resolvedUiConfig.showDurationField
  val displayName =
    if (resolvedUiConfig.showExtensionField) {
      video.displayName
    } else if (video.isAudio && video.title.isNotBlank()) {
      video.title
    } else {
      app.gyrolet.mpvrx.utils.storage.FileTypeUtils.stripExtension(video.displayName)
    }

  val selectionInset = 2.dp
  val selectionContainerColor =
    if (isSelected) {
      MaterialTheme.colorScheme.tertiary.copy(alpha = 0.3f)
    } else {
      Color.Transparent
    }

  // Use override parameters if provided, otherwise use preferences
  val showSizeChip = overrideShowSizeChip ?: resolvedUiConfig.showSizeChip
  val showResolutionChip = overrideShowResolutionChip ?: resolvedUiConfig.showResolutionChip

  val cardShape = AppShapeScale.large

  Card(
    modifier =
      modifier
        .then(
          if (isGridMode) Modifier.fillMaxWidth() else Modifier.fillMaxWidth(),
        ).combinedClickable(
          onClick = onClick,
          onLongClick = onLongClick,
        ),
    shape = cardShape,
    colors = CardDefaults.cardColors(containerColor = Color.Transparent),
  ) {
    Box(modifier = Modifier.fillMaxWidth()) {
      if (isSelected) {
        Box(
          modifier =
            Modifier
              .matchParentSize()
              .padding(selectionInset)
              .clip(cardShape)
              .background(selectionContainerColor),
        )
      }

      if (isGridMode) {
        val centerGridTitles = resolvedUiConfig.centerGridTitles
        val horizontalAlignment =
          if (gridColumns == 1) {
            Alignment.Start
          } else {
            if (centerGridTitles) Alignment.CenterHorizontally else Alignment.Start
          }
        // GRID LAYOUT - Vertical arrangement
        Column(
          modifier =
            Modifier
              .fillMaxWidth()
              .padding(12.dp),
          horizontalAlignment = horizontalAlignment,
        ) {
          val thumbnailRepository = koinInject<ThumbnailRepository>()
          val aspect = if (video.isAudio) 1f else 16f / 9f
          // Screens that know their grid-cell dimensions pass them here. This is
          // essential for a one-column grid, whose full-width artwork used to be
          // rendered from a fixed 160 dp thumbnail.
          val defaultThumbWidthPx = with(LocalDensity.current) { 160.dp.roundToPx() }
          val resolvedThumbWidthPx = thumbnailWidthPx?.takeIf { it > 0 } ?: defaultThumbWidthPx
          val resolvedThumbHeightPx =
            thumbnailHeightPx?.takeIf { it > 0 }
              ?: (resolvedThumbWidthPx / aspect).roundToInt()

          val thumbnailKey =
            remember(
              video.id,
              video.dateModified,
              video.size,
              resolvedThumbWidthPx,
              resolvedThumbHeightPx,
              thumbnailQuality,
            ) {
              thumbnailRepository.thumbnailKey(video, resolvedThumbWidthPx, resolvedThumbHeightPx)
            }

          var thumbnail by remember(thumbnailKey) {
            mutableStateOf(
              thumbnailRepository.getThumbnailFromMemory(video, resolvedThumbWidthPx, resolvedThumbHeightPx),
            )
          }

          DisposableEffect(thumbnailKey, allowThumbnailLoading, showThumbnails) {
            val listener: (android.graphics.Bitmap) -> Unit = { bmp ->
              thumbnail = bmp
            }
            if (allowThumbnailLoading && showThumbnails) {
              thumbnailRepository.subscribeKey(thumbnailKey, listener)
            }
            onDispose {
              thumbnailRepository.unsubscribeKey(thumbnailKey, listener)
            }
          }

          LaunchedEffect(thumbnailKey, allowThumbnailGeneration, allowThumbnailLoading, showThumbnails) {
            if (allowThumbnailLoading && thumbnail == null && showThumbnails) {
              val bmp =
                withContext(Dispatchers.IO) {
                  if (allowThumbnailGeneration) {
                    thumbnailRepository.getThumbnail(video, resolvedThumbWidthPx, resolvedThumbHeightPx)
                  } else {
                    thumbnailRepository.getCachedThumbnail(video, resolvedThumbWidthPx, resolvedThumbHeightPx)
                  }
                }
              if (bmp != null) {
                thumbnail = bmp
              }
            }
          }

          val thumbnailBitmap = remember(thumbnail) { thumbnail?.asImageBitmap() }

          // Thumbnail
          Box(
            modifier =
              Modifier
                .fillMaxWidth()
                .aspectRatio(aspect)
                .clip(AppShapeScale.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .combinedClickable(
                  onClick = onThumbClick,
                  onLongClick = onLongClick,
                ),
            contentAlignment = Alignment.Center,
          ) {
            if (showThumbnails) {
              thumbnailBitmap?.let {
                Image(
                  bitmap = it,
                  contentDescription =
                    androidx.compose.ui.res
                      .stringResource(app.gyrolet.mpvrx.R.string.ui_thumbnail),
                  modifier = Modifier.matchParentSize(),
                  contentScale = ContentScale.Crop,
                )
              } ?: run {
                Icon(
                  if (video.isAudio) Icons.RoundedFilled.Audiotrack else Icons.RoundedFilled.PlayArrow,
                  contentDescription =
                    androidx.compose.ui.res
                      .stringResource(app.gyrolet.mpvrx.R.string.ui_play),
                  modifier = Modifier.size(48.dp),
                  tint = MaterialTheme.colorScheme.secondary,
                )
              }
            } else {
              Icon(
                if (video.isAudio) Icons.RoundedFilled.Audiotrack else Icons.RoundedFilled.PlayArrow,
                contentDescription =
                  androidx.compose.ui.res
                    .stringResource(app.gyrolet.mpvrx.R.string.ui_play),
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.secondary,
              )
            }

            // Show "NEW" label for recently added unplayed videos if enabled (top-left corner)
            // Like MX Player: show NEW for videos added within threshold days that haven't been played
            if (showUnplayedOldVideoLabel && isOldAndUnplayed) {
              // Check if video is recently modified (within threshold days)
              val currentTime = System.currentTimeMillis()
              val videoAge = currentTime - (video.dateModified * 1000) // dateModified is in seconds
              val thresholdMillis = unplayedOldVideoDays * 24L * 60L * 60L * 1000L

              if (unplayedOldVideoDays == 0 || videoAge <= thresholdMillis) {
                Box(
                  modifier =
                    Modifier
                      .align(Alignment.TopStart)
                      .padding(6.dp)
                      .clip(AppShapeScale.extraSmall)
                      .background(Color(0xFFD32F2F)) // Warning red color
                      .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                  Text(
                    text = stringResource(R.string.video_label_new),
                    style =
                      MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                      ),
                    color = Color.White,
                  )
                }
              }
            }

            // Video Quality Badge (top-right corner)
            VideoQualityBadge(
              video = video,
              modifier = Modifier.align(Alignment.TopEnd),
            )

            // Duration overlay
            if (showDurationField) {
              Box(
                modifier =
                  Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .clip(AppShapeScale.extraSmall)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
              ) {
                Text(
                  text = video.durationFormatted,
                  style = MaterialTheme.typography.labelSmall,
                  color = Color.White,
                )
              }
            }

            // Progress bar
            if (progressPercentage != null && showProgressBar) {
              Box(
                modifier =
                  Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(4.dp),
              ) {
                Box(modifier = Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.6f)))
                Box(
                  modifier =
                    Modifier
                      .fillMaxHeight()
                      .fillMaxWidth(progressPercentage)
                      .background(MaterialTheme.colorScheme.primary),
                )
              }
            }
          }

          Spacer(modifier = Modifier.height(8.dp))

          // Title below thumbnail
          Text(
            text = displayName,
            style =
              if (useFolderNameStyle) {
                MaterialTheme.typography.titleSmall
              } else {
                if (gridColumns == 1) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall
              }.let { baseStyle ->
                if (isRecentlyPlayed) baseStyle.copy(fontStyle = FontStyle.Italic) else baseStyle
              },
            color =
              if (isRecentlyPlayed) {
                MaterialTheme.colorScheme.tertiary
              } else if (isWatched) {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
              } else {
                MaterialTheme.colorScheme.onSurface
              },
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            textAlign =
              if (useFolderNameStyle) {
                if (centerGridTitles) TextAlign.Center else TextAlign.Start
              } else {
                if (gridColumns == 1) {
                  TextAlign.Start
                } else {
                  if (centerGridTitles) TextAlign.Center else TextAlign.Start
                }
              },
          )
          if (gridColumns == 1) {
            Spacer(modifier = Modifier.height(4.dp))
            FlowRow(
              horizontalArrangement =
                androidx.compose.foundation.layout.Arrangement
                  .spacedBy(4.dp),
              verticalArrangement =
                androidx.compose.foundation.layout.Arrangement
                  .spacedBy(4.dp),
            ) {
              if (showSubtitleIndicator && !video.isAudio) {
                if (video.hasEmbeddedSubtitles || video.subtitleCodec.isNotBlank()) {
                  video.subtitleCodec.split(" ").filter(String::isNotBlank).ifEmpty { listOf("TEXT") }.forEach { codec ->
                    Text(
                      text = codec,
                      style = MaterialTheme.typography.labelSmall,
                      modifier =
                        Modifier
                          .background(
                            MaterialTheme.colorScheme.primary,
                            AppShapeScale.small,
                          ).padding(horizontal = 8.dp, vertical = 4.dp),
                      color = MaterialTheme.colorScheme.onPrimary,
                    )
                  }
                }
              }
              if (showSizeChip && video.sizeFormatted != "0 B" && video.sizeFormatted != "--") {
                Text(
                  video.sizeFormatted,
                  style = MaterialTheme.typography.labelSmall,
                  modifier =
                    Modifier
                      .background(
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        AppShapeScale.small,
                      ).padding(horizontal = 8.dp, vertical = 4.dp),
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }

              val qualityLabel = getVideoQualityLabel(video)
              if (qualityLabel != null) {
                Text(
                  qualityLabel,
                  style = MaterialTheme.typography.labelSmall,
                  modifier =
                    Modifier
                      .background(
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        AppShapeScale.small,
                      ).padding(horizontal = 8.dp, vertical = 4.dp),
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }

              val fpsOnly = video.resolution.substringAfter("@", "")
              val hasFps = fpsOnly.isNotEmpty()

              if (showFramerateInResolution && hasFps) {
                Text(
                  "$fpsOnly FPS",
                  style = MaterialTheme.typography.labelSmall,
                  modifier =
                    Modifier
                      .background(
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        AppShapeScale.small,
                      ).padding(horizontal = 8.dp, vertical = 4.dp),
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }

              if (showDateChip && video.dateModified > 0) {
                Text(
                  formatDate(video.dateModified),
                  style = MaterialTheme.typography.labelSmall,
                  modifier =
                    Modifier
                      .background(
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        AppShapeScale.small,
                      ).padding(horizontal = 8.dp, vertical = 4.dp),
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
            }
          }
        }
      } else {
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .padding(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          val thumbnailRepository = koinInject<ThumbnailRepository>()
          // Audio artwork is square; video thumbnails retain their 16:9 presentation.
          val aspect = if (video.isAudio) 1f else 16f / 9f
          // Respect a caller-supplied size (e.g. the configurable Music cover-art size) instead of
          // always hardcoding 128dp, otherwise controls like the Cover Art Size slider have no effect
          // on this list layout.
          val thumbWidthPx = thumbnailWidthPx?.takeIf { it > 0 } ?: with(LocalDensity.current) { 128.dp.roundToPx() }
          val thumbWidthDp = with(LocalDensity.current) { thumbWidthPx.toDp() }
          val thumbHeightPx = thumbnailHeightPx?.takeIf { it > 0 } ?: (thumbWidthPx / aspect).roundToInt()

          // Load thumbnail with optimized state management
          // Key includes video identity to prevent reloading same thumbnail
          val thumbnailKey =
            remember(video.id, video.dateModified, video.size, thumbWidthPx, thumbHeightPx, thumbnailQuality) {
              thumbnailRepository.thumbnailKey(video, thumbWidthPx, thumbHeightPx)
            }

          // Try to get from memory cache immediately (synchronous, no flicker)
          var thumbnail by remember(thumbnailKey) {
            mutableStateOf(thumbnailRepository.getThumbnailFromMemory(video, thumbWidthPx, thumbHeightPx))
          }

          DisposableEffect(thumbnailKey, allowThumbnailLoading, showThumbnails) {
            val listener: (android.graphics.Bitmap) -> Unit = { bmp ->
              thumbnail = bmp
            }
            if (allowThumbnailLoading && showThumbnails) {
              thumbnailRepository.subscribeKey(thumbnailKey, listener)
            }
            onDispose {
              thumbnailRepository.unsubscribeKey(thumbnailKey, listener)
            }
          }

          LaunchedEffect(thumbnailKey, allowThumbnailGeneration, allowThumbnailLoading, showThumbnails) {
            if (allowThumbnailLoading && thumbnail == null && showThumbnails) {
              val bmp =
                withContext(Dispatchers.IO) {
                  if (allowThumbnailGeneration) {
                    thumbnailRepository.getThumbnail(video, thumbWidthPx, thumbHeightPx)
                  } else {
                    thumbnailRepository.getCachedThumbnail(video, thumbWidthPx, thumbHeightPx)
                  }
                }
              if (bmp != null) {
                thumbnail = bmp
              }
            }
          }

          val listThumbnailBitmap = remember(thumbnail) { thumbnail?.asImageBitmap() }

          Box(
            modifier =
              Modifier
                .width(thumbWidthDp)
                .aspectRatio(aspect)
                .clip(AppShapeScale.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .combinedClickable(
                  onClick = onThumbClick,
                  onLongClick = onLongClick,
                ),
            contentAlignment = Alignment.Center,
          ) {
            if (showThumbnails) {
              listThumbnailBitmap?.let {
                Image(
                  bitmap = it,
                  contentDescription =
                    androidx.compose.ui.res
                      .stringResource(app.gyrolet.mpvrx.R.string.ui_thumbnail),
                  modifier = Modifier.matchParentSize(),
                  contentScale = ContentScale.Crop,
                )
              } ?: run {
                Icon(
                  if (video.isAudio) Icons.RoundedFilled.Audiotrack else Icons.RoundedFilled.PlayArrow,
                  contentDescription =
                    androidx.compose.ui.res
                      .stringResource(app.gyrolet.mpvrx.R.string.ui_play),
                  modifier = Modifier.size(48.dp),
                  tint = MaterialTheme.colorScheme.secondary,
                )
              }
            } else {
              Icon(
                if (video.isAudio) Icons.RoundedFilled.Audiotrack else Icons.RoundedFilled.PlayArrow,
                contentDescription =
                  androidx.compose.ui.res
                    .stringResource(app.gyrolet.mpvrx.R.string.ui_play),
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.secondary,
              )
            }

            // Show "NEW" label for recently added unplayed videos if enabled (top-left corner)
            // Like MX Player: show NEW for videos added within threshold days that haven't been played
            if (showUnplayedOldVideoLabel && isOldAndUnplayed) {
              // Check if video is recently modified (within threshold days)
              val currentTime = System.currentTimeMillis()
              val videoAge = currentTime - (video.dateModified * 1000) // dateModified is in seconds
              val thresholdMillis = unplayedOldVideoDays * 24L * 60L * 60L * 1000L

              if (unplayedOldVideoDays == 0 || videoAge <= thresholdMillis) {
                Box(
                  modifier =
                    Modifier
                      .align(Alignment.TopStart)
                      .padding(6.dp)
                      .clip(AppShapeScale.extraSmall)
                      .background(Color(0xFFD32F2F)) // Warning red color
                      .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                  Text(
                    text = stringResource(R.string.video_label_new),
                    style =
                      MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                      ),
                    color = Color.White,
                  )
                }
              }
            }

            // Video Quality Badge (top-right corner)
            VideoQualityBadge(
              video = video,
              modifier = Modifier.align(Alignment.TopEnd),
            )

            // Duration timestamp overlay at bottom-right of the thumbnail
            if (showDurationField) {
              Box(
                modifier =
                  Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .clip(AppShapeScale.extraSmall)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
              ) {
                Text(
                  text = video.durationFormatted,
                  style = MaterialTheme.typography.labelSmall,
                  color = Color.White,
                )
              }
            }

            // Progress bar at bottom of thumbnail
            if (progressPercentage != null && showProgressBar) {
              Box(
                modifier =
                  Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(4.dp),
              ) {
                // Background (unwatched portion)
                Box(
                  modifier =
                    Modifier
                      .matchParentSize()
                      .background(Color.Black.copy(alpha = 0.6f)),
                )
                // Progress (watched portion)
                Box(
                  modifier =
                    Modifier
                      .fillMaxHeight()
                      .fillMaxWidth(progressPercentage)
                      .background(MaterialTheme.colorScheme.primary),
                )
              }
            }
          }
          Spacer(modifier = Modifier.width(16.dp))
          Column(
            modifier = Modifier.weight(1f),
          ) {
            Text(
              displayName,
              style =
                if (useFolderNameStyle) {
                  MaterialTheme.typography.titleMedium
                } else {
                  MaterialTheme.typography.titleSmall
                }.let { baseStyle ->
                  if (isRecentlyPlayed) baseStyle.copy(fontStyle = FontStyle.Italic) else baseStyle
                },
              color =
                if (isRecentlyPlayed) {
                  MaterialTheme.colorScheme.tertiary
                } else if (isWatched) {
                  MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                } else {
                  MaterialTheme.colorScheme.onSurface
                },
              maxLines = maxLines,
              overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            FlowRow(
              horizontalArrangement =
                androidx.compose.foundation.layout.Arrangement
                  .spacedBy(4.dp),
              verticalArrangement =
                androidx.compose.foundation.layout.Arrangement
                  .spacedBy(4.dp),
            ) {
              if (showSubtitleIndicator && !video.isAudio) {
                if (video.hasEmbeddedSubtitles || video.subtitleCodec.isNotBlank()) {
                  video.subtitleCodec.split(" ").filter(String::isNotBlank).ifEmpty { listOf("TEXT") }.forEach { codec ->
                    Text(
                      text = codec,
                      style = MaterialTheme.typography.labelSmall,
                      modifier =
                        Modifier
                          .background(
                            MaterialTheme.colorScheme.primary,
                            AppShapeScale.small,
                          ).padding(horizontal = 8.dp, vertical = 4.dp),
                      color = MaterialTheme.colorScheme.onPrimary,
                    )
                  }
                }
              }
              if (showSizeChip && video.sizeFormatted != "0 B" && video.sizeFormatted != "--") {
                Text(
                  video.sizeFormatted,
                  style = MaterialTheme.typography.labelSmall,
                  modifier =
                    Modifier
                      .background(
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        AppShapeScale.small,
                      ).padding(horizontal = 8.dp, vertical = 4.dp),
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }

              val qualityLabel = getVideoQualityLabel(video)
              if (qualityLabel != null) {
                Text(
                  qualityLabel,
                  style = MaterialTheme.typography.labelSmall,
                  modifier =
                    Modifier
                      .background(
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        AppShapeScale.small,
                      ).padding(horizontal = 8.dp, vertical = 4.dp),
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }

              // Resolution and Framerate logic (List view)
              val fpsOnly = video.resolution.substringAfter("@", "")
              val hasFps = fpsOnly.isNotEmpty()

              if (showFramerateInResolution && hasFps) {
                Text(
                  "$fpsOnly FPS",
                  style = MaterialTheme.typography.labelSmall,
                  modifier =
                    Modifier
                      .background(
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        AppShapeScale.small,
                      ).padding(horizontal = 8.dp, vertical = 4.dp),
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }

              if (showDateChip && video.dateModified > 0) {
                Text(
                  formatDate(video.dateModified),
                  style = MaterialTheme.typography.labelSmall,
                  modifier =
                    Modifier
                      .background(
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        AppShapeScale.small,
                      ).padding(horizontal = 8.dp, vertical = 4.dp),
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
            }
          }
        }
      }
    }
  }
}

fun getVideoQualityLabel(video: Video): String? {
  if (video.isAudio) return null
  val w = video.width
  val h = video.height
  if (w > 0 && h > 0) {
    val shortSide = minOf(w, h)
    val longSide = maxOf(w, h)
    return when {
      longSide >= 7000 || shortSide >= 3800 -> "8K"
      longSide >= 3600 || shortSide >= 2000 -> "4K"
      longSide >= 2300 || shortSide >= 1300 -> "1440p"
      longSide >= 1650 || shortSide >= 900 -> "1080p"
      longSide >= 1100 || shortSide >= 650 -> "720p"
      longSide >= 700 || shortSide >= 420 -> "480p"
      longSide >= 500 || shortSide >= 300 -> "360p"
      longSide >= 320 || shortSide >= 200 -> "240p"
      shortSide in 1..199 -> "144p"
      else -> null
    }
  }

  val rawRes = video.resolution.substringBefore("@").trim()
  if (rawRes.isBlank() || rawRes == "--") return null

  if (rawRes.contains("x", ignoreCase = true)) {
    val parts = rawRes.split("x", "X")
    val parsedW = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: 0
    val parsedH = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 0
    if (parsedW > 0 && parsedH > 0) {
      val shortSide = minOf(parsedW, parsedH)
      val longSide = maxOf(parsedW, parsedH)
      return when {
        longSide >= 7000 || shortSide >= 3800 -> "8K"
        longSide >= 3600 || shortSide >= 2000 -> "4K"
        longSide >= 2300 || shortSide >= 1300 -> "1440p"
        longSide >= 1650 || shortSide >= 900 -> "1080p"
        longSide >= 1100 || shortSide >= 650 -> "720p"
        longSide >= 700 || shortSide >= 420 -> "480p"
        longSide >= 500 || shortSide >= 300 -> "360p"
        longSide >= 320 || shortSide >= 200 -> "240p"
        shortSide in 1..199 -> "144p"
        else -> null
      }
    }
  }

  val heightOnly = rawRes.removeSuffix("p").removeSuffix("P").toIntOrNull()
  if (heightOnly != null && heightOnly > 0) {
    return when {
      heightOnly >= 3800 -> "8K"
      heightOnly >= 2000 -> "4K"
      heightOnly >= 1300 -> "1440p"
      heightOnly >= 900 -> "1080p"
      heightOnly >= 650 -> "720p"
      heightOnly >= 420 -> "480p"
      heightOnly >= 300 -> "360p"
      heightOnly >= 200 -> "240p"
      else -> "144p"
    }
  }

  return when {
    rawRes.startsWith("4320p", ignoreCase = true) -> "8K"
    rawRes.startsWith("2160p", ignoreCase = true) || rawRes.equals("4K", ignoreCase = true) -> "4K"
    rawRes.startsWith("1440p", ignoreCase = true) || rawRes.startsWith("2K", ignoreCase = true) -> "1440p"
    rawRes.startsWith("1080p", ignoreCase = true) || rawRes.startsWith("FHD", ignoreCase = true) -> "1080p"
    rawRes.startsWith("720p", ignoreCase = true) || rawRes.startsWith("HD", ignoreCase = true) -> "720p"
    rawRes.startsWith("480p", ignoreCase = true) || rawRes.startsWith("SD", ignoreCase = true) -> "480p"
    rawRes.startsWith("360p", ignoreCase = true) -> "360p"
    rawRes.startsWith("240p", ignoreCase = true) -> "240p"
    rawRes.endsWith("p", ignoreCase = true) -> rawRes
    else -> null
  }
}

private fun formatDate(timestampSeconds: Long): String {
  val sdf = java.text.SimpleDateFormat("MMM dd, yyyy", java.util.Locale.getDefault())
  return sdf.format(java.util.Date(timestampSeconds * 1000))
}
