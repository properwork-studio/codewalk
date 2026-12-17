/** 送出目標的解析、交付分派與未設定提示,對應 VS Code 版的 `src/askAgentTarget.test.ts`。 */
package com.properworkstudio.codewalk.askagent

import com.properworkstudio.codewalk.protocol.AskAgentFallbackReason
import com.properworkstudio.codewalk.protocol.AskAgentOutcome
import com.properworkstudio.codewalk.protocol.AskAgentTargetKind
import com.properworkstudio.codewalk.protocol.HostToWebviewMessage
import com.properworkstudio.codewalk.settings.CodeWalkSettings.SettingsState
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val PROMPT = "line 1\nline 2"

/** 記錄呼叫順序的假 host;各操作的結果由建構參數決定。 */
private class FakeHost(
    val clipboardFails: Boolean = false,
    val terminal: () -> TerminalDeliveryResult = { TerminalDeliveryResult.DELIVERED },
    val existingActions: Set<String> = setOf("AI.Open"),
    val invoke: () -> Boolean = { true },
) : AskAgentHost {
    val calls = mutableListOf<String>()

    override suspend fun writeClipboard(text: String) {
        calls += "clipboard:$text"
        if (clipboardFails) error("clipboard unavailable")
    }

    override suspend fun sendToTerminal(prompt: String): TerminalDeliveryResult {
        calls += "terminal"
        return terminal()
    }

    override fun actionExists(id: String) = id in existingActions

    override suspend fun invokeAction(id: String): Boolean {
        calls += "invoke:$id"
        return invoke()
    }
}

private fun deliver(target: ResolvedAskAgentTarget, host: FakeHost, destination: String = "target") =
    runBlocking { deliverAskAgent(destination, target, PROMPT, host) }

private fun expected(outcome: AskAgentOutcome, reason: AskAgentFallbackReason? = null, name: String? = null) =
    HostToWebviewMessage.AskAgentResult(outcome, reason, name)

class ResolveAskAgentTargetTest {
    private val names = mapOf("AI.Open" to "Open AI Chat")
    private fun resolve(state: SettingsState) = resolveAskAgentTarget(state) { names[it] }

    @Test
    fun `never-set target counts as clipboard`() {
        assertEquals(ResolvedAskAgentTarget.Clipboard, resolve(SettingsState()))
    }

    @Test
    fun `unknown target value counts as clipboard`() {
        assertEquals(ResolvedAskAgentTarget.Clipboard, resolve(SettingsState("chat")))
    }

    @Test
    fun `terminal target`() {
        assertEquals(ResolvedAskAgentTarget.Terminal, resolve(SettingsState("terminal")))
    }

    @Test
    fun `action target takes the action display name`() {
        assertEquals(ResolvedAskAgentTarget.Action("AI.Open", "Open AI Chat"), resolve(SettingsState("action", " AI.Open ")))
    }

    @Test
    fun `action target stays an action when the id is missing or unknown`() {
        assertEquals(ResolvedAskAgentTarget.Action("", null), resolve(SettingsState("action", null)))
        assertEquals(ResolvedAskAgentTarget.Action("Gone", null), resolve(SettingsState("action", "Gone")))
    }

    @Test
    fun `target message carries the name only for named actions`() {
        assertEquals(
            HostToWebviewMessage.AskAgentTarget(AskAgentTargetKind.CLIPBOARD),
            askAgentTargetMessage(ResolvedAskAgentTarget.Clipboard),
        )
        assertEquals(
            HostToWebviewMessage.AskAgentTarget(AskAgentTargetKind.TERMINAL),
            askAgentTargetMessage(ResolvedAskAgentTarget.Terminal),
        )
        assertEquals(
            HostToWebviewMessage.AskAgentTarget(AskAgentTargetKind.COMMAND, "Open AI Chat"),
            askAgentTargetMessage(ResolvedAskAgentTarget.Action("AI.Open", "Open AI Chat")),
        )
        assertEquals(
            HostToWebviewMessage.AskAgentTarget(AskAgentTargetKind.COMMAND),
            askAgentTargetMessage(ResolvedAskAgentTarget.Action("Gone", null)),
        )
    }
}

class DeliverAskAgentTest {
    @Test
    fun `copy-prompt exit always copies, whatever the target`() {
        val host = FakeHost()
        assertEquals(expected(AskAgentOutcome.CLIPBOARD), deliver(ResolvedAskAgentTarget.Terminal, host, "clipboard"))
        assertEquals(listOf("clipboard:$PROMPT"), host.calls)
    }

    @Test
    fun `clipboard target reports clipboard, not a fallback`() {
        assertEquals(expected(AskAgentOutcome.CLIPBOARD), deliver(ResolvedAskAgentTarget.Clipboard, FakeHost()))
    }

    @Test
    fun `clipboard failure reports failed`() {
        assertEquals(
            expected(AskAgentOutcome.FAILED),
            deliver(ResolvedAskAgentTarget.Clipboard, FakeHost(clipboardFails = true)),
        )
    }

    @Test
    fun `terminal delivered does not touch the clipboard`() {
        val host = FakeHost()
        assertEquals(expected(AskAgentOutcome.DELIVERED), deliver(ResolvedAskAgentTarget.Terminal, host))
        assertEquals(listOf("terminal"), host.calls)
    }

    @Test
    fun `no terminal falls back to the clipboard`() {
        val host = FakeHost(terminal = { TerminalDeliveryResult.NO_TERMINAL })
        assertEquals(
            expected(AskAgentOutcome.FALLBACK, AskAgentFallbackReason.NO_TERMINAL),
            deliver(ResolvedAskAgentTarget.Terminal, host),
        )
        assertEquals(listOf("terminal", "clipboard:$PROMPT"), host.calls)
    }

    @Test
    fun `terminal that cannot paste safely falls back to the clipboard`() {
        val host = FakeHost(terminal = { TerminalDeliveryResult.PASTE_UNSAFE })
        assertEquals(
            expected(AskAgentOutcome.FALLBACK, AskAgentFallbackReason.PASTE_UNSAFE),
            deliver(ResolvedAskAgentTarget.Terminal, host),
        )
        assertEquals(listOf("terminal", "clipboard:$PROMPT"), host.calls)
    }

    @Test
    fun `terminal that throws counts as no terminal`() {
        val host = FakeHost(terminal = { error("connector closed") })
        assertEquals(
            expected(AskAgentOutcome.FALLBACK, AskAgentFallbackReason.NO_TERMINAL),
            deliver(ResolvedAskAgentTarget.Terminal, host),
        )
    }

    @Test
    fun `action is not invoked when the clipboard fails`() {
        val host = FakeHost(clipboardFails = true)
        assertEquals(expected(AskAgentOutcome.FAILED), deliver(ResolvedAskAgentTarget.Action("AI.Open", "AI"), host))
        assertFalse(host.calls.any { it.startsWith("invoke") })
    }

    @Test
    fun `missing action falls back after copying`() {
        val host = FakeHost()
        assertEquals(
            expected(AskAgentOutcome.FALLBACK, AskAgentFallbackReason.COMMAND_NOT_FOUND),
            deliver(ResolvedAskAgentTarget.Action("Gone", null), host),
        )
        assertEquals(listOf("clipboard:$PROMPT"), host.calls)
    }

    @Test
    fun `blank action id is reported as not found`() {
        assertEquals(
            expected(AskAgentOutcome.FALLBACK, AskAgentFallbackReason.COMMAND_NOT_FOUND),
            deliver(ResolvedAskAgentTarget.Action("", null), FakeHost()),
        )
    }

    @Test
    fun `disabled or throwing action reports command failed`() {
        val target = ResolvedAskAgentTarget.Action("AI.Open", "AI")
        val failed = expected(AskAgentOutcome.FALLBACK, AskAgentFallbackReason.COMMAND_FAILED, "AI")
        assertEquals(failed, deliver(target, FakeHost(invoke = { false })))
        assertEquals(failed, deliver(target, FakeHost(invoke = { error("boom") })))
    }

    @Test
    fun `invoked action reports command opened with its name, after copying`() {
        val host = FakeHost()
        assertEquals(
            expected(AskAgentOutcome.COMMAND_OPENED, name = "AI"),
            deliver(ResolvedAskAgentTarget.Action("AI.Open", "AI"), host),
        )
        assertEquals(listOf("clipboard:$PROMPT", "invoke:AI.Open"), host.calls)
    }
}

class AskAgentNudgeTest {
    @Test
    fun `nudges on the first trigger when the target was never set`() {
        assertTrue(AskAgentNudge().claim(null))
    }

    @Test
    fun `nudges only once per IDE session`() {
        val nudge = AskAgentNudge()
        assertTrue(nudge.claim(null))
        assertFalse(nudge.claim(null))
    }

    @Test
    fun `never nudges once a target was chosen, clipboard included`() {
        val nudge = AskAgentNudge()
        assertFalse(nudge.claim("clipboard"))
        assertFalse(nudge.claim("terminal"))
    }
}
