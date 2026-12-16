/**
 * JetBrains 版的 host 中樞,職責對應 VS Code 版 `src/viewProvider.ts`:持有目前導讀的
 * 狀態、分派 webview 送來的意圖、操作編輯器,並把結果送回 webview。
 *
 * 狀態的權威在這裡,不在 webview。每個專案一個實例(project service),多個專案視窗
 * 自然各自獨立(jetbrains-integration「多個專案視窗各自獨立」)。
 *
 * 執行緒(design.md 決策 2):JCEF 回呼與 IDE 動作都只把訊息丟進 [inbox],由單一
 * coroutine 依序處理——檔案 IO 與 `git` 在背景執行緒,編輯器與剪貼簿操作切回 EDT。
 * 依序處理也保證「選導讀 → 下一步」這類連續意圖不會亂序。
 */
package com.properworkstudio.codewalk

import com.intellij.DynamicBundle
import com.intellij.ide.BrowserUtil
import com.intellij.ide.ui.LafManagerListener
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.EDT
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.editor.colors.EditorColorsListener
import com.intellij.openapi.editor.colors.EditorColorsManager
import com.intellij.openapi.ide.CopyPasteManager
import com.intellij.openapi.project.Project
import com.intellij.ui.JBColor
import com.properworkstudio.codewalk.protocol.AnchorReport
import com.properworkstudio.codewalk.protocol.AnchorStatus
import com.properworkstudio.codewalk.protocol.AskAgentOutcome
import com.properworkstudio.codewalk.protocol.HostToWebviewMessage
import com.properworkstudio.codewalk.protocol.SnippetPreviewResult
import com.properworkstudio.codewalk.protocol.WebviewToHostMessage
import com.properworkstudio.codewalk.protocol.effectiveLineRange
import com.properworkstudio.codewalk.protocol.parseWebviewToHostMessage
import com.properworkstudio.codewalk.schema.CodewalkFile
import com.properworkstudio.codewalk.schema.CodewalkItem
import com.properworkstudio.codewalk.schema.ValidationResult
import com.properworkstudio.codewalk.schema.isHttpUrl
import com.properworkstudio.codewalk.schema.scoreQuiz
import com.properworkstudio.codewalk.theme.currentEditorKind
import com.properworkstudio.codewalk.theme.currentEditorTheme
import com.properworkstudio.codewalk.theme.currentThemeVars
import com.properworkstudio.codewalk.webview.WebviewPanel
import com.properworkstudio.codewalk.webview.buildWebviewHtml
import com.properworkstudio.codewalk.webview.newNonce
import com.properworkstudio.codewalk.webview.themeUpdateScript
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import java.awt.datatransfer.StringSelection
import java.io.IOException

private val LOG = logger<WalkPlayerController>()

/** 一個專案的播放狀態與訊息分派。 */
@Service(Service.Level.PROJECT)
class WalkPlayerController(private val project: Project, private val cs: CoroutineScope) {
    /** webview 的意圖([WebviewToHostMessage])或內部事件([ThemeRefresh]),依序處理。 */
    private val inbox = Channel<Any>(Channel.UNLIMITED)

    /** 介面語言在 IDE 啟動時就已決定,變更需要重啟 IDE(interface-localization「變更顯示語言後的行為」)。 */
    private val text: HostText by lazy { HostText(resolveLocale(DynamicBundle.getLocale().toLanguageTag())) }

    @Volatile private var panel: WebviewPanel? = null

    /** webview 送出 `webviewReady` 之前不送任何訊息,和 VS Code 版相同。 */
    @Volatile private var ready = false

    private var currentWalk: CodewalkFile? = null
    private var currentWalkPath: String? = null
    private var stepIndex = 0
    private var refDrifted = false
    private var anchorReport: AnchorReport? = null

    /** 目前是否有載入中的導讀;IDE 動作據此決定是否可用。 */
    @Volatile var hasActiveWalk: Boolean = false
        private set

    init {
        cs.launch(Dispatchers.IO) {
            for (message in inbox) {
                try {
                    when (message) {
                        is WebviewToHostMessage -> handle(message)
                        ThemeRefresh -> sendTheme()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    LOG.warn("CodeWalk failed to handle $message", e)
                }
            }
        }
        val connection = ApplicationManager.getApplication().messageBus.connect(cs)
        connection.subscribe(LafManagerListener.TOPIC, LafManagerListener { onThemeChanged() })
        connection.subscribe(EditorColorsManager.TOPIC, EditorColorsListener { onThemeChanged() })
    }

    /** 由工具視窗建立 webview 後呼叫;之後的訊息都送到這個面板。 */
    fun attach(newPanel: WebviewPanel) {
        ready = false
        panel = newPanel
    }

    /** 面板釋放時呼叫,避免對已釋放的瀏覽器送訊息。 */
    fun detach(oldPanel: WebviewPanel) {
        if (panel === oldPanel) {
            panel = null
            ready = false
        }
    }

    /** JCEF bridge 收到的原始訊息;不合協定的安靜丟棄。可在任何執行緒呼叫。 */
    fun receive(raw: String) {
        parseWebviewToHostMessage(raw)?.let { inbox.trySend(it) }
    }

    /** IDE 動作(下一步、上一步、回到本步)走和 webview 相同的佇列,不會和面板操作亂序。 */
    fun dispatch(message: WebviewToHostMessage) {
        inbox.trySend(message)
    }

    /** 組出面板 HTML;每次頁面載入時由 [WebviewPanel] 呼叫,主題與語言取當下的值。 */
    fun buildHtml(postMessageJs: String): String =
        buildWebviewHtml(newNonce(), text.locale.htmlLang, postMessageJs, currentThemeVars(), !JBColor.isBright())

    private fun onThemeChanged() {
        // 只替換變數與重送 themeChanged,不重新載入頁面,讀者停在原本的 step
        panel?.execute(themeUpdateScript(currentThemeVars(), !JBColor.isBright()))
        inbox.trySend(ThemeRefresh)
    }

    private val root: String? get() = project.basePath

    private suspend fun handle(message: WebviewToHostMessage) {
        when (message) {
            WebviewToHostMessage.WebviewReady -> {
                ready = true
                sendTheme()
                sendFileList()
                sendRestoreIfActive()
            }
            is WebviewToHostMessage.SelectWalkFile -> loadWalk(message.path, resume = false)
            // ① 不持久化閱讀進度,webview 不會出現接續入口;收到時視同從頭載入但不跳轉
            is WebviewToHostMessage.ResumeWalk -> loadWalk(message.path, resume = true)
            WebviewToHostMessage.RevealCurrentStep -> jumpToCurrentStep()
            WebviewToHostMessage.NextStep -> moveStep(1)
            WebviewToHostMessage.PrevStep -> moveStep(-1)
            is WebviewToHostMessage.JumpToStep -> setStep(message.stepIndex)
            is WebviewToHostMessage.QuizSubmitted -> handleQuizSubmitted(message.answers)
            is WebviewToHostMessage.OpenReference -> {
                if (isHttpUrl(JsonPrimitive(message.url))) BrowserUtil.browse(message.url)
            }
            is WebviewToHostMessage.JumpToSnippet -> handleJumpToSnippet(message.stepIndex, message.itemIndex)
            is WebviewToHostMessage.ClearAttempt -> {
                root?.let { project.service<AttemptStore>().clear(it, message.path) }
                sendFileList()
            }
            WebviewToHostMessage.CopyRegenerateHint -> currentWalk?.regenerateHint?.let { copyToClipboard(it) }
            is WebviewToHostMessage.AskAgent -> handleAskAgent(message.destination, message.selection)
            WebviewToHostMessage.BackToList -> {
                clearActiveWalk()
                sendFileList()
            }
        }
    }

    private fun clearActiveWalk() {
        currentWalk = null
        currentWalkPath = null
        anchorReport = null
        refDrifted = false
        stepIndex = 0
        hasActiveWalk = false
    }

    private suspend fun copyToClipboard(content: String) = withContext(Dispatchers.EDT) {
        CopyPasteManager.getInstance().setContents(StringSelection(content))
    }

    /**
     * JetBrains 版在 change ① 沒有可送的 chat 目標:`chat` 一律改寫剪貼簿並回報
     * `chatUnavailable`,webview 顯示既有的「已改為複製」提示(design.md 決策 6)。
     */
    private suspend fun handleAskAgent(destination: String, selection: String?) {
        val walk = currentWalk ?: return
        val walkPath = currentWalkPath ?: return
        val prompt = buildAskAgentPrompt(walk, walkPath, root, stepIndex, currentStepStatus(), selection, text)
        val outcome = try {
            copyToClipboard(prompt)
            if (destination == "chat") AskAgentOutcome.CHAT_UNAVAILABLE else AskAgentOutcome.CLIPBOARD
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            AskAgentOutcome.FAILED
        }
        post(HostToWebviewMessage.AskAgentResult(outcome))
    }

    private fun handleQuizSubmitted(answers: List<Double>) {
        val root = root ?: return
        val walk = currentWalk ?: return
        val walkPath = currentWalkPath ?: return
        val score = scoreQuiz(walk, answers)
        try {
            project.service<AttemptStore>().record(root, walkPath, walk.ref, System.currentTimeMillis(), score)
        } catch (e: Exception) {
            // 作答紀錄是輔助功能,留存失敗不打斷讀者已完成的作答流程
            LOG.warn("CodeWalk failed to record a quiz attempt", e)
        }
    }

    private suspend fun handleJumpToSnippet(stepIndex: Int, itemIndex: Int) {
        val root = root ?: return
        val item = currentWalk?.steps?.getOrNull(stepIndex)?.items?.getOrNull(itemIndex) ?: return
        val status = anchorReport?.steps?.getOrNull(stepIndex)?.items?.firstOrNull { it.itemIndex == itemIndex }?.status
            ?: AnchorStatus.Unanchored
        val (file, range) = when (item) {
            is CodewalkItem.Snippet -> item.file to item.range
            is CodewalkItem.Diff -> item.file to item.range
            is CodewalkItem.Other -> return
        }
        val target = effectiveLineRange(range, status)
        val result = jumpToLines(project, root, file, target.startLine, target.endLine, jumpModeFor(status), text)
        if (result is JumpResult.FileNotFound) post(HostToWebviewMessage.StepJumpError(result.message))
    }

    private fun sendTheme() {
        post(HostToWebviewMessage.ThemeChanged(currentEditorTheme(), currentEditorKind()))
    }

    private fun sendFileList() {
        val root = root ?: run {
            post(HostToWebviewMessage.LoadError(text.t("host.noWorkspace")))
            return
        }
        val store = project.service<AttemptStore>()
        post(HostToWebviewMessage.WalkFileList(listWalkFiles(root) { path, ref -> store.get(root, path, ref) }))
    }

    /** 頁面重新載入(而非常態的隱藏/顯示)時,host 仍持有的導讀以 `walkRestored` 回灌,不動編輯器。 */
    private fun sendRestoreIfActive() {
        val walk = currentWalk ?: return
        val report = anchorReport ?: return
        post(HostToWebviewMessage.WalkLoaded(walk.json, stepIndex, refDrifted, report, readCurrentSnippetPreviews(), restored = true))
    }

    private suspend fun loadWalk(path: String, resume: Boolean) {
        val result = try {
            loadCodewalkFile(path)
        } catch (_: IOException) {
            post(HostToWebviewMessage.LoadError(text.t("host.fileNotFound", mapOf("file" to path))))
            return
        }
        val walk = when (result) {
            is ValidationResult.Invalid -> {
                post(HostToWebviewMessage.LoadError(result.errors.joinToString("; ")))
                return
            }
            is ValidationResult.Valid -> result.value
        }

        currentWalk = walk
        currentWalkPath = path
        hasActiveWalk = true
        val root = root
        if (root != null) {
            val head = getWorkspaceHead(root)
            refDrifted = head != null && isRefDrifted(head, walk.ref)
            anchorReport = buildAnchorReport(root, walk)
        } else {
            refDrifted = false
            anchorReport = emptyAnchorReport(walk)
        }
        stepIndex = 0

        post(HostToWebviewMessage.WalkLoaded(walk.json, stepIndex, refDrifted, anchorReport!!, readCurrentSnippetPreviews()))
        if (!resume) jumpToCurrentStep()
    }

    private suspend fun moveStep(delta: Int) {
        if (currentWalk == null) return
        setStep(stepIndex + delta)
    }

    private suspend fun setStep(index: Int) {
        val walk = currentWalk ?: return
        stepIndex = index.coerceIn(0, walk.steps.size - 1)
        post(HostToWebviewMessage.StepChanged(stepIndex, readCurrentSnippetPreviews()))
        jumpToCurrentStep()
    }

    private fun readCurrentSnippetPreviews(): List<SnippetPreviewResult> {
        val root = root ?: return emptyList()
        val items = currentWalk?.steps?.getOrNull(stepIndex)?.items ?: return emptyList()
        return readSnippetPreviews(root, items, anchorReport?.steps?.getOrNull(stepIndex)?.items.orEmpty(), text)
    }

    private fun currentStepStatus(): AnchorStatus = anchorReport?.steps?.getOrNull(stepIndex)?.step ?: AnchorStatus.Unanchored

    private suspend fun jumpToCurrentStep() {
        val root = root ?: return
        val step = currentWalk?.steps?.getOrNull(stepIndex) ?: return
        val status = currentStepStatus()
        val target = effectiveLineRange(step.range, status)
        val result = jumpToLines(project, root, step.file, target.startLine, target.endLine, jumpModeFor(status), text)
        if (result is JumpResult.FileNotFound) post(HostToWebviewMessage.StepJumpError(result.message))
    }

    private fun post(message: HostToWebviewMessage) {
        if (!ready) return
        panel?.post(message.toJson().toString())
    }

    /** 主題變動後重送 `themeChanged` 的內部事件,走同一個佇列以免和其他訊息交錯。 */
    private data object ThemeRefresh

    companion object {
        /** 取得專案的 controller。 */
        fun getInstance(project: Project): WalkPlayerController = project.service()
    }
}
