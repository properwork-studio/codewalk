/**
 * 工作區相對路徑與絕對路徑的雙向轉換,移植自 `src/workspacePath.ts`。
 * 解析時擋逸出、顯示時盡量換成相對路徑,兩者圍繞同一條工作區邊界。
 */
package com.properworkstudio.codewalk

import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.nio.file.Paths

/**
 * 解析 [file] 相對於工作區根目錄的絕對路徑,越界時回傳 null。
 *
 * 這是第二層防護:schema 驗證只看得到字串,這裡在拿到真正的路徑後再檢查一次。
 * 比對用 [Path.startsWith](逐段比對),`/repo-secrets` 不會被當成 `/repo` 底下。
 */
fun resolveInWorkspace(workspaceRoot: String, file: String): String? {
    return try {
        val root = Paths.get(workspaceRoot).toAbsolutePath().normalize()
        val absPath = root.resolve(file).normalize()
        if (absPath != root && !absPath.startsWith(root)) null else absPath.toString()
    } catch (_: InvalidPathException) {
        null
    }
}

/**
 * 把絕對路徑換成工作區相對路徑供顯示;不在工作區內或沒有工作區時退回絕對路徑。
 * 一律輸出正斜線,和導讀檔的 `file` 欄位一致。
 */
fun toWorkspaceRelativePath(workspaceRoot: String?, absolutePath: String): String {
    if (workspaceRoot == null) return absolutePath
    val rel = relativePath(workspaceRoot, absolutePath)
    if (rel.startsWith("..")) return absolutePath
    return rel.replace('\\', '/')
}

/** Node `path.relative()` 的對應:兩邊先轉絕對、正規化再求相對路徑。 */
internal fun relativePath(from: String, to: String): String {
    val base = Paths.get(from).toAbsolutePath().normalize()
    val target = Paths.get(to).toAbsolutePath().normalize()
    return base.relativize(target).toString()
}
