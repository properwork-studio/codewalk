# agent-bridge

**狀態**:開發中|**負責介面**:走讀畫面的「問 AI」入口、URI handler(`vscode://properworkstudio.codewalk-reader/open`;JetBrains 版入口見 [jetbrains-plugin](./jetbrains-plugin.md))、本機 MCP server(`src/mcpServer.ts`;JetBrains 版 `jetbrains/…/mcp/`)

## 用途

把 CodeWalk 從「讀者讀給自己看」的孤島,接成 agent 與讀者共享閱讀脈絡的雙向管道。讀者卡住時一鍵把目前步驟的脈絡交給自己的 AI 助手;agent 產完導讀後能自己開面板,也能主動查詢讀者讀到哪裡。

## 功能清單

- 走讀畫面常駐「問 AI」入口,兩個等價出口:送到讀者設定的送出目標、複製提問到剪貼簿,內容完全相同;按鈕文字標示目前目標 → [spec](../../openspec/specs/ask-agent/spec.md)
- 送出目標可設定:VS Code 為 Chat(預設)、終端機或指定命令(`codewalk.askAgent.target`);JetBrains 版為剪貼簿(預設)、終端機、預設 AI 工具或自訂 action(設定頁見 [jetbrains-plugin](./jetbrains-plugin.md))→ [spec](../../openspec/specs/ask-agent/spec.md)
- 送往終端機只在可安全貼上時寫入(不送 Enter),內容先清掉控制字元,防導讀夾帶終端機控制序列 → [spec](../../openspec/specs/ask-agent/spec.md)
- 送往 IDE 命令/action 時先複製提問再開啟,讀者自行貼上 → [spec](../../openspec/specs/ask-agent/spec.md)
- 提問以指標指向導讀(導讀路徑、步驟索引與標題、檔案與行號),不複述 narration 全文 → [spec](../../openspec/specs/ask-agent/spec.md)
- 框選文字時就近浮出同一組入口,框選內容標示為「讀者不理解的部分」併入提問 → [spec](../../openspec/specs/ask-agent/spec.md)
- 提問行號採錨驗證後的有效位置;失準步驟在提問中明確標示程式碼已改動 → [spec](../../openspec/specs/ask-agent/spec.md)
- 任何送出目標都不代讀者送出;目標無法交付時退回剪貼簿並告知原因 → [spec](../../openspec/specs/ask-agent/spec.md)
- 提問骨架隨介面語言,引用自導讀的內容保持原語言;Quiz 相關畫面不提供此入口 → [spec](../../openspec/specs/ask-agent/spec.md)
- URI handler:外部程序以單一 URI 開啟面板、載入指定導讀並可跳到指定步驟(0-based);面板尚未建立時請求不遺失;不認得的參數(如 JetBrains 版的 `project`)一律忽略 → [spec](../../openspec/specs/agent-bridge/spec.md)
- MCP 唯讀查詢:`codewalk_current_step`(讀者目前的導讀、步驟、檔案位置與錨狀態)、`codewalk_list_walks`(workspace 可播放導讀清單,範圍與面板列表一致,路徑可直接用於 URI 的 `walk` 參數)→ [spec](../../openspec/specs/agent-bridge/spec.md)
- MCP server 隨 extension 啟動;沒有 workspace 時不提供,同一 workspace 多視窗時只有一個對外服務並告知讀者,VS Code 與 JetBrains IDE 同開同一 repo 也適用(共用探索檔,先到先服務);啟動失敗不影響面板播放 → [spec](../../openspec/specs/agent-bridge/spec.md)
- 同一個 MCP server 另提供 `codewalk_check_walk` 自檢工具,行為歸 [walk-selfcheck](./walk-selfcheck.md) 模組

## 主要流程

- **讀者 → agent**:走讀中卡住 → (可選)框選不懂的片段 → 按送出目標按鈕(Chat、終端機、AI 工具)或「複製提問」→ 在該處修改後自行送出 → agent 依指標自行讀導讀與程式碼回答
- **agent → 面板**:agent 產完導讀 → 呼叫 URI → 面板開啟並停在指定步驟
- **面板 → agent**:agent 經 MCP 呼叫 `codewalk_current_step` → 取得讀者目前位置作為回答脈絡

## 資料實體

- 提問內容(本模組組裝,host 端產生,不落地)
- MCP 探索檔(本模組擁有):記錄本機 MCP server 的 port,供 agent 連線;同一 workspace 多視窗互斥的依據
- `.codewalk.json`、閱讀狀態(由 [walk-player](./walk-player.md) 擁有,本模組唯讀取用)

## E2E 覆蓋

| Scenario 群 | 測試檔 | 狀態 |
|---|---|---|
| 問 AI 入口、Chat/剪貼簿出口、框選入口 | —(手動 checklist:`openspec/changes/archive/2026-08-15-add-ask-agent-from-panel/tasks.md`) | ❌ 無 |
| 提問組裝(指標、有效行號、失準標示、雙語骨架) | `src/askAgentPrompt.test.ts`(單元) | ⚠️ 部分 |
| 送出目標(設定、終端機安全寫入、控制字元清理、命令交付、退回剪貼簿) | `src/askAgentTarget.test.ts`、`shared/terminalText.test.ts`、`ui/render/walking.test.ts`(單元)+ `tests/conformance/terminal-text/`(兩版共用);VS Code 實機見 `openspec/changes/archive/2026-12-17-ask-agent-targets/tasks.md` 9.2 | ⚠️ 部分 |
| URI handler 參數解析 | `src/uriHandler.test.ts`(單元)+ `tests/conformance/open-uri/`(兩版共用) | ⚠️ 部分 |
| MCP 查詢(目前步驟快照、導讀清單、探索檔、路徑解析) | `src/currentStepSnapshot.test.ts`、`src/agentWalkList.test.ts`、`src/mcpDiscovery.test.ts`、`src/workspacePath.test.ts`(單元);整合走 MCP Inspector 手動驗證(`openspec/changes/archive/2026-08-17-add-mcp-bridge/tasks.md`) | ⚠️ 部分 |

## 已知限制與技術債

- 不做 MCP push(主動推送讀者狀態給 agent),只有 pull;留待 PR Review 註記那個 change 再評估(2026-08-16)
- 不提供寫入類工具(例如讓 agent 跳到第 N 步),agent 不能反過來操控讀者面板(2026-08-16)
- 本機裝了 `vscode-custom-css` 等修改 VS Code 本體的工具時,`--extensionDevelopmentPath` 會失效,手動驗證須改走打包 `.vsix` 正式安裝(見 `2026-08-17-add-mcp-bridge/design.md` 決策 10)

## 變更歷史

- 2026-08-15 `add-ask-agent-from-panel` 新增 `ask-agent` capability:走讀畫面常駐「問 AI」入口與框選就近入口,送進 Chat(`workbench.action.chat.open`,只填不送)或複製提問兩個等價出口;提問由 host 端組裝,只帶指標不帶 narration 全文,行號經錨驗證換算,失準步驟明確標示;Chat 不可用時退回剪貼簿並告知;Quiz 畫面不提供入口。同批修改 `walk-player` 步驟導覽的修飾鍵處理
- 2026-08-17 `add-mcp-bridge` 新增 `agent-bridge` capability:URI handler 讓 agent 開啟指定導讀與步驟(面板未建立時請求不遺失);本機 MCP server 提供唯讀工具 `codewalk_current_step`、`codewalk_list_walks`,隨 extension 啟動、無 workspace 不啟動、多視窗互斥,啟動失敗不影響播放;不做 push 與寫入類工具
- 2026-12-17 `jetbrains-agent-bridge` 規格改為編輯器中立(URI 與查詢介面兩版共用語意);URI 忽略本編輯器不用的參數;多視窗互斥擴及 VS Code 與 JetBrains IDE 跨編輯器同開,路徑結尾分隔符不影響判定;VS Code 端順帶收緊:拒絕非 localhost `Origin`、刪探索檔前比對 pid
- 2026-12-17 `ask-agent-targets` 「送進 Chat」改為可設定的送出目標:VS Code 可選 Chat、終端機或命令,JetBrains 版可選剪貼簿、終端機、預設 AI 工具(Copilot、Claude Code、AI Assistant、Junie)或自訂 action;終端機只在 bracketed paste 等可安全貼上時寫入,兩版共用控制字元清理並以一致性 fixture 鎖住;命令/action 先複製再開啟;無法交付時退回剪貼簿並告知原因
- 2026-12-27 `expand-walk-discovery` `codewalk_list_walks` 的範圍隨面板列表擴大到整個 workspace,包含子資料夾與子專案的導讀;回傳形狀不變(見 [walk-player](./walk-player.md) 模組卡)
