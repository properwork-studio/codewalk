# Design

## Context

動機見 proposal.md 的 Why。這裡只列影響做法的現況：

- **JetBrains host 已有的部分(change ①)**:
  - `WalkPlayerController.kt` 已處理 `resumeWalk`:載入時不跳轉，但起始步驟固定是 0。
  - `webviewReady` 時，若 controller 還持有導讀，會以 `WalkLoaded(restored = true)` 回灌。
  - `listWalkFiles` 只查作答紀錄，從不帶 `progress`,所以 webview 不會顯示接續入口。
- **JCEF shim 的 `getState`/`setState`** 只存在單一瀏覽器的 JS 記憶體裡:
  - tool window 隱藏、移動錨點時，瀏覽器不會被釋放，細節狀態自然保留。
  - 頁面一旦重新載入，記憶體就清空。觸發情境包括渲染程序重啟、DevTools 重新整理。
  - 在 JetBrains 版中，只有這種情況算 spec 的「面板重建」。
- **VS Code 版的對應實作，Kotlin 照抄行為**:
  - 閱讀進度在 `src/progressStore.ts`(進度)與 `src/viewProvider.ts` 的 `loadWalk`/`setStep`/`handleQuizSubmitted`。
  - 自檢核心在 `src/selfCheck/`(`checkWalk`、三層 checks、`Finding`)與 `src/selfCheckTarget.ts`(決定檢查對象)。
  - 自檢的入口與呈現在 `src/selfCheckCommand.ts`。
- **自檢的 `message` 不是合約**(`findings.ts` 註解已明定),合約是 `code`、`path`、`severity`、位置與 `detail`。
  - `json-syntax` 的訊息來自 JSON parser,V8 與 kotlinx 的措辭本來就不同。`WalkLoader.kt` 對載入錯誤也是同樣的處理。
- **既有的一致性 fixture** 以「每案一個目錄」的形式存放:`walk.json` + `files/` + `expected.json`,由 `scripts/gen-conformance-fixtures.ts` 用 TS 實作算出預期結果。

## Goals / Non-Goals

**Goals:**

- `reading-progress` 的所有 requirement 在 JetBrains 版成立，`ui/` 與 `shared/protocol.ts` 零修改。
- JetBrains 版自檢與 CLI 的判定可由 fixture 逐項證明一致，包含 ref 層的判定邏輯。
- 自檢結果清單只在第一次使用時出現，沒用過自檢的讀者不會多一個工具視窗按鈕。

**Non-Goals:**

- 不做 JSON 位置對應(問題項目精確指到 `.codewalk.json` 的第幾行)。與 VS Code 版一致，只開檔到開頭。
- 不讓細節狀態跨 IDE 重啟留存。spec 只要求「同一個工作階段內」,跨重啟靠閱讀進度。
- 不重構 VS Code 版的自檢入口，只為了 fixture 而在核心開一個注入點(決策 5)。

## Decisions

### 1. 閱讀進度:`ProgressStore.kt`,另一個 workspace 層的 `PersistentStateComponent`

存在 `.idea/workspace.xml`(`StoragePathMacros.WORKSPACE_FILE`),結構與介面對應 TS 的 `ProgressStore`:

- key 是導讀相對於專案根目錄的路徑。
- 值是 `{ ref, stepIndex }`。
- `get(root, path, ref)` 在 ref 不符時回傳 null。
- 提供 `record`、`clear`。

`getState()` 的同步與複本做法沿用 `AttemptStore`。

- **為何不和 `AttemptStore` 合併**:兩者生命週期不同。進度在送出 quiz 時清除，作答紀錄則保留，與 VS Code 版的決定相同(`progressStore.ts` 的 `@remarks`)。目前兩份實作還不到 rule of three,不抽共用基底。
- **為何不存在 `.codewalk/` 旁的檔案**:spec 規定不寫入導讀檔，而 workspace.xml 本來就是「這台機器、這個讀者」的狀態，也不會被 commit(`.idea/workspace.xml` 通常已被 ignore)。
- **替代方案 `PropertiesComponent`**:只能存字串，得自己序列化整張表，也失去 IDE 的 state 生命週期管理，所以不採用。

Controller 端照抄 `viewProvider.ts` 的時機:

| 時機 | Controller 的動作 |
|---|---|
| `setStep` | 記錄進度 |
| `loadWalk(resume = true)` | 取進度，夾到 `[0, steps.size - 1]`,不跳轉 |
| `handleQuizSubmitted` | 先記錄作答，再清除進度。兩段各自 try/catch,失敗只記 log |
| `sendFileList` | 帶入 `progress` |

順手刪掉 `handle()` 裡「① 不持久化閱讀進度」的過期註解。

### 2. 頁面重新載入後的細節狀態：由 host 保管 shim state

做法分兩半:

- shim 的 `setState(s)` 除了寫進記憶體，也會把 `s` 經過一個**獨立的** `JBCefJSQuery` 送給 controller。
  - controller 以 `@Volatile var webviewState: String?` 保存原始 JSON 字串，只放記憶體，不持久化。
- `buildHtml()` 組頁面時，把 `webviewState` 注入 shim,作為 `state` 的初始值。

重新載入後的還原分工:

- walk 與 stepIndex:controller 既有的 `WalkLoaded(restored = true)` 回灌。
- quiz 作答、捲動、術語展開:`ui/` 讀 `getState()` 還原。
- 「細節狀態與當前導讀不符時捨棄」:`ui/state.ts` 已經實作，host 不判斷。

設計選擇的理由:

- **為何走獨立 query,不走 `postMessage`**:state 同步是 shim 與 host 之間的私事，不是 webview 的意圖。`shared/protocol.ts` 是訊息型別的單一定義處，不應為了 JetBrains 版的傳輸細節擴充。webview 程式碼也看不到這條通道，`ui/` 不必改。
- **節流**:`ui/main.ts` 在捲動時會頻繁呼叫 `setState`,所以 shim 以 trailing 200ms 只送最後一次。重新載入前最後 200ms 的捲動可能遺失，這可以接受。
- **為何不用 JCEF 的 localStorage / sessionStorage**:`http://codewalk.local/` 的儲存會跟著 JCEF 的 profile 跨專案共用，多個專案視窗會互相覆蓋，違反「多個專案視窗各自獨立」。放在 project service 的記憶體，天然就是每個專案一份。
- **清除時機**:`BackToList` 時清空。ui 在列表畫面送出的 state 本來就會覆寫，所以這只是保險。

### 3. 自檢核心:Kotlin 移植到 `selfcheck/` 套件，一個 TS 檔對一個 Kotlin 檔

| TS | Kotlin |
|---|---|
| `src/selfCheck/findings.ts` | `selfcheck/Findings.kt`:`Severity`、`FindingCode`(字串值與 TS 相同)、`Finding`、`WalkCheckResult`、`summarize` |
| `src/selfCheck/errors.ts` | `selfcheck/SelfCheckError.kt` |
| `src/selfCheck/checks.ts` | `selfcheck/Checks.kt`:位置層、錨定層、ref 層 |
| `src/selfCheck/index.ts` | `selfcheck/SelfCheck.kt`:`checkWalk(walkPath, repoRoot, git)` |
| `src/selfCheckTarget.ts` | `selfcheck/SelfCheckTarget.kt` |

移植時要守住的細節:

- **錨定層**直接呼叫既有的 `AnchorCheck.kt`(錨驗證已有 fixture 保證兩版一致)。`fileMissing` 一樣丟掉，避免同一個缺檔被算兩次。
- **讀檔切行**要與 TS 的 `split('\n')` 相同:保留 `\r`,檔尾換行會多出一個空字串。這會影響 `line-out-of-range` 的行數。
- **`extractSchemaErrorPath`** 移植同一條 regex。`WalkValidator.kt` 的錯誤訊息已由 schema fixture 保證與 TS 逐字一致，所以 path 也會一致。
- **JSON 解析**用 `Json.parseToJsonElement`(與 `WalkLoader.kt` 相同)。語法錯誤時回傳單一 `json-syntax` finding,`path` 為空。

repo root 的取法:IDE 入口一律用 `project.basePath`,與 VS Code 指令用 workspace root 一致。`findRepoRoot` 只有 CLI 需要，不移植。

### 4. ref 層的 git 查詢改為可注入，讓 fixture 能涵蓋 ref 判定

兩版的 `checkRef` 都改吃一個 git 查詢介面，提供三個查詢:是否在 git repo 裡、某個 commit 是否存在、HEAD 是什麼。實作上用 function-typed 參數，不另建 interface 類別。

- 預設實作:
  - TS 是現有的三個 `execFile('git', …)`。
  - Kotlin 沿用 `RefDrift.kt` 的 `GeneralCommandLine` 做法。
- fixture 用 `git.json` 描述假的狀態，例如 `{ "isRepo": true, "head": "abc", "commits": ["abc", "def"] }`。兩邊的 runner 各自把它包成假的查詢實作。

理由與取捨:

- **為何不在 fixture 中略過 ref 層**:fixture 目錄本身位在 codewalk 的 git repo 裡，真的跑 git 會讀到 codewalk 自己的 HEAD,預期結果會隨每次 commit 改變。完全略過的話，ref 層的四個 scenario(存在且等於 HEAD、不存在、存在但不是 HEAD、不是 repo)就只有各自的單元測試在守，兩版可能悄悄分歧。
- **對 VS Code 版的影響**:`checkWalk` 多一個有預設值的參數，CLI、指令、MCP 三個呼叫端都不用改，可觀察行為不變。
- 真的呼叫 git 的那一小段，由兩邊既有或新增的單元測試覆蓋。

### 5. 一致性 fixture 新增 `selfcheck/` 類別

每個案例一個目錄:

- `walk.txt`:導讀原文。用 `.txt` 是為了能放語法錯誤的 JSON,也不會被 Prettier 或 tsconfig 誤處理。
- `files/`:被引用的程式碼。
- `git.json`:假的 git 狀態。
- `expected.json`:預期結果。

`expected.json` 存 `ok`、`summary`,以及去掉 `message` 的 `findings`。`walk` 欄位是呼叫端傳入的路徑原樣回傳，也一併略去。

案例至少涵蓋:

- 全部通過
- `json-syntax`
- 多個 `schema-invalid`
- `file-missing`(有錨點與沒錨點各一)
- `line-out-of-range`
- `anchor-shifted`、`anchor-stale` 的兩種 reason、`anchor-absent`
- diff 項目不報 `anchor-absent`
- 同一缺檔只算一次
- `ref-unknown`、`ref-not-head`、非 git repo 時跳過
- CRLF 檔案
- 檔尾有無換行

產生器、`tests/conformance.test.ts`、`ConformanceTest.kt` 各加一個分支。

### 6. 自檢結果清單：首次使用時才出現的底部工具視窗

- **註冊方式**:在 `plugin.xml` 靜態宣告 id `CodeWalk Self-Check`,錨點在底部，與 Problems、Run 同區。factory 的 `shouldBeAvailable` 回傳 false,所以預設沒有按鈕;第一次顯示結果時才設為 `isAvailable = true`。
  - apply 時修訂：原本規劃第一次執行時以 `ToolWindowManager.registerToolWindow` 動態註冊，但 `verifyPlugin` 指出 2024.2 的 `registerToolWindow(RegisterToolWindowTask)` 是 internal 兼 override-only,配套的 `unregisterToolWindow` 也已 deprecated。改成靜態宣告加上「預設不可用」,目標(沒用過自檢的讀者看不到按鈕)不變，卸載時也由平台自動清理。
- **內容**是 Swing 元件，不用 JCEF:
  - 頂部一行摘要，文案沿用既有 key `selfCheck.summaryPassed`/`selfCheck.summaryFailed`。
  - 下方是 `Tree`,分「錯誤」「警告」兩組節點。
  - 每個葉節點顯示 `[code] path — message`,有 file 時附上 `file:startLine-endLine`。
  - 雙擊或按 Enter 時，用 `OpenFileDescriptor` 開啟受檢的 `.codewalk.json`,行號為 0,不開被導讀的程式碼檔案。
  - 每次執行都整棵替換 model,舊結果不殘留。
- **工具失敗**:沿用 VS Code 版，用 IDE 通知(`NotificationGroup`,balloon)顯示 `selfCheck.toolError`,不寫進清單。清單保留上一次的結果，與 VS Code 版的 Problems 面板行為一致。
- **選導讀**:`JBPopupFactory` 的清單彈窗，標題用 `selfCheck.pickWalkPrompt`。讀者取消就直接結束。沒有任何導讀時用通知顯示 `selfCheck.noWalksFound`。
- **執行緒**:在 controller 的 coroutine scope 中，以 `Dispatchers.IO` 跑 `checkWalk`,完成後切回 EDT 更新清單。不經過 controller 的 inbox,因為自檢不改變播放狀態，也不該排在步驟切換後面等待。

替代方案與理由:

- **在 `plugin.xml` 靜態宣告且預設可用**:沒用過自檢的讀者也會一直看到按鈕，所以不採用(改為預設不可用，見上方的修訂)。
- **作為 CodeWalk 工具視窗的第二個分頁**:播放器在右側，切到分頁就看不到播放中的步驟。讀者修完導讀後通常想同時看兩者，所以不採用。
- **接 IDE 內建 Problems 視圖的擴充點**:相關 API 在 2024.2 仍標為 internal / experimental,`verifyPlugin` 會報，所以不採用。

### 7. IDE 動作 `CodeWalk.SelfCheckWalk`

- 註冊在 `plugin.xml`,與既有四個動作同組。文字取 `selfCheck.commandTitle`,在 bundle 加中英兩份。
- `update()` 只要求專案存在，不看 `hasActiveWalk`(jetbrains-integration MODIFIED requirement)。
- 決定檢查對象:目前選中的編輯器檔案 → `controller.currentWalkPath`(新增唯讀 getter)→ 讓讀者選擇。順序照 `determineSelfCheckTarget`。

## Risks / Trade-offs

- **[風險] TS 核心多了注入參數，VS Code 版可能被誤改** → 參數有預設值，現有呼叫端不動。`src/selfCheck/index.test.ts` 與 CLI 測試照常要綠。
- **[風險] shim state 經 JSQuery 傳輸的量**:state 包含整份 quiz 作答與展開清單，通常只有幾 KB → 200ms 節流加上只存字串，不解析。若未來 state 變大，再改成只在 `visibilitychange` 時送出。
- **[取捨] 細節狀態只在記憶體** → IDE 重啟後不還原捲動與術語展開，只靠閱讀進度回到步驟，與 VS Code 版跨重啟的行為相同(VS Code 的 webview state 跨重啟也不保證)。
- **[風險] 頁面重新載入很難手動觸發** → 手動驗證時透過 registry 開啟 JCEF DevTools(`ide.browser.jcef.contextMenu.devTools.enabled`),在 DevTools 裡重新整理。tasks 的手動 checklist 會寫明步驟。
- **[取捨] 結果清單的「可用」狀態不跨 IDE 重啟** → 重啟後按鈕再次隱藏，下次自檢時才出現。清單本來就不留存結果，所以可以接受。
- **[取捨] 自檢不經過 inbox** → 讀者在自檢執行中切換步驟不會被阻塞。但如果自檢的對象是「播放中的導讀」,取路徑的瞬間與實際檢查之間可能已換了導讀。這種情況只會檢查到觸發當下的那份，可以接受。

## Migration Plan

- 沒有資料遷移:change ① 從未留存進度，workspace.xml 新增一個 component 即可。
- 回滾：移除 plugin 新版即可。workspace.xml 殘留的 `CodeWalkReadingProgress` component 會被 IDE 忽略。
