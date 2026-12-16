/**
 * `.codewalk.json` 的格式驗證,逐函式移植自 `shared/schema.ts` 的 `validateCodewalk`。
 *
 * 錯誤訊息**逐字相同、固定英文**,不經 bundle 翻譯(interface-localization
 * 「格式驗證錯誤固定英文」);和 TS 版是否一致由 `tests/conformance/schema/` 把關。
 * 改這裡的任何判斷前,先改 TS 版與 fixture。
 */
package com.properworkstudio.codewalk.schema

import com.properworkstudio.codewalk.asJsObject
import com.properworkstudio.codewalk.isJsInteger
import com.properworkstudio.codewalk.isJsString
import com.properworkstudio.codewalk.isNonEmptyJsString
import com.properworkstudio.codewalk.jsNumberOrNull
import com.properworkstudio.codewalk.jsStringOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** 驗證結果:成功時帶讀取模型,失敗時列出所有問題(不在第一個錯誤就停)。 */
sealed class ValidationResult {
    data class Valid(val value: CodewalkFile) : ValidationResult()
    data class Invalid(val errors: List<String>) : ValidationResult()
}

private const val RELATIVE_PATH_ERROR = "must be a workspace-relative path (no leading \"/\" and no \"..\" segment)"

private fun isPositiveInteger(value: JsonElement?): Boolean = value.isJsInteger() && value.jsNumberOrNull()!! > 0

private fun isOptionalString(value: JsonElement?): Boolean = value == null || value.isJsString()

private val SCHEME = Regex("^([A-Za-z][A-Za-z0-9+.\\-]*):(.*)$", RegexOption.DOT_MATCHES_ALL)

/**
 * 是否為格式正確的 http/https URL。對應 TS 版的 `new URL(value)` 加上 protocol 檢查,
 * 以 WHATWG URL 規則的子集實作:http(s) 的 scheme 不分大小寫、斜線數量不限,
 * 主機名稱不可為空且不得含禁用字元,port 必須是 0–65535 的數字。
 */
fun isHttpUrl(value: JsonElement?): Boolean {
    val raw = value.jsStringOrNull() ?: return false
    // WHATWG:先去掉頭尾的 C0 控制字元與空白,再移除所有 tab 與換行
    val input = raw.trim { it <= ' ' }.filterNot { it == '\t' || it == '\n' || it == '\r' }
    val match = SCHEME.find(input) ?: return false
    val scheme = match.groupValues[1].lowercase()
    if (scheme != "http" && scheme != "https") return false

    val rest = match.groupValues[2].trimStart('/', '\\')
    val authorityEnd = rest.indexOfFirst { it == '/' || it == '\\' || it == '?' || it == '#' }
    val authority = if (authorityEnd == -1) rest else rest.substring(0, authorityEnd)
    val hostPort = authority.substringAfterLast('@')

    val host: String
    val port: String?
    if (hostPort.startsWith("[")) {
        val close = hostPort.indexOf(']')
        if (close == -1) return false
        host = hostPort.substring(0, close + 1)
        val after = hostPort.substring(close + 1)
        if (after.isNotEmpty() && !after.startsWith(":")) return false
        port = if (after.isEmpty()) null else after.substring(1)
        if (!host.substring(1, host.length - 1).all { it.isLetterOrDigit() || it == ':' || it == '.' }) return false
    } else {
        val colon = hostPort.lastIndexOf(':')
        host = if (colon == -1) hostPort else hostPort.substring(0, colon)
        port = if (colon == -1) null else hostPort.substring(colon + 1)
        if (host.any { it in FORBIDDEN_HOST_CHARS || it < ' ' || it == '\u007F' }) return false
    }
    if (host.isEmpty()) return false
    if (port != null && port.isNotEmpty()) {
        if (!port.all { it in '0'..'9' }) return false
        if (port.trimStart('0').length > 5 || (port.toIntOrNull() ?: Int.MAX_VALUE) > 65535) return false
    }
    return true
}

private const val FORBIDDEN_HOST_CHARS = " #%/:<>?@[\\]^|"

/**
 * 是否為不會逸出工作區的相對路徑。安全邊界,不是風格規則——理由見
 * `shared/schema.ts` 的 `isWorkspaceRelativePath`。兩種分隔字元在任何平台都視為分隔字元。
 */
fun isWorkspaceRelativePath(value: JsonElement?): Boolean {
    if (!isNonEmptyJsString(value)) return false
    val s = value.jsStringOrNull()!!
    if (s.startsWith("/") || s.startsWith("\\")) return false
    if (Regex("^[A-Za-z]:").containsMatchIn(s)) return false
    return ".." !in s.split('/', '\\')
}

private fun hasAtLeastOneChangedLine(diffText: String): Boolean {
    val lines = diffText.split('\n').toMutableList()
    if (lines.isNotEmpty() && lines.last().isEmpty()) lines.removeAt(lines.size - 1)
    return lines.any { it.startsWith("+") || it.startsWith("-") }
}

private fun validateLineRange(obj: Map<String, JsonElement>, path: String, errors: MutableList<String>) {
    if (!isPositiveInteger(obj["startLine"])) {
        errors += "$path.startLine must be a positive integer"
    }
    if (!isPositiveInteger(obj["endLine"])) {
        errors += "$path.endLine must be a positive integer"
    } else if (isPositiveInteger(obj["startLine"]) &&
        obj["endLine"].jsNumberOrNull()!! < obj["startLine"].jsNumberOrNull()!!
    ) {
        errors += "$path.endLine must not be less than startLine"
    }
}

private fun validateTerm(term: JsonElement, path: String, errors: MutableList<String>) {
    val t = term.asJsObject() ?: run {
        errors += "$path must be an object"
        return
    }
    if (!isNonEmptyJsString(t["term"])) errors += "$path.term must be a non-empty string"
    if (!isNonEmptyJsString(t["explanation"])) errors += "$path.explanation must be a non-empty string"
}

private fun validateStep(step: JsonElement, path: String, errors: MutableList<String>) {
    val s = step.asJsObject() ?: run {
        errors += "$path must be an object"
        return
    }
    if (!isNonEmptyJsString(s["title"])) errors += "$path.title must be a non-empty string"
    if (!isWorkspaceRelativePath(s["file"])) errors += "$path.file $RELATIVE_PATH_ERROR"
    validateLineRange(s, path, errors)
    if (!isNonEmptyJsString(s["narration"])) errors += "$path.narration must be a non-empty string"
    if (!isOptionalString(s["anchor"])) errors += "$path.anchor must be a string"
    s["terms"]?.let { terms ->
        if (terms !is JsonArray) {
            errors += "$path.terms must be an array"
        } else {
            terms.forEachIndexed { i, term -> validateTerm(term, "$path.terms[$i]", errors) }
        }
    }
    s["items"]?.let { items ->
        if (items !is JsonArray) {
            errors += "$path.items must be an array"
        } else {
            items.forEachIndexed { i, item -> validateItem(item, "$path.items[$i]", errors) }
        }
    }
}

private fun validateItem(item: JsonElement, path: String, errors: MutableList<String>) {
    val it = item.asJsObject() ?: run {
        errors += "$path must be an object"
        return
    }
    when (it["kind"].jsStringOrNull()) {
        "tip", "todo" -> {
            if (!isNonEmptyJsString(it["text"])) errors += "$path.text must be a non-empty string"
        }
        "pitfall" -> {
            if (!isNonEmptyJsString(it["misconception"])) errors += "$path.misconception must be a non-empty string"
            if (!isNonEmptyJsString(it["reality"])) errors += "$path.reality must be a non-empty string"
        }
        "reference" -> {
            if (!isNonEmptyJsString(it["label"])) errors += "$path.label must be a non-empty string"
            if (!isHttpUrl(it["url"])) errors += "$path.url must be a valid http/https URL"
        }
        "snippet" -> {
            if (!isNonEmptyJsString(it["label"])) errors += "$path.label must be a non-empty string"
            if (!isWorkspaceRelativePath(it["file"])) errors += "$path.file $RELATIVE_PATH_ERROR"
            validateLineRange(it, path, errors)
            if (!isOptionalString(it["anchor"])) errors += "$path.anchor must be a string"
        }
        "diff" -> {
            if (!isNonEmptyJsString(it["label"])) errors += "$path.label must be a non-empty string"
            if (!isWorkspaceRelativePath(it["file"])) errors += "$path.file $RELATIVE_PATH_ERROR"
            validateLineRange(it, path, errors)
            if (!isPositiveInteger(it["oldStartLine"])) errors += "$path.oldStartLine must be a positive integer"
            if (!isNonEmptyJsString(it["diffText"])) {
                errors += "$path.diffText must be a non-empty string"
            } else if (!hasAtLeastOneChangedLine(it["diffText"].jsStringOrNull()!!)) {
                errors += "$path.diffText must contain at least one added (+) or removed (-) line"
            }
        }
        else -> errors += "$path.kind must be one of tip/pitfall/todo/reference/snippet/diff"
    }
}

private fun validateQuizQuestion(question: JsonElement, path: String, errors: MutableList<String>) {
    val q = question.asJsObject() ?: run {
        errors += "$path must be an object"
        return
    }
    if (!isNonEmptyJsString(q["question"])) errors += "$path.question must be a non-empty string"
    val options = q["options"] as? JsonArray
    if (options == null || options.size < 2 || !options.all { isNonEmptyJsString(it) }) {
        errors += "$path.options must be an array of at least 2 non-empty strings"
    }
    val correctIndex = q["correctIndex"]
    if (!correctIndex.isJsInteger() ||
        correctIndex.jsNumberOrNull()!! < 0 ||
        (options != null && correctIndex.jsNumberOrNull()!! >= options.size)
    ) {
        errors += "$path.correctIndex must be an integer within the range of options"
    }
    q["optionExplanations"]?.let { explanations ->
        if (explanations !is JsonArray) {
            errors += "$path.optionExplanations must be an array"
        } else {
            explanations.forEachIndexed { i, explanation ->
                if (!isNonEmptyJsString(explanation)) errors += "$path.optionExplanations[$i] must be a non-empty string"
            }
            if (options != null && explanations.size != options.size) {
                errors += "$path.optionExplanations must have the same length as options"
            }
        }
    }
}

/**
 * 驗證已解析的 JSON 是否符合導讀格式。這是導讀檔進入播放器的唯一關卡。
 *
 * @param data 已解析的 JSON;解析本身是呼叫端的事,語法錯誤與格式錯誤分開回報
 * @return 列出全部問題而非只有第一個,作者一次就能改完
 */
fun validateCodewalk(data: JsonElement): ValidationResult {
    val errors = mutableListOf<String>()
    val d = data.asJsObject() ?: return ValidationResult.Invalid(listOf("The walk file must be a JSON object"))

    if (!isNonEmptyJsString(d["title"])) errors += "title must be a non-empty string"
    if (!isNonEmptyJsString(d["ref"])) errors += "ref must be a non-empty string"
    val steps = d["steps"] as? JsonArray
    if (steps == null || steps.isEmpty()) {
        errors += "steps must be an array with at least 1 element"
    } else {
        steps.forEachIndexed { i, step -> validateStep(step, "steps[$i]", errors) }
    }
    val quiz = d["quiz"] as? JsonArray
    if (quiz == null || quiz.isEmpty()) {
        errors += "quiz must be an array with at least 1 question"
    } else {
        quiz.forEachIndexed { i, q -> validateQuizQuestion(q, "quiz[$i]", errors) }
    }

    d["passThreshold"]?.let { threshold ->
        if (!threshold.isJsInteger() ||
            threshold.jsNumberOrNull()!! < 1 ||
            (quiz != null && threshold.jsNumberOrNull()!! > quiz.size)
        ) {
            errors += "passThreshold must be an integer between 1 and the number of quiz questions"
        }
    }

    d["regenerateHint"]?.let { hint ->
        if (!isNonEmptyJsString(hint)) errors += "regenerateHint must be a non-empty string"
    }

    if (errors.isNotEmpty()) return ValidationResult.Invalid(errors)
    return ValidationResult.Valid(CodewalkFile(data as JsonObject))
}
