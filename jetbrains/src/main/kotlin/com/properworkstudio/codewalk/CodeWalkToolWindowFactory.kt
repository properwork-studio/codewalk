/**
 * CodeWalk 工具視窗的進入點,對應 VS Code 版 `src/extension.ts` 的 view 註冊。
 *
 * 執行環境不支援 JCEF 時不建立瀏覽器,改放說明面板(design.md 決策 7)。
 * 啟動參數 `-Dcodewalk.forceJcefUnavailable=true` 可強制走這條路徑,供手動驗證用。
 */
package com.properworkstudio.codewalk

import com.intellij.openapi.Disposable
import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.components.JBLabel
import com.intellij.ui.content.ContentFactory
import com.intellij.ui.jcef.JBCefApp
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import com.properworkstudio.codewalk.webview.WebviewPanel
import java.awt.BorderLayout
import javax.swing.JComponent
import javax.swing.JPanel

/** 建立 CodeWalk 工具視窗的內容。工具視窗第一次開啟時才建立瀏覽器,沒用過 CodeWalk 的專案零成本。 */
class CodeWalkToolWindowFactory : ToolWindowFactory, DumbAware {
    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val component = if (isJcefAvailable()) createWebview(project, toolWindow.disposable) else createUnavailablePanel()
        val content = ContentFactory.getInstance().createContent(component, null, false)
        toolWindow.contentManager.addContent(content)
    }

    /**
     * 2026.3 起 JCEF 是可停用的獨立 plugin:被停用時連 [JBCefApp] 類別都載不到,
     * 要接住 [LinkageError] 改走說明面板,否則例外會讓工具視窗只剩 IDE 的「Nothing to show」。
     */
    private fun isJcefAvailable(): Boolean {
        if (java.lang.Boolean.getBoolean("codewalk.forceJcefUnavailable")) return false
        return try {
            JBCefApp.isSupported()
        } catch (e: LinkageError) {
            thisLogger().warn("JCEF classes are not available", e)
            false
        }
    }

    private fun createWebview(project: Project, parent: Disposable): JComponent {
        val controller = WalkPlayerController.getInstance(project)
        val panel = WebviewPanel(parent, controller::buildHtml, controller::receive, controller::receiveState)
        controller.attach(panel)
        Disposer.register(panel) { controller.detach(panel) }
        return panel.component
    }

    private fun createUnavailablePanel(): JComponent {
        val title = JBLabel(CodeWalkBundle.message("jcef.unavailable.title")).apply {
            font = JBUI.Fonts.label().asBold()
        }
        val body = JBLabel("<html>${CodeWalkBundle.message("jcef.unavailable.body")}</html>").apply {
            foreground = UIUtil.getContextHelpForeground()
        }
        return JPanel(BorderLayout(0, JBUI.scale(8))).apply {
            border = JBUI.Borders.empty(12)
            add(title, BorderLayout.NORTH)
            add(body, BorderLayout.CENTER)
        }
    }
}
