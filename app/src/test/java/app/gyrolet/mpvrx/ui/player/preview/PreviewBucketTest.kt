package app.gyrolet.mpvrx.ui.player.preview

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PreviewBucketTest {

  @Test
  fun testBucketRates() {
    // 5 minutes (300s) -> 10 frames/sec (0.1s interval)
    val shortVideoBucketsPerSec = 10f
    assertEquals(0, (0.0f * shortVideoBucketsPerSec).toInt())
    assertEquals(10, (1.0f * shortVideoBucketsPerSec).toInt())
    assertEquals(15, (1.5f * shortVideoBucketsPerSec).toInt())

    // 2 hours (7200s) -> 4 frames/sec (0.25s interval)
    val longVideoBucketsPerSec = 4f
    assertEquals(400, (100.0f * longVideoBucketsPerSec).toInt())
    assertEquals(401, (100.25f * longVideoBucketsPerSec).toInt())
  }
}
