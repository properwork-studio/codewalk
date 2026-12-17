/**
 * 把讀者目前的閱讀狀態組成 MCP 工具 `codewalk_current_step` 的回傳形狀,移植自
 * `src/currentStepSnapshot.ts`。agent 端不分編輯器用同一套解讀方式,形狀由
 * `tests/conformance/agent-tools/` 鎖住(jetbrains-agent-bridge design.md 決策 7)。
 */
package com.properworkstudio.codewalk

import com.properworkstudio.codewalk.protocol.AnchorStatus
import com.properworkstudio.codewalk.protocol.effectiveLineRange
import com.properworkstudio.codewalk.schema.CodewalkFile
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * `codewalk_current_step` 的回傳內容。沒有作用中導讀是合法狀態,不是錯誤。
 * 不可變,讓 MCP server 執行緒能直接讀 controller 發布的最新一份(design.md 決策 7)。
 */
sealed class CurrentStepSnapshot {
    data object Inactive : CurrentStepSnapshot()

    data class Active(
        val walkPath: String,
        val walkTitle: String,
        val stepIndex: Int,
        val stepTitle: String,
        val file: String,
        val startLine: Int,
        val endLine: Int,
        val anchorStatus: String,
    ) : CurrentStepSnapshot()

    fun toJson(): JsonObject = when (this) {
        Inactive -> buildJsonObject { put("active", false) }
        is Active -> buildJsonObject {
            put("active", true)
            put("walkPath", walkPath)
            put("walkTitle", walkTitle)
            put("stepIndex", stepIndex)
            put("stepTitle", stepTitle)
            put("file", file)
            put("startLine", startLine)
            put("endLine", endLine)
            put("anchorStatus", anchorStatus)
        }
    }
}

/**
 * 組出 `codewalk_current_step` 的回傳內容。行號走 [effectiveLineRange]、路徑走
 * [toWorkspaceRelativePath],與面板顯示、ask-agent prompt 同一套邏輯;失準的步驟如實回報 `stale`。
 *
 * @param walk 目前作用中的導讀;沒有時為 null,與 [walkPath] 同時存在或同時缺席
 */
fun buildCurrentStepSnapshot(
    walk: CodewalkFile?,
    walkPath: String?,
    workspaceRoot: String?,
    stepIndex: Int,
    stepStatus: AnchorStatus,
): CurrentStepSnapshot {
    if (walk == null || walkPath == null) return CurrentStepSnapshot.Inactive
    val step = walk.steps[stepIndex]
    val range = effectiveLineRange(step.range, stepStatus)
    return CurrentStepSnapshot.Active(
        walkPath = toWorkspaceRelativePath(workspaceRoot, walkPath),
        walkTitle = walk.title,
        stepIndex = stepIndex,
        stepTitle = step.title,
        file = step.file,
        startLine = range.startLine,
        endLine = range.endLine,
        anchorStatus = stepStatus.toJson().getValue("kind").jsonPrimitive.content,
    )
}
