/**
 * JetBrains 版的自檢入口,職責對應 `src/selfCheckCommand.ts`:決定檢查對象、必要時讓讀者選、
 * 呼叫 [checkWalk]、把結果交給「CodeWalk Self-Check」工具視窗(design.md 決策 6、7)。
 *
 * 不經 [com.properworkstudio.codewalk.WalkPlayerController] 的 inbox:自檢不改變播放狀態,
 * 不該排在步驟切換後面等。工具視窗預設不可用,第一次顯示結果時才設為可用,
 * 沒用過自檢的讀者不會多一個按鈕([SelfCheckToolWindowFactory])。
 */
package com.properworkstudio.codewalk.selfcheck

import com.intellij.DynamicBundle
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.application.EDT
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.ui.ColoredListCellRenderer
import com.properworkstudio.codewalk.HostText
import com.properworkstudio.codewalk.findCodewalkFiles
import com.properworkstudio.codewalk.resolveLocale
import com.properworkstudio.codewalk.toWorkspaceRelativePath
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.swing.JList

/** 一個專案的自檢流程與結果清單。 */
@Service(Service.Level.PROJECT)
class SelfCheckService(private val project: Project, private val cs: CoroutineScope) {
    private val text: HostText by lazy { HostText(resolveLocale(DynamicBundle.getLocale().toLanguageTag())) }

    /** 結果清單;第一次用到時才建立。只在 EDT 上存取。 */
    private var panel: SelfCheckResultPanel? = null

    /** 結果清單元件,給 [SelfCheckToolWindowFactory] 放進工具視窗。只在 EDT 上呼叫。 */
    fun resultPanel(): SelfCheckResultPanel = panel ?: SelfCheckResultPanel(project, text).also { panel = it }

    /**
     * 自檢動作的進入點,在 EDT 上呼叫。
     *
     * @param activeEditorPath 目前選中的編輯器檔案;是 `.codewalk.json` 時優先檢查它
     * @param playingWalkPath 面板正在播放的導讀
     */
    fun run(activeEditorPath: String?, playingWalkPath: String?) {
        val root = project.basePath ?: return notify(text.t("host.noWorkspace"), NotificationType.INFORMATION)
        when (val target = determineSelfCheckTarget(activeEditorPath, playingWalkPath)) {
            is SelfCheckTarget.ActiveEditor -> check(target.path, root)
            is SelfCheckTarget.PlayingWalk -> check(target.path, root)
            SelfCheckTarget.NeedsSelection -> cs.launch(Dispatchers.IO) {
                val paths = findCodewalkFiles(root)
                withContext(Dispatchers.EDT) { pickWalk(paths, root) }
            }
        }
    }

    /** 讓讀者從 `.codewalk/` 的導讀中選一份;取消就什麼都不做,清單維持原樣。 */
    private fun pickWalk(paths: List<String>, root: String) {
        if (paths.isEmpty()) return notify(text.t("selfCheck.noWalksFound"), NotificationType.INFORMATION)
        JBPopupFactory.getInstance()
            .createPopupChooserBuilder(paths)
            .setTitle(text.t("selfCheck.pickWalkPrompt"))
            .setRenderer(
                object : ColoredListCellRenderer<String>() {
                    override fun customizeCellRenderer(list: JList<out String>, value: String, index: Int, selected: Boolean, hasFocus: Boolean) {
                        append(toWorkspaceRelativePath(root, value))
                    }
                },
            )
            .setItemChosenCallback { check(it, root) }
            .createPopup()
            .showCenteredInCurrentWindow(project)
    }

    private fun check(walkPath: String, root: String) {
        cs.launch(Dispatchers.IO) {
            val result = try {
                checkWalk(walkPath, root)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 工具層級的失敗只發通知,不寫進清單:清單保留上一次的結果,和 VS Code 版的 Problems 面板一致
                val message = e.message ?: e.javaClass.simpleName
                withContext(Dispatchers.EDT) { notify(text.t("selfCheck.toolError", mapOf("message" to message)), NotificationType.ERROR) }
                return@launch
            }
            withContext(Dispatchers.EDT) { showResult(result) }
        }
    }

    private fun showResult(result: WalkCheckResult) {
        if (project.isDisposed) return
        resultPanel().show(result)
        val toolWindow = ToolWindowManager.getInstance(project).getToolWindow(TOOL_WINDOW_ID) ?: return
        toolWindow.isAvailable = true
        toolWindow.show(null)
    }

    private fun notify(content: String, type: NotificationType) {
        NotificationGroupManager.getInstance().getNotificationGroup(NOTIFICATION_GROUP).createNotification(content, type).notify(project)
    }

    companion object {
        /** 工具視窗 id(`plugin.xml`);也是 IDE 記住它位置與大小的 key,不要改。 */
        const val TOOL_WINDOW_ID = "CodeWalk Self-Check"

        /** `plugin.xml` 宣告的通知群組。 */
        const val NOTIFICATION_GROUP = "CodeWalk"

        /** 取得專案的自檢 service。 */
        fun getInstance(project: Project): SelfCheckService = project.service()
    }
}
