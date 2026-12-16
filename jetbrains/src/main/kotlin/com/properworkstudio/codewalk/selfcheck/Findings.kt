/**
 * 自檢的問題項目型別,移植自 `src/selfCheck/findings.ts`。
 *
 * `code` 是對外合約(agent 依它分支),字串值必須和 TS 版逐字相同;`message` 不是合約,
 * 措辭兩版可以不同。兩版是否一致由 `tests/conformance/selfcheck/` 把關。
 */
package com.properworkstudio.codewalk.selfcheck

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** 問題的輕重;只有 [ERROR] 會讓導讀判為不通過。 */
enum class Severity(val wire: String) {
    ERROR("error"),
    WARNING("warning"),
}

/** 問題識別碼,對應 TS 的 `FINDING_CODES`。新增或改名視同破壞性變更,必走 change。 */
enum class FindingCode(val wire: String) {
    JSON_SYNTAX("json-syntax"),
    SCHEMA_INVALID("schema-invalid"),
    FILE_MISSING("file-missing"),
    LINE_OUT_OF_RANGE("line-out-of-range"),
    ANCHOR_STALE("anchor-stale"),
    ANCHOR_SHIFTED("anchor-shifted"),
    ANCHOR_ABSENT("anchor-absent"),
    REF_UNKNOWN("ref-unknown"),
    REF_NOT_HEAD("ref-not-head"),
}

/**
 * 導讀中的一個問題。[path] 是導讀內的 JSON 路徑(如 `steps[2]`),和 schema 驗證的錯誤訊息同一套寫法;
 * [file]/[startLine]/[endLine] 指的是被引用的程式碼位置,不是導讀檔內的位置。
 */
data class Finding(
    val severity: Severity,
    val code: FindingCode,
    val path: String,
    val message: String,
    val file: String? = null,
    val startLine: Int? = null,
    val endLine: Int? = null,
    /** 依 code 而異的機器可讀補充,目前只有 `anchor-stale` 的 `reason`。 */
    val detail: Map<String, String>? = null,
) {
    /** 序列化成和 TS 版相同的欄位;`includeMessage = false` 給一致性 fixture 比對用。 */
    fun toJson(includeMessage: Boolean = true): JsonObject = buildJsonObject {
        put("severity", severity.wire)
        put("code", code.wire)
        put("path", path)
        file?.let { put("file", it) }
        startLine?.let { put("startLine", it) }
        endLine?.let { put("endLine", it) }
        if (includeMessage) put("message", message)
        detail?.let { d -> put("detail", JsonObject(d.mapValues { JsonPrimitive(it.value) })) }
    }
}

/** 依嚴重度計數。 */
data class FindingSummary(val errors: Int, val warnings: Int) {
    fun toJson(): JsonObject = buildJsonObject {
        put("errors", errors)
        put("warnings", warnings)
    }
}

/** 單一導讀的自檢結果。[ok] 只看錯誤數,警告不影響通過判定。 */
data class WalkCheckResult(val walk: String, val ok: Boolean, val summary: FindingSummary, val findings: List<Finding>) {
    /** 和 TS 版相同的形狀(`walk` 與 `message` 可省略,給一致性 fixture 比對用)。 */
    fun toJson(includeWalk: Boolean = true, includeMessage: Boolean = true): JsonObject = buildJsonObject {
        if (includeWalk) put("walk", walk)
        put("ok", ok)
        put("summary", summary.toJson())
        put("findings", JsonArray(findings.map { it.toJson(includeMessage) }))
    }
}

/** 依嚴重度計數;通過與否只由錯誤數決定。 */
fun summarize(findings: List<Finding>): FindingSummary = FindingSummary(
    errors = findings.count { it.severity == Severity.ERROR },
    warnings = findings.count { it.severity == Severity.WARNING },
)
