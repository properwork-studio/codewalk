# Proposal

## Why

用 IntelliJ 的讀者讀導讀時,身邊的 agent 看不到讀者讀到哪,產完導讀也沒辦法直接幫讀者開好面板。VS Code 的讀者已經有這兩條路(URI 開啟、MCP 查詢),JetBrains 的讀者只能自己去列表找檔、再把位置口述給 agent。本 change 是 JetBrains 版三個 change 的最後一塊,補完後兩個編輯器在 agent 協作上沒有落差。

本 change 由 JetBrains 支援的 ③ 拆出(grill-me 2026-12-17 定案):ask-agent 的可設定送出目標另開 `ask-agent-targets`,本 change 只處理 JetBrains 版的 URI 開啟與 MCP 查詢。

## What Changes

- **JetBrains 版 URI 開啟**:外部程序(agent、終端機指令)可以用一個 URI 開啟 CodeWalk 面板、載入指定導讀、跳到指定步驟。行為與 VS Code 版的 `agent-bridge` 合約相同:step 超出範圍停最後一步、路徑不得逸出專案、面板還沒建立時請求不遺失、取代「接續上次進度」。
- **多專案路由**:一個 JetBrains IDE 會同時開多個專案,URI 新增選填的 `project` 參數(專案絕對路徑)。沒帶時依「哪個已開啟專案有這份導讀」自動判斷,多個都符合時選最後聚焦的專案。VS Code 版忽略這個參數,同一個 URI 的參數在兩邊都合法。
- **JetBrains 版 MCP 查詢介面**:提供與 VS Code 版相同的兩個唯讀工具(目前閱讀狀態、可播放導讀清單)、相同的傳輸方式與探索檔位置,agent 端的設定不用因編輯器不同而改。
- **跨編輯器共用探索檔**:同一個 repo 同時在 VS Code 與 JetBrains IDE 開啟時,兩邊視為同一個 workspace 的兩個視窗——先啟動的提供服務,後啟動的通知讀者一次並讓位,沿用既有的「不重複提供」規則。
- **`agent-bridge` 規格去 VS Code 化**:requirement 與 scenario 裡寫死的「VS Code 視窗/session」改成編輯器中立的說法,平台特有的 URI 形式移到 `jetbrains-integration`。
- README 與 `docs/authoring-walks*.md` 補上 JetBrains 版的開啟方式,移除「URI 與 MCP 僅 VS Code 支援」的說明。

## Capabilities

### New Capabilities

(無)

### Modified Capabilities

- `agent-bridge`:requirement 改為編輯器中立;「同一個 workspace 被多個視窗同時開啟」擴及跨編輯器(VS Code 與 JetBrains IDE 同開)的情境;URI 開啟的 `walk`/`step` 規則不變。
- `jetbrains-integration`:新增 JetBrains 版的 URI 開啟入口與多專案路由規則(`project` 參數、自動比對、找不到時的提示);新增「查詢介面在 JetBrains 版同樣提供」的平台差異說明。

## Impact

- **JetBrains host(`jetbrains/`)**:新增 URI 進入點(`JBProtocolCommand`,若實測沒有 Toolbox 收不到則改用 IDE 內建 web server 的 REST endpoint)、手寫的最小 MCP HTTP server(JDK `HttpServer`,零新依賴)、探索檔讀寫與 health check、面板的 pending open 請求。`plugin.xml` 新增對應擴充點。
- **VS Code host(`src/`)**:URI 解析容忍 `project` 參數(忽略即可,現行 `URLSearchParams` 已不會報錯,以測試鎖住);探索檔路徑改走兩邊共用的正規化(對既有路徑是 no-op);順帶與 JetBrains 版對齊兩處安全收緊——拒絕非 localhost `Origin` 的請求、刪探索檔前比對 pid/port 只刪自己的(design.md 決策 5、8)。
- **一致性 fixture(`tests/conformance/`)**:新增 URI 解析與路徑逸出判定、探索檔路徑 hash、`codewalk_current_step`/`codewalk_list_walks` 回傳形狀,兩個 host 跑同一組。
- **文件**:README、`docs/authoring-walks.md`、`docs/authoring-walks.zh-TW.md`、`docs/modules/jetbrains-plugin.md`。
- **不動**:`ui/`、`shared/protocol.ts`、`.codewalk.json` 格式。

## Out of Scope / Non-goals

- ask-agent 的可設定送出目標(終端機、IDE action)——另開 change `ask-agent-targets`
- 讓 agent 寫入或操控面板,包括新增 MCP 的「開啟導讀」工具——開啟只走 URI,MCP 維持唯讀
- MCP push(`notifications/claude/channel`)——兩版都不做,pull 是基本盤
- `project` 參數指向一個目前沒開啟的專案時,替讀者開啟該專案——只提示錯誤
- 掛進 JetBrains 2025.2 起內建的 MCP server——與 2024.2 起的支援範圍衝突
- 修改 `ui/` 或 postMessage 協定;導讀產生功能

## Open Questions

- **`jetbrains://` 在沒裝 Toolbox App 時能否送達 IDE**:需 design 階段 spike 實測(macOS 為主)。結果決定 URI 的最終形狀:`jetbrains://<product>/codewalk/open?...` 或 `http://localhost:<內建 server port>/api/codewalk/open?...`;後者還要處理多個 JetBrains IDE 同時執行時 port 不固定的問題。
- **agent 怎麼知道該用哪個編輯器的開啟指令**:`docs/authoring-walks*.md` 目前只寫 `code --open-url`。要在 design 決定文件給 agent 的判斷依據(例如看探索檔是哪個編輯器寫的、或兩種都列出讓 agent 依環境挑)。
- **workspace 路徑正規化**:VS Code 的 `workspaceFolder.uri.fsPath` 與 JetBrains 的 `project.basePath` 在結尾斜線、symlink、Windows 磁碟代號大小寫上可能不同,會算出不同的探索檔。design 要定一套兩邊共用的正規化規則並放進 fixture。
