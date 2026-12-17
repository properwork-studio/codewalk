/**
 * `open` 請求的參數解析,移植自 `src/uriHandler.ts` 的 `parseOpenUri`,另外讀 JetBrains 版
 * 才有的選填 `project`(jetbrains-agent-bridge design.md 決策 2)。兩個進入點(內建 server 的
 * `/api/codewalk/open` 與 `jetbrains://…/codewalk/open`)都先轉成這裡的輸入,共用同一套規則;
 * 兩邊共有的 `walk`、`stepIndex` 由 `tests/conformance/open-uri/` 鎖住。
 */
package com.properworkstudio.codewalk

import java.net.URLDecoder

/** 解析出的 `open` 請求。 */
data class OpenRequest(
    /** workspace 相對路徑,尚未檢查是否逸出。 */
    val walk: String,
    /** 0-based;未提供或不是十進位數字時為 null,由呼叫端當成第一步。 */
    val stepIndex: Int?,
    /** 目標專案根目錄的絕對路徑;未提供時由路由自動比對。 */
    val project: String?,
)

private val DECIMAL = Regex("^\\d+$")

/**
 * 把原始 query 字串解成參數表,語意對齊瀏覽器的 `URLSearchParams`:`+` 視為空白、
 * 同名參數取第一個、沒有 `=` 的參數值為空字串、無法解碼的片段保留原文。
 */
fun parseQuery(query: String): Map<String, String> {
    val params = LinkedHashMap<String, String>()
    for (pair in query.split('&')) {
        if (pair.isEmpty()) continue
        val eq = pair.indexOf('=')
        val key = decode(if (eq < 0) pair else pair.substring(0, eq))
        val value = if (eq < 0) "" else decode(pair.substring(eq + 1))
        params.putIfAbsent(key, value)
    }
    return params
}

private fun decode(s: String): String = try {
    URLDecoder.decode(s, Charsets.UTF_8)
} catch (_: IllegalArgumentException) {
    s
}

/**
 * 解析 `open` 請求;[path] 不是 `/open` 或 `walk` 缺漏/為空時回傳 null。
 *
 * `step` 只認十進位數字(與 TS 版相同),超出 Int 範圍時也忽略——超出步驟數的索引本來就會被夾到最後一步。
 */
fun parseOpenRequest(path: String, params: Map<String, String>): OpenRequest? {
    if (path != "/open") return null
    val walk = params["walk"]?.takeIf { it.isNotEmpty() } ?: return null
    val stepIndex = params["step"]?.takeIf { DECIMAL.matches(it) }?.toIntOrNull()
    val project = params["project"]?.takeIf { it.isNotEmpty() }
    return OpenRequest(walk, stepIndex, project)
}
