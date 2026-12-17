/**
 * MCP 探索檔路徑計算,移植自 `src/mcpDiscovery.ts`。同一個 repo 同時在 VS Code 與
 * JetBrains IDE 開啟時,兩邊要算出同一份探索檔,才能做到「先啟動的提供服務、後啟動的讓位」
 * (jetbrains-agent-bridge design.md 決策 6,由 `tests/conformance/mcp-discovery/` 鎖住)。
 */
package com.properworkstudio.codewalk

import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest

private val DRIVE_PREFIX = Regex("^([A-Za-z]):")
private val DRIVE_ROOT = Regex("^[a-z]:\\\\$")

/**
 * 把 workspace 根目錄轉成 hash 前的正規形式,以 VS Code `fsPath` 的格式為準:
 * 去掉結尾分隔符(根目錄除外);Windows 上一律用 `\`、磁碟代號小寫。
 * `project.basePath` 在 Windows 是 `C:/repo`,不轉換就會和 VS Code 的 `c:\repo` 算出不同的檔案。
 *
 * @param platform Node 的 `process.platform` 值(`win32`、`darwin`、`linux`);傳參數讓 fixture 能跨平台跑
 */
fun normalizeWorkspaceRoot(root: String, platform: String): String {
    if (platform == "win32") {
        var path = root.replace('/', '\\').replace(DRIVE_PREFIX) { "${it.groupValues[1].lowercase()}:" }
        while (path.endsWith('\\') && !DRIVE_ROOT.matches(path) && path != "\\") {
            path = path.dropLast(1)
        }
        return path
    }
    var path = root
    while (path.length > 1 && path.endsWith('/')) {
        path = path.dropLast(1)
    }
    return path
}

/** 探索檔的檔名(`<sha256 前 16 碼>.json`),不含目錄。 */
fun computeDiscoveryFileName(workspaceRoot: String, platform: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(normalizeWorkspaceRoot(workspaceRoot, platform).toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }.take(16) + ".json"
}

/** 目前執行平台對應的 Node `process.platform` 值;只區分正規化規則用得到的 Windows 與其他。 */
fun currentNodePlatform(): String =
    if (System.getProperty("os.name").orEmpty().startsWith("Windows")) "win32" else "posix"

/** 探索檔的絕對路徑:`{java.io.tmpdir}/codewalk-mcp/<檔名>`,與 VS Code 的 `os.tmpdir()` 同一個目錄。 */
fun computeDiscoveryFilePath(workspaceRoot: String): Path =
    Paths.get(System.getProperty("java.io.tmpdir"), "codewalk-mcp", computeDiscoveryFileName(workspaceRoot, currentNodePlatform()))
