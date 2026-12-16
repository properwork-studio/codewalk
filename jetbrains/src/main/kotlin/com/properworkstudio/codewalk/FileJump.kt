/**
 * 在編輯器開啟導讀指向的檔案並選取行段,對應 `src/fileJump.ts`。
 *
 * 開檔不搶焦點:焦點留在 CodeWalk 面板,讀者才能連按方向鍵切換步驟。
 * 需要真實的 IDE,依測試策略走 `runIde` 手動驗證(tasks.md 8.1)。
 */
package com.properworkstudio.codewalk

import com.intellij.openapi.application.EDT
import com.intellij.openapi.editor.LogicalPosition
import com.intellij.openapi.editor.ScrollType
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Paths

/** 跳轉結果;失敗訊息已依介面語言呈現,可直接顯示給讀者。 */
sealed class JumpResult {
    data object Ok : JumpResult()
    data class FileNotFound(val message: String) : JumpResult()
}

/**
 * 開啟 [file] 並依 [mode] 選取 [startLine]–[endLine](1-based、頭尾皆含),捲到畫面中央。
 * 行號超出檔案實際行數時夾到最後一行。可在任何執行緒呼叫,編輯器操作會切到 EDT。
 */
suspend fun jumpToLines(
    project: Project,
    workspaceRoot: String,
    file: String,
    startLine: Int,
    endLine: Int,
    mode: JumpMode,
    text: HostText,
): JumpResult {
    val notFound = JumpResult.FileNotFound(text.t("host.fileNotFound", mapOf("file" to file)))
    val absPath = resolveInWorkspace(workspaceRoot, file) ?: return notFound
    val path = Paths.get(absPath)
    if (!Files.isRegularFile(path)) return notFound
    val virtualFile = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(path) ?: return notFound

    withContext(Dispatchers.EDT) {
        val editor = FileEditorManager.getInstance(project)
            .openTextEditor(OpenFileDescriptor(project, virtualFile), false) ?: return@withContext
        if (mode == JumpMode.OPEN_ONLY) return@withContext
        val document = editor.document
        val lastLine = maxOf(document.lineCount - 1, 0)
        val start = (startLine - 1).coerceIn(0, lastLine)
        val end = (endLine - 1).coerceIn(start, lastLine)
        val startOffset = document.getLineStartOffset(start)
        val endOffset = document.getLineEndOffset(end)
        // 先移游標再設選取:反過來的話,移動游標可能把剛設好的選取清掉
        editor.caretModel.moveToOffset(endOffset)
        editor.selectionModel.setSelection(startOffset, endOffset)
        editor.scrollingModel.scrollTo(LogicalPosition(start, 0), ScrollType.CENTER)
    }
    return JumpResult.Ok
}
