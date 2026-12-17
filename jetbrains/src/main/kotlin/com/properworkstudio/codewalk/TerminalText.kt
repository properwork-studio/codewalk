/**
 * 送進終端機前的文字清理,移植自 `shared/terminalText.ts`,由 `tests/conformance/terminal-text/`
 * 鎖住兩邊一致(ask-agent-targets design.md 決策 5)。
 *
 * 字元集照抄 TS 版的明確 ASCII 範圍,不用 `\s` 或 [String.trim]——Kotlin 與 JS 對 Unicode
 * 空白的定義不同,換成語言內建的寫法結果就會分歧。
 */
package com.properworkstudio.codewalk

/** C0(保留 `\n` 與 `\t`)、DEL 與 C1 控制字元。 */
private val CONTROL_CHARS = Regex("""[\x00-\x08\x0B-\x1F\x7F-\x9F]""")
private val LINE_BREAKS = Regex("""\r\n?""")
private val NEWLINE_RUNS = Regex("""[ \t]*\n[ \t\n]*""")
private val EDGE_BLANKS = Regex("""^[ \t]+|[ \t]+$""")

/**
 * 移除換行與 tab 以外的控制字元。導讀標題若夾著 `ESC[201~`,ESC 被刪掉後只剩一般文字,
 * 無法提前結束 bracketed paste。`\r\n` 與單獨的 `\r` 先統一成 `\n`,不讓兩行黏在一起。
 */
fun sanitizeForTerminal(text: String): String = text.replace(LINE_BREAKS, "\n").replace(CONTROL_CHARS, "")

/** 清理後把每段含換行的連續空白收成一個空白並去掉頭尾空白,給無從得知 bracketed paste 模式的終端機用。 */
fun toSingleLine(text: String): String =
    sanitizeForTerminal(text).replace(NEWLINE_RUNS, " ").replace(EDGE_BLANKS, "")
