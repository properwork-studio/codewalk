/**
 * 錨驗證:判定導讀記載的行段是否仍和產出當時的程式碼一致,移植自 `src/anchorCheck.ts`。
 * 和 TS 版是否一致由 `tests/conformance/anchor/` 把關。
 */
package com.properworkstudio.codewalk

import com.properworkstudio.codewalk.protocol.AnchorItemStatus
import com.properworkstudio.codewalk.protocol.AnchorReport
import com.properworkstudio.codewalk.protocol.AnchorStatus
import com.properworkstudio.codewalk.protocol.AnchorStepReport
import com.properworkstudio.codewalk.protocol.StaleReason
import com.properworkstudio.codewalk.schema.CodewalkFile
import com.properworkstudio.codewalk.schema.CodewalkItem
import java.nio.file.Files
import java.nio.file.Paths

/** 找出 anchor 在整份檔案內「行邊界對齊」的出現位置(字元位移)。 */
private fun findLineAlignedOffsets(whole: String, anchor: String): List<Int> {
    val offsets = mutableListOf<Int>()
    var fromIndex = 0
    while (true) {
        val idx = whole.indexOf(anchor, fromIndex)
        if (idx == -1) break
        val startsAtBoundary = idx == 0 || whole[idx - 1] == '\n'
        val endIdx = idx + anchor.length
        val endsAtBoundary = endIdx == whole.length || whole[endIdx] == '\n'
        if (startsAtBoundary && endsAtBoundary) offsets += idx
        fromIndex = idx + 1
    }
    return offsets
}

private fun lineNumberAtOffset(whole: String, offset: Int): Int = whole.substring(0, offset).count { it == '\n' } + 1

/**
 * 判定某個行段相對於 anchor 是否仍準確:未錨定 → 檔案不存在 → 內容相符 → 整段位移 → 失準。
 *
 * @param fileLines 現行檔案以 `\n` 切開的各行;null 代表檔案不存在。只正規化 anchor 的換行,
 * 不 trim、不正規化檔案的 `\r`——和 TS 版相同,縮排或換行差異都算真實改動
 */
fun checkAnchorAgainstLines(fileLines: List<String>?, startLine: Int, endLine: Int, anchor: String?): AnchorStatus {
    if (anchor == null || jsTrim(anchor).isEmpty()) return AnchorStatus.Unanchored
    if (fileLines == null) return AnchorStatus.Stale(StaleReason.FILE_MISSING)

    val normalizedAnchor = anchor.replace("\r\n", "\n")
    val currentSlice = fileLines.jsSlice(startLine - 1, endLine).joinToString("\n")
    if (currentSlice == normalizedAnchor) return AnchorStatus.Matched

    val whole = fileLines.joinToString("\n")
    val offsets = findLineAlignedOffsets(whole, normalizedAnchor)
    if (offsets.isEmpty()) return AnchorStatus.Stale(StaleReason.NOT_FOUND)
    if (offsets.size > 1) return AnchorStatus.Stale(StaleReason.AMBIGUOUS)

    val newStartLine = lineNumberAtOffset(whole, offsets[0])
    val anchorLineCount = normalizedAnchor.split('\n').size
    return AnchorStatus.Shifted(newStartLine, newStartLine + anchorLineCount - 1)
}

/** 讀檔並以 `\n` 切行;不在工作區內、不存在或不是一般檔案時回傳 null。 */
internal fun readLinesOrNull(workspaceRoot: String, file: String): List<String>? {
    val absPath = resolveInWorkspace(workspaceRoot, file) ?: return null
    val path = Paths.get(absPath)
    if (!Files.isRegularFile(path)) return null
    // 不合法的 UTF-8 位元組替換成 U+FFFD,和 Node 的 readFileSync(..., "utf8") 一致(readString 會直接拋例外)
    return String(Files.readAllBytes(path), Charsets.UTF_8).split('\n')
}

/** 對整份導讀的 step 與 snippet 執行錨驗證,每個檔案只讀一次。 */
fun buildAnchorReport(workspaceRoot: String, walk: CodewalkFile): AnchorReport {
    val lineCache = HashMap<String, List<String>?>()
    fun linesFor(file: String): List<String>? = lineCache.getOrPut(file) { readLinesOrNull(workspaceRoot, file) }

    var anyAnchored = false
    var staleCount = 0
    fun track(status: AnchorStatus): AnchorStatus {
        if (status != AnchorStatus.Unanchored) anyAnchored = true
        if (status is AnchorStatus.Stale) staleCount++
        return status
    }

    val steps = walk.steps.map { step ->
        val stepStatus = track(checkAnchorAgainstLines(linesFor(step.file), step.startLine, step.endLine, step.anchor))
        val items = step.items.withIndex().mapNotNull { (itemIndex, item) ->
            if (item !is CodewalkItem.Snippet) return@mapNotNull null
            val status = track(checkAnchorAgainstLines(linesFor(item.file), item.startLine, item.endLine, item.anchor))
            AnchorItemStatus(itemIndex, status)
        }
        AnchorStepReport(stepStatus, items)
    }
    return AnchorReport(anyAnchored, staleCount > 0, staleCount, steps)
}

/** 失準時只開檔、不選取任何行——不假裝知道游標該落在哪。 */
fun jumpModeFor(status: AnchorStatus): JumpMode = if (status is AnchorStatus.Stale) JumpMode.OPEN_ONLY else JumpMode.SELECT

/** 開檔後是否選取並捲動到目標行段。 */
enum class JumpMode { SELECT, OPEN_ONLY }

/** 沒有專案根目錄時退回全部未錨定,行為和沒有 anchor 的導讀一致。 */
fun emptyAnchorReport(walk: CodewalkFile): AnchorReport =
    AnchorReport(false, false, 0, walk.steps.map { AnchorStepReport(AnchorStatus.Unanchored, emptyList()) })
