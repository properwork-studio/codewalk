/** 送出目標設定的序列化與設定頁選項。 */
package com.properworkstudio.codewalk.settings

import com.intellij.util.xmlb.XmlSerializer
import com.properworkstudio.codewalk.settings.CodeWalkSettings.SettingsState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class CodeWalkSettingsTest {
    @Test
    fun `state survives a serialization round trip`() {
        val state = SettingsState("action", "AI.Open")
        assertEquals(state, XmlSerializer.deserialize(XmlSerializer.serialize(state), SettingsState::class.java))
    }

    @Test
    fun `never-set state round-trips as never set`() {
        val restored = XmlSerializer.deserialize(XmlSerializer.serialize(SettingsState()), SettingsState::class.java)
        assertEquals(null, restored.target)
    }
}

class TargetOptionsTest {
    private val names = mapOf("AI.A" to "Tool A")
    private fun options(saved: SettingsState) = buildTargetOptions(listOf("AI.A", "AI.B"), saved) { names[it] }

    @Test
    fun `lists only presets that exist in this IDE`() {
        assertEquals(
            listOf(TargetOption.Clipboard, TargetOption.Terminal, TargetOption.Preset("AI.A", "Tool A"), TargetOption.CustomAction),
            options(SettingsState()),
        )
    }

    @Test
    fun `keeps the chosen preset even after it disappears`() {
        val saved = SettingsState("action", "AI.B")
        val options = options(saved)
        assertEquals(TargetOption.Preset("AI.B", null), options[3])
        assertEquals(TargetOption.Preset("AI.B", null), selectedTargetOption(options, saved))
    }

    @Test
    fun `selects the option matching the saved target`() {
        assertEquals(TargetOption.Clipboard, selectedTargetOption(options(SettingsState()), SettingsState()))
        val terminal = SettingsState("terminal")
        assertEquals(TargetOption.Terminal, selectedTargetOption(options(terminal), terminal))
        val custom = SettingsState("action", "My.Action")
        assertEquals(TargetOption.CustomAction, selectedTargetOption(options(custom), custom))
    }

    @Test
    fun `turns the chosen option into the saved state`() {
        assertEquals(SettingsState("clipboard"), targetOptionToState(TargetOption.Clipboard, "ignored"))
        assertEquals(SettingsState("terminal"), targetOptionToState(TargetOption.Terminal, ""))
        assertEquals(SettingsState("action", "AI.A"), targetOptionToState(TargetOption.Preset("AI.A", "Tool A"), ""))
        assertEquals(SettingsState("action", "My.Action"), targetOptionToState(TargetOption.CustomAction, " My.Action "))
    }
}
