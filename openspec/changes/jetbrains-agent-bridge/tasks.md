# Tasks

**建議開發方式**:本 change 的元件分四類:

- **移植或新增的純邏輯**:走 **tdd skill**(red-green-refactor)。
  - 範圍:URI 解析、workspace 路徑正規化、工具回傳形狀、專案路由、JSON-RPC 分派。
  - 兩個 host 共有的部分，紅燈來源是 `tests/conformance/` 的共用 fixture(`scripts/gen-conformance-fixtures.ts` 產生，TS 版是規格);只有 Kotlin 有的部分(專案路由)用 Kotlin 單元測試。
- **VS Code 端的小幅收緊**:走 **tdd skill**。
  - 範圍：路徑正規化、Origin 檢查、刪探索檔前比對 pid。
  - 既有的 Vitest 測試要一路保持綠燈。
- **IDE 接線**:碰 IntelliJ Platform API,**不新增 mock 基礎設施**,做法和 change ①、② 一樣。直接實作，在 `./gradlew runIde` 的沙盒 IDE 裡驗證，並收進 6.1 的手動 checklist。
  - 範圍:`ProjectActivity`、`HttpServer` 生命週期、焦點紀錄、URI 進入點、工具視窗開啟。
- **協定與 schema**:本 change **不修改** `shared/protocol.ts`、`shared/schema.ts`、`ui/`。過程中如果發現非改不可，先停下來回到 design。

**切片順序**:

- 群 1:先用 spike 定下 URI 的形狀。
- 群 2、3:MCP 查詢從 agent 端到面板端走通，可以 demo「agent 問到 JetBrains 讀者在第幾步」。
- 群 4:跨編輯器讓位，以及 VS Code 端的收緊。
- 群 5:URI 開啟，可以 demo「一行指令開到指定步驟」。

每一群各自帶自己的測試與文件。

---

## 1. Spike:決定 URI 入口的形狀

對應 `jetbrains-integration`「JetBrains 版提供 URI 開啟入口」的「不要求另外安裝 Toolbox」限制;判定標準見 design.md 決策 1。

- [x] 1.1(HITL)在沙盒 IDE 實測 A 案 `JBProtocolCommand`。
  - 做法:在 `plugin.xml` 暫時註冊一個只寫 log 的 `codewalk` 指令。
  - 實測環境:macOS,用 dmg 安裝 IntelliJ IDEA,沒有 Toolbox。
  - 判斷依據：執行 `open "jetbrains://idea/codewalk/open?walk=x"` 時，指令有沒有被呼叫。
  - 若 A 不行，改測 B 案 `RestService`,要確認兩件事:
    - 用 `curl` 不帶 Origin 呼叫時，不會跳出信任確認。
    - port 被佔用時，會怎麼遞增。
  - **驗證**:把結果與選定的方案寫回 design.md 決策 1,用一段「spike 結果」記錄實測的指令與觀察。然後拿掉暫時的程式碼。

## 2. 探索檔路徑正規化(兩個 host 共用的合約)

對應 `agent-bridge`「同一個 workspace 被多個視窗同時開啟時，查詢介面不重複提供」中「路徑結尾的分隔符不影響判定」;做法見 design.md 決策 6。

- [x] 2.1(AFK, TDD)在 `src/mcpDiscovery.ts` 新增 `normalizeWorkspaceRoot(root, platform)`。
  - 做法:`computeDiscoveryFilePath` 先正規化再 hash,`mcpServer.ts` 的呼叫端傳入 `process.platform`。
  - **驗證**:`mcpDiscovery.test.ts` 涵蓋三種情況:
    - 結尾有 `/`、結尾有 `\`。
    - Windows 的 `C:/repo` 與 `c:\repo` 得到同一個檔名。
    - POSIX 的根目錄 `/` 保持不變。
  - 既有的測試保持綠燈。
- [x] 2.2(AFK, TDD)在 `scripts/gen-conformance-fixtures.ts` 新增 `mcp-discovery/` fixture,至少 6 個 case:macOS 一般路徑、結尾斜線、Windows 大寫磁碟代號加正斜線、Windows 反斜線、含空白、含中文。
  - Kotlin 新增 `McpDiscovery.kt`,提供 `normalizeWorkspaceRoot`、`computeDiscoveryFileName`。
  - **驗證**:`ConformanceTest.kt` 與 `tests/conformance.test.ts` 都跑這組 fixture,兩邊都綠燈。

## 3. JetBrains 版 MCP 查詢:agent 可以查到閱讀狀態、導讀清單與自檢結果

對應 `jetbrains-integration`「JetBrains 版提供與 VS Code 版相同的查詢介面」、`agent-bridge`「agent 可查詢讀者目前的閱讀狀態」「agent 可列出目前 workspace 可播放的導讀」「查詢介面不啟動於沒有 workspace 的視窗」,以及 `walk-selfcheck`「agent 可透過查詢介面對導讀執行自檢」;做法見 design.md 決策 5、7、8。

- [x] 3.1(AFK, TDD)移植 `CurrentStepSnapshot.kt`、`AgentWalkList.kt`,並新增 `agent-tools/` fixture。
  - 涵蓋的 case:沒有使用中的導讀、正常步驟、位移的步驟(行號用新位置)、失準的步驟、空清單、多份清單。
  - **驗證**:兩邊 conformance 測試綠燈，比對的是 JSON 結構，不比字串。
- [x] 3.2(AFK, TDD)新增 `McpProtocol.kt`,實作 JSON-RPC 分派的純邏輯：輸入 request body 與工具 handler,輸出 HTTP 狀態碼與 response body。
  - 要處理的方法:`initialize`(protocolVersion 協商)、`notifications/*`(回 202)、`tools/list`(三個工具的定義，逐字對齊 VS Code 版)、`tools/call`、`ping`。
  - 要處理的錯誤：未知方法、JSON 解析失敗、未知工具。
  - **驗證**:Kotlin 單元測試逐一涵蓋上述方法與錯誤。`tools/list` 的工具名稱與 description 由測試對照 `src/mcpServer.ts` 的字串。
- [x] 3.3(AFK)讓 `WalkPlayerController` 在載入導讀、換步、回到列表時，更新 `@Volatile` 的 `CurrentStepSnapshot`。
  - **驗證**:Kotlin 單元測試(或沿用 `HostLogicTest` 的做法)確認三種狀態轉換後快照都正確，讀取快照不會丟訊息進 inbox。
  - 實作紀錄:快照的形狀已由 `agent-tools/` conformance 鎖住。controller 依賴 `Project`,沒有既有的 mock 基礎設施，所以三種狀態轉換改在 3.4 用 curl 實測驗證。讀取快照只是讀 `@Volatile` 欄位，不經過 inbox。
- [x] 3.4(HITL)新增 `McpServer.kt`(project service)與 `ProjectActivity`。
  - 內容:`HttpServer` 綁 loopback,動態 port;提供 `/health`;POST 交給 `McpProtocol`;非 localhost 的 Origin 回 403;寫入探索檔;dispose 時停止 server。
  - 刪除探索檔前，先比對 pid 和 port。
  - `basePath` 是 null 時不啟動。整段包在 `runCatching` 裡，失敗只寫 log。
  - **驗證**:在沙盒 IDE 開專案，用 `curl` 依序打 `initialize`、`tools/list`、`tools/call codewalk_current_step`,回傳內容符合預期。關閉專案後，探索檔被刪除。
  - 驗證紀錄(2026-12-17,IntelliJ IDEA 2025.3,macOS,裝在正式 IDE 而非沙盒):
    - 探索檔寫在 Node `os.tmpdir()` 的同一個目錄，檔名與 VS Code 的 hash 相同。
    - `initialize` 照回 `2025-06-18`;`notifications/initialized` 回 202。
    - `tools/list` 列出三個工具。
    - `codewalk_current_step` 回傳索引 2 的完整欄位。
    - `codewalk_list_walks` 列出 4 份導讀。
    - `codewalk_check_walk` 的 `ok` 與 summary,和 TS CLI `--json` 的結果一致。
    - `../../etc/passwd` 回 `toolError`。
    - 惡意 Origin 回 403;`GET /mcp` 回 405。
    - 3.3 的快照依操作變化:→ 變成 `True 3`,Esc 變成 `False`,選另一份變成 `True 0`。
    - 關閉專案後 server 停止，探索檔被刪除。
- [x] 3.5(AFK)更新 README「Working with agents」與 JetBrains 段落的 MCP 說明，拿掉「MCP 只有 VS Code 支援」。
  - **驗證**:README 的敘述和實作的工具名稱、探索檔位置一致。

## 4. 跨編輯器讓位，以及 VS Code 端的收緊

對應 `agent-bridge`「同一個 workspace 被多個視窗同時開啟時，查詢介面不重複提供」的跨編輯器 scenario,以及「查詢介面與面板既有播放行為互不影響」;做法見 design.md 決策 5、8。

- [x] 4.1(AFK)JetBrains 啟動前先做 health check:對方活著，就跳一次 `mcp.anotherWindowServing` 通知，然後不啟動。
  - `HostText` 和 `CodeWalkBundle{,_zh}.properties` 補上這個 key,文案和 `shared/i18n.ts` 一致。
  - **驗證**:`HostText` 既有的對照測試綠燈。在沙盒 IDE 先開專案 A 的第二個視窗(或先讓 VS Code 開同一個 repo),確認收到通知、沒有覆寫探索檔。
- [x] 4.2(AFK, TDD)VS Code `mcpServer.ts` 的兩處收緊:
  - 拒絕非 localhost 的 `Origin`(403)。
  - `stopMcpServer` 先讀探索檔，比對 pid 和 port 是自己的才刪。
  - **驗證**:新增 Vitest:
    - 帶 `Origin: https://evil.example` 的請求得到 403;不帶 Origin 的請求正常。
    - 探索檔被別人覆寫後，停止時不會刪除它。
  - 既有測試保持綠燈。

## 5. JetBrains 版 URI 開啟：一行指令開到指定步驟

對應 `jetbrains-integration`「JetBrains 版提供 URI 開啟入口」「URI 開啟請求路由到正確的專案」,以及 `agent-bridge`「agent 可透過 URI 開啟指定導讀與步驟」「URI 觸發的開啟不因面板尚未建立而遺失」;做法見 design.md 決策 1–4。

- [x] 5.1(AFK, TDD)新增 `OpenUri.kt`,移植 `parseOpenUri` 並多讀選填的 `project`。
  - 新增 `open-uri/` fixture:沒有 step、step=6、step 是負數或非整數、path 不是 `/open`、缺 walk、帶 project。
  - 新增 `workspace-path/` fixture:`..` 逸出、絕對路徑、`./` 正常路徑、`/repo-secrets` 這類前綴陷阱。
  - VS Code 端補一個 `uriHandler.test.ts` case:帶 `project` 參數時照常解析，不受影響。
  - **驗證**:兩邊 conformance 綠燈，新增的 Vitest 綠燈。
- [x] 5.2(AFK, TDD)新增 `selectTargetProject` 純函式和 `ProjectFocusHistory`(app service)。
  - **驗證**:Kotlin 單元測試涵蓋 spec 的五個路由 scenario,加上 project 參數的正規化比對(結尾斜線)。
- [x] 5.3(AFK)`WalkPlayerController` 新增 `openFromUri`,做法照 design.md 決策 4:
  - 打開工具視窗。
  - webview 已 ready 就直接載入並跳到指定步驟。
  - 還沒 ready 就存進 `pendingOpen`,在 `WebviewReady` 時取代「接續上次進度」。
  - **驗證**:沙盒 IDE 跑三種情況：面板從未開啟、面板正在看另一份導讀、該導讀有進度紀錄。三種都停在 URI 指定的步驟。
- [x] 5.4(HITL)依 1.1 的結論，實作兩個 URI 進入點，並在 `plugin.xml` 註冊:
  - `RestService`(`/api/codewalk/open`)是主要入口。成功回 200,解析失敗回 400,路由錯誤回 404。
  - `JBProtocolCommand("codewalk")`。
  - 兩者共用同一條解析、路由、開啟流程。開啟時把目標專案的 frame 帶到前景。
  - 路由錯誤用 IDE 通知顯示。
  - 新增文案 key:`uri.projectNotOpen`、`uri.walkNotFound`,中英文都要有。`walk` 逸出改用既有的共用 key `host.invalidWalkPath`,不另外新增 `uri.walkEscapes`,和 VS Code 版的文案一致。
  - **驗證**:在終端機用一行指令觸發 spec 的各個 scenario,行為和 spec 一致:step 超出範圍、檔案不存在或格式錯誤、`..` 逸出、多專案路由。
  - 驗證紀錄(5.3、5.4,2026-12-17,IntelliJ IDEA 2025.3,macOS):
    - **面板從未開啟**:先開兩個專案，焦點放在第二個專案(沒有 `.codewalk/`),此時 `curl …/open?walk=<六站走完>&step=2` 回 200。codewalk 視窗被帶到前景，面板自動開啟並停在第 3 步，編輯器也跳轉了。這一次同時涵蓋三件事：自動路由、取代上次進度、面板尚未建立時請求不遺失。
    - **正在看別份導讀**:`step=99` 時切到「全專案導讀」,停在最後一步。
    - **不帶 `project`、找不到導讀**:回 404 並跳出 `uri.walkNotFound` 通知，面板不變。
    - **`../../etc/passwd`**:回 404 並跳出 `host.invalidWalkPath` 通知，面板不變。
    - **`project` 指向沒開的專案**:回 404 並跳出 `uri.projectNotOpen` 通知，面板不變。
    - **`project` 帶結尾斜線、指定 codewalk,但檔案不存在**:回 200,面板顯示「File not found」。
    - **`open -a "IntelliJ IDEA" "jetbrains://idea/codewalk/open?…&step=1&project=…"`**:開到第 2 步。
    - 未實測「多個專案都有同一份導讀時選最近聚焦的」:手邊沒有第二個含相同導讀的專案，由 `ProjectRoutingTest` 涵蓋。
- [x] 5.5(AFK)更新 README 與 `docs/authoring-walks.md`、`docs/authoring-walks.zh-TW.md`。
  - 加上 JetBrains 版的開啟指令，並寫出 agent 依環境挑選指令的判斷依據(design.md 決策 9)。
  - 拿掉「開啟 URI 只有 VS Code 支援」。
  - **驗證**:照文件裡的指令在終端機實際跑一次，能開到導讀。

## 6. 整合驗證

- [x] 6.1(HITL)驗證通過，分兩部分:
  - **單元與一致性測試**:`pnpm test`、`pnpm typecheck`、`cd jetbrains && ./gradlew test` 全綠。
  - **手動 checklist**(IntelliJ IDEA 與 PyCharm 各跑一次):
    - 用 Claude Code 實際連上 JetBrains 版的 MCP,呼叫三個工具。
    - VS Code 先開、JetBrains 後開時,JetBrains 讓位;關掉 VS Code 後重開 JetBrains,由 JetBrains 接手。
    - 確認兩邊的 tmpdir 是同一個目錄。
    - URI 的所有 scenario。
    - VS Code 版用 `pnpm build && pnpm package && code --install-extension codewalk.vsix --force` 安裝後 Reload Window,確認 MCP 查詢與 `vscode://` 開啟沒有退化。
  - 結果記錄在本 task 底下。
  - **驗證紀錄(2026-12-17,macOS,IntelliJ IDEA 2025.3、VS Code VSIX 0.3.0)**:
    - 單元與一致性測試:Vitest 668 通過、`pnpm typecheck` 通過、Kotlin 298 通過。
    - Claude Code 連線：IDEA 開 codewalk 後，探索檔 `{port:65008, pid}` 的 pid 是 IDEA 本身;`claude mcp add --transport http` 後 `claude mcp list` 顯示 Connected,在 Claude Code 呼叫三個工具結果正確;`codewalk_current_step` 回傳的步驟與面板一致。
    - tmpdir:IDEA 寫的探索檔位置與 Node `os.tmpdir()` 算出的路徑相同。
    - 讓位:VS Code 先開、IDEA 後開時 IDEA 讓位(群 3 已測);反向 IDEA 先開、VS Code 後開時 VS Code 跳出通知、不另起 server。關掉 IDEA 專案後 Reload VS Code,探索檔改由 `Code Helper (Plugin)` 持有,VS Code 接手。
    - URI:所有 scenario 已在 5.4 實測通過。
    - VS Code 沒有退化:新 VSIX 下 MCP 查詢(initialize → `codewalk_current_step`)回傳正確步驟;`code --open-url "vscode://…/open?walk=…&step=4"` 開到第 5 步。
    - **PyCharm 未測**(本機未安裝，使用者決定跳過)。本 change 沒有 IDE 專屬的程式碼，風險低;之後有裝再補跑。
- [ ] 6.2(AFK)`pnpm format` 與 `pnpm relocate-anchors` 都沒有差異。CI(含 `verifyPlugin`)全綠。

## Workflow follow-up

- `/opsx:verify jetbrains-agent-bridge` → `/opsx:archive` → `/sync-module-docs`(更新 `docs/modules/jetbrains-plugin.md` 的已知限制，包括多個 JetBrains IDE 行程同時執行時的 URI 限制)
- 之後開 `ask-agent-targets` change(grill-me 2026-12-17 已定案的 ③a)
