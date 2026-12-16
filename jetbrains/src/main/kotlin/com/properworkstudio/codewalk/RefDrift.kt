/**
 * 導讀釘住的 commit 和目前 HEAD 是否不同,移植自 `src/refDrift.ts`(design.md 決策 8)。
 * 和 TS 版一樣直接呼叫 `git` CLI,不依賴 Git4Idea plugin,plugin 才能維持只依賴 platform。
 */
package com.properworkstudio.codewalk

import com.intellij.execution.configurations.GeneralCommandLine
import java.io.File
import java.util.concurrent.TimeUnit

/** 整份導讀層級的粗略判斷:commit 不同就成立。有 anchor 的步驟改用逐步的錨驗證。 */
fun isRefDrifted(headSha: String, ref: String): Boolean = headSha.trim() != ref.trim()

/**
 * 取得專案目前的 HEAD commit SHA。會阻塞,必須在背景執行緒呼叫。
 *
 * @return 不是 git 專案、沒有 git、或指令失敗時回傳 null——此時單純不做漂移偵測
 */
fun getWorkspaceHead(workspaceRoot: String): String? = runGit(workspaceRoot, "rev-parse", "HEAD")?.trim()

/**
 * 在 [workspaceRoot] 執行一個 `git` 子指令並回傳 stdout。會阻塞,必須在背景執行緒呼叫。
 *
 * @return 沒有 git、指令失敗(非 0 結束)或逾時時回傳 null,呼叫端一律視為「否」
 */
internal fun runGit(workspaceRoot: String, vararg args: String): String? = try {
    val process = GeneralCommandLine("git", *args)
        .withWorkDirectory(File(workspaceRoot))
        .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE)
        .createProcess()
    process.outputStream.close()
    val stdout = process.inputStream.bufferedReader().readText()
    if (!process.waitFor(10, TimeUnit.SECONDS)) {
        process.destroy()
        null
    } else if (process.exitValue() != 0) {
        null
    } else {
        stdout
    }
} catch (_: Exception) {
    null
}
