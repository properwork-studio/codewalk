/**
 * 設定頁「預設 AI 工具」的 action ID 清單(ask-agent-targets design.md 決策 3、Spike S4)。
 *
 * ID 取自各外掛 Marketplace 版本的 plugin.xml(S4 結果)。設定頁只列出目前 IDE 裡存在的 action,
 * 沒裝的外掛不會出現。顯示名稱一律取 action 自己的 `templatePresentation.text`,這裡不另外寫死,
 * 外掛改名時按鈕文字跟著變。
 */
package com.properworkstudio.codewalk.askagent

/** AI 工具「開啟對話」的 action ID,依設定頁顯示順序排列。 */
val ASK_AGENT_PRESET_ACTION_IDS: List<String> = listOf(
    // JetBrains AI Assistant:Tools 選單的 show-or-focus,不會把已開的視窗收起來
    "AIAssistant.ToolWindow.ShowOrFocus",
    // Junie:外掛覆寫了平台替 ElectroJunToolWindow 產生的 Activate action
    "ActivateElectroJunToolWindowToolWindow",
    // GitHub Copilot:用平台的 Activate action;外掛自己的 copilot.chat.show 是切換,已開時會關掉
    "ActivateGitHubCopilotChatToolWindow",
    // Claude Code:外掛沒有對話視窗,這個 action 在內建終端機啟動 claude
    "com.anthropic.code.plugin.actions.OpenClaudeInTerminalAction",
)
