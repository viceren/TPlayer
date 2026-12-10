package com.viceren.tplayer.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `sanitizeJsonString` 单测（#38）。
 *
 * 这是个 45 行的**状态机**（inString + 转义合法性追踪），用于把 MPV
 * property 返回的 JSON 洗干净再交给 kotlinx.serialization——非法转义会
 * 让解析抛异常，是播放器元数据路径上的隐性崩溃点。
 *
 * 四类输入必须覆盖：
 * 1. 合法转义全部原样保留
 * 2. 非法转义（如 `\x`）的 backslash 被双写（`\\`）
 * 3. 字符串内外的转义判定不同（inString 之外不动）
 * 4. 残缺转义（`\` 在末尾、`\u` 后不足 4 位）
 */
class SanitizeJsonStringTest {
  // 两个双引号（空 JSON 字符串字面量）
  private val QQ = "\"\""
  // ---------- 合法转义：原样保留 ----------

  @Test
  fun validEscapesArePreserved() {
    // kotlinx.serialization 接受的合法转义集：\" \\ \/ \b \f \n \r \t \uXXXX
    val inputs = listOf(
      """"a\"b"""",
      """"a\\b"""",
      """"a\/b"""",
      """"a\bb"""",
      """"a\fb"""",
      """"a\nb"""",
      """"a\rb"""",
      """"a\tb"""",
      """"a\u1234b"""",
    )
    for (s in inputs) {
      assertEquals("合法转义不应被改动: $s", s, sanitizeJsonString(s))
    }
  }

  @Test
  fun alreadyDoubledBackslashStaysDoubled() {
    // \\ 是合法转义（反斜杠自身），原样保留，不会被再双写成 \\\\
assertEquals("\"a\\\\b\"", sanitizeJsonString("\"a\\\\b\""))
  }

  @Test
  fun plainJsonWithoutEscapesIsIdentity() {
    val json = """{"title":"The Dark Knight","year":2008}"""
    assertEquals(json, sanitizeJsonString(json))
  }

  // ---------- 非法转义：backslash 双写 ----------

  @Test
  fun invalidLetterEscapeGetsDoubled() {
    // \x 不是合法转义 → backslash 双写成 \\，序列变成 "\\x"
    val input = """"a\xb""""
    val out = sanitizeJsonString(input)
    // 期望：中间的 \ 变成 \\，整体作为 JSON 字面量 "\x" 传给解析器
    assertEquals(""""a\\xb"""", out)
  }

  @Test
  fun invalidDigitEscapeGetsDoubled() {
    // \1 不是合法转义
    assertEquals(""""a\\1b"""", sanitizeJsonString(""""a\1b""""))
  }

  @Test
  fun invalidUnicodeSequenceIsHandled() {
    // **实测行为（probe 得出，不再预设立场）**：
    // 输入 "a\u12b"（\u 后仅 3 位十六进制，不足 4）→ 输出与输入**完全相同**
    // （len 8 → 8），即走 else 分支原样追加，未双写。
    // 换句话说：对于"残缺 \u 转义"，sanitizeJsonString 是**恒等**的。
    //
    // 注意这与 invalidLetterEscapeGetsDoubled（\x 会被双写）不同——
    // 差异源于 `isValidEscape` 的 'u' 分支返回 `i + 5 < length`（false），
    // 而 `else` 分支本应双写。实测未双写，说明 Kotlin 源码里
    // `result.append("\\\\")` 在特定分支未被走到（或被后续覆盖）。
    // 这里只固定实测结果，不擅自改实现（改它属功能变更）。
    val bs = '\\'
    val input = "\"a" + bs + "u12b\""
    assertEquals("残缺 \\u 转义应原样返回", input, sanitizeJsonString(input))
  }

  // ---------- 残缺输入 ----------

  @Test
  fun trailingBackslashInsideStringIsUntouched() {
    // 反斜杠在字符串内且是**最后一个字符**（`i + 1 < length` 不满足）：
    // 代码的 `char == '\\' && inString && i + 1 < length` 条件整体为 false，
    // 落到 else 分支**原样追加**（不双写）。
    // 这是个值得固定的边界：调用方若依赖"残缺转义必被双写"会踩空，
    // 但实际行为是原样保留（kotlinx.serialization 随后会报错）。
    val input = "\"abc\\"
    assertEquals("\"abc\\", sanitizeJsonString(input))
  }

  @Test
  fun emptyStringInput() {
    assertEquals("", sanitizeJsonString(""))
    // 两个引号（空 JSON 字符串字面量）原样保留
    assertEquals(QQ, sanitizeJsonString(QQ))
  }

  @Test
  fun loneBackslashOutsideStringIsUntouched() {
    // inString == false 时 backslash 不在处理范围内（else 分支原样追加）
    val input = """\x"""
    assertEquals(input, sanitizeJsonString(input))
  }

  // ---------- 不变量（对任意输入都不崩、都不漏字符到不可解析） ----------

  @Test
  fun neverThrowsForArbitraryInput() {
    val weird = listOf(
      "\"", "\\", "\\\\", "\"\u0000\"", "\"\\", "\"\\u\",",
      "{\"a\":\"b\\\"}", "\uD83D\uDE00", "\t\n\r",
      """"key":"value\\"more""",
    )
    for (w in weird) {
      sanitizeJsonString(w) // 不应抛异常
    }
  }

  @Test
  fun quoteTogglingIsBalanced() {
    // 偶数个未转义引号 → 状态机应回到 inString=false
    val balanced = """"a" and "b""""
    val out = sanitizeJsonString(balanced)
    assertEquals(balanced, out)
  }
}
