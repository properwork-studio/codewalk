/**
 * host ⇄ webview 的 postMessage 協定,照搬 `shared/protocol.ts`(design.md 決策 2)。
 *
 * webview 是兩版共用的同一份 bundle,所以這裡的欄位名與值必須和 TS 型別逐字相同;
 * `shared/protocol.ts` 才是單一定義處,改協定時先改那邊,再回來對齊這份。
 */
package com.properworkstudio.codewalk.protocol

import com.properworkstudio.codewalk.isJsInteger
import com.properworkstudio.codewalk.isJsNumber
import com.properworkstudio.codewalk.isJsString
import com.properworkstudio.codewalk.jsNumberOrNull
import com.properworkstudio.codewalk.jsStringOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** 某份導讀最後一次的 Quiz 作答結果。對應 TS 的 `AttemptSummary`。 */
data class AttemptSummary(val at: Long, val score: Int, val total: Int, val passed: Boolean) {
    fun toJson(): JsonObject = buildJsonObject {
        put("at", at)
        put("score", score)
        put("total", total)
        put("passed", passed)
    }
}

/** 某份導讀留存的閱讀進度。對應 TS 的 `WalkProgressSummary`。 */
data class WalkProgressSummary(val stepIndex: Int) {
    fun toJson(): JsonObject = buildJsonObject { put("stepIndex", stepIndex) }
}

/**
 * 導讀列表中的單一項目。對應 TS 的 `WalkFileSummary`。
 *
 * `relativePath`(正斜線)只供列表分組與顯示,選取仍以 `path` 為準。
 * `lastAttempt`、`progress` 在沒有紀錄或 ref 不符時省略;有 `progress` 時 webview 顯示接續入口。
 */
data class WalkFileSummary(
    val path: String,
    val relativePath: String,
    val title: String,
    val lastAttempt: AttemptSummary? = null,
    val progress: WalkProgressSummary? = null,
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("path", path)
        put("relativePath", relativePath)
        put("title", title)
        lastAttempt?.let { put("lastAttempt", it.toJson()) }
        progress?.let { put("progress", it.toJson()) }
    }
}

/** 單一行段相對於 anchor 的驗證結果。對應 TS 的 `AnchorStatus`。 */
sealed class AnchorStatus {
    data object Unanchored : AnchorStatus()
    data object Matched : AnchorStatus()
    data class Shifted(val startLine: Int, val endLine: Int) : AnchorStatus()
    data class Stale(val reason: StaleReason) : AnchorStatus()

    fun toJson(): JsonObject = when (this) {
        Unanchored -> buildJsonObject { put("kind", "unanchored") }
        Matched -> buildJsonObject { put("kind", "matched") }
        is Shifted -> buildJsonObject {
            put("kind", "shifted")
            put("startLine", startLine)
            put("endLine", endLine)
        }
        is Stale -> buildJsonObject {
            put("kind", "stale")
            put("reason", reason.wire)
        }
    }
}

/** 失準的原因,值為協定上的字串。 */
enum class StaleReason(val wire: String) {
    NOT_FOUND("notFound"),
    AMBIGUOUS("ambiguous"),
    FILE_MISSING("fileMissing"),
}

/** 行段起訖(1-based、頭尾皆含)。 */
data class LineRange(val startLine: Int, val endLine: Int)

/**
 * 該用哪組行號:只是位移時用新行號,其餘情況沿用導讀記載的行號。
 * 對應 `shared/protocol.ts` 的 `effectiveLineRange`。
 */
fun effectiveLineRange(original: LineRange, status: AnchorStatus): LineRange =
    if (status is AnchorStatus.Shifted) LineRange(status.startLine, status.endLine) else original

/** 單一 item 的錨驗證結果。 */
data class AnchorItemStatus(val itemIndex: Int, val status: AnchorStatus)

/** 單一 step 的錨驗證結果。 */
data class AnchorStepReport(val step: AnchorStatus, val items: List<AnchorItemStatus>)

/** 整份導讀的錨驗證結果。對應 TS 的 `AnchorReport`。 */
data class AnchorReport(
    val anyAnchored: Boolean,
    val anyStale: Boolean,
    val staleCount: Int,
    val steps: List<AnchorStepReport>,
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("anyAnchored", anyAnchored)
        put("anyStale", anyStale)
        put("staleCount", staleCount)
        put("steps", buildJsonArray {
            steps.forEach { s ->
                add(buildJsonObject {
                    put("step", s.step.toJson())
                    put("items", buildJsonArray {
                        s.items.forEach { i ->
                            add(buildJsonObject {
                                put("itemIndex", i.itemIndex)
                                put("status", i.status.toJson())
                            })
                        }
                    })
                })
            }
        })
    }
}

/** 單一 snippet 的預覽內容。對應 TS 的 `SnippetPreviewResult`;null 欄位不輸出,和 JSON.stringify 略過 undefined 一致。 */
sealed class SnippetPreviewResult {
    abstract val itemIndex: Int

    data class Ok(override val itemIndex: Int, val content: String, val language: String, val source: String) :
        SnippetPreviewResult()

    data class Failed(
        override val itemIndex: Int,
        val message: String,
        val anchorContent: String? = null,
        val language: String? = null,
    ) : SnippetPreviewResult()

    fun toJson(): JsonObject = when (this) {
        is Ok -> buildJsonObject {
            put("itemIndex", itemIndex)
            put("ok", true)
            put("content", content)
            put("language", language)
            put("source", source)
        }
        is Failed -> buildJsonObject {
            put("itemIndex", itemIndex)
            put("ok", false)
            put("message", message)
            anchorContent?.let { put("anchorContent", it) }
            language?.let { put("language", it) }
        }
    }
}

/** 一條 TextMate scope 規則。對應 TS 的 `ThemeTokenColorRule`。 */
data class ThemeTokenColorRule(val scope: List<String>, val foreground: String?, val fontStyle: String?)

/** 送往 webview 的程式碼配色。對應 TS 的 `ResolvedEditorTheme`;`name` 每次都要不同(Shiki 對同名主題重載是 no-op)。 */
data class ResolvedEditorTheme(val name: String, val kind: String, val tokenColors: List<ThemeTokenColorRule>) {
    fun toJson(): JsonObject = buildJsonObject {
        put("name", name)
        put("kind", kind)
        put("tokenColors", buildJsonArray {
            tokenColors.forEach { rule ->
                add(buildJsonObject {
                    put("scope", JsonArray(rule.scope.map { JsonPrimitive(it) }))
                    put("settings", buildJsonObject {
                        rule.foreground?.let { put("foreground", it) }
                        rule.fontStyle?.let { put("fontStyle", it) }
                    })
                })
            }
        })
    }
}

/** `askAgent` 的實際結果,對應 TS 的 `AskAgentOutcome`;各值的意義見該型別的 JSDoc。 */
enum class AskAgentOutcome(val wire: String) {
    DELIVERED("delivered"),
    COMMAND_OPENED("commandOpened"),
    CLIPBOARD("clipboard"),
    FALLBACK("fallback"),
    FAILED("failed"),
}

/** `fallback` 的原因,對應 TS 的 `AskAgentFallbackReason`。 */
enum class AskAgentFallbackReason(val wire: String) {
    CHAT_UNAVAILABLE("chatUnavailable"),
    NO_TERMINAL("noTerminal"),
    PASTE_UNSAFE("pasteUnsafe"),
    COMMAND_NOT_FOUND("commandNotFound"),
    COMMAND_FAILED("commandFailed"),
}

/** 送出目標種類,對應 TS 的 `AskAgentTargetKind`。JetBrains 版不會送 `CHAT`(沒有內建 Chat)。 */
enum class AskAgentTargetKind(val wire: String) {
    CHAT("chat"),
    TERMINAL("terminal"),
    CLIPBOARD("clipboard"),
    COMMAND("command"),
}

/**
 * host → webview。`walk` 以原始 JSON 傳遞,不經 Kotlin 模型轉換,確保 webview 收到的
 * 內容和導讀檔逐字相同(和 VS Code 版直接轉送 parse 結果的行為一致)。
 */
sealed class HostToWebviewMessage {
    abstract fun toJson(): JsonObject

    data class WalkFileList(val files: List<WalkFileSummary>) : HostToWebviewMessage() {
        override fun toJson() = buildJsonObject {
            put("type", "walkFileList")
            put("files", JsonArray(files.map { it.toJson() }))
        }
    }

    data class WalkLoaded(
        val walk: JsonObject,
        val stepIndex: Int,
        val refDrifted: Boolean,
        val anchorReport: AnchorReport,
        val snippetPreviews: List<SnippetPreviewResult>,
        /** true 時送 `walkRestored`(webview 重建時的回灌),欄位與 `walkLoaded` 相同。 */
        val restored: Boolean = false,
    ) : HostToWebviewMessage() {
        override fun toJson() = buildJsonObject {
            put("type", if (restored) "walkRestored" else "walkLoaded")
            put("walk", walk)
            put("stepIndex", stepIndex)
            put("refDrifted", refDrifted)
            put("anchorReport", anchorReport.toJson())
            put("snippetPreviews", JsonArray(snippetPreviews.map { it.toJson() }))
        }
    }

    data class StepChanged(val stepIndex: Int, val snippetPreviews: List<SnippetPreviewResult>) :
        HostToWebviewMessage() {
        override fun toJson() = buildJsonObject {
            put("type", "stepChanged")
            put("stepIndex", stepIndex)
            put("snippetPreviews", JsonArray(snippetPreviews.map { it.toJson() }))
        }
    }

    data class LoadError(val message: String) : HostToWebviewMessage() {
        override fun toJson() = buildJsonObject {
            put("type", "loadError")
            put("message", message)
        }
    }

    data class StepJumpError(val message: String) : HostToWebviewMessage() {
        override fun toJson() = buildJsonObject {
            put("type", "stepJumpError")
            put("message", message)
        }
    }

    data class ThemeChanged(val theme: ResolvedEditorTheme?, val kind: String) : HostToWebviewMessage() {
        override fun toJson() = buildJsonObject {
            put("type", "themeChanged")
            put("theme", theme?.toJson() ?: JsonNull)
            put("kind", kind)
        }
    }

    /** `reason` 只在 `FALLBACK` 時帶;`name` 是外部文字(action 顯示名稱),webview 原樣顯示。 */
    data class AskAgentResult(
        val outcome: AskAgentOutcome,
        val reason: AskAgentFallbackReason? = null,
        val name: String? = null,
    ) : HostToWebviewMessage() {
        override fun toJson() = buildJsonObject {
            put("type", "askAgentResult")
            put("outcome", outcome.wire)
            reason?.let { put("reason", it.wire) }
            name?.let { put("name", it) }
        }
    }

    /** 目前的送出目標,webview 據此組按鈕文字;webviewReady 後與設定變更時送出。 */
    data class AskAgentTarget(val kind: AskAgentTargetKind, val name: String? = null) : HostToWebviewMessage() {
        override fun toJson() = buildJsonObject {
            put("type", "askAgentTarget")
            put("kind", kind.wire)
            name?.let { put("name", it) }
        }
    }
}

/** webview → host:讀者的意圖。對應 TS 的 `WebviewToHostMessage`。 */
sealed class WebviewToHostMessage {
    data object WebviewReady : WebviewToHostMessage()
    data class SelectWalkFile(val path: String) : WebviewToHostMessage()
    data object NextStep : WebviewToHostMessage()
    data object PrevStep : WebviewToHostMessage()
    data class JumpToStep(val stepIndex: Int) : WebviewToHostMessage()

    /** 未作答以 -1 表示。保留 Double:JS 端的比對是 `===`,`0.5` 不能被截成 `0` 而誤判答對。 */
    data class QuizSubmitted(val answers: List<Double>) : WebviewToHostMessage()
    data class OpenReference(val url: String) : WebviewToHostMessage()
    data class JumpToSnippet(val stepIndex: Int, val itemIndex: Int) : WebviewToHostMessage()
    data class ClearAttempt(val path: String) : WebviewToHostMessage()
    data object CopyRegenerateHint : WebviewToHostMessage()
    data class AskAgent(val destination: String, val selection: String?) : WebviewToHostMessage()
    data class ResumeWalk(val path: String) : WebviewToHostMessage()
    data object RevealCurrentStep : WebviewToHostMessage()
    data object BackToList : WebviewToHostMessage()
}

/**
 * 驗證並窄化來自 webview 的訊息,照抄 `parseWebviewToHostMessage` 的規則。
 *
 * @param raw JCEF bridge 收到的 JSON 字串
 * @return 不是 JSON、無法辨識或欄位型別不符時回傳 null,由呼叫端安靜忽略
 */
fun parseWebviewToHostMessage(raw: String): WebviewToHostMessage? {
    val data = try {
        Json.parseToJsonElement(raw)
    } catch (_: Exception) {
        return null
    }
    return parseWebviewToHostMessage(data)
}

/** 同上,輸入已是 JSON tree。 */
fun parseWebviewToHostMessage(data: JsonElement): WebviewToHostMessage? {
    // JS 的陣列也是 object,但讀不到 type,結果同樣是 null
    val d = data as? JsonObject ?: return null
    fun str(key: String) = d[key].jsStringOrNull()
    // 索引只接受整數。TS 版只檢查 typeof number,收到 1.5 會讀到不存在的步驟;
    // Kotlin 端不照抄這個缺口,非整數直接丟棄(webview 本來就不會送出小數索引)
    fun index(key: String): Int? = if (d[key].isJsInteger()) d[key].jsNumberOrNull()?.toInt() else null

    return when (d["type"].jsStringOrNull()) {
        "webviewReady" -> WebviewToHostMessage.WebviewReady
        "selectWalkFile" -> str("path")?.let { WebviewToHostMessage.SelectWalkFile(it) }
        "nextStep" -> WebviewToHostMessage.NextStep
        "prevStep" -> WebviewToHostMessage.PrevStep
        "jumpToStep" -> index("stepIndex")?.let { WebviewToHostMessage.JumpToStep(it) }
        "quizSubmitted" -> {
            val answers = d["answers"] as? JsonArray ?: return null
            if (!answers.all { it.isJsNumber() }) return null
            WebviewToHostMessage.QuizSubmitted(answers.map { it.jsNumberOrNull()!! })
        }
        "openReference" -> str("url")?.let { WebviewToHostMessage.OpenReference(it) }
        "jumpToSnippet" -> {
            val stepIndex = index("stepIndex") ?: return null
            val itemIndex = index("itemIndex") ?: return null
            WebviewToHostMessage.JumpToSnippet(stepIndex, itemIndex)
        }
        "clearAttempt" -> str("path")?.let { WebviewToHostMessage.ClearAttempt(it) }
        "copyRegenerateHint" -> WebviewToHostMessage.CopyRegenerateHint
        "askAgent" -> {
            val destination = str("destination")
            if (destination != "target" && destination != "clipboard") return null
            val selection = d["selection"]
            if (selection != null && !selection.isJsString()) return null
            WebviewToHostMessage.AskAgent(destination, selection.jsStringOrNull())
        }
        "resumeWalk" -> str("path")?.let { WebviewToHostMessage.ResumeWalk(it) }
        "revealCurrentStep" -> WebviewToHostMessage.RevealCurrentStep
        "backToList" -> WebviewToHostMessage.BackToList
        else -> null
    }
}
