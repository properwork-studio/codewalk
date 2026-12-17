/**
 * 送進終端機的實作,依 ask-agent-targets design.md 決策 4 與 Spike S2、S3 的結論分兩條路:
 *
 * - **classic terminal(JediTerm)**:讀得到 bracketed paste 模式。開啟時交給 widget 自己的
 *   Paste,由它包控制序列,多行整段停在輸入區;關閉時不寫入,回報 `pasteUnsafe`。
 * - **其餘分頁(2025.x 的 reworked terminal 等)**:讀不到模式,換行收成空白後以單行寫入
 *   `TtyConnector`。reworked terminal 的模式只能靠反射讀 internal 欄位,不採用(S3)。
 *
 * 這個檔案引用 Terminal plugin 的類別,只由 `codewalk-terminal.xml`(選用依賴)註冊;
 * Terminal plugin 停用時不會被載入。
 */
package com.properworkstudio.codewalk.askagent

import com.intellij.openapi.ide.CopyPasteManager
import com.intellij.openapi.project.Project
import com.intellij.terminal.JBTerminalWidget
import com.jediterm.terminal.TerminalMode
import com.jediterm.terminal.TtyConnector
import com.jediterm.terminal.model.JediTerminal
import com.jediterm.terminal.ui.TerminalAction
import com.properworkstudio.codewalk.sanitizeForTerminal
import com.properworkstudio.codewalk.toSingleLine
import org.jetbrains.plugins.terminal.TerminalToolWindowManager
import java.awt.datatransfer.StringSelection

/** [TerminalDelivery] 的實作;不開新分頁、不啟動任何程式(ask-agent「送往終端機只在可安全貼上時寫入」)。 */
class IdeTerminalDelivery : TerminalDelivery {
    override fun deliver(project: Project, prompt: String): TerminalDeliveryResult {
        val manager = TerminalToolWindowManager.getInstance(project)
        val toolWindow = manager.toolWindow ?: return TerminalDeliveryResult.NO_TERMINAL
        val content = toolWindow.contentManager.selectedContent ?: return TerminalDeliveryResult.NO_TERMINAL
        // getWidgetByContent 只認得 classic terminal 的 JBTerminalWidget,其餘分頁回傳 null
        val classic = TerminalToolWindowManager.getWidgetByContent(content)
        val result = if (classic != null) {
            deliverClassic(classic, prompt)
        } else {
            writeSingleLine(TerminalToolWindowManager.findWidgetByContent(content)?.ttyConnector, prompt)
        }
        if (result == TerminalDeliveryResult.DELIVERED) toolWindow.activate(null)
        return result
    }

    private fun deliverClassic(widget: JBTerminalWidget, prompt: String): TerminalDeliveryResult {
        // isModelEnabled 只在 JediTerminal 上,Terminal 介面沒有;Paste 找不到時同樣無從走多行
        val terminal = widget.terminal as? JediTerminal
        val paste = findPasteAction(widget)
        if (terminal == null || paste == null) return writeSingleLine(widget.ttyConnector, prompt)
        if (!terminal.isModelEnabled(TerminalMode.BracketedPasteMode)) return TerminalDeliveryResult.PASTE_UNSAFE
        // Paste 只讀剪貼簿,所以會覆寫讀者原本的剪貼簿(S2;和 action 目標的代價相同)
        CopyPasteManager.getInstance().setContents(StringSelection(sanitizeForTerminal(prompt)))
        paste.actionPerformed(null)
        return TerminalDeliveryResult.DELIVERED
    }

    /** 以設定提供的 Paste 名稱比對 widget 的動作,不靠 mnemonic(S2:mnemonic 只是巧合唯一)。 */
    private fun findPasteAction(widget: JBTerminalWidget): TerminalAction? {
        val pasteName = widget.settingsProvider.pasteActionPresentation.name
        return widget.terminalPanel.actions.firstOrNull { it.name == pasteName }
    }

    private fun writeSingleLine(connector: TtyConnector?, prompt: String): TerminalDeliveryResult {
        if (connector == null || !connector.isConnected) return TerminalDeliveryResult.NO_TERMINAL
        connector.write(toSingleLine(prompt))
        return TerminalDeliveryResult.DELIVERED
    }
}
