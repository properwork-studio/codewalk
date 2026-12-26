# jetbrains-plugin

**狀態**:開發中|**負責介面**:JetBrains IDE 的 `CodeWalk` 工具視窗(`jetbrains/`,plugin ID `com.properworkstudio.codewalk`)、IDE 動作 `CodeWalk.OpenWalk`/`NextStep`/`PrevStep`/`RevealCurrentStep`/`SelfCheckWalk`、`CodeWalk Self-Check` 結果工具視窗

## 用途

讓以 IntelliJ 系列 IDE 為主力的讀者(以 Java 後端團隊為主)不必換編輯器,就能播放專案內的導讀(`*.codewalk.json`)。webview 與 VS Code 版共用同一份 bundle,host 以 Kotlin 重寫;播放行為以 [walk-player](./walk-player.md) 為準,本模組只負責平台整合。

## 功能清單

- 可安裝於 2024.2 以上、建構於 IntelliJ Platform 的 IDE(IDEA、PyCharm 等),過舊版本由 IDE 拒絕安裝 → [spec](../../openspec/specs/jetbrains-integration/spec.md)
- `CodeWalk` 工具視窗:列出整個專案的導讀,尋找規則與資料夾分層和 VS Code 版相同,沒有導讀時顯示與 VS Code 版相同的空狀態 → [spec](../../openspec/specs/jetbrains-integration/spec.md)
- 多個專案視窗各自獨立播放,互不影響 → [spec](../../openspec/specs/jetbrains-integration/spec.md)
- 「開啟、下一步、上一步、回到本步、自檢導讀」註冊為 IDE 動作,可由 Find Action 觸發、在 Keymap 綁快捷鍵;步驟動作在沒有載入導讀時停用,自檢只要專案開著就能用 → [spec](../../openspec/specs/jetbrains-integration/spec.md)
- 閱讀進度:每份導讀各自留存最後讀到的步驟,關掉 IDE 再開仍在,導讀列表顯示接續入口;與 VS Code 版的進度各自獨立,不寫進導讀檔 → [spec](../../openspec/specs/reading-progress/spec.md)
- 面板內嵌頁面重新載入(JCEF 重新整理或渲染程序重啟)後,還原到原本的步驟、展開的術語與捲動位置,不動編輯器 → [spec](../../openspec/specs/reading-progress/spec.md)
- 自檢導讀:檢查對象的判定與 VS Code 版相同(編輯中 → 播放中 → 讓讀者選),判定結果與 CLI 一致;結果放在專屬的 `CodeWalk Self-Check` 工具視窗,依錯誤/警告分組,選取項目開啟導讀檔,工具本身跑不起來時改發通知 → [spec](../../openspec/specs/walk-selfcheck/spec.md)、[spec](../../openspec/specs/jetbrains-integration/spec.md)
- 面板外觀跟隨 IDE 主題,切換主題不重載面板、停在原 step;第三方主題缺色時以符合深淺的預設值補上 → [spec](../../openspec/specs/jetbrains-integration/spec.md)
- snippet/diff 配色對應編輯器 color scheme(關鍵字、字串、註解、數字、型別、函式等),無對應類別用預設文字色,讀不到時依 IDE 深淺套用內建配色 → [spec](../../openspec/specs/jetbrains-integration/spec.md)
- 內嵌瀏覽器(JCEF)不可用時顯示原因與處理建議,不顯示空白面板 → [spec](../../openspec/specs/jetbrains-integration/spec.md)
- 介面語言跟隨 IDE 介面語言(中文語言包 → 繁中,其餘英文),動作名稱同樣雙語 → [spec](../../openspec/specs/interface-localization/spec.md)
- ask-agent 送出目標:Tools → CodeWalk 設定剪貼簿(預設)、終端機或 IDE action,所有專案視窗共用;未設定時第一次使用提示一次設定入口 → [spec](../../openspec/specs/ask-agent/spec.md)、[spec](../../openspec/specs/jetbrains-integration/spec.md)
- URI 開啟:主要入口為 IDE 內建 server 的 `GET /api/codewalk/open?walk=…&step=…&project=…`(`curl` 一行即可,免裝 Toolbox),次要入口 `jetbrains://<product>/codewalk/open?…`;參數語意與 VS Code 版相同,面板未建立時請求不遺失 → [spec](../../openspec/specs/jetbrains-integration/spec.md)、[spec](../../openspec/specs/agent-bridge/spec.md)
- 多專案路由:選填 `project` 指定目標專案;未帶時選有這份導讀的專案,多個都有時選最近聚焦的;找不到時以通知說明,不開新專案 → [spec](../../openspec/specs/jetbrains-integration/spec.md)
- MCP 查詢:每個專案一個 loopback server,提供與 VS Code 版相同的三個唯讀工具與探索檔位置;同一 repo 跨編輯器同開時先啟動的服務、後啟動的通知並讓位;啟動失敗不影響面板 → [spec](../../openspec/specs/jetbrains-integration/spec.md)、[spec](../../openspec/specs/agent-bridge/spec.md)

## 主要流程

開啟 `CodeWalk` 工具視窗 → JCEF 載入 `http://codewalk.local/`(shim 提供 `acquireVsCodeApi`)→ webview 送 `webviewReady` → controller 回主題與導讀列表 → 讀者選導讀 → controller 讀檔、驗證、錨驗證、送 `walkLoaded` 並在編輯器跳到對應行段 → 逐步導覽與 quiz

## 資料實體

- `.codewalk.json`(由 [walk-player](./walk-player.md) 擁有,格式單點定義於 `shared/schema.ts`;Kotlin 端 `schema/` 為唯讀移植)
- postMessage 協定(`shared/protocol.ts` 為單一定義處;`protocol/Messages.kt` 照抄,不另行擴充)
- 作答紀錄與閱讀進度(本模組擁有 JetBrains 版的儲存:`AttemptStore`、`ProgressStore`,存在專案的 `.idea/workspace.xml`;與 VS Code 版不同步)
- 頁面細節狀態(webview `setState` 的內容,只存在 controller 記憶體,同一個 IDE 工作階段內有效)
- 自檢結果(核心移植自 `src/selfCheck/`,Kotlin 端在 `selfcheck/`;問題識別碼沿用 [walk-selfcheck](./walk-selfcheck.md) 的對外合約)
- 一致性 fixture `tests/conformance/`(兩版共用,TS 版算出預期結果)

## E2E 覆蓋

| Scenario 群 | 測試檔 | 狀態 |
|---|---|---|
| 移植的純邏輯(schema 驗證、錨驗證、snippet 預覽、ask-agent prompt、計分、語言與介面語言判定、自檢判定、導讀尋找規則) | `ConformanceTest.kt` + `tests/conformance.test.ts`(同一組 fixture) | ⚠️ 部分 |
| 協定解析與序列化、主題變數對應、color scheme 轉換、作答紀錄、閱讀進度與接續夾值、ref 漂移、面板 HTML 結構(含 state 注入)、自檢對象判定 | `jetbrains/src/test/`(Kotlin 單元) | ⚠️ 部分 |
| host 文案與 `shared/i18n.ts` 一致 | `tests/jetbrainsBundle.test.ts` | ⚠️ 部分 |
| 工具視窗、跳轉、主題切換、動作、JCEF 降級、多視窗、PyCharm | —(手動 checklist:`openspec/changes/archive/2026-12-16-add-jetbrains-player-core/tasks.md` 8.1,`runIde`/`runPyCharm`) | ❌ 無 |
| 接續入口、頁面重新載入還原、自檢動作與結果工具視窗 | —(手動 checklist:`openspec/changes/archive/2026-12-17-reading-progress/tasks.md` 6.1,`runIde`/`runPyCharm`) | ❌ 無 |
| 導讀樹狀列表、鍵盤操作、重新載入時直接還原 | —(手動 checklist:`openspec/changes/archive/2026-12-27-expand-walk-discovery/tasks.md` 6.3,`runIde`) | ❌ 無 |
| URI 參數解析與路徑逸出、探索檔路徑、MCP 工具回傳形狀 | `ConformanceTest.kt` + `tests/conformance.test.ts`(`open-uri/`、`workspace-path/`、`mcp-discovery/`、`agent-tools/`) | ⚠️ 部分 |
| 專案路由、MCP JSON-RPC 往返 | `ProjectRoutingTest.kt`、`mcp/McpProtocolTest.kt`(Kotlin 單元) | ⚠️ 部分 |
| 問 AI 送出目標(設定頁、提示、終端機三種情況、控制序列注入) | `AskAgentDeliveryTest.kt`、`CodeWalkSettingsTest.kt`(單元);實機 checklist `openspec/changes/archive/2026-12-17-ask-agent-targets/tasks.md` 9.3 **延後未測** | ❌ 無 |
| URI 開啟實機、跨編輯器讓位、Claude Code 連線 | —(手動 checklist:`openspec/changes/archive/2026-12-17-jetbrains-agent-bridge/tasks.md` 6.1,IDEA 已測、PyCharm 未測) | ❌ 無 |

## 已知限制與技術債

- 同時執行多個 JetBrains IDE 行程時,URI 只會送到其中一個(內建 server 只有第一個在 63342,其餘 63343 起;`jetbrains://` 取決於作業系統綁定);收到的 IDE 沒開該專案時以通知告知,不會靜默失敗(2026-12-17)
- `jetbrains-agent-bridge` 的實機驗證只在 IntelliJ IDEA 跑過,PyCharm 未測(2026-12-17)
- 自檢結果選取後只開到導讀檔開頭,不跳到 JSON 路徑對應的位置;與 VS Code 版 Problems 面板的限制相同(2026-12-17)
- `ask-agent-targets` 的 JetBrains 實機驗證(9.3)延後未做;只實測過 Copilot、Claude Code 兩個預設工具在 2025.2 會開啟(2026-12-17)
- 預設 AI 工具中的 AI Assistant、Junie 需付費帳號,action ID 依 plugin.xml 收錄、未實測(2026-12-17)
- 頁面細節狀態只存在記憶體,關掉 IDE 後只剩閱讀進度(步驟),展開的術語與捲動位置不保留——與 VS Code 版行為一致(2026-12-17)
- 尚未上架 Marketplace:目前以 zip 從磁碟安裝;Marketplace 描述的雙語與 plugin 簽章待上架前處理(2026-12-16)
- color scheme 對照只用跨語言通用的 key,上色比編輯器粗一些(例如 Java 專屬的語意分類不對應)(2026-12-16)
- 2026.2 有 2 處已棄用 API(`DynamicBundle(String)` 建構子、`openTextEditor`),替代 API 在 2024.2 不存在,待提高最低版本時一併更換(2026-12-16)
- 開發需兩套工具鏈(Node/pnpm + JDK 17+/Gradle);從 Gradle 啟動的沙盒 IDE 熱重載 plugin 失敗時會直接退出,改程式碼後需關掉再重跑(2026-12-16)
- 訊息以單一佇列循序處理,尋找導讀期間面板的其他操作會排隊等待;超大型 repo 或網路磁碟可能感覺得到(2026-12-27)

## 變更歷史

- 2026-12-16 `add-jetbrains-player-core` 新增 `jetbrains-integration` capability 與 JetBrains 版:Kotlin host(`jetbrains/`)以 JCEF 載入與 VS Code 版同一份 webview,透過 `acquireVsCodeApi` shim 說同一套協定,`ui/` 零修改;支援導讀列表、逐步導覽、跳轉、錨驗證、snippet 預覽、ref 漂移、quiz 與作答紀錄、ask-agent 退回剪貼簿、IDE 主題與 color scheme 配色、介面雙語、四個 IDE 動作。兩份 host 以一致性 fixture 防漂移,新增 repo 第一支 CI(含 `verifyPlugin` 對 2024.2 與最新正式版)。手動驗證時修正 Light 主題下術語卡變成深底(hover widget 改接 popup 色);verify 時修正讀不到 color scheme 時主題訊息送不出去
- 2026-12-17 `reading-progress` JetBrains 版補上閱讀進度與自檢:`ProgressStore` 跨 IDE 重啟留存進度並在列表顯示接續入口;shim 新增 `setState` 通道(200ms 節流),頁面重新載入時由 host 注入還原;自檢核心移植成 Kotlin,TS 端 `checkRef` 改吃可注入的 git 查詢,新增 16 案 `tests/conformance/selfcheck/` fixture 讓兩版判定對齊;新增「自檢導讀」動作與 `CodeWalk Self-Check` 結果工具視窗(靜態宣告、第一次自檢才顯示,避開 internal 的動態註冊 API)
- 2026-12-17 `jetbrains-agent-bridge` JetBrains 版補上 URI 開啟與 MCP 查詢:URI 走 IDE 內建 server 的 `/api/codewalk/open`(主要)與 `jetbrains://…/codewalk/open`,新增 `project` 參數與多專案路由(最近聚焦優先);手寫最小 JSON-RPC MCP server(JDK `HttpServer`),探索檔與 VS Code 版共用、跨編輯器先到先服務;URI 解析、路徑逸出、探索檔 hash、工具回傳形狀納入一致性 fixture
- 2026-12-17 `ask-agent-targets` 新增 Tools → CodeWalk 設定頁(app 層級,所有專案視窗即時同步):問 AI 可送到剪貼簿(預設)、終端機(classic 在 bracketed paste 開啟時以多行貼上,其餘單行;Terminal plugin 為選用相依)、預設 AI 工具或自訂 action(`tryToExecute`,5 秒逾時);未設定時第一次使用以通知提示一次設定入口
- 2026-12-27 `expand-walk-discovery` `WalkLoader.kt` 改為遞迴尋找整個專案的導讀,規則與 VS Code 版以 `walk-discovery` fixture 對齊;面板頁面重新載入時,仍有播放中的導讀就直接還原,不先尋找列表(列表畫面的改動見 [walk-player](./walk-player.md) 模組卡)
