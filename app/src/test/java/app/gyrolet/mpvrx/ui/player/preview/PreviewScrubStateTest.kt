package app.gyrolet.mpvrx.ui.player.preview

import kotlin.test.Test
import kotlin.test.assertEquals

class PreviewScrubStateTest {

  @Test
  fun testCalculateProgress() {
    assertEquals(0.5f, PreviewScrubState.calculateProgress(500f, 1000f), 0.001f)
    assertEquals(0.0f, PreviewScrubState.calculateProgress(0f, 1000f), 0.001f)
    assertEquals(1.0f, PreviewScrubState.calculateProgress(1000f, 1000f), 0.001f)

    assertEquals(0.0f, PreviewScrubState.calculateProgress(-50f, 1000f), 0.001f)
    assertEquals(1.0f, PreviewScrubState.calculateProgress(1500f, 1000f), 0.001f)

    assertEquals(0.0f, PreviewScrubState.calculateProgress(50f, 0f), 0.001f)
  }

  @Test
  fun testCalculateTargetTime() {
    assertEquals(60.0f, PreviewScrubState.calculateTargetTime(0.5f, 120.0f), 0.001f)
    assertEquals(0.0f, PreviewScrubState.calculateTargetTime(0.0f, 120.0f), 0.001f)
    assertEquals(120.0f, PreviewScrubState.calculateTargetTime(1.0f, 120.0f), 0.001f)
    assertEquals(0.0f, PreviewScrubState.calculateTargetTime(0.5f, 0.0f), 0.001f)
  }

  @Test
  fun testCalculateClampedPopupTranslationX_CenterAlignment() {
    val containerWidth = 1000f
    val trackOffset = 100f
    val trackWidth = 800f
    val previewWidth = 200f

    val translationCenter =
      PreviewScrubState.calculateClampedPopupTranslationX(
        progress = 0.5f,
        trackOffsetX = trackOffset,
        trackWidthPx = trackWidth,
        previewWidthPx = previewWidth,
        containerWidthPx = containerWidth,
      )
    assertEquals(400f, translationCenter, 0.001f)
  }

  @Test
  fun testCalculateClampedPopupTranslationX_LeftClamp() {
    val containerWidth = 1000f
    val trackOffset = 50f
    val trackWidth = 900f
    val previewWidth = 300f

    val translationLeft =
      PreviewScrubState.calculateClampedPopupTranslationX(
        progress = 0.0f,
        trackOffsetX = trackOffset,
        trackWidthPx = trackWidth,
        previewWidthPx = previewWidth,
        containerWidthPx = containerWidth,
      )
    assertEquals(0f, translationLeft, 0.001f)
  }

  @Test
  fun testCalculateClampedPopupTranslationX_RightClamp() {
    val containerWidth = 1000f
    val trackOffset = 50f
    val trackWidth = 900f
    val previewWidth = 300f

    val translationRight =
      PreviewScrubState.calculateClampedPopupTranslationX(
        progress = 1.0f,
        trackOffsetX = trackOffset,
        trackWidthPx = trackWidth,
        previewWidthPx = previewWidth,
        containerWidthPx = containerWidth,
      )
    assertEquals(700f, translationRight, 0.001f)
  }
}
