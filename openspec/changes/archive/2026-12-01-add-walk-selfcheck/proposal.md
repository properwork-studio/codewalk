## Why

導讀產出後、交到讀者手上之前,**沒有任何一道自動檢查**。行號與 `anchor` 逐字內容是 AI 產導讀最容易錯的兩個欄位,而目前錯了要到**讀者播放時**才會被發現——面板顯示「這一步可能不可信」,但那時作者已經交件、讀者已經踩到。

`docs/future-work.md` 第 3 項把對策分成三層:產生當下就正確(CodeGraph,已完成)、**產完自檢(本 change)**、播放時偵測(`stale-step-detection`,已存在)。第 1 層有前提——目標 repo 得有 CodeGraph 索引,而那是使用者的決定,不能假設;第 3 層太晚——它保護的是讀者,不是作者。**中間這層是唯一「不論用什麼工具產、產完都能驗一次」的關卡**,也是唯一能在交件前把問題擋下來的位置。

repo 內現有的 `scripts/relocate-anchors.mjs` 補不上這個缺口:它的 `REPO_ROOT` 由腳本自身位置推出、只掃 CodeWalk 自己的 `.codewalk/`,是維護自帶導讀的內部工具,拿不到也給不了外部作者。

## What Changes

- 新增**導讀自檢核心**:輸入一份 `.codewalk.json` 與它所在的 repo 根目錄,輸出結構化診斷結果,涵蓋四層檢查
  - **schema 合法性**——復用 `shared/schema.ts` 的 `validateCodewalk`(既有規則已涵蓋必填欄位、型別、quiz `correctIndex` 落在選項範圍內、`optionExplanations` 長度相符等);JSON 語法錯誤與 schema 錯誤分開回報
  - **anchor 與行號**——復用 `src/anchorCheck.ts` 的 `matched` / `shifted` / `stale` 判定;**額外補上 schema 管不到的部分**:被引用的檔案是否真的存在、`endLine` 是否超出檔案實際行數(schema 只驗路徑字串形狀與行號是正整數,從不碰檔案系統)
  - **內容完整性**——schema 之外的軟性提醒:step 或 snippet **缺 `anchor`**(缺了等於讓第 3 層播放時偵測失效,是自檢最該指出的事)、diff item 引用的檔案不存在
  - **ref 有效性**——`ref` 是否為該 repo 中存在的 commit、是否與現行 HEAD 相同(產完當下就對不上 HEAD,通常代表 `ref` 填錯而非漂移)
- 新增 **CLI 入口**:吃導讀檔路徑,輸出人可讀的報告 + exit code;加 `--json` 時輸出**結構化診斷 JSON**,讓產生它的 agent 直接讀結果去修那幾步
- 新增 **extension 指令**:在 VS Code 內對指定(或目前播放中)的導讀跑同一套檢查,結果呈現在編輯器內
- **更新兩份 `docs/authoring-walks`(中/英)**:在產生流程末端加入「產完跑自檢、有問題先修再交件」的步驟——工具不被呼叫等於沒做
- **不做自動修復**(`--fix` / `--write`):自檢**只報告、不改檔**。修不修、怎麼修交給產生它的 agent 或作者決定,沿用「extension 準備結構化脈絡交出去,自己不代 AI 做決定」的既有哲學;機械對齊的需求已由 `relocate-anchors` 覆蓋
- **不改 `.codewalk.json` 格式**:自檢不新增任何欄位,純讀取既有內容

## Capabilities

### New Capabilities

- `walk-selfcheck`:對一份 `.codewalk.json` 執行交件前驗證的行為合約——檢查哪四層、每層各自的判定規則、診斷結果的結構與嚴重度分級、CLI 與 extension 兩個入口各自的呈現與 exit code 語意

### Modified Capabilities

(無——播放端行為完全不變。自檢是產出側的獨立關卡,不動 `walk-player` 的載入/播放,也不動 `stale-step-detection` 的播放時判定;兩者共用同一套 anchor 判定邏輯,但那是實作復用,不是 requirement 變更)

## Impact

- **新增自檢核心模組**(暫定 `src/selfCheck.ts` 及其測試):必須同時被 CLI(Node,不能 `import vscode`)與 extension host 使用。`src/anchorCheck.ts` 已是「用 `node:fs`、不碰 `vscode`」的先例,核心放哪一層依此收斂(design 決定,`shared/` 因供 webview 使用而不能碰 `node:fs`)
- **新增 CLI 進入點**與 `package.json` 的 `bin` / `files` / `scripts` 欄位——外部 repo 怎麼取用這支 CLI(VSIX 內附路徑、npx、或 repo 內腳本)是 design 的待決項,會直接影響打包設定
- **`package.json` 的 `contributes.commands`** 新增一個指令;若結果要進 Problems 面板則需 `vscode.languages.createDiagnosticCollection`
- **`shared/i18n.ts`**:extension 指令面向的訊息需雙語,依既有 l10n 機制補字串(CLI 端語言策略另議,見 Open Questions)
- **不動** `shared/schema.ts` 欄位定義(僅呼叫既有 `validateCodewalk`)、不動 `shared/protocol.ts`(自檢不經過 webview)、不動 `src/anchorCheck.ts` 的既有匯出行為
- **`docs/authoring-walks.md`、`docs/authoring-walks.zh-TW.md`** 各加一節;`docs/future-work.md` 第 3 項第 2 層狀態更新
- `scripts/relocate-anchors.mjs` 的判定邏輯與自檢核心高度重疊(腳本自己的註解就寫明「與 `src/anchorCheck.ts` 一致」)——**要不要收斂成同一份**是 design 題,不是本 change 的承諾

## Out of Scope

- **自動修復**(`--fix`)——明確不做,理由見上
- **CI 整合**(GitHub Action、pre-commit hook)——自檢核心具備 exit code 後,誰要接進 CI 是使用者的事,本 change 不提供設定範本
- **本 repo `.codewalk/` 的維護流程改動**——`pnpm relocate-anchors` 與 `tests/repoWalks.test.ts` 維持現狀,除非 design 決定收斂共用核心
- **產生端的提示詞改動**——第 1 層(CodeGraph 填行號)已完成,本 change 只在文件層面把自檢串進流程,不重寫產生策略
- **多份導讀批次檢查的進階功能**(如整個 `.codewalk/` 目錄的覆蓋率報表)——單檔檢查先落地;是否支援一次吃多個路徑由 design 決定,但不做統計報表

## Open Questions

1. **範圍要不要拆成兩個 change**——「CLI + extension 指令都做」加上四層檢查,單一 change 偏大。可能的切法:CLI 與文件先落地(它才是 future-work 指名的那一層),extension 指令另開。**design 階段依實際工作量攤開再決定,不預設拆或不拆**
2. **核心邏輯落在哪一層**——`shared/` 供 webview 使用,不能碰 `node:fs`;`src/` 目前是 extension host 的家,但 `anchorCheck.ts` 已證明「Node 可用、不依賴 vscode」的模組住在這裡沒問題。是沿用 `src/` 還是另立一層,牽動 CLI 的打包方式
3. **CLI 怎麼被外部作者取用**——VSIX 內附一支腳本(要讓人知道路徑)、發成獨立 npm 套件走 `npx`(多一個發佈管道要維護)、或只在 `docs/authoring-walks` 教人複製一段程式碼(最差)。這題決定了自檢實際會不會被跑
4. **診斷結果的嚴重度分級**——`stale` 明顯是 error;`shifted`(只是位移,內容仍對得上)、缺 `anchor`、`ref` ≠ HEAD 算 error 還是 warning?這直接決定 exit code 何時非零,而 exit code 決定 agent 會不會停下來修
5. **CLI 輸出的語言**——extension 端有既有 l10n 機制可循,CLI 端是跟隨 `process.env.LANG`、固定英文(對象是產生器與 agent)、還是也吃 `shared/i18n.ts`
6. **extension 指令的結果呈現位置**——Problems 面板(可點擊跳行,但語意上導讀不是「程式碼問題」)、輸出頻道、還是導讀面板內
