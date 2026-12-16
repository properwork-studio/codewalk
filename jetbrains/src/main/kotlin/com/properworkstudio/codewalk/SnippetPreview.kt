/**
 * 讀出目前 step 的 snippet 內容送給 webview,移植自 `src/snippetPreview.ts`。
 * 只讀目前 step,不預讀整份導讀。和 TS 版是否一致由 `tests/conformance/snippet-preview/` 把關。
 */
package com.properworkstudio.codewalk

import com.properworkstudio.codewalk.protocol.AnchorItemStatus
import com.properworkstudio.codewalk.protocol.AnchorStatus
import com.properworkstudio.codewalk.protocol.SnippetPreviewResult
import com.properworkstudio.codewalk.protocol.StaleReason
import com.properworkstudio.codewalk.protocol.effectiveLineRange
import com.properworkstudio.codewalk.schema.CodewalkItem

/**
 * @param itemStatuses 該 step 各 snippet 的錨驗證結果;找不到的 item 視為未錨定
 * @param text 「找不到檔案」訊息依介面語言呈現
 */
fun readSnippetPreviews(
    workspaceRoot: String,
    items: List<CodewalkItem>,
    itemStatuses: List<AnchorItemStatus>,
    text: HostText,
): List<SnippetPreviewResult> = items.withIndex().mapNotNull { (itemIndex, item) ->
    if (item !is CodewalkItem.Snippet) return@mapNotNull null
    val status = itemStatuses.firstOrNull { it.itemIndex == itemIndex }?.status ?: AnchorStatus.Unanchored
    val language = detectLanguage(item.file)
    val notFound = text.t("host.fileNotFound", mapOf("file" to item.file))

    if (status is AnchorStatus.Stale) {
        return@mapNotNull if (status.reason == StaleReason.FILE_MISSING) {
            SnippetPreviewResult.Failed(itemIndex, notFound, item.anchor, language)
        } else {
            SnippetPreviewResult.Ok(itemIndex, item.anchor ?: "", language, "anchor")
        }
    }

    val lines = readLinesOrNull(workspaceRoot, item.file)
        ?: return@mapNotNull SnippetPreviewResult.Failed(itemIndex, notFound)
    val range = effectiveLineRange(item.range, status)
    SnippetPreviewResult.Ok(itemIndex, lines.jsSlice(range.startLine - 1, range.endLine).joinToString("\n"), language, "current")
}
