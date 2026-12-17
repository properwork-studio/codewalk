/**
 * 未設定送出目標時的一次性提示(ask-agent-targets design.md 決策 8,jetbrains-integration
 * 「未設定送出目標時提示一次設定入口」)。
 *
 * 「這次執行期間提示過了沒」只放記憶體,不落地:重開 IDE 後還沒設定的讀者會再看到一次。
 */
package com.properworkstudio.codewalk.askagent

import com.intellij.notification.NotificationAction
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.Project
import com.properworkstudio.codewalk.CodeWalkBundle
import com.properworkstudio.codewalk.settings.CodeWalkConfigurable
import java.util.concurrent.atomic.AtomicBoolean

/** app 層級:提示一次就涵蓋所有專案視窗。 */
@Service(Service.Level.APP)
class AskAgentNudge {
    private val shown = AtomicBoolean(false)

    /**
     * 讀者觸發送出目標出口時呼叫,回傳這次要不要提示。只有從未設定(`target == null`)而且
     * 這次執行期間還沒提示過才回傳 true;回傳 true 的同時記下已提示。
     */
    fun claim(target: String?): Boolean = target == null && shown.compareAndSet(false, true)

    /** 顯示附「設定送出目標」連結的通知,點下去開 Tools → CodeWalk。 */
    fun show(project: Project) {
        NotificationGroupManager.getInstance()
            .getNotificationGroup(NOTIFICATION_GROUP)
            .createNotification(CodeWalkBundle.message("askAgentNudge.content"), NotificationType.INFORMATION)
            .addAction(NotificationAction.createSimpleExpiring(CodeWalkBundle.message("askAgentNudge.action")) {
                ShowSettingsUtil.getInstance().showSettingsDialog(project, CodeWalkConfigurable::class.java)
            })
            .notify(project)
    }

    companion object {
        private const val NOTIFICATION_GROUP = "CodeWalk"

        /** 取得 app 層級的實例。 */
        fun getInstance(): AskAgentNudge = service()
    }
}
