/**
 * 導讀檔的探索、讀取與驗證,移植自 `src/walkLoader.ts`。探索範圍是整個專案,略過依賴套件、
 * 建置產物與工具資料目錄;規則由 `tests/conformance/walk-discovery/` 鎖住。所有函式都會讀檔,
 * 必須在背景執行緒呼叫。
 */
package com.properworkstudio.codewalk

import com.properworkstudio.codewalk.protocol.AttemptSummary
import com.properworkstudio.codewalk.protocol.WalkFileSummary
import com.properworkstudio.codewalk.protocol.WalkProgressSummary
import com.properworkstudio.codewalk.schema.ValidationResult
import com.properworkstudio.codewalk.schema.validateCodewalk
import kotlinx.serialization.json.Json
import java.io.IOException
import java.io.UncheckedIOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths

private const val WALK_FILE_SUFFIX = ".codewalk.json"
private const val WALK_DIRECTORY = ".codewalk"

/**
 * 尋找導讀時略過的目錄名稱(點開頭的目錄另外處理)。刻意不含 `vendor`、`bin`、`coverage`:
 * 這些也常是正式的原始碼目錄,漏掉讀者的導讀比多列出幾份更難察覺。
 */
private val EXCLUDED_DIRECTORIES = setOf("node_modules", "dist", "build", "out", "target")

/** `.codewalk` 之下的分類由讀者自訂,`.codewalk/build/` 可能是「建置系統」主題,所以不套用排除。 */
private fun shouldEnterDirectory(name: String, insideWalkDirectory: Boolean): Boolean {
    if (insideWalkDirectory || name == WALK_DIRECTORY) return true
    return !name.startsWith(".") && name !in EXCLUDED_DIRECTORIES
}

/** 遞迴收集導讀檔的相對路徑(正斜線,未排序)。讀不到的目錄安靜略過,不影響其他結果。 */
private fun collectWalkFiles(absoluteDir: Path, relativeDir: String, insideWalkDirectory: Boolean): List<String> {
    val entries = try {
        Files.list(absoluteDir).use { it.toList() }
    } catch (_: IOException) {
        return emptyList()
    } catch (_: UncheckedIOException) {
        return emptyList()
    }
    return entries.flatMap { entry ->
        val name = entry.fileName.toString()
        val relativePath = if (relativeDir.isEmpty()) name else "$relativeDir/$name"
        // 不跟隨指向目錄的連結,避免循環與重複;根目錄的 `.codewalk` 是唯一例外
        val isLinkedDirectory = Files.isSymbolicLink(entry) && Files.isDirectory(entry)
        val isDirectory = Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS) ||
            (isLinkedDirectory && relativePath == WALK_DIRECTORY)
        when {
            isDirectory && shouldEnterDirectory(name, insideWalkDirectory) ->
                collectWalkFiles(entry, relativePath, insideWalkDirectory || name == WALK_DIRECTORY)
            isDirectory || isLinkedDirectory -> emptyList()
            name.endsWith(WALK_FILE_SUFFIX) -> listOf(relativePath)
            else -> emptyList()
        }
    }
}

/**
 * 列出專案中所有導讀檔的絕對路徑,依相對路徑(正斜線)排序——和 JS 預設排序一樣以 UTF-16
 * code unit 比較。找不到任何導讀時回傳空清單,沒有導讀不是錯誤。
 *
 * 自行走訪而不用 `FilenameIndex`:後者受索引狀態與專案排除設定影響,無法與 VS Code 版得到相同結果。
 */
fun findCodewalkFiles(workspaceRoot: String): List<String> {
    val root = Paths.get(workspaceRoot)
    return collectWalkFiles(root, "", false).sorted().map { root.resolve(it).toString() }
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
 * 組出導讀列表畫面的資料。驗證失敗或讀不到的檔案仍會列出(標題退回檔名),讓讀者點進去看到錯誤訊息。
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
    val relativePath = toWorkspaceRelativePath(workspaceRoot, filePath)
    if (result is ValidationResult.Valid) {
        val ref = result.value.ref
        WalkFileSummary(filePath, relativePath, result.value.title, getAttempt(filePath, ref), getProgress(filePath, ref))
    } else {
        WalkFileSummary(filePath, relativePath, Paths.get(filePath).fileName.toString())
    }
}
