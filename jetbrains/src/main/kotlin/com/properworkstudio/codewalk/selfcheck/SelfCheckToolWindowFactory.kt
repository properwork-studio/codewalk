/**
 * 「CodeWalk Self-Check」工具視窗。在 `plugin.xml` 靜態宣告但預設不可用:沒用過自檢的讀者
 * 看不到按鈕,第一次自檢時才由 [SelfCheckService] 設為可用(design.md 決策 6)。
 */
package com.properworkstudio.codewalk.selfcheck

import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.content.ContentFactory

/** 內容就是 [SelfCheckService] 持有的結果清單;工具視窗第一次顯示時才放進去。 */
class SelfCheckToolWindowFactory : ToolWindowFactory, DumbAware {
    override fun shouldBeAvailable(project: Project): Boolean = false

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val panel = SelfCheckService.getInstance(project).resultPanel()
        toolWindow.contentManager.addContent(ContentFactory.getInstance().createContent(panel, null, false))
    }
}
