/**
 * 把 [listWalkFiles] 的結果轉成 MCP 工具 `codewalk_list_walks` 的回傳形狀,移植自
 * `src/agentWalkList.ts`:只取 agent 用得到的欄位,路徑換算成 workspace 相對路徑。
 */
package com.properworkstudio.codewalk

import com.properworkstudio.codewalk.protocol.WalkFileSummary
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * @param files 列表畫面用的摘要,含作答與進度等 webview 才需要的欄位——這裡只挑 path 與 title
 */
fun buildAgentWalkList(files: List<WalkFileSummary>, workspaceRoot: String?): JsonObject = buildJsonObject {
    put(
        "walks",
        JsonArray(
            files.map { file ->
                buildJsonObject {
                    put("path", toWorkspaceRelativePath(workspaceRoot, file.path))
                    put("title", file.title)
                }
            },
        ),
    )
}
