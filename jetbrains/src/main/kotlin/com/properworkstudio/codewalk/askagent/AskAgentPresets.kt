/**
 * 設定頁「預設 AI 工具」的 action ID 清單(ask-agent-targets design.md 決策 3、Spike S4)。
 *
 * 只收錄在 IDE 裡逐一以 Find Action 觸發、確認會打開對話輸入區的 action;驗證不過的工具
 * 不列。顯示名稱一律取 action 自己的 `templatePresentation.text`,這裡不另外寫死,外掛改名時
 * 按鈕文字跟著變。
 */
package com.properworkstudio.codewalk.askagent

/** 已驗證的 AI 工具 action ID,依設定頁顯示順序排列。S4 完成前為空,設定頁只有剪貼簿、終端機與自訂 action。 */
val ASK_AGENT_PRESET_ACTION_IDS: List<String> = emptyList()
