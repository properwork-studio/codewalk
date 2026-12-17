/**
 * 「問 AI」的送出目標:把設定值解析成目標,並依目標把提問交付出去。對應 VS Code 版
 * `src/askAgentTarget.ts`(ask-agent-targets design.md 決策 3、4、7)。
 *
 * IDE 操作經 [AskAgentHost] 注入,由 [IdeAskAgentHost] 提供真實實作,分派與退回剪貼簿的
 * 規則才能在單元測試裡驗證。
 */
package com.properworkstudio.codewalk.askagent

import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.EDT
import com.intellij.openapi.ide.CopyPasteManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.WindowManager
import com.properworkstudio.codewalk.protocol.AskAgentFallbackReason
import com.properworkstudio.codewalk.protocol.AskAgentOutcome
import com.properworkstudio.codewalk.protocol.AskAgentTargetKind
import com.properworkstudio.codewalk.protocol.HostToWebviewMessage
import com.properworkstudio.codewalk.settings.AskAgentTargetSetting
import com.properworkstudio.codewalk.settings.CodeWalkSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.awt.datatransfer.StringSelection
import kotlin.coroutines.resume

/** 解析後的送出目標。JetBrains 版沒有內建 Chat,預設是剪貼簿。 */
sealed class ResolvedAskAgentTarget {
    data object Clipboard : ResolvedAskAgentTarget()
    data object Terminal : ResolvedAskAgentTarget()

    /** `actionId` 可能是空字串;`name` 是 action 的顯示名稱,action 不存在時為 null。 */
    data class Action(val actionId: String, val name: String?) : ResolvedAskAgentTarget()
}

/**
 * 把設定值轉成送出目標。未設定或非法值一律視為剪貼簿;`action` 沒填 ID 時仍解析成
 * [ResolvedAskAgentTarget.Action],交付時回報 `commandNotFound`,不默默改成剪貼簿。
 *
 * @param actionName 查 action 顯示名稱;action 不存在時回傳 null
 */
fun resolveAskAgentTarget(
    state: CodeWalkSettings.SettingsState,
    actionName: (String) -> String?,
): ResolvedAskAgentTarget = when (state.target) {
    AskAgentTargetSetting.TERMINAL -> ResolvedAskAgentTarget.Terminal
    AskAgentTargetSetting.ACTION -> {
        val id = state.actionId?.trim().orEmpty()
        ResolvedAskAgentTarget.Action(id, if (id.isEmpty()) null else actionName(id))
    }
    else -> ResolvedAskAgentTarget.Clipboard
}

/** 告知 webview 目前目標的訊息;action 沒有顯示名稱時不帶 `name`,由 webview 顯示「送進命令」。 */
fun askAgentTargetMessage(target: ResolvedAskAgentTarget): HostToWebviewMessage.AskAgentTarget = when (target) {
    ResolvedAskAgentTarget.Clipboard -> HostToWebviewMessage.AskAgentTarget(AskAgentTargetKind.CLIPBOARD)
    ResolvedAskAgentTarget.Terminal -> HostToWebviewMessage.AskAgentTarget(AskAgentTargetKind.TERMINAL)
    is ResolvedAskAgentTarget.Action -> HostToWebviewMessage.AskAgentTarget(AskAgentTargetKind.COMMAND, target.name)
}

/** 終端機交付的結果。 */
enum class TerminalDeliveryResult {
    DELIVERED,

    /** 沒有選取中的終端機分頁、Terminal plugin 停用,或分頁的連線已關閉。 */
    NO_TERMINAL,

    /** 讀得到 bracketed paste 模式而且是關閉的:多行貼入會被逐行執行,所以不寫入。 */
    PASTE_UNSAFE,
}

/**
 * 把提問寫進目前選取的終端機分頁。實作在 `TerminalDelivery.kt`,只由 `codewalk-terminal.xml`
 * 註冊——Terminal plugin 停用時這個 service 不存在,交付回報 `noTerminal`(design.md 決策 4)。
 */
interface TerminalDelivery {
    /** 在 EDT 上呼叫;寫入前一定先經過 `TerminalText` 清理,成功後啟用 Terminal 工具視窗。 */
    fun deliver(project: Project, prompt: String): TerminalDeliveryResult
}

/** 交付需要的 IDE 操作;除了註明的回傳值,失敗時一律拋錯,由 [deliverAskAgent] 決定退回方式。 */
interface AskAgentHost {
    suspend fun writeClipboard(text: String)

    /** 不寫剪貼簿;拋錯時視同沒有終端機。 */
    suspend fun sendToTerminal(prompt: String): TerminalDeliveryResult

    fun actionExists(id: String): Boolean

    /** 觸發 action,不傳入提問;action 停用(presentation 不是 enabled)時回傳 false。 */
    suspend fun invokeAction(id: String): Boolean
}

private fun result(outcome: AskAgentOutcome, reason: AskAgentFallbackReason? = null, name: String? = null) =
    HostToWebviewMessage.AskAgentResult(outcome, reason, name)

private suspend fun copyThen(
    host: AskAgentHost,
    prompt: String,
    onCopied: HostToWebviewMessage.AskAgentResult,
): HostToWebviewMessage.AskAgentResult = try {
    host.writeClipboard(prompt)
    onCopied
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    result(AskAgentOutcome.FAILED)
}

/**
 * 依出口與目標交付提問,回傳要送給 webview 的結果。任何目標都只填不送:終端機不按 Enter,
 * action 不帶參數(ask-agent capability「提問填入 Chat 後不自動送出」)。
 *
 * @param destination 協定上的 `target`(送出目標出口)或 `clipboard`(複製提問)
 */
suspend fun deliverAskAgent(
    destination: String,
    target: ResolvedAskAgentTarget,
    prompt: String,
    host: AskAgentHost,
): HostToWebviewMessage.AskAgentResult {
    if (destination == "clipboard") return copyThen(host, prompt, result(AskAgentOutcome.CLIPBOARD))

    return when (target) {
        // 目標本來就是剪貼簿,不算退回
        ResolvedAskAgentTarget.Clipboard -> copyThen(host, prompt, result(AskAgentOutcome.CLIPBOARD))

        ResolvedAskAgentTarget.Terminal -> {
            val sent = try {
                host.sendToTerminal(prompt)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 取得分頁後到寫入之間終端機被關掉,視同沒有終端機
                TerminalDeliveryResult.NO_TERMINAL
            }
            when (sent) {
                TerminalDeliveryResult.DELIVERED -> result(AskAgentOutcome.DELIVERED)
                TerminalDeliveryResult.NO_TERMINAL ->
                    copyThen(host, prompt, result(AskAgentOutcome.FALLBACK, AskAgentFallbackReason.NO_TERMINAL))
                TerminalDeliveryResult.PASTE_UNSAFE ->
                    copyThen(host, prompt, result(AskAgentOutcome.FALLBACK, AskAgentFallbackReason.PASTE_UNSAFE))
            }
        }

        is ResolvedAskAgentTarget.Action -> {
            // 先複製再開啟:剪貼簿寫不進去就不觸發 action,否則讀者會面對一個沒東西可貼的輸入框
            try {
                host.writeClipboard(prompt)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return result(AskAgentOutcome.FAILED)
            }
            if (target.actionId.isEmpty() || !host.actionExists(target.actionId)) {
                return result(AskAgentOutcome.FALLBACK, AskAgentFallbackReason.COMMAND_NOT_FOUND, target.name)
            }
            val invoked = try {
                host.invokeAction(target.actionId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            if (invoked) {
                result(AskAgentOutcome.COMMAND_OPENED, name = target.name)
            } else {
                result(AskAgentOutcome.FALLBACK, AskAgentFallbackReason.COMMAND_FAILED, target.name)
            }
        }
    }
}

/** action 顯示名稱;action 不存在或沒有文字時回傳 null。 */
fun actionDisplayName(id: String): String? =
    ActionManager.getInstance().getAction(id)?.templatePresentation?.text?.takeIf { it.isNotBlank() }

/** 等 action 執行結果的上限:超過就當作失敗,不讓 controller 的訊息佇列一直卡住。 */
private const val ACTION_TIMEOUT_MS = 5_000L

/** [AskAgentHost] 的 IDE 實作;剪貼簿、終端機與 action 都在 EDT 上操作。 */
class IdeAskAgentHost(private val project: Project) : AskAgentHost {
    override suspend fun writeClipboard(text: String) = withContext(Dispatchers.EDT) {
        CopyPasteManager.getInstance().setContents(StringSelection(text))
    }

    override suspend fun sendToTerminal(prompt: String): TerminalDeliveryResult {
        val delivery = ApplicationManager.getApplication().getService(TerminalDelivery::class.java)
            ?: return TerminalDeliveryResult.NO_TERMINAL
        return withContext(Dispatchers.EDT) { delivery.deliver(project, prompt) }
    }

    override fun actionExists(id: String): Boolean = ActionManager.getInstance().getAction(id) != null

    /**
     * `tryToExecute` 會先跑 action 的 `update()`,presentation 不是 enabled 時把 callback 設為
     * rejected,不會執行——這正是要回報 `commandFailed` 的情況(design.md 決策 7)。
     * DataContext 取自專案主視窗,AI 工具的 action 才拿得到 project。
     */
    override suspend fun invokeAction(id: String): Boolean {
        val action = ActionManager.getInstance().getAction(id) ?: return false
        val done = withTimeoutOrNull(ACTION_TIMEOUT_MS) {
            withContext(Dispatchers.EDT) {
                val component = WindowManager.getInstance().getIdeFrame(project)?.component
                val callback = ActionManager.getInstance().tryToExecute(action, null, component, ACTION_PLACE, true)
                suspendCancellableCoroutine { cont ->
                    callback.doWhenDone { if (cont.isActive) cont.resume(true) }
                    callback.doWhenRejected(Runnable { if (cont.isActive) cont.resume(false) })
                }
            }
        }
        return done == true
    }

    private companion object {
        const val ACTION_PLACE = "CodeWalk.AskAgent"
    }
}
