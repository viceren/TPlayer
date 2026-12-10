package live.alist.mpv.repository.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * `trackInfoFromRaw` 单测（#38 从 LibavAudioExtractor.tracks() 抽出的映射逻辑）。
 *
 * 原逻辑内联在 for 循环里，`info.size >= 6` 是防 native 返回长度不足的
 * **唯一防线**。这条防线失效会导致 ArrayIndexOutOfBoundsException 崩在
 * JNI 边界上（最难查的一类崩溃），所以逐条长度边界都必须固定。
 *
 * 字段顺序（native 约定）：
 * [0]=streamIndex [1]=codecId [2]=sampleRate [3]=channels
 * [4]=durationMs  [5]=mediaType(1=audio)
 */
class TrackInfoFromRawTest {
  @Test
  fun happyPath() {
    val raw = intArrayOf(0, 86017, 48000, 2, 123456, 1)
    val info = trackInfoFromRaw(raw)!!
    assertEquals(0, info.index)
    assertEquals(86017, info.codecId)
    assertEquals(48000, info.sampleRate)
    assertEquals(2, info.channels)
    assertEquals(123456L, info.durationMs)
    assertEquals(1, info.mediaType)
  }

  @Test
  fun durationIsLongEvenFromIntArray() {
    // native 侧是 IntArray，durationMs 字段必须安全转 Long（防超大时长溢出为负）
    val raw = intArrayOf(0, 1, 44100, 2, Int.MAX_VALUE, 1)
    val info = trackInfoFromRaw(raw)!!
    assertEquals(2147483647L, info.durationMs)
  }

  @Test
  fun nullReturnsNull() {
    assertNull(trackInfoFromRaw(null))
  }

  @Test
  fun shortArraysReturnNull() {
    // 长度不足 6 一律拒绝——这是下标越界的防线
    val lengths = listOf(0, 1, 2, 3, 4, 5)
    for (len in lengths) {
      val raw = IntArray(len) { it }
      assertNull("长度 $len 应返回 null", trackInfoFromRaw(raw))
    }
  }

  @Test
  fun exactlySixIsAccepted() {
    val raw = intArrayOf(5, 4, 3, 2, 1, 0)
    val info = trackInfoFromRaw(raw)!!
    assertEquals(5, info.index)
    assertEquals(0, info.mediaType)
  }

  @Test
  fun longerArraysIgnoreExtraFields() {
    // native 若返回多于 6 个（未来扩展），只取前 6 个，不崩
    val raw = intArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9)
    val info = trackInfoFromRaw(raw)!!
    assertEquals(1, info.index)
    assertEquals(6, info.mediaType)
  }

  @Test
  fun negativeAndZeroValuesPassThrough() {
    // 未知轨道可能返回 -1；映射层不解释语义，原样传递
    val raw = intArrayOf(-1, -1, -1, 0, 0, -1)
    val info = trackInfoFromRaw(raw)!!
    assertEquals(-1, info.index)
    assertEquals(0, info.channels)
    assertEquals(0L, info.durationMs)
  }
}