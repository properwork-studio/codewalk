/**
 * IDE 層級的 CodeWalk 設定,目前只有「問 AI」的送出目標(ask-agent-targets design.md 決策 3)。
 *
 * 存在 app 層級的 `codewalk.xml`,所有專案視窗共用;改設定後經 [AskAgentTargetListener.TOPIC]
 * 通知每個專案的 controller 重送按鈕文字(jetbrains-integration「設定套用到所有專案視窗」)。
 */
package com.properworkstudio.codewalk.settings

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import com.intellij.util.messages.Topic

/** 送出目標在設定檔裡的值。 */
object AskAgentTargetSetting {
    const val CLIPBOARD = "clipboard"
    const val TERMINAL = "terminal"

    /** 預設 AI 工具與自訂 action 都存成這個值,差別只在 [CodeWalkSettings.SettingsState.actionId] 在不在預設清單裡。 */
    const val ACTION = "action"
}

/** 送出目標的設定。 */
@Service(Service.Level.APP)
@State(name = "CodeWalkSettings", storages = [Storage("codewalk.xml")])
class CodeWalkSettings : PersistentStateComponent<CodeWalkSettings.SettingsState> {
    /**
     * `target == null` 代表讀者從未在設定頁按過 apply:行為等同剪貼簿,但會觸發一次設定提示
     * (design.md 決策 8)。明確選了剪貼簿就存成 [AskAgentTargetSetting.CLIPBOARD],不再提示。
     */
    data class SettingsState(var target: String? = null, var actionId: String? = null)

    private var state = SettingsState()

    override fun getState(): SettingsState = state

    override fun loadState(state: SettingsState) {
        this.state = state
    }

    /** 寫入新的送出目標並通知所有專案視窗。 */
    fun update(target: String, actionId: String?) {
        state = SettingsState(target, actionId)
        ApplicationManager.getApplication().messageBus.syncPublisher(AskAgentTargetListener.TOPIC).targetChanged()
    }

    companion object {
        /** 取得 app 層級的設定。 */
        fun getInstance(): CodeWalkSettings = service()
    }
}

/** 送出目標變更的通知;每個專案的 `WalkPlayerController` 收到後重送 `askAgentTarget`。 */
fun interface AskAgentTargetListener {
    /** 設定頁按下 apply 之後呼叫。 */
    fun targetChanged()

    companion object {
        /** application message bus 上的 topic。 */
        @Topic.AppLevel
        val TOPIC: Topic<AskAgentTargetListener> = Topic.create("CodeWalk ask-agent target", AskAgentTargetListener::class.java)
    }
}
