/**
 * CodeWalk 的 IDE 動作,對應 VS Code 版的指令(開啟、上下一步、回到本步、自檢)。動作名稱走 `CodeWalkBundle`
 * (`action.<id>.text`),可由 Find Action 搜尋、在 Keymap 綁快捷鍵
 * (jetbrains-integration「CodeWalk 動作可由 IDE 的動作搜尋觸發」)。
 */
package com.properworkstudio.codewalk.actions

import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.wm.ToolWindowManager
import com.properworkstudio.codewalk.WalkPlayerController
import com.properworkstudio.codewalk.protocol.WebviewToHostMessage
import com.properworkstudio.codewalk.selfcheck.SelfCheckService

/** 開啟 CodeWalk 工具視窗。 */
class OpenWalkAction : DumbAwareAction() {
    override fun getActionUpdateThread() = ActionUpdateThread.BGT

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabled = e.project != null
    }

    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        ToolWindowManager.getInstance(project).getToolWindow("CodeWalk")?.activate(null)
    }
}

/** 對目前導讀送出一個步驟操作;沒有載入中的導讀時停用,在列表畫面觸發不會有任何反應。 */
abstract class StepAction(private val message: WebviewToHostMessage) : DumbAwareAction() {
    override fun getActionUpdateThread() = ActionUpdateThread.BGT

    override fun update(e: AnActionEvent) {
        val project = e.project
        e.presentation.isEnabled = project != null && WalkPlayerController.getInstance(project).hasActiveWalk
    }

    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        WalkPlayerController.getInstance(project).dispatch(message)
    }
}

/** 下一步。 */
class NextStepAction : StepAction(WebviewToHostMessage.NextStep)

/** 上一步。 */
class PrevStepAction : StepAction(WebviewToHostMessage.PrevStep)

/** 把編輯器帶回目前步驟的位置。 */
class RevealCurrentStepAction : StepAction(WebviewToHostMessage.RevealCurrentStep)

/**
 * 自檢導讀。不受「沒有載入導讀時停用」限制:它也能檢查編輯器開著的導讀檔,或讓讀者挑一份
 * (jetbrains-integration「CodeWalk 動作可由 IDE 的動作搜尋觸發」)。
 */
class SelfCheckWalkAction : DumbAwareAction() {
    override fun getActionUpdateThread() = ActionUpdateThread.BGT

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabled = e.project != null
    }

    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val activeEditorPath = FileEditorManager.getInstance(project).selectedFiles.firstOrNull()?.takeIf { it.isInLocalFileSystem }?.path
        SelfCheckService.getInstance(project).run(activeEditorPath, WalkPlayerController.getInstance(project).currentWalkPath)
    }
}
