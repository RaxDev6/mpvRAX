/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published
 * by the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package app.gyrolet.mpvrx.ui.player.controls.components

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import app.gyrolet.mpvrx.preferences.SeekbarColorConfig
import app.gyrolet.mpvrx.preferences.SeekbarColorType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.gyrolet.mpvrx.preferences.SeekbarStyle
import app.gyrolet.mpvrx.ui.player.PlayerViewModel
import app.gyrolet.mpvrx.ui.player.SkipSegment
import app.gyrolet.mpvrx.ui.player.controls.LocalPlayerButtonsClickEvent
import app.gyrolet.mpvrx.ui.theme.AppMotion
import app.gyrolet.mpvrx.ui.theme.spacing
import dev.vivvvek.seeker.Seeker
import dev.vivvvek.seeker.SeekerDefaults
import dev.vivvvek.seeker.Segment
import dev.vivvvek.seeker.rememberSeekerState
import `is`.xyz.mpv.Utils
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Precomputed, allocation-free drawing data for a single skip segment overlay. */
private data class SkipSegmentOverlay(
  val startFraction: Float,
  val endFraction: Float,
  val fillColor: Color,
  val edgeColor: Color,
)

private fun bufferedEndPx(
  bufferPosition: Float?,
  duration: Float,
  trackWidth: Float,
  playedPx: Float,
): Float {
  if (duration <= 0f || trackWidth <= 0f) {
    return playedPx
  }
  val playedPosition = (playedPx / trackWidth * duration).coerceIn(0f, duration)
  val bufferedUntil = normalizedReadAheadValue(bufferPosition, playedPosition, duration)
  return (bufferedUntil / duration * trackWidth).coerceIn(playedPx, trackWidth)
}

/**
 * Normalizes mpv's absolute `demuxer-cache-time` endpoint for both the visible
 * buffered range and Seeker's read-ahead state. The indicator must never trail
 * the committed playback position or extend beyond the media duration.
 */
private fun normalizedReadAheadValue(
  bufferPosition: Float?,
  playedPosition: Float,
  duration: Float,
): Float {
  if (duration <= 0f) return 0f
  val safePlayedPosition = playedPosition.takeIf { it.isFinite() }?.coerceIn(0f, duration) ?: 0f
  val safeBufferPosition =
    bufferPosition
      ?.takeIf { it.isFinite() && it > 0f }
      ?: safePlayedPosition
  return safeBufferPosition.coerceIn(safePlayedPosition, duration)
}

private val segmentDrawPath = ThreadLocal.withInitial { Path() }

private val emojiTextPaint = ThreadLocal.withInitial {
  Paint().apply {
    textAlign = Paint.Align.CENTER
    isAntiAlias = true
  }
}

fun DrawScope.drawSeekbarThumb(
  center: Offset,
  radius: Float,
  color: Color,
  brush: Brush? = null,
  useEmoji: Boolean = false,
  emoji: String? = null,
) {
  val cleanEmoji = emoji?.trim()
  if (useEmoji && !cleanEmoji.isNullOrEmpty()) {
    val paint =
      emojiTextPaint.get() ?: Paint().apply {
        textAlign = Paint.Align.CENTER
        isAntiAlias = true
      }.also { emojiTextPaint.set(it) }

    paint.textSize = radius * 2.15f
    val isSupported =
      try {
        paint.hasGlyph(cleanEmoji)
      } catch (_: Exception) {
        true
      }

    if (isSupported) {
      val fontMetrics = paint.fontMetrics
      val baselineY = center.y - (fontMetrics.descent + fontMetrics.ascent) / 2f
      drawContext.canvas.nativeCanvas.drawText(cleanEmoji, center.x, baselineY, paint)
      return
    }
  }

  if (brush != null) {
    drawCircle(
      brush = brush,
      radius = radius,
      center = center,
    )
  } else {
    drawCircle(
      color = color,
      radius = radius,
      center = center,
    )
  }
}

private fun DrawScope.drawSeekbarTrackSegments(
  segments: List<SeekbarTrackSegment>,
  playedPx: Float,
  centerY: Float,
  trackHeight: Float,
  playedColor: Color,
  unplayedColor: Color,
  playedBrush: Brush? = null,
  unplayedBrush: Brush? = null,
) {
  val outerRadius = trackHeight / 2f
  val innerRadius = 2.dp.toPx()
  val cornerOuter = CornerRadius(outerRadius)
  val cornerInner = CornerRadius(innerRadius)
  val cornerZero = CornerRadius.Zero
  val reusablePath = segmentDrawPath.get() ?: Path().also { segmentDrawPath.set(it) }

  fun cornerFor(radius: Float): CornerRadius =
    when {
      radius == outerRadius -> cornerOuter
      radius == innerRadius -> cornerInner
      radius == 0f -> cornerZero
      else -> CornerRadius(radius)
    }

  fun drawPiece(
    startX: Float,
    endX: Float,
    color: Color,
    brush: Brush?,
    leftRadius: Float,
    rightRadius: Float,
  ) {
    if (endX - startX < 0.5f) return
    val cLeft = cornerFor(leftRadius)
    val cRight = cornerFor(rightRadius)
    reusablePath.reset()
    reusablePath.addRoundRect(
      androidx.compose.ui.geometry.RoundRect(
        left = startX,
        top = centerY - outerRadius,
        right = endX,
        bottom = centerY + outerRadius,
        topLeftCornerRadius = cLeft,
        bottomLeftCornerRadius = cLeft,
        topRightCornerRadius = cRight,
        bottomRightCornerRadius = cRight,
      ),
    )
    if (brush != null) {
      drawPath(reusablePath, brush = brush)
    } else {
      drawPath(reusablePath, color = color)
    }
  }

  segments.forEach { segment ->
    val leftRadius = if (segment.start <= 0.5f) outerRadius else innerRadius
    val rightRadius = if (segment.end >= size.width - 0.5f) outerRadius else innerRadius

    when {
      segment.end <= playedPx ->
        drawPiece(segment.start, segment.end, playedColor, playedBrush, leftRadius, rightRadius)
      segment.start >= playedPx ->
        drawPiece(segment.start, segment.end, unplayedColor, unplayedBrush, leftRadius, rightRadius)
      else -> {
        drawPiece(segment.start, playedPx, playedColor, playedBrush, leftRadius, 0f)
        drawPiece(playedPx, segment.end, unplayedColor, unplayedBrush, 0f, rightRadius)
      }
    }
  }
}

private fun normalizeSeekerSegments(
  chapters: List<Segment>,
  duration: Float,
): List<Segment> {
  if (duration <= 0f) return emptyList()

  val validChapters =
    chapters
      .asSequence()
      .filter { chapter -> chapter.start.isFinite() && chapter.start in 0f..duration }
      .sortedBy(Segment::start)
      .distinctBy(Segment::start)
      .toList()

  return when {
    validChapters.isEmpty() -> emptyList()
    validChapters.first().start == 0f -> validChapters
    else -> listOf(Segment.Unspecified) + validChapters
  }
}

@Composable
fun SeekbarWithTimers(
  position: Float,
  duration: Float,
  committedPosition: Float = position,
  onValueChange: (Float) -> Unit,
  onValueChangeFinished: (Float) -> Unit,
  timersInverted: Pair<Boolean, Boolean>,
  positionTimerOnClick: () -> Unit,
  durationTimerOnCLick: () -> Unit,
  chapters: ImmutableList<Segment>,
  skipSegments: ImmutableList<SkipSegment>,
  paused: Boolean,
  seekbarStyle: SeekbarStyle = SeekbarStyle.Normal,
  useWavySeekbar: Boolean = true,
  useSeekbarEmoji: Boolean = false,
  seekbarEmoji: String = "🏀",
  loopStart: Float? = null,
  loopEnd: Float? = null,
  bufferDuration: Float? = null,
  isSeekable: Boolean = true,
  isPortrait: Boolean = false,
  applyHorizontalPadding: Boolean = true,
  timerTextColor: Color = MaterialTheme.colorScheme.onSurface,
  startTimeTextColor: Color = timerTextColor,
  endTimeTextColor: Color = timerTextColor,
  seekbarProgressColor: Color? = null,
  colorConfig: SeekbarColorConfig = SeekbarColorConfig(solidColor = seekbarProgressColor),
  previewStateFlow: StateFlow<PlayerViewModel.SeekThumbnailPreview>? = null,
  modifier: Modifier = Modifier,
) {
  val clickEvent = LocalPlayerButtonsClickEvent.current
  var isUserInteracting by remember { mutableStateOf(false) }
  var userPosition by remember { mutableFloatStateOf(position) }

  // Animated position for smooth transitions
  val animatedPosition = remember { Animatable(position) }
  val scope = rememberCoroutineScope()

  var trackOffsetX by remember { mutableFloatStateOf(0f) }
  var trackWidthPx by remember { mutableFloatStateOf(0f) }

  LaunchedEffect(position, isUserInteracting) {
    if (!isUserInteracting && position != animatedPosition.value) {
      // Run the animation directly in this LaunchedEffect body (not via scope.launch).
      // When `position` changes on the next poll, the effect is cancelled and relaunched,
      // which retargets the same Animatable smoothly instead of stacking independent
      // spring coroutines that fight each other and leak work every ~50ms.
      animatedPosition.animateTo(
        targetValue = position,
        animationSpec =
          spring(
            dampingRatio = AppMotion.Spatial.Standard.dampingRatio,
            stiffness = AppMotion.Spatial.Standard.stiffness,
          ),
      )
    }
  }

  Column(
    modifier = modifier.fillMaxWidth(),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    if (previewStateFlow != null) {
      val seekPreview by previewStateFlow.collectAsStateWithLifecycle()
      val isBubbleVisible = (isUserInteracting || seekPreview.visible) && duration > 0f

      SeekThumbnailPreviewBubble(
        positionProvider = {
          if (isUserInteracting) userPosition
          else if (seekPreview.visible) seekPreview.positionSeconds
          else position
        },
        duration = duration,
        visible = isBubbleVisible,
        bitmap = seekPreview.bitmap,
        isPortrait = isPortrait,
        chapters = chapters,
        trackOffsetXProvider = { trackOffsetX },
        trackWidthPxProvider = { trackWidthPx },
        modifier =
          Modifier
            .fillMaxWidth()
            .then(if (applyHorizontalPadding) Modifier.padding(horizontal = MaterialTheme.spacing.medium) else Modifier),
      )
    }

    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .height(48.dp)
          .then(if (applyHorizontalPadding) Modifier.padding(horizontal = MaterialTheme.spacing.medium) else Modifier),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      VideoTimer(
        value = if (isUserInteracting) userPosition else position,
        isInverted = timersInverted.first,
        textColor = startTimeTextColor,
        onClick = {
          clickEvent()
          positionTimerOnClick()
        },
      )

      SeekbarContent(
        positionProvider = { if (isUserInteracting) userPosition else animatedPosition.value },
        committedPosition = committedPosition,
        duration = duration,
        chapters = chapters,
        skipSegments = skipSegments,
        paused = paused,
        isPortrait = isPortrait,
        isUserInteracting = isUserInteracting,
        seekbarStyle = seekbarStyle,
        useWavySeekbar = useWavySeekbar,
        useSeekbarEmoji = useSeekbarEmoji,
        seekbarEmoji = seekbarEmoji,
        loopStart = loopStart,
        loopEnd = loopEnd,
        bufferDuration = bufferDuration,
        isSeekable = isSeekable,
        seekbarProgressColor = seekbarProgressColor,
        colorConfig = colorConfig,
        onUserInteractionChange = { isUserInteracting = it },
        onUserPositionChange = { userPosition = it },
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        scope = scope,
        animatedPosition = animatedPosition,
        modifier =
          Modifier
            .weight(1f)
            .height(48.dp)
            .onGloballyPositioned { coords ->
              trackWidthPx = coords.size.width.toFloat()
              trackOffsetX = coords.positionInParent().x
            },
      )

      VideoTimer(
        value = if (timersInverted.second) position - duration else duration,
        isInverted = timersInverted.second,
        textColor = endTimeTextColor,
        onClick = {
          clickEvent()
          durationTimerOnCLick()
        },
      )
    }
  }
}

@Composable
private fun SeekbarContent(
  positionProvider: () -> Float,
  committedPosition: Float,
  duration: Float,
  chapters: ImmutableList<Segment>,
  skipSegments: ImmutableList<SkipSegment>,
  paused: Boolean,
  isPortrait: Boolean,
  isUserInteracting: Boolean,
  seekbarStyle: SeekbarStyle,
  useWavySeekbar: Boolean,
  useSeekbarEmoji: Boolean = false,
  seekbarEmoji: String = "🏀",
  loopStart: Float?,
  loopEnd: Float?,
  bufferDuration: Float?,
  isSeekable: Boolean = true,
  seekbarProgressColor: Color? = null,
  colorConfig: SeekbarColorConfig = SeekbarColorConfig(solidColor = seekbarProgressColor),
  onUserInteractionChange: (Boolean) -> Unit,
  onUserPositionChange: (Float) -> Unit,
  onValueChange: (Float) -> Unit,
  onValueChangeFinished: (Float) -> Unit,
  scope: kotlinx.coroutines.CoroutineScope,
  animatedPosition: Animatable<Float, *>,
  modifier: Modifier = Modifier,
) {
  val touchAreaHeight = if (isPortrait) 64.dp else 52.dp
  val seekerState = rememberSeekerState()
  val seekerInteractionSource = remember { MutableInteractionSource() }
  val isSeekerPressed by seekerInteractionSource.collectIsPressedAsState()
  val isSeekerDragged by seekerInteractionSource.collectIsDraggedAsState()
  val isVisuallyInteracting = isUserInteracting || isSeekerPressed || isSeekerDragged
  val safeDuration = duration.takeIf { it.isFinite() && it > 0f } ?: 0f
  val seekerRange = 0f..safeDuration.coerceAtLeast(0.1f)
  val safeCommittedPosition =
    committedPosition
      .takeIf { it.isFinite() }
      ?.coerceIn(seekerRange)
      ?: seekerRange.start
  val currentPos = positionProvider()
  val safeThumbPosition =
    currentPos
      .takeIf { it.isFinite() }
      ?.coerceIn(seekerRange)
      ?: safeCommittedPosition
  val seekerSegments =
    remember(chapters, safeDuration) {
      normalizeSeekerSegments(chapters, safeDuration)
    }
  val overlayTrackHeight =
    when (seekbarStyle) {
      SeekbarStyle.Normal -> 3.dp
      SeekbarStyle.Standard -> 8.dp
      SeekbarStyle.Thick -> 16.dp
      SeekbarStyle.WaveDot -> 3.5.dp
      SeekbarStyle.Glassmorphism -> 14.dp
    }
  var latestInteractionPosition by remember { mutableFloatStateOf(currentPos) }

  LaunchedEffect(currentPos, isUserInteracting) {
    if (!isUserInteracting) {
      latestInteractionPosition = currentPos
    }
  }

  // Precompute skip-segment geometry fractions and colors once per (segments, duration)
  // change instead of allocating Color objects and recomputing positions on every Canvas
  // redraw (the overlay redraws on every position tick, ~20x/sec while scrubbing).
  val skipSegmentOverlays =
    remember(skipSegments, duration) {
      if (duration <= 0f || skipSegments.isEmpty()) {
        emptyList()
      } else {
        skipSegments.map { segment ->
          val color = segment.type.accentColor
          SkipSegmentOverlay(
            startFraction = (segment.startSeconds / duration).toFloat().coerceIn(0f, 1f),
            endFraction = (segment.endSeconds / duration).toFloat().coerceIn(0f, 1f),
            fillColor =
              Color(
                red = color.red * 0.74f,
                green = color.green * 0.74f,
                blue = color.blue * 0.74f,
                alpha = 0.42f,
              ),
            edgeColor =
              Color(
                red = color.red * 0.58f,
                green = color.green * 0.58f,
                blue = color.blue * 0.58f,
                alpha = 1f,
              ),
          )
        }
      }
    }

  Box(
    modifier = modifier,
    contentAlignment = Alignment.Center,
  ) {
    // Visual seekbar (smaller, centered)
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .height(32.dp),
      contentAlignment = Alignment.Center,
    ) {
      when (seekbarStyle) {
        SeekbarStyle.Normal -> {
          NormalSeekbar(
            positionProvider = positionProvider,
            duration = safeDuration,
            chapters = seekerSegments,
            isPaused = paused,
            isScrubbing = isVisuallyInteracting,
            useSeekbarEmoji = useSeekbarEmoji,
            seekbarEmoji = seekbarEmoji,
            loopStart = loopStart,
            loopEnd = loopEnd,
            bufferDuration = bufferDuration,
            playedColor = seekbarProgressColor,
          )
        }
        SeekbarStyle.Standard -> {
          StandardSeekbar(
            position = safeThumbPosition,
            duration = duration,
            chapters = chapters,
            isPaused = paused,
            isScrubbing = isVisuallyInteracting,
            seekbarStyle = SeekbarStyle.Standard,
            interactionSource = seekerInteractionSource,
            loopStart = loopStart,
            loopEnd = loopEnd,
            bufferDuration = bufferDuration,
            playedColor = seekbarProgressColor,
          )
        }
        SeekbarStyle.Thick -> {
          StandardSeekbar(
            position = safeThumbPosition,
            duration = duration,
            chapters = chapters,
            isPaused = paused,
            isScrubbing = isVisuallyInteracting,
            seekbarStyle = SeekbarStyle.Thick,
            interactionSource = seekerInteractionSource,
            loopStart = loopStart,
            loopEnd = loopEnd,
            bufferDuration = bufferDuration,
            playedColor = seekbarProgressColor,
          )
        }
        SeekbarStyle.WaveDot -> {
          WaveDotSeekbar(
            positionProvider = positionProvider,
            duration = safeDuration,
            chapters = seekerSegments,
            isPaused = paused,
            isScrubbing = isVisuallyInteracting,
            useSeekbarEmoji = useSeekbarEmoji,
            seekbarEmoji = seekbarEmoji,
            loopStart = loopStart,
            loopEnd = loopEnd,
            bufferDuration = bufferDuration,
            playedColor = seekbarProgressColor,
          )
        }
        SeekbarStyle.Glassmorphism -> {
          GlassmorphismSeekbar(
            positionProvider = positionProvider,
            duration = safeDuration,
            chapters = seekerSegments,
            isPaused = paused,
            isScrubbing = isVisuallyInteracting,
            useSeekbarEmoji = useSeekbarEmoji,
            seekbarEmoji = seekbarEmoji,
            loopStart = loopStart,
            loopEnd = loopEnd,
            bufferDuration = bufferDuration,
            playedColor = seekbarProgressColor,
          )
        }
      }
    }

    Canvas(
      modifier =
        Modifier
          .fillMaxWidth()
          .height(overlayTrackHeight)
          .clip(RoundedCornerShape(percent = 50))
          .align(Alignment.Center),
    ) {
      if (skipSegmentOverlays.isNotEmpty()) {
        val trackHeight = size.height
        val edgeStroke = 2.dp.toPx()
        skipSegmentOverlays.forEach { overlay ->
          val startX = overlay.startFraction * size.width
          val endX = overlay.endFraction * size.width
          if (endX - startX < 1f) return@forEach
          drawRect(
            color = overlay.fillColor,
            topLeft = Offset(startX, 0f),
            size = Size(endX - startX, trackHeight),
          )
          drawLine(
            color = overlay.edgeColor,
            start = Offset(startX, 0f),
            end = Offset(startX, trackHeight),
            strokeWidth = edgeStroke,
          )
          drawLine(
            color = overlay.edgeColor,
            start = Offset(endX, 0f),
            end = Offset(endX, trackHeight),
            strokeWidth = edgeStroke,
          )
        }
      }
    }

    Seeker(
      state = seekerState,
      value = safeCommittedPosition,
      thumbValue = safeThumbPosition,
      range = seekerRange,
      progressStartPosition = (safeCommittedPosition / seekerRange.endInclusive).coerceIn(0f, 1f),
      readAheadValue =
        normalizedReadAheadValue(
          bufferPosition = bufferDuration,
          playedPosition = safeCommittedPosition,
          duration = safeDuration,
        ).coerceIn(seekerRange),
      segments = seekerSegments,
      enabled = isSeekable && safeDuration > 0f,
      interactionSource = seekerInteractionSource,
      colors =
        SeekerDefaults.seekerColors(
          progressColor = MaterialTheme.colorScheme.primary,
          trackColor = MaterialTheme.colorScheme.primary,
          disabledProgressColor = MaterialTheme.colorScheme.primary,
          disabledTrackColor = MaterialTheme.colorScheme.primary,
          thumbColor = MaterialTheme.colorScheme.primary,
          disabledThumbColor = MaterialTheme.colorScheme.primary,
          readAheadColor = MaterialTheme.colorScheme.primary,
        ),
      dimensions =
        SeekerDefaults.seekerDimensions(
          trackHeight = 0.dp,
          progressHeight = 0.dp,
          thumbRadius = 0.dp,
          gap = 0.dp,
        ),
      onValueChange = { newPosition ->
        val targetPosition = newPosition.coerceIn(0f, safeDuration)
        onUserInteractionChange(true)
        latestInteractionPosition = targetPosition
        onUserPositionChange(targetPosition)
        onValueChange(targetPosition)
      },
      onValueChangeFinished = {
        val targetPosition = latestInteractionPosition.coerceIn(0f, safeDuration)
        scope.launch {
          animatedPosition.snapTo(targetPosition)
          onUserPositionChange(targetPosition)
          onValueChangeFinished(targetPosition)
          onUserInteractionChange(false)
        }
      },
      modifier =
        Modifier
          .fillMaxWidth()
          .height(touchAreaHeight)
          .graphicsLayer(alpha = 0f),
    )
  }
}

@Composable
private fun TimelineSeekbar(
  positionProvider: () -> Float,
  duration: Float,
  chapters: List<Segment>,
  isPaused: Boolean,
  isScrubbing: Boolean,
  useSeekbarEmoji: Boolean = false,
  seekbarEmoji: String = "🏀",
  loopStart: Float? = null,
  loopEnd: Float? = null,
  bufferDuration: Float? = null,
  playedColor: Color? = null,
  colorConfig: SeekbarColorConfig = SeekbarColorConfig(solidColor = playedColor),
  modifier: Modifier = Modifier,
) {
  WavySeekbarTrack(
    positionProvider = positionProvider,
    duration = duration,
    chapters = chapters,
    isPaused = isPaused,
    isScrubbing = isScrubbing,
    waveAmplitudeDp = 4.2f,
    waveLengthDp = 42f,
    strokeWidthDp = 3.2f,
    showGlow = true,
    useSeekbarEmoji = useSeekbarEmoji,
    seekbarEmoji = seekbarEmoji,
    loopStart = loopStart,
    loopEnd = loopEnd,
    bufferDuration = bufferDuration,
    playedColor = playedColor,
    colorConfig = colorConfig,
    modifier = modifier,
  )
}

/**
 * A conventional media timeline with a circular thumb, buffered range, and chapter segments.
 * Touch handling remains in [SeekbarContent] so every style has the same seek behavior.
 */
@Composable
private fun NormalSeekbar(
  positionProvider: () -> Float,
  duration: Float,
  chapters: List<Segment>,
  isPaused: Boolean,
  isScrubbing: Boolean,
  useSeekbarEmoji: Boolean = false,
  seekbarEmoji: String = "🏀",
  loopStart: Float? = null,
  loopEnd: Float? = null,
  bufferDuration: Float? = null,
  playedColor: Color? = null,
  colorConfig: SeekbarColorConfig = SeekbarColorConfig(solidColor = playedColor),
  modifier: Modifier = Modifier,
) {
  val primaryColor = colorConfig.solidColor ?: (playedColor ?: MaterialTheme.colorScheme.primary)
  val inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)
  val surfaceColor = MaterialTheme.colorScheme.surface

  val animatedInteraction by animateFloatAsState(
    targetValue = if (isScrubbing) 1f else 0f,
    animationSpec =
      spring(
        dampingRatio = AppMotion.Spatial.Standard.dampingRatio,
        stiffness = AppMotion.Spatial.Standard.stiffness,
      ),
    label = "normal_thumb_interaction",
  )

  Canvas(
    modifier =
      modifier
        .fillMaxWidth()
        .height(32.dp),
  ) {
    val currentPosition = positionProvider()
    val progress = if (duration > 0f) (currentPosition / duration).coerceIn(0f, 1f) else 0f
    val totalWidth = size.width
    val playedPx = totalWidth * progress
    val centerY = size.height / 2f
    val strokeWidthPx = 3.dp.toPx()
    val activeBrush = colorConfig.createActiveBrush(totalWidth, size.height, primaryColor)

    // Unplayed straight line
    if (playedPx < totalWidth) {
      drawLine(
        color = inactiveColor,
        start = Offset(playedPx, centerY),
        end = Offset(totalWidth, centerY),
        strokeWidth = strokeWidthPx,
        cap = StrokeCap.Round,
      )
    }


    // Played straight line
    if (playedPx > 0f) {
      drawLine(
        brush = activeBrush,
        start = Offset(0f, centerY),
        end = Offset(playedPx, centerY),
        strokeWidth = strokeWidthPx,
        cap = StrokeCap.Round,
      )
    }

    // Chapter markers (small circular white dots)
    if (chapters.isNotEmpty() && duration > 0f) {
      val dotRadius = 2.25.dp.toPx()
      chapters.forEach { chapter ->
        val frac = (chapter.start / duration).coerceIn(0f, 1f)
        val chapX = frac * totalWidth
        if (chapX > dotRadius && chapX < totalWidth - dotRadius) {
          drawCircle(
            color = Color.White,
            radius = dotRadius,
            center = Offset(chapX, centerY),
          )
        }
      }
    }

    // A-B Loop indicators
    if ((loopStart != null || loopEnd != null) && duration > 0f) {
      val loopColor = Color(0xFFFFB300)
      val markerW = 2.5.dp.toPx()
      val markerH = 14.dp.toPx()
      loopStart?.let { start ->
        val px = (start / duration).coerceIn(0f, 1f) * totalWidth
        drawLine(loopColor, Offset(px, centerY - markerH / 2f), Offset(px, centerY + markerH / 2f), markerW)
      }
      loopEnd?.let { end ->
        val px = (end / duration).coerceIn(0f, 1f) * totalWidth
        drawLine(loopColor, Offset(px, centerY - markerH / 2f), Offset(px, centerY + markerH / 2f), markerW)
      }
      if (loopStart != null && loopEnd != null) {
        val minPx = (minOf(loopStart, loopEnd) / duration).coerceIn(0f, 1f) * totalWidth
        val maxPx = (maxOf(loopStart, loopEnd) / duration).coerceIn(0f, 1f) * totalWidth
        drawRect(
          color = loopColor.copy(alpha = 0.25f),
          topLeft = Offset(minPx, centerY - markerH / 2f),
          size = Size(maxPx - minPx, markerH),
        )
      }
    }

    // Seek dot (thumb)
    val baseThumbRadius = 7.dp.toPx()
    val thumbRadius = baseThumbRadius + (1.5.dp.toPx() * animatedInteraction)
    val dotCenter = Offset(playedPx, centerY)
    val thumbBrush =
      if (colorConfig.colorType == SeekbarColorType.Gradient && colorConfig.applyToThumb) {
        colorConfig.createThumbBrush(dotCenter, thumbRadius, primaryColor)
      } else {
        null
      }

    drawSeekbarThumb(
      center = dotCenter,
      radius = thumbRadius,
      color = primaryColor,
      brush = thumbBrush,
      useEmoji = useSeekbarEmoji,
      emoji = seekbarEmoji,
    )
  }
}

/**
 * A seekbar with a prominent sinusoidal wave for the played portion, a large round
 * seek dot thumb, and a subtle straight line for the unplayed portion, matching the
 * reference design.
 */
@Composable
private fun WaveDotSeekbar(
  positionProvider: () -> Float,
  duration: Float,
  chapters: List<Segment>,
  isPaused: Boolean,
  isScrubbing: Boolean,
  useSeekbarEmoji: Boolean = false,
  seekbarEmoji: String = "🏀",
  loopStart: Float? = null,
  loopEnd: Float? = null,
  bufferDuration: Float? = null,
  playedColor: Color? = null,
  colorConfig: SeekbarColorConfig = SeekbarColorConfig(solidColor = playedColor),
  modifier: Modifier = Modifier,
) {
  val primaryColor = colorConfig.solidColor ?: (playedColor ?: MaterialTheme.colorScheme.primary)
  val inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)

  val animatedInteraction by animateFloatAsState(
    targetValue = if (isScrubbing) 1f else 0f,
    animationSpec =
      spring(
        dampingRatio = AppMotion.Spatial.Standard.dampingRatio,
        stiffness = AppMotion.Spatial.Standard.stiffness,
      ),
    label = "wave_dot_thumb_interaction",
  )

  var phaseOffset by remember { mutableFloatStateOf(0f) }
  val density = LocalDensity.current
  val waveLengthPx = with(density) { 38.dp.toPx() }
  val amplitudePx = with(density) { 4.8.dp.toPx() }
  val strokeWidthPx = with(density) { 3.8.dp.toPx() }
  val unplayedStrokeWidthPx = with(density) { 3.4.dp.toPx() }
  val phaseSpeedPx = with(density) { 16.dp.toPx() }

  LaunchedEffect(isPaused) {
    if (isPaused) return@LaunchedEffect
    var lastFrameTime = withFrameMillis { it }
    while (isActive) {
      withFrameMillis { frameTimeMillis ->
        val deltaTime = (frameTimeMillis - lastFrameTime) / 1000f
        phaseOffset = (phaseOffset + deltaTime * phaseSpeedPx) % waveLengthPx
        lastFrameTime = frameTimeMillis
      }
    }
  }

  val wavyPath = remember { Path() }

  Canvas(
    modifier =
      modifier
        .fillMaxWidth()
        .height(32.dp),
  ) {
    val currentPosition = positionProvider()
    val progress = if (duration > 0f) (currentPosition / duration).coerceIn(0f, 1f) else 0f
    val totalWidth = size.width
    val playedPx = totalWidth * progress
    val centerY = size.height / 2f
    val activeBrush = colorConfig.createActiveBrush(totalWidth, size.height, primaryColor)

    // 1. Draw unplayed straight line
    if (playedPx < totalWidth) {
      drawLine(
        color = inactiveColor,
        start = Offset(playedPx, centerY),
        end = Offset(totalWidth, centerY),
        strokeWidth = unplayedStrokeWidthPx,
        cap = StrokeCap.Round,
      )
    }

    // 2. Draw active wavy path (sinusoidal wave connecting seamlessly into the thumb)
    if (playedPx > 0.5f) {
      wavyPath.reset()
      val step = 2.dp.toPx()

      val startRad = ((0f - phaseOffset) / waveLengthPx) * (2f * Math.PI.toFloat())
      val startY = centerY + kotlin.math.sin(startRad) * amplitudePx
      wavyPath.moveTo(0f, startY)

      var x = step
      while (x < playedPx) {
        val rad = ((x - phaseOffset) / waveLengthPx) * (2f * Math.PI.toFloat())
        val y = centerY + kotlin.math.sin(rad) * amplitudePx
        wavyPath.lineTo(x, y)
        x += step
      }
      val endRad = ((playedPx - phaseOffset) / waveLengthPx) * (2f * Math.PI.toFloat())
      val endY = centerY + kotlin.math.sin(endRad) * amplitudePx
      wavyPath.lineTo(playedPx, endY)
      wavyPath.lineTo(playedPx, centerY)

      drawPath(
        path = wavyPath,
        brush = activeBrush,
        style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round),
      )
    }

    // 3. Chapter markers (small circular white dots)
    if (chapters.isNotEmpty() && duration > 0f) {
      val dotRadius = 2.25.dp.toPx()
      chapters.forEach { chapter ->
        val frac = (chapter.start / duration).coerceIn(0f, 1f)
        val chapX = frac * totalWidth
        if (chapX > dotRadius && chapX < totalWidth - dotRadius) {
          drawCircle(
            color = Color.White,
            radius = dotRadius,
            center = Offset(chapX, centerY),
          )
        }
      }
    }

    // 4. A-B Loop indicators
    if ((loopStart != null || loopEnd != null) && duration > 0f) {
      val loopColor = Color(0xFFFFB300)
      val markerW = 2.5.dp.toPx()
      val markerH = 14.dp.toPx()
      loopStart?.let { start ->
        val px = (start / duration).coerceIn(0f, 1f) * totalWidth
        drawLine(loopColor, Offset(px, centerY - markerH / 2f), Offset(px, centerY + markerH / 2f), markerW)
      }
      loopEnd?.let { end ->
        val px = (end / duration).coerceIn(0f, 1f) * totalWidth
        drawLine(loopColor, Offset(px, centerY - markerH / 2f), Offset(px, centerY + markerH / 2f), markerW)
      }
      if (loopStart != null && loopEnd != null) {
        val minPx = (minOf(loopStart, loopEnd) / duration).coerceIn(0f, 1f) * totalWidth
        val maxPx = (maxOf(loopStart, loopEnd) / duration).coerceIn(0f, 1f) * totalWidth
        drawRect(
          color = loopColor.copy(alpha = 0.25f),
          topLeft = Offset(minPx, centerY - markerH / 2f),
          size = Size(maxPx - minPx, markerH),
        )
      }
    }

    // 5. Seek dot (large round thumb)
    val baseThumbRadius = 7.5.dp.toPx()
    val thumbRadius = baseThumbRadius + (1.5.dp.toPx() * animatedInteraction)
    val dotCenter = Offset(playedPx, centerY)
    val thumbBrush =
      if (colorConfig.colorType == SeekbarColorType.Gradient && colorConfig.applyToThumb) {
        colorConfig.createThumbBrush(dotCenter, thumbRadius, primaryColor)
      } else {
        null
      }

    drawSeekbarThumb(
      center = dotCenter,
      radius = thumbRadius,
      color = primaryColor,
      brush = thumbBrush,
      useEmoji = useSeekbarEmoji,
      emoji = seekbarEmoji,
    )
  }
}

fun chapterNameForPosition(
  chapters: List<Segment>,
  positionSeconds: Float,
): String? {
  if (chapters.isEmpty()) return null
  val chapterIndex =
    chapters.indexOfLast { chapter ->
      chapter.start <= positionSeconds
    }
  val chapter = chapters.getOrNull(chapterIndex.takeIf { it >= 0 } ?: 0) ?: return null
  return chapter.name.takeIf { it.isNotBlank() }
    ?: "Chapter ${chapterIndex.coerceAtLeast(0) + 1}"
}

@Composable
fun SeekThumbnailPreviewBubble(
  previewStateFlow: StateFlow<PlayerViewModel.SeekThumbnailPreview>,
  positionProvider: () -> Float,
  duration: Float,
  visible: Boolean,
  isPortrait: Boolean,
  chapters: ImmutableList<Segment>,
  trackOffsetXProvider: (() -> Float)? = null,
  trackWidthPxProvider: (() -> Float)? = null,
  modifier: Modifier = Modifier,
) {
  val seekPreview by previewStateFlow.collectAsStateWithLifecycle()
  val isBubbleVisible = (visible || seekPreview.visible) && duration > 0f

  SeekThumbnailPreviewBubble(
    positionProvider = {
      if (visible) {
        positionProvider()
      } else if (seekPreview.visible) {
        seekPreview.positionSeconds
      } else {
        positionProvider()
      }
    },
    duration = duration,
    visible = isBubbleVisible,
    bitmap = seekPreview.bitmap,
    isPortrait = isPortrait,
    chapters = chapters,
    trackOffsetXProvider = trackOffsetXProvider,
    trackWidthPxProvider = trackWidthPxProvider,
    modifier = modifier,
  )
}

@Composable
fun SeekThumbnailPreviewBubble(
  previewStateFlow: StateFlow<PlayerViewModel.SeekThumbnailPreview>,
  duration: Float,
  visible: Boolean,
  isPortrait: Boolean,
  chapters: ImmutableList<Segment>,
  trackOffsetXProvider: (() -> Float)? = null,
  trackWidthPxProvider: (() -> Float)? = null,
  modifier: Modifier = Modifier,
) {
  val seekPreview by previewStateFlow.collectAsStateWithLifecycle()
  val isBubbleVisible = visible && seekPreview.visible && duration > 0f

  SeekThumbnailPreviewBubble(
    positionProvider = { seekPreview.positionSeconds },
    duration = duration,
    visible = isBubbleVisible,
    bitmap = seekPreview.bitmap,
    isPortrait = isPortrait,
    chapters = chapters,
    trackOffsetXProvider = trackOffsetXProvider,
    trackWidthPxProvider = trackWidthPxProvider,
    modifier = modifier,
  )
}

@Composable
fun SeekThumbnailPreviewBubble(
  position: Float,
  duration: Float,
  visible: Boolean,
  bitmap: Bitmap?,
  isLoading: Boolean,
  isPortrait: Boolean,
  chapterTitle: String? = null,
  trackOffsetXProvider: (() -> Float)? = null,
  trackWidthPxProvider: (() -> Float)? = null,
  modifier: Modifier = Modifier,
) {
  SeekThumbnailPreviewBubble(
    positionProvider = { position },
    duration = duration,
    visible = visible,
    bitmap = bitmap,
    isPortrait = isPortrait,
    chapterTitle = chapterTitle,
    trackOffsetXProvider = trackOffsetXProvider,
    trackWidthPxProvider = trackWidthPxProvider,
    modifier = modifier,
  )
}

@Composable
fun SeekThumbnailPreviewBubble(
  position: Float,
  duration: Float,
  visible: Boolean,
  bitmap: Bitmap?,
  isPortrait: Boolean,
  chapters: ImmutableList<Segment> = persistentListOf(),
  chapterTitle: String? = null,
  trackOffsetXProvider: (() -> Float)? = null,
  trackWidthPxProvider: (() -> Float)? = null,
  modifier: Modifier = Modifier,
) {
  SeekThumbnailPreviewBubble(
    positionProvider = { position },
    duration = duration,
    visible = visible,
    bitmap = bitmap,
    isPortrait = isPortrait,
    chapters = chapters,
    chapterTitle = chapterTitle,
    trackOffsetXProvider = trackOffsetXProvider,
    trackWidthPxProvider = trackWidthPxProvider,
    modifier = modifier,
  )
}

@Composable
fun SeekThumbnailPreviewBubble(
  positionProvider: () -> Float,
  duration: Float,
  visible: Boolean,
  bitmap: Bitmap?,
  isPortrait: Boolean,
  chapters: ImmutableList<Segment> = persistentListOf(),
  chapterTitle: String? = null,
  trackOffsetXProvider: (() -> Float)? = null,
  trackWidthPxProvider: (() -> Float)? = null,
  modifier: Modifier = Modifier,
) {
  val isVisible = visible && duration > 0f

  // Preserve active bitmap across scrubbing events so there is zero flicker, flashing, or blank intermediate states
  var activeBitmap by remember { mutableStateOf<Bitmap?>(null) }
  if (bitmap != null && !bitmap.isRecycled) {
    activeBitmap = bitmap
  }
  val currentBitmap = (bitmap?.takeIf { !it.isRecycled }) ?: (activeBitmap?.takeIf { !it.isRecycled })

  AnimatedVisibility(
    visible = isVisible,
    enter = fadeIn(animationSpec = tween(80, easing = LinearOutSlowInEasing)),
    exit = fadeOut(animationSpec = tween(80, easing = FastOutLinearInEasing)),
    modifier = modifier.fillMaxWidth(),
  ) {
    val previewWidth = if (isPortrait) 152.dp else 168.dp
    val previewShape = remember { RoundedCornerShape(12.dp) }
    val timePillShape = remember { RoundedCornerShape(999.dp) }

    BoxWithConstraints(
      modifier = Modifier.fillMaxWidth(),
    ) {
      val density = LocalDensity.current
      val previewWidthPx = with(density) { previewWidth.toPx() }
      val containerWidthPx = constraints.maxWidth.toFloat()

      Column(
        modifier =
          Modifier
            .width(previewWidth)
            .graphicsLayer {
              val currentPos = positionProvider()
              val progress = if (duration > 0f) (currentPos / duration).coerceIn(0f, 1f) else 0f
              val trackOffset = trackOffsetXProvider?.invoke() ?: 0f
              val trackWidth = trackWidthPxProvider?.invoke()?.takeIf { it > 0f } ?: containerWidthPx
              val pointerXPx = trackOffset + (progress * trackWidth)
              val targetXPx = pointerXPx - (previewWidthPx / 2f)
              val maxOffsetPx = (containerWidthPx - previewWidthPx).coerceAtLeast(0f)
              translationX = targetXPx.coerceIn(0f, maxOffsetPx)
            },
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Surface(
          modifier =
            Modifier
              .fillMaxWidth()
              .aspectRatio(16f / 9f)
              .clip(previewShape),
          shape = previewShape,
          color = Color(0xFF141414),
          contentColor = Color.White,
          border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
          tonalElevation = 0.dp,
          shadowElevation = 10.dp,
        ) {
          PreviewThumbnailSurface(bitmap = currentBitmap)
        }

        val currentPos = positionProvider()
        val seconds = currentPos.toInt().coerceAtLeast(0)
        val timeText = remember(seconds) { Utils.prettyTime(seconds, false) }
        val resolvedChapterTitle =
          remember(chapters, seconds) {
            chapterTitle ?: chapterNameForPosition(chapters, currentPos)
          }
        val displayText =
          if (!resolvedChapterTitle.isNullOrBlank()) "$timeText • $resolvedChapterTitle" else timeText

        Surface(
          modifier = Modifier.padding(top = 4.dp),
          shape = timePillShape,
          color = Color.Black.copy(alpha = 0.82f),
          contentColor = Color.White,
          border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.14f)),
          tonalElevation = 0.dp,
          shadowElevation = 4.dp,
        ) {
          Text(
            text = displayText,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style =
              MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
              ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
private fun PreviewThumbnailSurface(bitmap: Bitmap?) {
  if (bitmap != null && !bitmap.isRecycled) {
    Image(
      bitmap = bitmap.asImageBitmap(),
      contentDescription = null,
      contentScale = ContentScale.Crop,
      modifier = Modifier.fillMaxSize(),
    )
  } else {
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .background(Color(0xFF141416)),
    )
  }
}

@Composable
private fun WavySeekbarTrack(
  positionProvider: () -> Float,
  duration: Float,
  chapters: List<Segment>,
  isPaused: Boolean,
  isScrubbing: Boolean,
  waveAmplitudeDp: Float,
  waveLengthDp: Float,
  strokeWidthDp: Float = 3.2f,
  showGlow: Boolean = true,
  useSeekbarEmoji: Boolean = false,
  seekbarEmoji: String = "🏀",
  loopStart: Float? = null,
  loopEnd: Float? = null,
  bufferDuration: Float? = null,
  playedColor: Color? = null,
  colorConfig: SeekbarColorConfig = SeekbarColorConfig(solidColor = playedColor),
  modifier: Modifier = Modifier,
) {
  val primaryColor = colorConfig.solidColor ?: (playedColor ?: MaterialTheme.colorScheme.primary)
  val inactiveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)
  val surfaceColor = MaterialTheme.colorScheme.surface

  val animatedInteraction by animateFloatAsState(
    targetValue = if (isScrubbing) 1f else 0f,
    animationSpec =
      spring(
        dampingRatio = AppMotion.Spatial.Standard.dampingRatio,
        stiffness = AppMotion.Spatial.Standard.stiffness,
      ),
    label = "wavy_thumb_interaction",
  )

  var phaseOffset by remember { mutableFloatStateOf(0f) }
  val density = LocalDensity.current
  val waveLengthPx = with(density) { waveLengthDp.dp.toPx() }
  val phaseSpeedPx = with(density) { 14.dp.toPx() }

  LaunchedEffect(isPaused) {
    if (isPaused) return@LaunchedEffect
    var lastFrameTime = withFrameMillis { it }
    while (isActive) {
      withFrameMillis { frameTimeMillis ->
        val deltaTime = (frameTimeMillis - lastFrameTime) / 1000f
        phaseOffset = (phaseOffset + deltaTime * phaseSpeedPx) % waveLengthPx
        lastFrameTime = frameTimeMillis
      }
    }
  }

  val wavyPath = remember { Path() }

  Canvas(
    modifier =
      modifier
        .fillMaxWidth()
        .height(32.dp),
  ) {
    val currentPosition = positionProvider()
    val progress = if (duration > 0f) (currentPosition / duration).coerceIn(0f, 1f) else 0f
    val totalWidth = size.width
    val playedPx = totalWidth * progress
    val centerY = size.height / 2f
    val strokeWidthPx = strokeWidthDp.dp.toPx()
    val amplitudePx = waveAmplitudeDp.dp.toPx()
    val activeBrush = colorConfig.createActiveBrush(totalWidth, size.height, primaryColor)

    // 1. Draw unplayed straight line
    if (playedPx < totalWidth) {
      drawLine(
        color = inactiveColor,
        start = Offset(playedPx, centerY),
        end = Offset(totalWidth, centerY),
        strokeWidth = strokeWidthPx,
        cap = StrokeCap.Round,
      )
    }

    // 3. Draw active wavy path
    if (playedPx > 0.5f) {
      wavyPath.reset()
      wavyPath.moveTo(0f, centerY)

      val step = 2.5.dp.toPx()
      val decayDist = (waveLengthPx * 1.1f).coerceAtLeast(1f)
      val fadeInDist = (waveLengthPx * 0.7f).coerceAtLeast(1f)

      var x = 0f
      while (x < playedPx) {
        val startEnv = (x / fadeInDist).coerceIn(0f, 1f)
        val endEnv = ((playedPx - x) / decayDist).coerceIn(0f, 1f)
        val smoothStart = startEnv * startEnv * (3f - 2f * startEnv)
        val smoothEnd = endEnv * endEnv * (3f - 2f * endEnv)
        val env = smoothStart * smoothEnd

        val rad = ((x - phaseOffset) / waveLengthPx) * (2f * Math.PI.toFloat())
        val y = centerY + kotlin.math.sin(rad) * amplitudePx * env
        wavyPath.lineTo(x, y)
        x += step
      }
      wavyPath.lineTo(playedPx, centerY)

      drawPath(
        path = wavyPath,
        brush = activeBrush,
        style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round, join = StrokeJoin.Round),
      )
    }

    // 4. Chapter markers (small circular white dots)
    if (chapters.isNotEmpty() && duration > 0f) {
      val dotRadius = 2.25.dp.toPx()
      chapters.forEach { chapter ->
        val frac = (chapter.start / duration).coerceIn(0f, 1f)
        val chapX = frac * totalWidth
        if (chapX > dotRadius && chapX < totalWidth - dotRadius) {
          drawCircle(
            color = Color.White,
            radius = dotRadius,
            center = Offset(chapX, centerY),
          )
        }
      }
    }

    // 5. A-B Loop indicators
    if ((loopStart != null || loopEnd != null) && duration > 0f) {
      val loopColor = Color(0xFFFFB300)
      val markerW = 2.5.dp.toPx()
      val markerH = 16.dp.toPx()
      loopStart?.let { start ->
        val px = (start / duration).coerceIn(0f, 1f) * totalWidth
        drawLine(loopColor, Offset(px, centerY - markerH / 2f), Offset(px, centerY + markerH / 2f), markerW)
      }
      loopEnd?.let { end ->
        val px = (end / duration).coerceIn(0f, 1f) * totalWidth
        drawLine(loopColor, Offset(px, centerY - markerH / 2f), Offset(px, centerY + markerH / 2f), markerW)
      }
      if (loopStart != null && loopEnd != null) {
        val minPx = (minOf(loopStart, loopEnd) / duration).coerceIn(0f, 1f) * totalWidth
        val maxPx = (maxOf(loopStart, loopEnd) / duration).coerceIn(0f, 1f) * totalWidth
        drawRect(
          color = loopColor.copy(alpha = 0.25f),
          topLeft = Offset(minPx, centerY - markerH / 2f),
          size = Size(maxPx - minPx, markerH),
        )
      }
    }

    // 6. Draw glowing halo seek dot (thumb)
    val baseThumbRadius = 6.5.dp.toPx()
    val thumbRadius = baseThumbRadius + (2.dp.toPx() * animatedInteraction)
    val dotCenter = Offset(playedPx, centerY)
    val thumbBrush =
      if (colorConfig.colorType == SeekbarColorType.Gradient && colorConfig.applyToThumb) {
        colorConfig.createThumbBrush(dotCenter, thumbRadius, primaryColor)
      } else {
        null
      }

    if (showGlow) {
      // Outer soft glow halo
      drawCircle(
        color = primaryColor.copy(alpha = 0.18f + 0.08f * animatedInteraction),
        radius = thumbRadius * 2.1f,
        center = dotCenter,
      )
      // Mid glow halo
      drawCircle(
        color = primaryColor.copy(alpha = 0.32f + 0.10f * animatedInteraction),
        radius = thumbRadius * 1.48f,
        center = dotCenter,
      )
    }

    drawSeekbarThumb(
      center = dotCenter,
      radius = thumbRadius,
      color = primaryColor,
      brush = thumbBrush,
      useEmoji = useSeekbarEmoji,
      emoji = seekbarEmoji,
    )
  }
}

@Composable
fun SeekbarStylePreview(
  style: SeekbarStyle,
  progress: Float = 0.38f,
  useWavySeekbar: Boolean = true,
  useSeekbarEmoji: Boolean = false,
  seekbarEmoji: String = "🏀",
  colorConfig: SeekbarColorConfig = SeekbarColorConfig(),
  modifier: Modifier = Modifier,
) {
  when (style) {
    SeekbarStyle.Normal -> {
      NormalSeekbar(
        positionProvider = { progress * 100f },
        duration = 100f,
        chapters = emptyList(),
        isPaused = false,
        isScrubbing = false,
        useSeekbarEmoji = useSeekbarEmoji,
        seekbarEmoji = seekbarEmoji,
        colorConfig = colorConfig,
        modifier = modifier,
      )
    }
    SeekbarStyle.Standard -> {
      StandardSeekbar(
        positionProvider = { progress * 100f },
        duration = 100f,
        chapters = persistentListOf(),
        isPaused = false,
        isScrubbing = false,
        seekbarStyle = SeekbarStyle.Standard,
        colorConfig = colorConfig,
        modifier = modifier,
      )
    }
    SeekbarStyle.Thick -> {
      StandardSeekbar(
        positionProvider = { progress * 100f },
        duration = 100f,
        chapters = persistentListOf(),
        isPaused = false,
        isScrubbing = false,
        seekbarStyle = SeekbarStyle.Thick,
        colorConfig = colorConfig,
        modifier = modifier,
      )
    }
    SeekbarStyle.WaveDot -> {
      WaveDotSeekbar(
        positionProvider = { progress * 100f },
        duration = 100f,
        chapters = emptyList(),
        isPaused = false,
        isScrubbing = false,
        useSeekbarEmoji = useSeekbarEmoji,
        seekbarEmoji = seekbarEmoji,
        colorConfig = colorConfig,
        modifier = modifier,
      )
    }
    SeekbarStyle.Glassmorphism -> {
      GlassmorphismSeekbar(
        positionProvider = { progress * 100f },
        duration = 100f,
        chapters = emptyList(),
        isPaused = false,
        isScrubbing = false,
        useSeekbarEmoji = useSeekbarEmoji,
        seekbarEmoji = seekbarEmoji,
        colorConfig = colorConfig,
        modifier = modifier,
      )
    }
  }
}

@Composable
private fun GlassmorphismSeekbar(
  positionProvider: () -> Float,
  duration: Float,
  chapters: List<Segment>,
  isPaused: Boolean,
  isScrubbing: Boolean,
  useSeekbarEmoji: Boolean = false,
  seekbarEmoji: String = "🏀",
  loopStart: Float? = null,
  loopEnd: Float? = null,
  bufferDuration: Float? = null,
  playedColor: Color? = null,
  colorConfig: SeekbarColorConfig = SeekbarColorConfig(solidColor = playedColor),
  modifier: Modifier = Modifier,
) {
  val primaryColor = colorConfig.solidColor ?: (playedColor ?: MaterialTheme.colorScheme.primary)

  val animatedInteraction by animateFloatAsState(
    targetValue = if (isScrubbing) 1f else 0f,
    animationSpec =
      spring(
        dampingRatio = AppMotion.Spatial.Standard.dampingRatio,
        stiffness = AppMotion.Spatial.Standard.stiffness,
      ),
    label = "glassmorphism_thumb_interaction",
  )

  Canvas(
    modifier =
      modifier
        .fillMaxWidth()
        .height(32.dp),
  ) {
    val currentPosition = positionProvider()
    val progress = if (duration > 0f) (currentPosition / duration).coerceIn(0f, 1f) else 0f
    val totalWidth = size.width
    val centerY = size.height / 2f
    val activeBrush = colorConfig.createActiveBrush(totalWidth, size.height, primaryColor)

    val outerTrackHeight = 14.dp.toPx()
    val outerTrackRadius = outerTrackHeight / 2f
    val outerTrackTop = centerY - outerTrackRadius

    // 1. Outer Glass Track Background (Translucent pill)
    drawRoundRect(
      color = Color.White.copy(alpha = 0.15f),
      topLeft = Offset(0f, outerTrackTop),
      size = Size(totalWidth, outerTrackHeight),
      cornerRadius = CornerRadius(outerTrackRadius, outerTrackRadius),
    )

    // Outer Glass Track Subtle Border
    drawRoundRect(
      color = Color.White.copy(alpha = 0.40f),
      topLeft = Offset(0.5f, outerTrackTop + 0.5f),
      size = Size(totalWidth - 1f, outerTrackHeight - 1f),
      cornerRadius = CornerRadius(outerTrackRadius - 0.5f, outerTrackRadius - 0.5f),
      style = Stroke(width = 1.dp.toPx()),
    )

    // 2. Buffer Progress (if available)
    if (bufferDuration != null && duration > 0f) {
      val bufferFrac = (bufferDuration / duration).coerceIn(0f, 1f)
      val bufferPx = totalWidth * bufferFrac
      if (bufferPx > 0f) {
        val inset = 2.dp.toPx()
        val innerHeight = outerTrackHeight - inset * 2f
        val innerRadius = innerHeight / 2f
        drawRoundRect(
          color = primaryColor.copy(alpha = 0.25f),
          topLeft = Offset(inset, centerY - innerRadius),
          size = Size((bufferPx - inset * 2f).coerceAtLeast(0f), innerHeight),
          cornerRadius = CornerRadius(innerRadius, innerRadius),
        )
      }
    }

    // 3. Active Played Fill (Frosted tinted glass pill)
    val playedPx = totalWidth * progress
    val inset = 2.dp.toPx()
    val innerHeight = outerTrackHeight - inset * 2f
    val innerRadius = innerHeight / 2f
    val innerTop = centerY - innerRadius

    if (playedPx > inset * 2f) {
      val activeWidth = (playedPx - inset).coerceIn(0f, totalWidth - inset * 2f)
      // Active track fill
      drawRoundRect(
        brush = activeBrush,
        topLeft = Offset(inset, innerTop),
        size = Size(activeWidth, innerHeight),
        cornerRadius = CornerRadius(innerRadius, innerRadius),
      )
      // Subtle top specular highlight on active track
      drawRoundRect(
        color = Color.White.copy(alpha = 0.30f),
        topLeft = Offset(inset + 1.dp.toPx(), innerTop + 0.5.dp.toPx()),
        size = Size((activeWidth - 2.dp.toPx()).coerceAtLeast(0f), innerHeight * 0.45f),
        cornerRadius = CornerRadius(innerRadius * 0.5f, innerRadius * 0.5f),
      )
    }

    // 4. Chapter Markers (Subtle glass ticks)
    if (chapters.isNotEmpty() && duration > 0f) {
      val tickHeight = innerHeight * 0.7f
      val tickW = 1.5.dp.toPx()
      chapters.forEach { chapter ->
        val frac = (chapter.start / duration).coerceIn(0f, 1f)
        val chapX = frac * totalWidth
        if (chapX > outerTrackRadius && chapX < totalWidth - outerTrackRadius) {
          drawLine(
            color = Color.White.copy(alpha = 0.65f),
            start = Offset(chapX, centerY - tickHeight / 2f),
            end = Offset(chapX, centerY + tickHeight / 2f),
            strokeWidth = tickW,
            cap = StrokeCap.Round,
          )
        }
      }
    }

    // 5. A-B Loop markers
    if ((loopStart != null || loopEnd != null) && duration > 0f) {
      val loopColor = Color(0xFFFFB300)
      val markerW = 2.5.dp.toPx()
      val markerH = outerTrackHeight + 4.dp.toPx()
      loopStart?.let { start ->
        val px = (start / duration).coerceIn(0f, 1f) * totalWidth
        drawLine(loopColor, Offset(px, centerY - markerH / 2f), Offset(px, centerY + markerH / 2f), markerW)
      }
      loopEnd?.let { end ->
        val px = (end / duration).coerceIn(0f, 1f) * totalWidth
        drawLine(loopColor, Offset(px, centerY - markerH / 2f), Offset(px, centerY + markerH / 2f), markerW)
      }
      if (loopStart != null && loopEnd != null) {
        val minPx = (minOf(loopStart, loopEnd) / duration).coerceIn(0f, 1f) * totalWidth
        val maxPx = (maxOf(loopStart, loopEnd) / duration).coerceIn(0f, 1f) * totalWidth
        drawRect(
          color = loopColor.copy(alpha = 0.25f),
          topLeft = Offset(minPx, centerY - outerTrackRadius),
          size = Size(maxPx - minPx, outerTrackHeight),
        )
      }
    }

    // 6. Glassmorphism Thumb Orb
    val baseThumbRadius = 9.dp.toPx()
    val thumbRadius = baseThumbRadius + (2.dp.toPx() * animatedInteraction)
    val dotCenter = Offset(playedPx.coerceIn(thumbRadius, totalWidth - thumbRadius), centerY)
    val thumbBrush =
      if (colorConfig.colorType == SeekbarColorType.Gradient && colorConfig.applyToThumb) {
        colorConfig.createThumbBrush(dotCenter, thumbRadius, primaryColor)
      } else {
        null
      }

    if (useSeekbarEmoji) {
      drawSeekbarThumb(
        center = dotCenter,
        radius = thumbRadius,
        color = primaryColor,
        brush = thumbBrush,
        useEmoji = true,
        emoji = seekbarEmoji,
      )
    } else {
      // Soft outer glow
      drawCircle(
        color = primaryColor.copy(alpha = 0.25f + 0.10f * animatedInteraction),
        radius = thumbRadius * 1.6f,
        center = dotCenter,
      )
      // Frosted translucent inner core
      if (thumbBrush != null) {
        drawCircle(
          brush = thumbBrush,
          radius = thumbRadius,
          center = dotCenter,
        )
      } else {
        drawCircle(
          color = primaryColor.copy(alpha = 0.45f),
          radius = thumbRadius,
          center = dotCenter,
        )
      }
      // Glass border ring
      drawCircle(
        color = Color.White.copy(alpha = 0.90f),
        radius = thumbRadius - 0.75.dp.toPx(),
        center = dotCenter,
        style = Stroke(width = 1.5.dp.toPx()),
      )
      // Subtle specular shine point (top-left)
      drawCircle(
        color = Color.White.copy(alpha = 0.75f),
        radius = thumbRadius * 0.28f,
        center = Offset(dotCenter.x - thumbRadius * 0.35f, dotCenter.y - thumbRadius * 0.35f),
      )
    }
  }
}

@Composable
fun SeekbarStyleLivePreview(
  style: SeekbarStyle,
  useWavySeekbar: Boolean = true,
  useSeekbarEmoji: Boolean = false,
  seekbarEmoji: String = "🏀",
  colorConfig: SeekbarColorConfig = SeekbarColorConfig(),
  modifier: Modifier = Modifier,
) {
  val infiniteTransition = rememberInfiniteTransition(label = "seekbar_live_preview")
  val animatedProgress by infiniteTransition.animateFloat(
    initialValue = 0f,
    targetValue = 1f,
    animationSpec =
      infiniteRepeatable(
        animation = tween(4000, easing = LinearEasing),
        repeatMode = RepeatMode.Reverse,
      ),
    label = "live_preview_progress",
  )

  SeekbarStylePreview(
    style = style,
    progress = animatedProgress,
    useWavySeekbar = useWavySeekbar,
    useSeekbarEmoji = useSeekbarEmoji,
    seekbarEmoji = seekbarEmoji,
    colorConfig = colorConfig,
    modifier = modifier,
  )
}

@Composable
fun VideoTimer(
  value: Float,
  isInverted: Boolean,
  modifier: Modifier = Modifier,
  textColor: Color = MaterialTheme.colorScheme.onSurface,
  onClick: () -> Unit = {},
) {
  val seconds = value.toInt()
  val timeText = remember(seconds, isInverted) { Utils.prettyTime(seconds, isInverted) }
  val interactionSource = remember { MutableInteractionSource() }
  Text(
    modifier =
      modifier
        .clickable(
          interactionSource = interactionSource,
          indication = ripple(bounded = false, radius = 20.dp),
          onClick = onClick,
        ).padding(horizontal = 6.dp)
        .wrapContentHeight(Alignment.CenterVertically),
    text = timeText,
    color = textColor,
    textAlign = TextAlign.Center,
    style =
      MaterialTheme.typography.bodyMedium.copy(
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum",
      ),
  )
}

@Composable
fun StandardSeekbar(
  position: Float,
  duration: Float,
  chapters: ImmutableList<Segment>,
  isPaused: Boolean = false,
  isScrubbing: Boolean = false,
  seekbarStyle: SeekbarStyle = SeekbarStyle.Standard,
  interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
  loopStart: Float? = null,
  loopEnd: Float? = null,
  bufferDuration: Float? = null,
  playedColor: Color? = null,
  colorConfig: SeekbarColorConfig = SeekbarColorConfig(solidColor = playedColor),
  modifier: Modifier = Modifier,
) = StandardSeekbar(
  positionProvider = { position },
  duration = duration,
  chapters = chapters,
  isPaused = isPaused,
  isScrubbing = isScrubbing,
  seekbarStyle = seekbarStyle,
  interactionSource = interactionSource,
  loopStart = loopStart,
  loopEnd = loopEnd,
  bufferDuration = bufferDuration,
  playedColor = playedColor,
  colorConfig = colorConfig,
  modifier = modifier,
)

@Composable
fun StandardSeekbar(
  positionProvider: () -> Float,
  duration: Float,
  chapters: ImmutableList<Segment>,
  isPaused: Boolean = false,
  isScrubbing: Boolean = false,
  seekbarStyle: SeekbarStyle = SeekbarStyle.Standard,
  interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
  loopStart: Float? = null,
  loopEnd: Float? = null,
  bufferDuration: Float? = null,
  playedColor: Color? = null,
  colorConfig: SeekbarColorConfig = SeekbarColorConfig(solidColor = playedColor),
  modifier: Modifier = Modifier,
) {
  val primaryColor = colorConfig.solidColor ?: (playedColor ?: MaterialTheme.colorScheme.primary)
  val isPressed by interactionSource.collectIsPressedAsState()
  val isDragged by interactionSource.collectIsDraggedAsState()
  val isThumbInteracting = isPressed || isDragged || isScrubbing

  // Animation state (same as SquigglySeekbar)
  var heightFraction by remember { mutableFloatStateOf(1f) }
  val scope = rememberCoroutineScope()

  // Animate height fraction based on paused state and scrubbing state (same as SquigglySeekbar)
  LaunchedEffect(isPaused, isScrubbing) {
    val shouldFlatten = isPaused || isScrubbing
    val targetHeight = if (shouldFlatten) 0.7f else 1f // Slightly less dramatic for standard seekbar
    val startDelay = if (shouldFlatten) 0L else 60L

    if (startDelay > 0L) {
      kotlinx.coroutines.delay(startDelay)
    }

    val animator = Animatable(heightFraction)
    animator.animateTo(
      targetValue = targetHeight,
      animationSpec =
        spring(
          dampingRatio = AppMotion.Spatial.Expressive.dampingRatio,
          stiffness = AppMotion.Spatial.Expressive.stiffness,
        ),
    ) {
      heightFraction = value
    }
  }

  val isThick = seekbarStyle == SeekbarStyle.Thick
  val baseTrackHeight = if (isThick) 16.dp else 8.dp
  val chapterStarts = remember(chapters) { chapters.map(Segment::start) }
  val thumbWidth by animateDpAsState(
    targetValue =
      when {
        isThick && isThumbInteracting -> 4.dp
        isThumbInteracting -> 3.dp
        else -> 6.dp
      },
    animationSpec = spring(stiffness = 900f, dampingRatio = 0.9f),
    label = "standard_seekbar_thumb_width",
  )
  val thumbHeight = if (isThick) 16.dp else 24.dp
  val chapterGapHalfDp by animateDpAsState(
    targetValue = if (isThumbInteracting) 2.dp else 1.5.dp,
    animationSpec =
      spring(
        dampingRatio = AppMotion.Spatial.Standard.dampingRatio,
        stiffness = AppMotion.Spatial.Standard.stiffness,
      ),
    label = "standard_chapter_gap",
  )

  Canvas(modifier = modifier.fillMaxWidth().height(thumbHeight)) {
    val currentPosition = positionProvider()
    val safeDuration = duration.takeIf { it.isFinite() && it > 0f } ?: 0f
    val playedFraction =
      if (safeDuration > 0f) {
        currentPosition.takeIf { it.isFinite() }?.div(safeDuration)?.coerceIn(0f, 1f) ?: 0f
      } else {
        0f
      }
    val playedPx = size.width * playedFraction
    val trackHeight = baseTrackHeight.toPx() * heightFraction
    val centerY = size.height / 2f
    val thumbWidthPx = thumbWidth.toPx()
    val thumbHeightPx = thumbHeight.toPx()
    val thumbGapHalf = (thumbWidthPx + if (isThick) 8.dp.toPx() else 10.dp.toPx()) / 2f
    val thumbGapStart = (playedPx - thumbGapHalf).coerceIn(0f, size.width)
    val thumbGapEnd = (playedPx + thumbGapHalf).coerceIn(0f, size.width)
    val segments =
      seekbarTrackSegments(
        chapterStarts = chapterStarts,
        duration = safeDuration,
        trackWidth = size.width,
        chapterGapHalf = chapterGapHalfDp.toPx(),
        extraGaps = listOf(thumbGapStart to thumbGapEnd),
      )

    val activeBrush = colorConfig.createActiveBrush(size.width, size.height, primaryColor)
    drawSeekbarTrackSegments(
      segments = segments,
      playedPx = playedPx,
      centerY = centerY,
      trackHeight = trackHeight,
      playedColor = primaryColor,
      unplayedColor = primaryColor.copy(alpha = 0.3f),
      playedBrush = activeBrush,
    )

    if ((loopStart != null || loopEnd != null) && safeDuration > 0f) {
      val loopColor = Color(0xFFFFB300)
      val markerWidth = 2.dp.toPx()
      val trackTop = centerY - trackHeight / 2f
      val trackBottom = centerY + trackHeight / 2f

      loopStart?.let { start ->
        val startPx = (start / safeDuration).coerceIn(0f, 1f) * size.width
        drawLine(loopColor, Offset(startPx, trackTop), Offset(startPx, trackBottom), markerWidth)
      }
      loopEnd?.let { end ->
        val endPx = (end / safeDuration).coerceIn(0f, 1f) * size.width
        drawLine(loopColor, Offset(endPx, trackTop), Offset(endPx, trackBottom), markerWidth)
      }
      if (loopStart != null && loopEnd != null) {
        val minPx = (minOf(loopStart, loopEnd) / safeDuration).coerceIn(0f, 1f) * size.width
        val maxPx = (maxOf(loopStart, loopEnd) / safeDuration).coerceIn(0f, 1f) * size.width
        drawRect(
          color = loopColor.copy(alpha = 0.3f),
          topLeft = Offset(minPx, trackTop),
          size = Size(maxPx - minPx, trackHeight),
        )
      }
    }

    val thumbLeft =
      (playedPx - thumbWidthPx / 2f)
        .coerceIn(0f, (size.width - thumbWidthPx).coerceAtLeast(0f))
    val thumbBrush =
      if (colorConfig.colorType == SeekbarColorType.Gradient && colorConfig.applyToThumb) {
        colorConfig.createThumbBrush(Offset(playedPx, centerY), thumbWidthPx, primaryColor)
      } else {
        null
      }

    if (thumbBrush != null) {
      drawRoundRect(
        brush = thumbBrush,
        topLeft = Offset(thumbLeft, centerY - thumbHeightPx / 2f),
        size = Size(thumbWidthPx, thumbHeightPx),
        cornerRadius = CornerRadius(thumbWidthPx / 2f),
      )
    } else {
      drawRoundRect(
        color = primaryColor,
        topLeft = Offset(thumbLeft, centerY - thumbHeightPx / 2f),
        size = Size(thumbWidthPx, thumbHeightPx),
        cornerRadius = CornerRadius(thumbWidthPx / 2f),
      )
    }
  }
}

@Preview(name = "Seekbar - Normal (default)")
@Composable
private fun PreviewSeekBarNormal() {
  SeekbarWithTimers(
    position = 30f,
    duration = 180f,
    onValueChange = {},
    onValueChangeFinished = {},
    timersInverted = Pair(false, true),
    positionTimerOnClick = {},
    durationTimerOnCLick = {},
    chapters = persistentListOf(),
    skipSegments = persistentListOf(),
    paused = false,
    seekbarStyle = SeekbarStyle.Normal,
  )
}

@Preview(name = "Seekbar Style Previews")
@Composable
private fun PreviewSeekbarStyles() {
  androidx.compose.foundation.layout.Column(
    modifier = Modifier.padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    SeekbarStyle.entries.forEach { style ->
      androidx.compose.material3.Text(style.name)
      SeekbarStylePreview(style = style)
    }
  }
}
