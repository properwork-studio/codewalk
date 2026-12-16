/**
 * `.codewalk.json` 的 Kotlin 讀取模型。格式合約與欄位說明以 `shared/schema.ts`
 * 為準,這裡只是唯讀投影:**只能從已通過 [validateCodewalk] 的 JSON 建立**,
 * 所以存取時不再重複型別檢查。
 */
package com.properworkstudio.codewalk.schema

import com.properworkstudio.codewalk.jsNumberOrNull
import com.properworkstudio.codewalk.jsStringOrNull
import com.properworkstudio.codewalk.protocol.LineRange
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** 一份導讀。`json` 是原始內容,原封不動轉送給 webview。 */
class CodewalkFile internal constructor(val json: JsonObject) {
    val title: String = json.string("title")
    val ref: String = json.string("ref")
    val steps: List<CodewalkStep> = (json["steps"] as JsonArray).map { CodewalkStep(it as JsonObject) }
    val quiz: List<CodewalkQuizQuestion> = (json["quiz"] as JsonArray).map { CodewalkQuizQuestion(it as JsonObject) }
    val passThreshold: Int? = json["passThreshold"].jsNumberOrNull()?.toInt()
    val regenerateHint: String? = json["regenerateHint"].jsStringOrNull()
}

/** 導讀中的一步。 */
class CodewalkStep internal constructor(json: JsonObject) {
    val title: String = json.string("title")
    val file: String = json.string("file")
    val startLine: Int = json.int("startLine")
    val endLine: Int = json.int("endLine")
    val anchor: String? = json["anchor"].jsStringOrNull()
    val items: List<CodewalkItem> = (json["items"] as? JsonArray)?.map { CodewalkItem.from(it as JsonObject) }.orEmpty()

    val range: LineRange get() = LineRange(startLine, endLine)
}

/** step 底下的項目。播放端只需要區分 snippet 與 diff(可跳轉、snippet 需錨驗證),其餘歸為 [Other]。 */
sealed class CodewalkItem {
    data class Snippet(val label: String, val file: String, val startLine: Int, val endLine: Int, val anchor: String?) :
        CodewalkItem() {
        val range: LineRange get() = LineRange(startLine, endLine)
    }

    data class Diff(val label: String, val file: String, val startLine: Int, val endLine: Int) : CodewalkItem() {
        val range: LineRange get() = LineRange(startLine, endLine)
    }

    data class Other(val kind: String) : CodewalkItem()

    companion object {
        internal fun from(json: JsonObject): CodewalkItem = when (val kind = json.string("kind")) {
            "snippet" -> Snippet(
                json.string("label"),
                json.string("file"),
                json.int("startLine"),
                json.int("endLine"),
                json["anchor"].jsStringOrNull(),
            )
            "diff" -> Diff(json.string("label"), json.string("file"), json.int("startLine"), json.int("endLine"))
            else -> Other(kind)
        }
    }
}

/** Quiz 的單一題目。 */
class CodewalkQuizQuestion internal constructor(json: JsonObject) {
    val correctIndex: Int = json.int("correctIndex")
}

private fun JsonObject.string(key: String): String = this[key].jsStringOrNull()!!

private fun JsonObject.int(key: String): Int = (this[key] as JsonElement?).jsNumberOrNull()!!.toInt()
