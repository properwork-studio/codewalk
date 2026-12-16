/**
 * 自檢核心 [checkWalk],移植自 `src/selfCheck/index.ts`。JetBrains 版的 IDE 動作只呼叫它、
 * 只決定怎麼呈現,不另做判斷(walk-selfcheck「三個入口的判定結果一致」)。
 */
package com.properworkstudio.codewalk.selfcheck

import com.properworkstudio.codewalk.schema.ValidationResult
import com.properworkstudio.codewalk.schema.validateCodewalk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import java.nio.file.Files
import java.nio.file.Path

private val SCHEMA_ERROR_PATH =
    Regex("""^([a-zA-Z][a-zA-Z0-9_]*(?:\[\d+\])?(?:\.[a-zA-Z][a-zA-Z0-9_]*(?:\[\d+\])?)*)\s+must\s""")

/**
 * 從 schema 驗證的錯誤訊息取回 JSON 路徑;和 TS 版同一條 regex。`WalkValidator.kt` 的訊息
 * 已由 schema fixture 保證與 TS 逐字一致,所以取出的路徑也一致。訊息不以路徑開頭時回傳空字串。
 */
internal fun extractSchemaErrorPath(message: String): String = SCHEMA_ERROR_PATH.find(message)?.groupValues?.get(1) ?: ""

/**
 * 檢查一份導讀。只有導讀檔讀不到時才拋 [SelfCheckError];JSON 語法錯、schema 不合法等
 * 導讀本身的問題一律以 [Finding] 回傳。schema 沒過就提早回傳——後面三層都假設拿到的是
 * 型別正確的導讀。會讀檔並執行 `git`,必須在背景執行緒呼叫。
 *
 * @param git 只有一致性 fixture 會傳入假的查詢;IDE 入口一律用預設的真實 `git`
 */
fun checkWalk(walkPath: String, repoRoot: String, git: GitQueries = gitQueriesFor(repoRoot)): WalkCheckResult {
    val path = Path.of(walkPath)
    if (!Files.exists(path)) {
        throw SelfCheckError(SelfCheckFailure.FILE_NOT_FOUND, "Walk file not found: $walkPath")
    }
    val raw = String(Files.readAllBytes(path), Charsets.UTF_8)

    val data: JsonElement = try {
        Json.parseToJsonElement(raw)
    } catch (e: Exception) {
        // 訊息來自 kotlinx 的 parser,和 V8 措辭不同;message 不是合約,code 與 path 才是
        return result(walkPath, listOf(Finding(Severity.ERROR, FindingCode.JSON_SYNTAX, "", e.message ?: "Invalid JSON")))
    }

    val walk = when (val validation = validateCodewalk(data)) {
        is ValidationResult.Invalid -> return result(
            walkPath,
            validation.errors.map { Finding(Severity.ERROR, FindingCode.SCHEMA_INVALID, extractSchemaErrorPath(it), it) },
        )
        is ValidationResult.Valid -> validation.value
    }

    return result(walkPath, checkFileAndLineRanges(walk, repoRoot) + checkAnchors(walk, repoRoot) + checkRef(walk, git))
}

private fun result(walkPath: String, findings: List<Finding>): WalkCheckResult {
    val summary = summarize(findings)
    return WalkCheckResult(walkPath, summary.errors == 0, summary, findings)
}
