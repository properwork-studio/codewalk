/**
 * Tools → CodeWalk 設定頁:選「問 AI」的送出目標(ask-agent-targets design.md 決策 3)。
 *
 * 選項依序為剪貼簿、終端機、預設 AI 工具(只列目前 IDE 裡存在的 action)、自訂 action ID。
 * 讀者已選定的預設工具即使後來被移除仍保留顯示,避免設定被默默改掉;交付時再回報找不到。
 */
package com.properworkstudio.codewalk.settings

import com.intellij.openapi.options.Configurable
import com.intellij.openapi.ui.ComboBox
import com.intellij.ui.SimpleListCellRenderer
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.FormBuilder
import com.intellij.util.ui.UIUtil
import com.properworkstudio.codewalk.CodeWalkBundle
import com.properworkstudio.codewalk.askagent.ASK_AGENT_PRESET_ACTION_IDS
import com.properworkstudio.codewalk.askagent.actionDisplayName
import javax.swing.JComponent
import javax.swing.JList
import javax.swing.JPanel

/** 設定頁下拉選單的一個選項。 */
sealed class TargetOption {
    data object Clipboard : TargetOption()
    data object Terminal : TargetOption()

    /** `name` 為 null 代表這個 action 在目前 IDE 裡已不存在。 */
    data class Preset(val actionId: String, val name: String?) : TargetOption()
    data object CustomAction : TargetOption()
}

/**
 * 組出下拉選單的選項。預設 AI 工具只列出 [actionName] 查得到的;讀者目前存的那一個
 * 例外,查不到也保留。
 */
fun buildTargetOptions(
    presetIds: List<String>,
    saved: CodeWalkSettings.SettingsState,
    actionName: (String) -> String?,
): List<TargetOption> {
    val savedActionId = if (saved.target == AskAgentTargetSetting.ACTION) saved.actionId else null
    val presets = presetIds.mapNotNull { id ->
        val name = actionName(id)
        if (name != null || id == savedActionId) TargetOption.Preset(id, name) else null
    }
    return listOf(TargetOption.Clipboard, TargetOption.Terminal) + presets + TargetOption.CustomAction
}

/** 已存的設定對應到哪個選項;action ID 不在預設清單裡的算自訂。 */
fun selectedTargetOption(options: List<TargetOption>, saved: CodeWalkSettings.SettingsState): TargetOption =
    when (saved.target) {
        AskAgentTargetSetting.TERMINAL -> TargetOption.Terminal
        AskAgentTargetSetting.ACTION ->
            options.firstOrNull { it is TargetOption.Preset && it.actionId == saved.actionId } ?: TargetOption.CustomAction
        else -> TargetOption.Clipboard
    }

/** 選項加上自訂欄位的文字,轉成要存的設定。 */
fun targetOptionToState(option: TargetOption, customActionId: String): CodeWalkSettings.SettingsState = when (option) {
    TargetOption.Clipboard -> CodeWalkSettings.SettingsState(AskAgentTargetSetting.CLIPBOARD)
    TargetOption.Terminal -> CodeWalkSettings.SettingsState(AskAgentTargetSetting.TERMINAL)
    is TargetOption.Preset -> CodeWalkSettings.SettingsState(AskAgentTargetSetting.ACTION, option.actionId)
    TargetOption.CustomAction -> CodeWalkSettings.SettingsState(AskAgentTargetSetting.ACTION, customActionId.trim())
}

/** Tools → CodeWalk。由 `plugin.xml` 的 `applicationConfigurable` 註冊。 */
class CodeWalkConfigurable : Configurable {
    private var options: List<TargetOption> = emptyList()
    private val targetBox = ComboBox<TargetOption>()
    private val actionIdLabel = JBLabel(CodeWalkBundle.message("settings.askAgent.actionId"))
    private val actionIdField = JBTextField()

    override fun getDisplayName(): String = CodeWalkBundle.message("settings.displayName")

    override fun createComponent(): JComponent {
        // 用子類別而非 SimpleListCellRenderer.create:後者在新版平台標為即將移除
        targetBox.renderer = object : SimpleListCellRenderer<TargetOption>() {
            override fun customize(
                list: JList<out TargetOption>,
                value: TargetOption?,
                index: Int,
                selected: Boolean,
                hasFocus: Boolean,
            ) {
                text = value?.let(::optionLabel).orEmpty()
            }
        }
        targetBox.addActionListener { updateActionIdVisibility() }
        val comment = JBLabel(CodeWalkBundle.message("settings.askAgent.comment")).apply {
            componentStyle = UIUtil.ComponentStyle.SMALL
            fontColor = UIUtil.FontColor.BRIGHTER
        }
        return FormBuilder.createFormBuilder()
            .addLabeledComponent(CodeWalkBundle.message("settings.askAgent.target"), targetBox)
            .addLabeledComponent(actionIdLabel, actionIdField)
            .addComponentToRightColumn(comment)
            .addComponentFillVertically(JPanel(), 0)
            .panel
    }

    override fun isModified(): Boolean {
        val current = CodeWalkSettings.getInstance().state
        // 從未設定過的讀者打開設定頁就按 OK,也算明確選了剪貼簿,之後不再提示(design.md 決策 8)
        return current.target == null || editedState() != current
    }

    override fun apply() {
        val edited = editedState()
        CodeWalkSettings.getInstance().update(edited.target!!, edited.actionId)
    }

    override fun reset() {
        val saved = CodeWalkSettings.getInstance().state
        options = buildTargetOptions(ASK_AGENT_PRESET_ACTION_IDS, saved, ::actionDisplayName)
        targetBox.removeAllItems()
        options.forEach(targetBox::addItem)
        targetBox.selectedItem = selectedTargetOption(options, saved)
        actionIdField.text = if (saved.target == AskAgentTargetSetting.ACTION) saved.actionId.orEmpty() else ""
        updateActionIdVisibility()
    }

    private fun editedState(): CodeWalkSettings.SettingsState =
        targetOptionToState(targetBox.selectedItem as? TargetOption ?: TargetOption.Clipboard, actionIdField.text)

    private fun updateActionIdVisibility() {
        val custom = targetBox.selectedItem == TargetOption.CustomAction
        actionIdLabel.isVisible = custom
        actionIdField.isVisible = custom
    }

    private fun optionLabel(option: TargetOption): String = when (option) {
        TargetOption.Clipboard -> CodeWalkBundle.message("settings.askAgent.clipboard")
        TargetOption.Terminal -> CodeWalkBundle.message("settings.askAgent.terminal")
        is TargetOption.Preset -> option.name
            ?: "${option.actionId} ${CodeWalkBundle.message("settings.askAgent.actionMissing")}"
        TargetOption.CustomAction -> CodeWalkBundle.message("settings.askAgent.customAction")
    }
}
