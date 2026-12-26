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
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.ui.JBColor
import com.properworkstudio.codewalk.askagent.AskAgentNudge
import com.properworkstudio.codewalk.askagent.IdeAskAgentHost
import com.properworkstudio.codewalk.askagent.ResolvedAskAgentTarget
import com.properworkstudio.codewalk.askagent.actionDisplayName
import com.properworkstudio.codewalk.askagent.askAgentTargetMessage
import com.properworkstudio.codewalk.askagent.deliverAskAgent
import com.properworkstudio.codewalk.askagent.resolveAskAgentTarget
import com.properworkstudio.codewalk.protocol.AnchorReport
import com.properworkstudio.codewalk.protocol.AnchorStatus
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
import com.properworkstudio.codewalk.settings.AskAgentTargetListener
import com.properworkstudio.codewalk.settings.CodeWalkSettings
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
    /** 正在播放的導讀檔絕對路徑;自檢動作據此決定預設的檢查對象。可在任何執行緒讀取。 */
    @Volatile var currentWalkPath: String? = null
        private set
    private var stepIndex = 0
    private var refDrifted = false
    private var anchorReport: AnchorReport? = null

    /** 目前是否有載入中的導讀;IDE 動作據此決定是否可用。 */
    @Volatile var hasActiveWalk: Boolean = false
        private set

    /**
     * MCP `codewalk_current_step` 讀的快照。只由 inbox coroutine 在狀態改變後整份替換,MCP server
     * 的執行緒只讀這個欄位——查詢不排進 inbox、也不改變面板狀態(jetbrains-agent-bridge design.md 決策 7)。
     */
    @Volatile var currentStepSnapshot: CurrentStepSnapshot = CurrentStepSnapshot.Inactive
        private set

    init {
        cs.launch(Dispatchers.IO) {
            for (message in inbox) {
                try {
                    when (message) {
                        is WebviewToHostMessage -> handle(message)
                        ThemeRefresh -> sendTheme()
                        AskAgentTargetRefresh -> sendAskAgentTarget()
                        is OpenFromUri -> handleOpenFromUri(message)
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
        // 設定是 IDE 層級:任一視窗改了,每個專案的按鈕文字都要跟著變(jetbrains-integration「設定套用到所有專案視窗」)
        connection.subscribe(AskAgentTargetListener.TOPIC, AskAgentTargetListener { inbox.trySend(AskAgentTargetRefresh) })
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

    /**
     * URI 開啟請求(路由與逸出檢查已在進入點做完):打開工具視窗、載入導讀並跳到指定步驟,取代
     * 「接續上次進度」。走 [inbox],不會和面板操作亂序(jetbrains-agent-bridge design.md 決策 4)。
     *
     * @param absPath 已確認位於本專案內的導讀檔絕對路徑
     * @param stepIndex 0-based;null 時停在第一步,超出範圍時夾到最後一步
     */
    fun openFromUri(absPath: String, stepIndex: Int?) {
        inbox.trySend(OpenFromUri(absPath, stepIndex))
    }

    /** webview 還沒 ready 時收到的 URI 開啟請求,在 `webviewReady` 時取代還原動作。只在 inbox coroutine 存取。 */
    private var pendingOpen: OpenFromUri? = null

    private suspend fun handleOpenFromUri(request: OpenFromUri) {
        // 第一次 show 會建立 JCEF 面板,之後 webview 送來 webviewReady
        withContext(Dispatchers.EDT) {
            ToolWindowManager.getInstance(project).getToolWindow(TOOL_WINDOW_ID)?.show(null)
        }
        if (ready) openWalkAt(request) else pendingOpen = request
    }

    private suspend fun openWalkAt(request: OpenFromUri) {
        // resume = false:和讀者從列表選導讀一樣跳轉編輯器;載入失敗時面板顯示錯誤,不動原本的導讀
        if (loadWalk(request.absPath, resume = false) && request.stepIndex != null) setStep(request.stepIndex)
    }

    /**
     * shim 最後一次 `setState` 的原始 JSON 字串,頁面重新載入時注入回去,還原 quiz 作答、捲動、
     * 術語展開(design.md 決策 2)。只放記憶體:spec 只要求同一個 IDE 工作階段內還原;
     * 與當前導讀不符的 state 由 `ui/state.ts` 捨棄,host 不解讀。
     */
    @Volatile private var webviewState: String? = null

    /** 組出面板 HTML;每次頁面載入時由 [WebviewPanel] 呼叫,主題、語言與 state 取當下的值。 */
    fun buildHtml(postMessageJs: String, stateQueryJs: String): String = buildWebviewHtml(
        newNonce(),
        text.locale.htmlLang,
        postMessageJs,
        stateQueryJs,
        currentThemeVars(),
        !JBColor.isBright(),
        webviewState,
    )

    /** shim 送來的 state;不進 [inbox]——只是保管,不是 webview 的意圖。可在任何執行緒呼叫。 */
    fun receiveState(state: String) {
        webviewState = state
    }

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
                sendAskAgentTarget()
                val pending = pendingOpen
                pendingOpen = null
                // URI 指定的導讀取代「回灌原本的導讀」,而不是疊加(agent-bridge「取代而非疊加」)
                // 有導讀要顯示時不先送列表:尋找可能較慢,讀者返回列表時本來就會重新請求
                when {
                    pending != null -> openWalkAt(pending)
                    currentWalk != null -> sendRestoreIfActive()
                    else -> sendFileList()
                }
            }
            is WebviewToHostMessage.SelectWalkFile -> loadWalk(message.path, resume = false)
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
                // 保險:列表畫面送出的 state 本來就會覆寫,這裡先清掉上一份導讀的細節狀態
                webviewState = null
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
        publishSnapshot()
    }

    private fun publishSnapshot() {
        currentStepSnapshot = buildCurrentStepSnapshot(currentWalk, currentWalkPath, root, stepIndex, currentStepStatus())
    }

    private suspend fun copyToClipboard(content: String) = withContext(Dispatchers.EDT) {
        CopyPasteManager.getInstance().setContents(StringSelection(content))
    }

    /** 每次都從設定重新解析:action 的顯示名稱可能隨外掛安裝或移除而變。 */
    private fun currentAskAgentTarget(): ResolvedAskAgentTarget =
        resolveAskAgentTarget(CodeWalkSettings.getInstance().state, ::actionDisplayName)

    private fun sendAskAgentTarget() {
        post(askAgentTargetMessage(currentAskAgentTarget()))
    }

    /** 依送出目標交付;從未設定目標的讀者第一次按送出目標出口時,另外提示設定入口(design.md 決策 8)。 */
    private suspend fun handleAskAgent(destination: String, selection: String?) {
        val walk = currentWalk ?: return
        val walkPath = currentWalkPath ?: return
        val prompt = buildAskAgentPrompt(walk, walkPath, root, stepIndex, currentStepStatus(), selection, text)
        val result = deliverAskAgent(destination, currentAskAgentTarget(), prompt, IdeAskAgentHost(project))
        post(result)
        val nudge = AskAgentNudge.getInstance()
        if (destination == "target" && nudge.claim(CodeWalkSettings.getInstance().state.target)) {
            withContext(Dispatchers.EDT) { nudge.show(project) }
        }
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
        try {
            project.service<ProgressStore>().clear(root, walkPath)
        } catch (e: Exception) {
            // 清除進度失敗不影響作答紀錄的留存,也不打斷讀者流程
            LOG.warn("CodeWalk failed to clear reading progress", e)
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
        val attempts = project.service<AttemptStore>()
        val progress = project.service<ProgressStore>()
        val files = listWalkFiles(
            root,
            getAttempt = { path, ref -> attempts.get(root, path, ref) },
            getProgress = { path, ref -> progress.get(root, path, ref) },
        )
        post(HostToWebviewMessage.WalkFileList(files))
    }

    /** 頁面重新載入(而非常態的隱藏/顯示)時,host 仍持有的導讀以 `walkRestored` 回灌,不動編輯器。 */
    private fun sendRestoreIfActive() {
        val walk = currentWalk ?: return
        val report = anchorReport ?: return
        post(HostToWebviewMessage.WalkLoaded(walk.json, stepIndex, refDrifted, report, readCurrentSnippetPreviews(), restored = true))
    }

    /** 載入導讀;失敗時在面板顯示錯誤並回傳 false,原本的播放狀態不變。 */
    private suspend fun loadWalk(path: String, resume: Boolean): Boolean {
        val result = try {
            loadCodewalkFile(path)
        } catch (_: IOException) {
            post(HostToWebviewMessage.LoadError(text.t("host.fileNotFound", mapOf("file" to path))))
            return false
        }
        val walk = when (result) {
            is ValidationResult.Invalid -> {
                post(HostToWebviewMessage.LoadError(result.errors.joinToString("; ")))
                return false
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
        // 接續上次:起始步驟取自留存進度,且不跳轉編輯器(reading-progress「恢復閱讀位置不改動編輯器」)
        val progress = if (resume && root != null) project.service<ProgressStore>().get(root, path, walk.ref) else null
        stepIndex = resumeStepIndex(progress, walk.steps.size)
        publishSnapshot()

        post(HostToWebviewMessage.WalkLoaded(walk.json, stepIndex, refDrifted, anchorReport!!, readCurrentSnippetPreviews()))
        if (!resume) jumpToCurrentStep()
        return true
    }

    private suspend fun moveStep(delta: Int) {
        if (currentWalk == null) return
        setStep(stepIndex + delta)
    }

    private suspend fun setStep(index: Int) {
        val walk = currentWalk ?: return
        stepIndex = index.coerceIn(0, walk.steps.size - 1)
        publishSnapshot()
        saveProgress()
        post(HostToWebviewMessage.StepChanged(stepIndex, readCurrentSnippetPreviews()))
        jumpToCurrentStep()
    }

    private fun saveProgress() {
        val root = root ?: return
        val walk = currentWalk ?: return
        val walkPath = currentWalkPath ?: return
        try {
            project.service<ProgressStore>().record(root, walkPath, walk.ref, stepIndex)
        } catch (e: Exception) {
            // 進度是輔助功能,留存失敗不打斷讀者當下的閱讀流程(reading-progress「閱讀進度跨工作階段留存」)
            LOG.warn("CodeWalk failed to record reading progress", e)
        }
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

    /** 送出目標設定變更後重送 `askAgentTarget` 的內部事件。 */
    private data object AskAgentTargetRefresh

    /** [openFromUri] 丟進佇列的請求。 */
    private data class OpenFromUri(val absPath: String, val stepIndex: Int?)

    companion object {
        /** `plugin.xml` 宣告的主工具視窗 id。 */
        const val TOOL_WINDOW_ID = "CodeWalk"

        /** 取得專案的 controller。 */
        fun getInstance(project: Project): WalkPlayerController = project.service()
    }
}
