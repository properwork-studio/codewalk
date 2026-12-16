/**
 * 組出「把這一步交給 AI」的提問文字,移植自 `src/askAgentPrompt.ts`。
 * 刻意不帶 narration 全文,改帶導讀檔路徑與步驟索引讓 agent 自己去讀。
 * 和 TS 版是否一致由 `tests/conformance/ask-agent-prompt/` 把關。
 */
package com.properworkstudio.codewalk

import com.properworkstudio.codewalk.protocol.AnchorStatus
import com.properworkstudio.codewalk.protocol.effectiveLineRange
import com.properworkstudio.codewalk.schema.CodewalkFile

/**
 * @param walkPath 導讀檔的絕對路徑
 * @param workspaceRoot 沒有專案根目錄時為 null,路徑退回絕對路徑
 * @param selection 讀者框選的文字;null 代表問整步(空字串仍算有框選,和 TS 版的 `!== undefined` 一致)
 */
fun buildAskAgentPrompt(
    walk: CodewalkFile,
    walkPath: String,
    workspaceRoot: String?,
    stepIndex: Int,
    stepStatus: AnchorStatus,
    selection: String?,
    text: HostText,
): String {
    val step = walk.steps[stepIndex]
    val location = toWorkspaceRelativePath(workspaceRoot, walkPath)
    val range = effectiveLineRange(step.range, stepStatus)

    val lines = mutableListOf(
        text.t("askAgent.promptIntro", mapOf("step" to stepIndex + 1, "title" to step.title)),
        text.t("askAgent.promptLocation", mapOf("path" to location, "index" to stepIndex)),
        text.t("askAgent.promptFileRef", mapOf("file" to step.file, "startLine" to range.startLine, "endLine" to range.endLine)),
    )
    if (stepStatus is AnchorStatus.Stale) lines += text.t("askAgent.promptStale")
    if (selection != null) lines += listOf("", text.t("askAgent.promptSelectionLabel"), selection)
    lines += listOf("", text.t("askAgent.promptInstruction", mapOf("index" to stepIndex)))
    return lines.joinToString("\n")
}
