/*
 * 送進終端機前的文字清理。提問引用了導讀標題與讀者框選的內容,這些都是不受信任
 * 的文字:裡面若夾著 `ESC[201~`,就能提前結束 bracketed paste,讓後面的字被當成
 * 指令執行(ask-agent capability「送往終端機的內容不含控制字元」)。
 *
 * 兩個 host 共用這套規則,Kotlin 版 `TerminalText.kt` 照抄,由
 * `tests/conformance/terminal-text/` 鎖住(ask-agent-targets design.md 決策 5)。
 * 字元集一律寫成明確的 ASCII 範圍,不用 `\s` 或 `trim()`——兩個語言對 Unicode
 * 空白的定義不同,照抄後結果會分歧。
 */

/** C0(保留 `\n` 與 `\t`)、DEL 與 C1 控制字元。`\r` 先被正規化成 `\n`,不會走到這裡。 */
const CONTROL_CHARS = /[\x00-\x08\x0B-\x1F\x7F-\x9F]/g;

/**
 * 移除換行與 tab 以外的控制字元。`\r\n` 與單獨的 `\r` 先統一成 `\n`——直接刪掉
 * `\r` 會讓舊 Mac 換行的兩行黏在一起。ESC 被刪掉後,`[201~` 只剩一般文字。
 */
export function sanitizeForTerminal(text: string): string {
  return text.replace(/\r\n?/g, '\n').replace(CONTROL_CHARS, '');
}

/**
 * 給「無從得知 bracketed paste 模式」的終端機用:清理後把每段含換行的連續空白
 * 收成一個空白,並去掉頭尾空白。結果不含任何換行,寫進終端機也不會被執行
 * (ask-agent capability「送往終端機只在可安全貼上時寫入」)。
 */
export function toSingleLine(text: string): string {
  return sanitizeForTerminal(text)
    .replace(/[ \t]*\n[ \t\n]*/g, ' ')
    .replace(/^[ \t]+|[ \t]+$/g, '');
}
