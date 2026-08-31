package app.gyrolet.mpvrx.ui.player.preview

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentSkipListMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SeekPreviewCacheLogicTest {

  private val sourceIndices = ConcurrentHashMap<String, ConcurrentSkipListMap<Long, String>>()

  private fun makeGenSourceKey(generation: Long, source: String): String = "$generation|$source"
  private fun makeKey(generation: Long, source: String, timeMs: Long): String = "$generation|$source|$timeMs"

  private fun putKey(generation: Long, source: String, timeMs: Long) {
    val key = makeKey(generation, source, timeMs)
    val genSource = makeGenSourceKey(generation, source)
    val index = sourceIndices.computeIfAbsent(genSource) { ConcurrentSkipListMap() }
    index[timeMs] = key
  }

  private fun findNearestKey(
    generation: Long,
    source: String,
    timeMs: Long,
    maxDistanceMs: Long = Long.MAX_VALUE,
  ): String? {
    val genSource = makeGenSourceKey(generation, source)
    val index = sourceIndices[genSource] ?: return null
    val floor = index.floorEntry(timeMs)
    val ceiling = index.ceilingEntry(timeMs)

    var bestKey: String? = null
    var bestDistance = Long.MAX_VALUE

    if (floor != null) {
      val dist = timeMs - floor.key
      if (dist <= maxDistanceMs) {
        bestKey = floor.value
        bestDistance = dist
      }
    }

    if (ceiling != null) {
      val dist = ceiling.key - timeMs
      if (dist < bestDistance && dist <= maxDistanceMs) {
        bestKey = ceiling.value
      }
    }

    return bestKey
  }

  @Test
  fun testExactAndNearestRetrieval() {
    putKey(1L, "video.mp4", 1000L)
    putKey(1L, "video.mp4", 2000L)
    putKey(1L, "video.mp4", 5000L)

    // Exact
    assertEquals("1|video.mp4|1000", findNearestKey(1L, "video.mp4", 1000L))
    assertEquals("1|video.mp4|2000", findNearestKey(1L, "video.mp4", 2000L))

    // Nearest between 1000 and 2000
    assertEquals("1|video.mp4|1000", findNearestKey(1L, "video.mp4", 1200L))
    assertEquals("1|video.mp4|2000", findNearestKey(1L, "video.mp4", 1800L))

    // Distant seek (e.g. 8000ms -> should return closest 5000ms)
    assertEquals("1|video.mp4|5000", findNearestKey(1L, "video.mp4", 8000L))

    // Other generation should be isolated
    assertNull(findNearestKey(2L, "video.mp4", 1000L))
  }
}
