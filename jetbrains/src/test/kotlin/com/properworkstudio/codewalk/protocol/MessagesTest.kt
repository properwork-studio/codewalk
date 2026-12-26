/** `Messages.kt` 的解析與序列化測試:解析規則照抄 `parseWebviewToHostMessage`,欄位名須和 TS 型別一致。 */
package com.properworkstudio.codewalk.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class MessagesTest {
    private fun parse(json: String) = parseWebviewToHostMessage(json)

    @Test
    fun `parses one valid message of each of the 14 webview types`() {
        assertEquals(WebviewToHostMessage.WebviewReady, parse("""{"type":"webviewReady"}"""))
        assertEquals(WebviewToHostMessage.SelectWalkFile("/a.json"), parse("""{"type":"selectWalkFile","path":"/a.json"}"""))
        assertEquals(WebviewToHostMessage.NextStep, parse("""{"type":"nextStep"}"""))
        assertEquals(WebviewToHostMessage.PrevStep, parse("""{"type":"prevStep"}"""))
        assertEquals(WebviewToHostMessage.JumpToStep(3), parse("""{"type":"jumpToStep","stepIndex":3}"""))
        assertEquals(WebviewToHostMessage.JumpToStep(3), parse("""{"type":"jumpToStep","stepIndex":3.0}"""))
        assertEquals(
            WebviewToHostMessage.QuizSubmitted(listOf(0.0, -1.0, 2.0)),
            parse("""{"type":"quizSubmitted","answers":[0,-1,2]}"""),
        )
        assertEquals(
            WebviewToHostMessage.OpenReference("https://x.dev"),
            parse("""{"type":"openReference","url":"https://x.dev"}"""),
        )
        assertEquals(
            WebviewToHostMessage.JumpToSnippet(1, 2),
            parse("""{"type":"jumpToSnippet","stepIndex":1,"itemIndex":2}"""),
        )
        assertEquals(WebviewToHostMessage.ClearAttempt("/a.json"), parse("""{"type":"clearAttempt","path":"/a.json"}"""))
        assertEquals(WebviewToHostMessage.CopyRegenerateHint, parse("""{"type":"copyRegenerateHint"}"""))
        assertEquals(
            WebviewToHostMessage.AskAgent("target", "foo"),
            parse("""{"type":"askAgent","destination":"target","selection":"foo"}"""),
        )
        assertEquals(WebviewToHostMessage.AskAgent("clipboard", null), parse("""{"type":"askAgent","destination":"clipboard"}"""))
        assertEquals(WebviewToHostMessage.ResumeWalk("/a.json"), parse("""{"type":"resumeWalk","path":"/a.json"}"""))
        assertEquals(WebviewToHostMessage.RevealCurrentStep, parse("""{"type":"revealCurrentStep"}"""))
        assertEquals(WebviewToHostMessage.BackToList, parse("""{"type":"backToList"}"""))
    }

    @Test
    fun `rejects fields with the wrong type`() {
        assertNull(parse("""{"type":"selectWalkFile","path":1}"""))
        assertNull(parse("""{"type":"jumpToStep","stepIndex":"3"}"""))
        assertNull(parse("""{"type":"jumpToStep","stepIndex":1.5}"""))
        assertNull(parse("""{"type":"jumpToSnippet","stepIndex":1,"itemIndex":0.5}"""))
        assertNull(parse("""{"type":"quizSubmitted","answers":[0,"1"]}"""))
        assertNull(parse("""{"type":"quizSubmitted","answers":"0,1"}"""))
        assertNull(parse("""{"type":"openReference"}"""))
        assertNull(parse("""{"type":"jumpToSnippet","stepIndex":1}"""))
        assertNull(parse("""{"type":"clearAttempt","path":null}"""))
        assertNull(parse("""{"type":"askAgent","destination":"terminal"}"""))
        assertNull(parse("""{"type":"askAgent","destination":"chat"}"""))
        assertNull(parse("""{"type":"askAgent","destination":"target","selection":null}"""))
        assertNull(parse("""{"type":"resumeWalk","path":true}"""))
    }

    @Test
    fun `rejects unknown types and non-object payloads`() {
        assertNull(parse("""{"type":"selfCheck"}"""))
        assertNull(parse("""{"kind":"nextStep"}"""))
        assertNull(parse("""["nextStep"]"""))
        assertNull(parse("null"))
        assertNull(parse("not json"))
    }

    private fun json(message: HostToWebviewMessage): JsonObject = Json.parseToJsonElement(message.toJson().toString()) as JsonObject

    @Test
    fun `serializes host messages with the TS field names`() {
        val report = AnchorReport(
            anyAnchored = true,
            anyStale = true,
            staleCount = 1,
            steps = listOf(AnchorStepReport(AnchorStatus.Stale(StaleReason.NOT_FOUND), listOf(AnchorItemStatus(2, AnchorStatus.Shifted(4, 6))))),
        )
        val walk = buildJsonObject { put("title", "t") }
        assertEquals(
            Json.parseToJsonElement(
                """{"type":"walkLoaded","walk":{"title":"t"},"stepIndex":0,"refDrifted":false,
                "anchorReport":{"anyAnchored":true,"anyStale":true,"staleCount":1,"steps":[{"step":{"kind":"stale","reason":"notFound"},
                "items":[{"itemIndex":2,"status":{"kind":"shifted","startLine":4,"endLine":6}}]}]},
                "snippetPreviews":[{"itemIndex":2,"ok":true,"content":"x","language":"java","source":"current"},
                {"itemIndex":3,"ok":false,"message":"m"}]}""",
            ),
            json(
                HostToWebviewMessage.WalkLoaded(
                    walk,
                    0,
                    false,
                    report,
                    listOf(SnippetPreviewResult.Ok(2, "x", "java", "current"), SnippetPreviewResult.Failed(3, "m")),
                ),
            ),
        )
        assertEquals("walkRestored", json(HostToWebviewMessage.WalkLoaded(walk, 0, false, report, emptyList(), restored = true))["type"].toString().trim('"'))
        assertEquals(
            Json.parseToJsonElement("""{"type":"walkFileList","files":[{"path":"/a","relativePath":"a","title":"A","lastAttempt":{"at":5,"score":1,"total":2,"passed":false}},{"path":"/b","relativePath":"b","title":"B"},{"path":"/c","relativePath":"c","title":"C","progress":{"stepIndex":3}}]}"""),
            json(
                HostToWebviewMessage.WalkFileList(
                    listOf(
                        WalkFileSummary("/a", "a", "A", AttemptSummary(5, 1, 2, false)),
                        WalkFileSummary("/b", "b", "B"),
                        WalkFileSummary("/c", "c", "C", progress = WalkProgressSummary(3)),
                    ),
                ),
            ),
        )
        assertEquals(
            Json.parseToJsonElement("""{"type":"stepChanged","stepIndex":2,"snippetPreviews":[{"itemIndex":0,"ok":false,"message":"m","anchorContent":"a","language":"go"}]}"""),
            json(HostToWebviewMessage.StepChanged(2, listOf(SnippetPreviewResult.Failed(0, "m", "a", "go")))),
        )
        assertEquals(Json.parseToJsonElement("""{"type":"loadError","message":"bad"}"""), json(HostToWebviewMessage.LoadError("bad")))
        assertEquals(Json.parseToJsonElement("""{"type":"stepJumpError","message":"bad"}"""), json(HostToWebviewMessage.StepJumpError("bad")))
        assertEquals(
            Json.parseToJsonElement("""{"type":"themeChanged","theme":{"name":"n","kind":"dark","tokenColors":[{"scope":["keyword"],"settings":{"foreground":"#ff0000","fontStyle":"bold"}}]},"kind":"dark"}"""),
            json(HostToWebviewMessage.ThemeChanged(ResolvedEditorTheme("n", "dark", listOf(ThemeTokenColorRule(listOf("keyword"), "#ff0000", "bold"))), "dark")),
        )
        assertEquals(Json.parseToJsonElement("""{"type":"themeChanged","theme":null,"kind":"light"}"""), json(HostToWebviewMessage.ThemeChanged(null, "light")))
        assertEquals(
            Json.parseToJsonElement("""{"type":"askAgentResult","outcome":"clipboard"}"""),
            json(HostToWebviewMessage.AskAgentResult(AskAgentOutcome.CLIPBOARD)),
        )
        assertEquals(
            Json.parseToJsonElement("""{"type":"askAgentResult","outcome":"fallback","reason":"commandNotFound","name":"Junie"}"""),
            json(HostToWebviewMessage.AskAgentResult(AskAgentOutcome.FALLBACK, AskAgentFallbackReason.COMMAND_NOT_FOUND, "Junie")),
        )
        assertEquals(
            Json.parseToJsonElement("""{"type":"askAgentResult","outcome":"commandOpened","name":"Junie"}"""),
            json(HostToWebviewMessage.AskAgentResult(AskAgentOutcome.COMMAND_OPENED, name = "Junie")),
        )
        assertEquals(
            Json.parseToJsonElement("""{"type":"askAgentTarget","kind":"clipboard"}"""),
            json(HostToWebviewMessage.AskAgentTarget(AskAgentTargetKind.CLIPBOARD)),
        )
        assertEquals(
            Json.parseToJsonElement("""{"type":"askAgentTarget","kind":"command","name":"Junie"}"""),
            json(HostToWebviewMessage.AskAgentTarget(AskAgentTargetKind.COMMAND, "Junie")),
        )
    }
}
