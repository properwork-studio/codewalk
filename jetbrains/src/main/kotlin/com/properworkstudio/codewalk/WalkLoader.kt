/**
 * 導讀檔的探索、讀取與驗證,移植自 `src/walkLoader.ts`。只讀專案根目錄的
 * `.codewalk/`,不遞迴搜尋。所有函式都會讀檔,必須在背景執行緒呼叫。
 */
package com.properworkstudio.codewalk

import com.properworkstudio.codewalk.protocol.AttemptSummary
import com.properworkstudio.codewalk.protocol.WalkFileSummary
import com.properworkstudio.codewalk.protocol.WalkProgressSummary
import com.properworkstudio.codewalk.schema.ValidationResult
import com.properworkstudio.codewalk.schema.validateCodewalk
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/** 從檔名清單篩出導讀檔並依檔名排序(和 JS 預設排序一樣以 UTF-16 code unit 比較)。 */
fun filterCodewalkFileNames(fileNames: List<String>): List<String> =
    fileNames.filter { it.endsWith(".codewalk.json") }.sorted()

/** 列出所有導讀檔的絕對路徑;`.codewalk/` 不存在或讀不到時回傳空清單,沒有導讀不是錯誤。 */
fun findCodewalkFiles(workspaceRoot: String): List<String> {
    val dir = Paths.get(workspaceRoot, ".codewalk")
    val names = try {
        Files.list(dir).use { stream -> stream.map { it.fileName.toString() }.toList() }
    } catch (_: IOException) {
        return emptyList()
    }
    return filterCodewalkFileNames(names).map { dir.resolve(it).toString() }
}

/**
 * 讀取並驗證單一導讀檔。JSON 解析失敗與格式驗證失敗都回傳 [ValidationResult.Invalid]。
 *
 * 解析錯誤的訊息內容來自 JSON parser,和 VS Code 版(V8 的 `JSON.parse`)措辭不同,
 * 所以只保證前綴 `Failed to parse JSON: ` 一致,不納入一致性 fixture。
 *
 * @throws IOException 檔案不存在或無法讀取
 */
fun loadCodewalkFile(filePath: String): ValidationResult {
    val content = String(Files.readAllBytes(Path.of(filePath)), Charsets.UTF_8)
    val data = try {
        Json.parseToJsonElement(content)
    } catch (e: Exception) {
        return ValidationResult.Invalid(listOf("Failed to parse JSON: ${e.message}"))
    }
    return validateCodewalk(data)
}

/**
 * 組出導讀列表畫面的資料。驗證失敗的檔案仍會列出(標題退回檔名),讓讀者點進去看到錯誤訊息。
 *
 * @param getAttempt 查詢該導讀的最後作答紀錄
 * @param getProgress 查詢該導讀留存的閱讀進度;有值時 webview 顯示接續入口
 */
fun listWalkFiles(
    workspaceRoot: String,
    getAttempt: (filePath: String, ref: String) -> AttemptSummary? = { _, _ -> null },
    getProgress: (filePath: String, ref: String) -> WalkProgressSummary? = { _, _ -> null },
): List<WalkFileSummary> = findCodewalkFiles(workspaceRoot).map { filePath ->
    val result = try {
        loadCodewalkFile(filePath)
    } catch (_: IOException) {
        null
    }
    if (result is ValidationResult.Valid) {
        val ref = result.value.ref
        WalkFileSummary(filePath, result.value.title, getAttempt(filePath, ref), getProgress(filePath, ref))
    } else {
        WalkFileSummary(filePath, Paths.get(filePath).fileName.toString())
    }
}
