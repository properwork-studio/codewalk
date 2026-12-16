/**
 * 以 JavaScript 的型別語意讀 kotlinx JSON tree。移植過來的驗證邏輯原本寫的是
 * `typeof x === 'string'`、`Array.isArray(x)` 這類判斷,這裡把它們一一對應,
 * 讓 Kotlin 端的判斷結果和 TS 版逐一相同(由一致性 fixture 把關)。
 */
package com.properworkstudio.codewalk

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** `typeof x === 'string'`。 */
internal fun JsonElement?.isJsString(): Boolean = this is JsonPrimitive && this.isString

/** `typeof x === 'number'`。JSON 沒有 NaN/Infinity 字面值,但 `1e400` 會溢位成 Infinity,和 JS 相同。 */
internal fun JsonElement?.isJsNumber(): Boolean = jsNumberOrNull() != null

/** 數值內容;不是 JSON number 時為 null。 */
internal fun JsonElement?.jsNumberOrNull(): Double? {
    if (this !is JsonPrimitive || this.isString || this is JsonNull) return null
    if (content == "true" || content == "false") return null
    return content.toDoubleOrNull()
}

/** `Number.isInteger(x)`。`1.0`、`2e0` 在 JS 裡都是整數。 */
internal fun JsonElement?.isJsInteger(): Boolean {
    val n = jsNumberOrNull() ?: return false
    return n.isFinite() && n == Math.floor(n)
}

/** 字串內容;不是 JSON string 時為 null。 */
internal fun JsonElement?.jsStringOrNull(): String? = if (isJsString()) (this as JsonPrimitive).content else null

/**
 * `typeof x === 'object' && x !== null` 時可讀的屬性表。JS 的陣列也是 object,
 * 讀不到任何具名屬性,所以回傳空表;其餘型別回傳 null。
 */
internal fun JsonElement?.asJsObject(): Map<String, JsonElement>? = when (this) {
    is JsonObject -> this
    is JsonArray -> emptyMap()
    else -> null
}

/**
 * `String.prototype.trim()`:去掉頭尾的 ECMAScript WhiteSpace 與 LineTerminator。
 * Kotlin 的 `trim()` 不認 U+FEFF,所以另寫一份。
 */
internal fun jsTrim(s: String): String = s.trim { isJsWhitespace(it) }

private fun isJsWhitespace(c: Char): Boolean =
    c == '\t' || c == '\n' || c == '\u000B' || c == '\u000C' || c == '\r' || c == ' ' ||
        c == ' ' || c == '﻿' || c == ' ' || c == ' ' ||
        Character.getType(c) == Character.SPACE_SEPARATOR.toInt()

/** `value.trim().length > 0` 的非空字串判斷,schema 驗證與錨驗證共用。 */
internal fun isNonEmptyJsString(value: JsonElement?): Boolean {
    val s = value.jsStringOrNull() ?: return false
    return jsTrim(s).isNotEmpty()
}

/** `Array.prototype.slice(start, end)`:索引越界時夾住而非拋例外。 */
internal fun <T> List<T>.jsSlice(start: Int, end: Int): List<T> {
    val from = start.coerceIn(0, size)
    val to = end.coerceIn(0, size)
    return if (from >= to) emptyList() else subList(from, to)
}
