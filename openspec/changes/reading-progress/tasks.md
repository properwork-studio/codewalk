**建議開發方式**:本 change 的元件分四類，各自對應不同做法:

- **移植的純邏輯**(`ProgressStore`、自檢核心、`SelfCheckTarget`):走 **tdd skill**(red-green-refactor)。紅燈來源是 Kotlin 單元測試，加上 `tests/conformance/selfcheck/` 的共用 fixture。TS 原檔就是規格，逐函式對讀移植。
- **TS 核心的注入點**(`checkRef` 改吃 git 查詢):走 **tdd skill**。既有的 `src/selfCheck/index.test.ts` 與 CLI 測試必須一路保持綠燈，確保 VS Code 版的可觀察行為不變。
- **IDE 接線**(shim state 通道、自檢動作、結果工具視窗、選擇彈窗、通知):碰 IntelliJ Platform API,**不新增 mock 基礎設施**。直接實作，在 `./gradlew runIde` 的沙盒 IDE 裡驗證，並收進任務 6.1 的手動 checklist。這與 change ① 的策略一致。
- **協定與 schema**:`shared/protocol.ts`、`shared/schema.ts`、`ui/` **本 change 不修改**。過程中若發現必須改動，先停下來回到 design。

**切片順序**:群 1 結束時，沙盒 IDE 裡的導讀列表就會出現接續入口。群 2 補上頁面重新載入的還原。群 3、4 是自檢，先證明判定與 CLI 一致，再接上 IDE 呈現。每一群各自帶自己的測試與文件。

---

## 1. 閱讀進度：留存、接續入口、送出 quiz 後清除

對應 `reading-progress` 的以下 requirement:「閱讀進度跨工作階段留存」(含 JetBrains scenario)、「導讀列表顯示接續入口」、「接續上次的閱讀進度」、「恢復閱讀位置不改動編輯器」、「走完 quiz 後重置進度」。

- [ ] 1.1(AFK, TDD)新增 `ProgressStore.kt`(design.md 決策 1):
  - workspace 層的 `PersistentStateComponent`,key 為導讀的相對路徑，值為 `{ ref, stepIndex }`。
  - 提供 `get`(ref 不符時回傳 null)、`record`、`clear`。
  - `getState()` 的同步與回傳複本做法照 `AttemptStore`。
  - **驗證**:`HostLogicTest`(或新的 `ProgressStoreTest`)涵蓋:
    - 記錄後讀回
    - ref 不符回傳 null
    - 兩份導讀互不覆蓋
    - clear 後回傳 null
    - state 序列化後還原
- [ ] 1.2(AFK)把進度接進 `WalkPlayerController.kt`,行為照 `viewProvider.ts`:
  - `setStep` 時記錄進度。
  - `loadWalk(resume = true)` 取進度並夾到有效範圍，不跳轉編輯器。
  - `handleQuizSubmitted` 先記作答、再清除進度，兩段各自 try/catch,失敗只寫 log。
  - `sendFileList` 透過 `listWalkFiles` 帶上 `progress`。
  - 刪掉「① 不持久化閱讀進度」的過期註解。
  - **驗證**:`./gradlew test` 綠燈。在 `runIde` 中確認以下行為:
    - 讀到第 3 步後回列表，出現「第 3 步」的接續入口。
    - 觸發接續後停在第 3 步，編輯器沒有被切換。
    - 送出 quiz 後接續入口消失。
    - 關閉沙盒 IDE 再重開，接續入口仍在。
- [ ] 1.3(AFK)以 `listWalkFiles` 的單元測試，補上「進度的 ref 不符時不帶 `progress`」與「步驟超出範圍時夾到最後一步」的夾值邏輯。若夾值寫在 controller 內，就抽出純函式再測。**驗證**:對應 spec 的「ref 不符時視同沒有進度」「留存的步驟超出範圍」兩個 scenario,有各自的測試且綠燈。

## 2. 頁面重新載入後還原細節狀態

對應 `reading-progress`「面板重建後還原閱讀位置」的 JetBrains scenario,以及「閱讀位置的細節狀態保留」。

- [ ] 2.1(AFK, TDD)修改 `webview/WebviewHtml.kt`(design.md 決策 2):
  - shim 的初始 `state` 改由參數注入，可為 null。
  - `setState` 經獨立的 query 函式送出，以 trailing 200ms 節流。
  - `buildWebviewHtml` 多吃 `initialState` 與 `stateQueryJs` 兩個參數。
  - **驗證**:`WebviewHtmlTest` 斷言以下三點:
    - 注入的 state 字串會正確跳脫，含 `</script>` 也不會截斷 script。
    - `initialState` 為 null 時 shim 的 state 是 `undefined`。
    - 產出的 HTML 仍通過既有的 CSP/nonce 斷言。
- [ ] 2.2(AFK)接線，讓 controller 能保存並注入 state:
  - `WebviewPanel.kt` 建立第二個 `JBCefJSQuery`,收到的 state 轉交 controller。
  - controller 以記憶體欄位保存 state,並在 `buildHtml` 時注入。
  - `BackToList` 時清空 state。
  - **驗證**:在 `runIde` 中依 registry `ide.browser.jcef.contextMenu.devTools.enabled` 開啟 DevTools,然後依序操作:
    1. 停在第 3 步、展開一則術語、捲到下半部，在 DevTools 重新整理，三者都要還原，編輯器不動。
    2. 在 quiz 選好兩題後重新整理，答案仍在。
    3. 開兩個專案視窗分別播放，各自重新整理，不會互相覆蓋。

## 3. 自檢核心：與 CLI 判定一致

對應 `walk-selfcheck`「三個入口的判定結果一致」的 JetBrains scenario,以及結構、程式碼位置、錨定內容、釘住的 commit 這四層的既有 requirement。

- [ ] 3.1(AFK, TDD)TS 端:`src/selfCheck/checks.ts` 的 `checkRef` 與 `index.ts` 的 `checkWalk` 改吃一個可選的 git 查詢參數(design.md 決策 4),預設值是現有的 `execFile` 實作。三個呼叫端(CLI、`selfCheckCommand.ts`、`mcpServer.ts`)都不改。**驗證**:
  - `pnpm test` 全綠，包含既有的 `src/selfCheck/index.test.ts`、`src/cli.test.ts`。
  - 新增一組以假 git 查詢跑完 ref 層四個 scenario 的測試。
  - `pnpm format` 後無差異。
- [ ] 3.2(AFK)新增 fixture 類別 `tests/conformance/selfcheck/`(design.md 決策 5):
  - 產生器 `scripts/gen-conformance-fixtures.ts` 加 `genSelfCheck()`,`tests/conformance.test.ts` 加對應 runner。
  - 案例涵蓋決策 5 列出的全部情境。
  - `expected.json` 略去 `message` 與 `walk`。
  - `walk.txt` 若需要例外設定，就補進 `.prettierignore`/`.gitattributes`。
  - **驗證**:執行產生器後 `git status` 只出現新 fixture,TS runner 綠燈。
- [ ] 3.3(AFK, TDD)Kotlin 移植 `selfcheck/`:`Findings.kt`、`SelfCheckError.kt`、`Checks.kt`、`SelfCheck.kt`,`checkWalk` 的 git 查詢以參數注入，預設走 `GeneralCommandLine`。
  - 錨定層呼叫既有的 `AnchorCheck.kt`。
  - 讀檔切行要與 `split('\n')` 相同。
  - `extractSchemaErrorPath` 移植同一條 regex。
  - `ConformanceTest.kt` 加上 `selfcheck` 類別。
  - **驗證**:`./gradlew test` 綠燈，fixture 每一案的 findings(去掉 message)與 TS 逐項相等。另以單元測試確認，預設的 git 查詢在非 git 目錄下回報「不是 repo」。
- [ ] 3.4(AFK, TDD)移植 `SelfCheckTarget.kt`,優先順序為:作用中編輯器的 `.codewalk.json` → 播放中的導讀 → 需要選擇。**驗證**:Kotlin 單元測試對應 `src/selfCheckTarget.test.ts` 的每一筆案例。
- [ ] 3.5(AFK)更新 CLAUDE.md 的「一致性 fixture 紀律」,在需同步的行為清單加上「自檢判定」。**驗證**:CLAUDE.md ≤120 行。

## 4. 自檢動作與結果清單

對應 `jetbrains-integration`「CodeWalk 動作可由 IDE 的動作搜尋觸發」(MODIFIED)與「自檢結果呈現在專屬的結果清單」,以及 `walk-selfcheck`「編輯器內可對導讀執行自檢並看到結果」(含「讀者取消選擇」與 JetBrains scenario)。

- [ ] 4.1(AFK)在 `plugin.xml` 註冊動作 `CodeWalk.SelfCheckWalk`:
  - 文字用 `selfCheck.commandTitle` 的中英文，寫進 `CodeWalkBundle{,_zh}.properties`。
  - `update()` 只要求專案存在。
  - controller 新增唯讀的 `currentWalkPath` getter。
  - 依 `SelfCheckTarget` 決定檢查對象。需要選擇時用 `JBPopupFactory` 清單，標題為 `selfCheck.pickWalkPrompt`;讀者取消就直接結束;沒有導讀時以通知顯示 `selfCheck.noWalksFound`。
  - **驗證**:
    - `tests/jetbrainsBundle.test.ts` 確認 bundle 文案與 `shared/i18n.ts` 一致(把 `selfCheck.*` 加入比對清單)。
    - 在 `runIde` 中確認:沒載入導讀時 Find Action 仍可觸發;取消選擇時不出錯、舊結果不變。
- [ ] 4.2(AFK)實作結果工具視窗(design.md 決策 6):
  - 第一次執行時，以 `ToolWindowManager.registerToolWindow` 註冊 `CodeWalk Self-Check`,放在底部，parent disposable 為 project 層 service。
  - 內容為摘要列加上依錯誤、警告分組的 `Tree`。
  - 雙擊或按 Enter 時開啟受檢的 `.codewalk.json`。
  - 每次執行都整棵替換。
  - `checkWalk` 在 `Dispatchers.IO` 執行，完成後切回 EDT 更新畫面。
  - 工具失敗時以 balloon 通知顯示 `selfCheck.toolError`,清單保留上一次的結果。
  - **驗證**:在 `runIde` 中對一份刻意弄壞的導讀(1 錯 2 警)執行，確認以下幾點:
    - 摘要與分組正確。
    - 選取「檔案不存在」項目時開啟的是導讀檔。
    - 修正後重跑，舊項目消失。
    - 通過的導讀顯示通過，不是空白。
    - 執行前刪掉檔案會跳出通知，IDE 不出現例外。
    - 自檢期間面板的步驟不變。
- [ ] 4.3(HITL)結果清單與通知的中英文措辭，以及工具視窗圖示由人工審過。**驗證**:使用者在沙盒 IDE 中看過中英文兩種介面後確認。

## 5. 文件

- [ ] 5.1(AFK)更新 README.md 與 README.zh-TW.md 的 JetBrains 段落，加入閱讀進度與自檢動作。`docs/modules/jetbrains-plugin.md` 留到 archive 後由 `/sync-module-docs` 處理，本任務不動。**驗證**:兩份 README 的 JetBrains 段落內容對等。

## 6. 驗證通過

- [ ] 6.1(HITL)整合驗證:
  - `pnpm test`、`pnpm typecheck`、`./gradlew test`、`./gradlew verifyPlugin` 全綠。
  - `pnpm relocate-anchors` 無失準(本 change 有改 `src/selfCheck/`,若有被導讀引用就要對齊)。
  - 手動 checklist:在 `runIde` 中跑完任務 1.2、2.2、4.1、4.2 的步驟;在 `runPyCharm` 中抽驗接續入口與自檢動作各一次。
  - VS Code 版回歸:在 Extension Development Host 執行一次「自檢這份導讀」,並跑一次 CLI `--json`,確認結果與改動前相同。
- [ ] 6.2(HITL)push 後確認 CI 的 `node` 與 `jetbrains` 兩個 job 都綠。

## Workflow follow-up

- `/opsx:verify reading-progress` → `/opsx:archive reading-progress` → `/sync-module-docs`(更新 `docs/modules/jetbrains-plugin.md` 的功能清單、E2E 覆蓋與已知限制)
