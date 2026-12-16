/**
 * 副檔名到語法高亮語言的對應,移植自 `shared/language.ts`。值必須是 webview
 * (`ui/highlight.ts`)有註冊的 Shiki 語言 id;兩邊是否一致由 `tests/conformance/language/` 把關。
 */
package com.properworkstudio.codewalk

private val EXTENSION_LANGUAGE: Map<String, String> = mapOf(
    "ts" to "typescript",
    "tsx" to "typescript",
    "js" to "javascript",
    "jsx" to "javascript",
    "json" to "json",
    "py" to "python",
    "go" to "go",
    "rs" to "rust",
    "java" to "java",
    "kt" to "kotlin",
    "kts" to "kotlin",
    "groovy" to "groovy",
    "gradle" to "groovy",
    "scala" to "scala",
    "dart" to "dart",
    "swift" to "swift",
    "cs" to "csharp",
    "c" to "c",
    "h" to "c",
    "cpp" to "cpp",
    "cc" to "cpp",
    "cxx" to "cpp",
    "hpp" to "cpp",
    "hh" to "cpp",
    "hxx" to "cpp",
    "php" to "php",
    "rb" to "ruby",
    "sql" to "sql",
    "css" to "css",
    "html" to "html",
    "md" to "markdown",
    "sh" to "bash",
    "bash" to "bash",
    "yml" to "yaml",
    "yaml" to "yaml",
)

/**
 * 由檔名副檔名判定語言;對應不到時回傳 `plaintext`(猜錯顏色比不上色更誤導)。
 * 取「最後一個點之後」的整段字串,和 TS 版 `split('.').pop()` 的結果相同,包含沒有點的情況。
 */
fun detectLanguage(file: String): String = EXTENSION_LANGUAGE[file.substringAfterLast('.').lowercase()] ?: "plaintext"
