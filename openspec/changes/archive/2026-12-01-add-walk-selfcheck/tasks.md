**建議開發方式**:主體是**不碰 `vscode` 的純邏輯**(`src/selfCheck/`),比照 `src/anchorCheck.ts`、`src/askAgentPrompt.ts` 的既有模式走 **tdd skill**(red-green-refactor)——判定規則全部可用假的檔案內容與 fixture 導讀測到,不需要 Extension Development Host。三個入口是薄接線:CLI 是新的建置產物(esbuild 第三條 entry),extension 指令與 MCP 工具碰 `vscode` API 與實際 I/O,不新增 mock 基礎設施,留給任務 7.1 的手動 checklist 驗證,與 `viewProvider.ts`、`mcpServer.ts` 的既有測試策略一致。

**切片順序刻意讓 CLI 最早可跑**:任務群 1 完成後 `node cli/dist/index.js <導讀>` 就是一個能用的工具,之後每加一層檢查都能立刻用它端到端驗證。核心先於入口不是「先做完 API 再做 UI」——spec 有一條「三個入口的判定結果一致」,反過來從入口開始切,判定邏輯必然漏進入口層。

---

## 1. 第一個可跑的切片:核心骨架 + CLI(結構層)

對應 spec Requirement「自檢檢查導讀的結構與必填欄位」「命令列入口以退出碼區分導讀問題與工具失敗」,以及「自檢結果具備可程式判讀的穩定結構」的欄位形狀。

- [x] 1.1(AFK, TDD)新增 `src/selfCheck/findings.ts`:定義 `Severity`、`Finding`(`severity` / `code` / `path` / `file` / `startLine` / `endLine` / `message` / `detail`)、`WalkCheckResult`(`walk` / `ok` / `summary` / `findings`)三個型別,以及**問題識別碼常數表**(design.md 決策 4-5 列出的全部 code:`json-syntax`、`schema-invalid`、`file-missing`、`line-out-of-range`、`anchor-stale`、`anchor-shifted`、`anchor-absent`、`ref-unknown`、`ref-not-head`)。JSDoc 必須寫明「`code` 是對外合約,新增或更名視同破壞性變更」——這份型別是三個入口與 agent 的共同語彙。
- [x] 1.2(AFK, TDD)新增 `src/selfCheck/index.ts` 的 `checkWalk(walkPath, repoRoot)`:讀檔 → `JSON.parse`(失敗回傳單一 `json-syntax` finding 並**不執行其餘各層**)→ `validateCodewalk`(失敗時把 `errors: string[]` 逐條轉成 `schema-invalid` finding,從錯誤訊息開頭反解 `path`,反解不到就留空並原文照登 message)→ 組出 `WalkCheckResult`。測試涵蓋 scenario「結構完全正確」「不是合法 JSON」「多個欄位同時有問題(三個問題全部列出且各自帶位置)」。
  - **實作筆記**:額外新增 `src/selfCheck/errors.ts` 的 `SelfCheckError`(帶 `reason: 'file-not-found' | 'repo-root-not-found'`),`checkWalk` 讀檔失敗時 throw 它——與「導讀有問題」的 finding 明確分開,對應決策 5 的 exit code 分工。`checkWalk` 因 ref 層需要 `git` 而是 async。
- [x] 1.3(AFK)新增 `src/cli.ts`(可測試的核心:`run(argv)`)與 `src/cliMain.ts`(process 入口,呼叫 `run` 並設 `process.exitCode`)、`esbuild.js` 第三條 entry(`src/cliMain.ts` → `cli/dist/index.js`,`platform: node`、`format: cjs`、bundle 成單檔):解析參數、依 design.md 決策 3 從導讀檔往上找最近的 `.git` 判定 repo root、呼叫 `checkWalk`、輸出人可讀報告(逐項:嚴重度、位置、說明)、依 design.md 決策 5 回傳 exit code(0 / 1 / 2)。**exit 2 專用於工具失敗**(檔案不存在、參數錯、找不到 repo root),訊息必須明說是工具無法執行而非導讀有問題。輸出固定英文(決策 10)。涵蓋 scenario「導讀通過檢查」「導讀有錯誤」「指定的導讀檔不存在」「無法判定 repo 根目錄」。
  - **實作筆記**(偏離原規劃)：拆成 `cli.ts`(純邏輯,`export async function run()`)與 `cliMain.ts`(唯一有 top-level side effect 的檔案)兩支,而非單一 `cli.ts`。原因:`run()` 需要被 vitest 直接 import 測試 exit code/輸出,若把 `process.exit`/`.then()` 留在同一支檔案的頂層,測試環境載入該模組就會觸發真正的行程副作用。esbuild entry 相應改指向 `cliMain.ts`。用實際 `.codewalk/` 導讀端到端跑過 `node cli/dist/index.js`,行為與人工驗證一致。
- [x] 1.4(AFK)新增測試用 fixture:`tests/fixtures/selfcheck/` 放數份導讀(全對、schema 壞、JSON 語法壞),並在 `tsconfig.json` 的 include 確認涵蓋——`vitest` 走 esbuild 不做型別檢查,漏掉 include 會讓這批檔案安靜地脫離 `pnpm typecheck`(`decisions.md` 已記過這個坑)。
  - **實作筆記**(偏離原規劃):改用 `refDrift.test.ts` 既有的「每個測試各自建立一個臨時 git repo」模式(`mkdtemp` + `git init` + 寫檔 + commit),而非靜態 fixture 目錄。理由:anchor 層與 ref 層的判定需要行號、檔案內容、commit SHA 三者互相對齊且可控(位移、找不到、有歧義、ref 是否等於 HEAD 等情境),靜態單一 fixture 檔案無法同時服務所有情境,臨時 repo 反而更貼近每個 scenario 實際要驗的狀態。`tests/fixtures/selfcheck/` 未建立,tsconfig include 無新增項目,原本擔心的坑不適用。

## 2. 其餘三層檢查

每一項完成後都能立刻用任務 1.3 的 CLI 端到端驗證。

- [x] 2.1(AFK, TDD)`src/selfCheck/checks.ts` 新增**位置層**:對每一處引用程式碼的位置(步驟、snippet item、diff item)檢查檔案存在(`file-missing`,error)與 `endLine` 不超出實際行數(`line-out-of-range`,error)。檔案內容讀取集中在一處並快取,比照 `buildAnchorReport` 的每檔只讀一次。涵蓋 scenario「引用的檔案不存在」「行號超出檔案實際行數」「沒有錨點的步驟仍受此層保護」。
- [x] 2.2(AFK, TDD)新增**錨定層**:對每一處帶 `anchor` 的引用呼叫既有 `checkAnchorAgainstLines`(**復用,不重寫判定**),把四種 `AnchorStatus` 映射成 finding——`matched` 不產生項目、`shifted` → warning 並帶上實際行號、`stale/notFound` 與 `stale/ambiguous` → error 且 `detail.reason` 保留原因、`unanchored` → `anchor-absent` warning。涵蓋該 Requirement 全部 5 個 scenario。
  - **實作筆記(7.1 手動驗證時發現並修正的偏離)**:原始實作把 `diff` 項目也一併丟進這層判斷,但 `diff` 依 `shared/schema.ts` 的型別定義**本來就沒有 `anchor` 欄位**(用 `diffText` 當自己的快照),於是每份導讀裡的每個 `diff` 項目都會被誤報 `anchor-absent`,無從填起——跟 proposal.md 原始範圍「step 或 snippet 缺 anchor」(未提 diff)對不上,且當時沒有任何測試用 `kind: 'diff'` 的項目驗過這條路徑。已修正:`src/selfCheck/checks.ts` 的 `CodeRef` 加上 `kind` 欄位,`checkAnchors()` 對 `kind === 'diff'` 的引用整個跳過(不產生任何項目,包含 warning),`checkFileAndLineRanges()` 不受影響、繼續檢查 diff 項目的檔案是否存在。新增測試 `src/selfCheck/index.test.ts`「never reports anchor-absent for a diff item」釘住。
  - **實作筆記(/opsx:verify 時發現並修正)**:檔案不存在且該步驟有填 `anchor` 時,`checkAnchorAgainstLines` 回傳 `stale/fileMissing`,錨定層會再報一筆 `anchor-stale`,與位置層的 `file-missing` 重複計成兩個 error——違反 spec「引用的檔案不存在 → 回報一個錯誤層級的問題項目」。原測試用 `arrayContaining` 所以沒抓到;手動驗證的 fixture 該步驟剛好沒填 anchor,三入口交叉比對結論不受影響。已修正:`checkAnchors()` 遇到 `fileMissing` 直接略過(沒填 anchor 的步驟仍照常報 `anchor-absent`)。新增測試「reports exactly one error for a missing file even when the step has an anchor」以精確斷言釘住。
- [x] 2.3(AFK, TDD)新增 **ref 層**:以 `git cat-file -e <ref>^{commit}` 判定 commit 是否存在(不存在 → `ref-unknown` warning)、與 `git rev-parse HEAD` 比對(不同 → `ref-not-head` warning);目標目錄不是 git repo 時**整層跳過、不產生任何項目**。exec 失敗一律當作「無法判定」而非錯誤。涵蓋該 Requirement 全部 4 個 scenario。
- [x] 2.4(AFK, TDD)補一組測試釘住 **spec「自檢只驗證位置正確性,不判斷敘述內容」**:narration 與程式碼實際行為完全不符、但檔案/行號/錨定內容全對的導讀,判定必須通過。這條是防範圍蔓延的界線,要有測試守著。

## 3. CLI 的完整介面

對應 spec Requirement「自檢結果具備可程式判讀的穩定結構」的多份輸出,以及命令列入口的其餘 scenario。

- [x] 3.1(AFK, TDD)支援一次傳入多份導讀路徑,**輸出恆為陣列**(單份也是長度 1),整體 exit code 取最嚴重的那一份。涵蓋 scenario「一次檢查多份導讀」。
- [x] 3.2(AFK)`--json`:標準輸出只有可解析的結構化結果,不混入任何裝飾文字(進度、色碼、標題行一律走 stderr 或不輸出);退出碼規則與一般模式相同。涵蓋 scenario「要求結構化輸出」。
- [x] 3.3(AFK)`--strict`(warning 也回 1)與 `--root <dir>`(覆寫 repo root 判定)。涵蓋 scenario「只有警告時預設通過」「要求警告也視為不通過」。
- [x] 3.4(AFK)**建置期防護**(design.md 決策 12):CLI 那條 esbuild entry **不設** `external: ['vscode']`,讓誤引入在建置階段就解析失敗;另加一個測試斷言 `cli/dist/index.js` 產物不含 `require("vscode")`。這個錯誤在開發機不會被發現,只會在使用者第一次 `npx` 時炸。
  - **實作筆記**:測試(`src/cli.build.test.ts`)用 esbuild 的 `build({write:false})` 對 `src/cliMain.ts` 做記憶體內建置,斷言輸出不含 `require("vscode")`。手動驗證過:暫時在 `cli.ts` 加一行 `import * as vscode from 'vscode'`,建置立即報 `Could not resolve "vscode"` 且測試轉紅,確認防護機制與測試都真的有效,而非測試本身沒踩到判斷路徑。

## 4. 編輯器內的自檢指令

對應 spec Requirement「編輯器內可對導讀執行自檢並看到結果」全部 5 個 scenario。

- [x] 4.1(AFK, TDD)純函式:依 design.md 與 spec 定的優先序決定檢查對象——使用中編輯器是 `.codewalk.json` → 播放中的導讀 → 都沒有則回報「需要讀者選擇」。抽成純函式(輸入:使用中編輯器路徑、播放中導讀路徑)讓優先序可測,不把判斷埋進指令 handler。
  - **實作筆記**:`src/selfCheckTarget.ts` 的 `determineSelfCheckTarget()`,測試見 `selfCheckTarget.test.ts`(4 案例)。
- [x] 4.2(AFK)`package.json` 新增 `contributes.commands` 一則,`src/` 新增指令 handler:呼叫 4.1 決定對象(需要選擇時開 QuickPick 列出 workspace 可播放的導讀)→ 呼叫 `checkWalk` → 透過 `vscode.languages.createDiagnosticCollection` 呈現。**診斷一律掛在導讀檔上,不掛被導讀的程式碼檔**;MVP 全部落在導讀檔第 1 行,message 帶上 `steps[3]` 這類位置(決策 8——精確定位到 JSON 內行號需要換 parser,列為後續)。每次執行前先 `clear()`,涵蓋 scenario「重複執行時舊結果不殘留」。
  - **實作筆記**:`src/selfCheckCommand.ts` 的 `registerSelfCheckCommand()`,指令 id `codewalk.selfCheckWalk`,`extension.ts` 掛進 `context.subscriptions`。新增 `viewProvider.ts` 的 `getCurrentWalkPath()` 唯讀 getter(比照既有 `getCurrentStepSnapshot()` 的模式)取得播放中的導讀路徑。`checkWalk` 的 `repoRoot` 直接用 `workspaceRoot`——與播放器其餘邏輯一致把 workspace 根目錄當作 `file` 欄位的解析基準,不像 CLI/MCP 呼叫 `findRepoRoot()` 往上找 `.git`(那是為了處理 workspace 根目錄不明確的情境,extension 內 workspace 根目錄本來就是已知的)。手動驗證留給 7.1。
- [x] 4.3(HITL)摘要通知文案(`N errors, M warnings`)與 QuickPick 提示文字加進 `shared/i18n.ts`(繁英各一份);確認文案讓作者看得懂「警告不擋交件」這件事,不會誤以為導讀壞了。
  - **實作筆記**:先補上初版文案(`selfCheck.commandTitle`/`pickWalkPrompt`/`noWalksFound`/`summaryPassed`/`summaryFailed`/`toolError`,繁英各一份),失敗訊息明確寫「警告不會擋交件,但錯誤請先修正」。文案品味屬 HITL,留待人工過目微調用字。
- [x] 4.4(AFK)確認指令執行**完全不觸碰面板狀態**(不呼叫 `loadWalk`/`setStep`),涵蓋 scenario「自檢不改變面板播放狀態」。
  - **實作筆記**:`grep` 確認 `selfCheckCommand.ts` 對 `provider` 唯一的呼叫是唯讀的 `getCurrentWalkPath()`,符合設計。

## 5. MCP 工具

對應 spec Requirement「agent 可透過查詢介面對導讀執行自檢」全部 3 個 scenario。

- [x] 5.1(AFK)`src/mcpServer.ts` 的 `createMcpServer()` 新增第三個唯讀工具 `codewalk_check_walk`:參數 `walk`(workspace 相對路徑),經既有 `resolveInWorkspace()` 換算並擋路徑逸出,呼叫 `checkWalk` 後回傳**與 CLI `--json` 完全相同的結構**。工具描述明寫「唯讀,只報告不修復」——否則 agent 可能以為呼叫完就修好了。路徑不存在或逸出時回傳可與「導讀有問題」區分的「無法執行」結果。
  - **實作筆記**:額外新增 `zod` 為直接 `dependencies`(原本只是 `@modelcontextprotocol/sdk` 的間接相依,`registerTool` 的 `inputSchema` 需要 zod schema,pnpm 嚴格模式不允許 import 未宣告的間接依賴;鎖定 `4.4.3`,與 lockfile 既有解析版本一致,不引入新版本)。回傳形狀刻意包成 `[result]`(陣列包單一物件),與 CLI `--json` 的陣列輸出逐位元組一致;找不到導讀時回傳 `{toolError:true, message}`(非陣列),與正常結果在型別上可直接區分。

## 6. 發佈與文件

- [x] 6.1(HITL)新增 `cli/package.json`:`name` = `@properworkstudio/codewalk-check`、獨立版本號(**不跟隨 extension 版本**,決策 2)、`bin`、`files: ["dist"]`、`license`、`repository`。需要先在 npm 註冊 `@properworkstudio` scope——這步要人工做,無法 AFK。
  - **實作筆記**:檔案已備妥(`version: "0.1.0"`、`publishConfig.access: "public"`)。**npm scope 註冊與 `npm publish` 仍待你本人執行**——這步無法 AFK,見 `docs/release-checklist.md` 新增段落的操作步驟。
- [x] 6.2(HITL)`docs/release-checklist.md` 新增 CLI 發佈段落:發佈管道從兩條(Marketplace、Open VSX)變三條,並明寫版本連動規則——**只有 `.codewalk.json` 格式合約變動才需要跟 extension 一起 bump**,extension 改 UI 文案不必動 CLI。
  - **實作筆記**:內容已寫好(上線狀態表新增 npm 列、獨立段落說明版號連動規則與發佈步驟)。文案品味屬 HITL,可能需要你過目微調。
- [x] 6.3(HITL)兩份 `docs/authoring-walks`(`.md` 與 `.zh-TW.md`)加入「產完跑自檢再交件」的步驟:`npx @properworkstudio/codewalk-check <導讀路徑>`,並說明 exit code 語意與 `--json` 給 agent 用。**措辭必須寫明自檢只驗位置不驗語意**——自檢過了不代表敘述是對的,作者仍要自己讀一遍(design.md Risks)。
  - **實作筆記**:兩份文件皆已加入「Verify automatically before you finish」/「收工前先跑自動自檢」一節,置於既有手動檢查清單之前,並保留手動清單作為無網路時的退路。措辭品味屬 HITL,可能需要你過目微調。
- [x] 6.4(AFK)更新 `docs/future-work.md` 第 3 項:第 2 層(產完自檢)狀態改為已完成,並記錄第 2 層實際做出來的三個入口。
- [x] 6.5(AFK)確認 `scripts/relocate-anchors.mjs` 註解中「判定邏輯與 `src/anchorCheck.ts` 一致」的同步約定仍然成立(本 change 未改動 `anchorCheck.ts` 的判定,預期不需修改),並在該註解補一句指向自檢核心,說明現在有第三個消費端(決策 11)。
  - **實作筆記**:確認 `src/anchorCheck.ts` 本次未被修改,約定仍成立。已在腳本註解補一句,說明 `src/selfCheck/checks.ts` 是第三個消費端,且直接呼叫 `checkAnchorAgainstLines()` 而非另外重寫一份,同步約定不因此變成三方互相同步。

## 7. 驗證通過

- [x] 7.1(HITL)`pnpm test`、`pnpm typecheck`、`pnpm format:check`、`pnpm build` 全部通過;`pnpm relocate-anchors` 確認 repo 自身導讀未因本次改動失準。手動驗證 checklist:
  - **自動化部分已全數確認**:`pnpm test`(387 通過,含 2.2 實作筆記新增的 diff/anchor 測試)、`pnpm typecheck`、`pnpm format:check`、`pnpm build`、`pnpm relocate-anchors`(57/57 相符,0 待處理)全部乾淨。CLI 端到端跑過真實 `.codewalk/` 導讀,涵蓋下列前 7 項(單元測試 + 手動指令雙重驗證)。
  - **extension 指令與 MCP 改走 `.vsix` 正式安裝手動驗證,而非 Extension Development Host**——`--extensionDevelopmentPath` 這條 CLI 因使用者環境裝了第三方工具 `vscode-custom-css` 而失效(與 `openspec/changes/archive/2026-08-17-add-mcp-bridge/design.md` 決策 10 記錄的根因相同),改用 `pnpm build && pnpm package && code/cursor --install-extension codewalk.vsix` 這條路,驗證過程見下。
  - **手動驗證過程中發現並修正一個 bug**:`diff` 項目被 anchor 層誤報 `anchor-absent`(無法修正,因為 `diff` 本來就沒有 `anchor` 欄位),修法記在 2.2 的實作筆記;修正後重新 `pnpm build && pnpm package` 並重裝兩個編輯器的 VSIX 才繼續驗證。
  - 新增手動驗證用的壞導讀 fixture `tests/fixtures/selfcheck-manual/broken.codewalk.json`(未 commit,非本 change 交付物,刻意埋 `file-missing`/`line-out-of-range`/`anchor-stale`/`anchor-absent`/`ref-unknown` 五種問題各一,外加一個 `diff` 項目驗證上述修正不會誤報),同時供 extension 指令與 MCP 入口的驗證重複使用,也用來跑「三個入口判定結果一致」的交叉比對。
  - [x] CLI 對一份全對的導讀:exit 0,輸出顯示通過與警告數(單元測試 + 對 repo 自帶導讀手動驗證,目前兩份自帶導讀皆 0 error / 2 warning,exit 0)
  - [x] CLI 對 JSON 語法壞的導讀:回報語法錯誤且不執行其餘檢查,exit 1(單元測試涵蓋)
  - [x] CLI 對 schema 壞的導讀:多個問題一次列完,各自帶位置,exit 1(單元測試涵蓋)
  - [x] CLI 對「檔案不存在」「行號超界」「anchor 找不到」「anchor 出現多處」四種情況分別驗證判定與嚴重度(單元測試逐一涵蓋,含刻意驗證位移/找不到/多處三種 anchor 判定分支)
  - [x] CLI 對只有警告的導讀:預設 exit 0,加 `--strict` 後 exit 1(單元測試 + 手動驗證)
  - [x] CLI 傳入不存在的路徑、以及在非 repo 目錄執行:確認 exit 2 且訊息說明是工具無法執行(單元測試 + 手動驗證,兩種情境訊息分別為「Walk file not found」與「Could not find a repo root」)
  - [x] CLI `--json` 輸出可直接解析,單份與多份形狀一致(皆為陣列):單元測試 + 手動用 `python3 -m json.tool` 驗證單份長度 1、雙份長度 2
  - [x] 確認 `cli/dist/index.js` 可用 `node` 直接執行,且不需要 `node_modules`:手動從 `/tmp` 執行確認(cwd 外、且該路徑沒有 `node_modules`)
  - [x] extension 指令:編輯器開著 `.codewalk.json` 時檢查該份;非導讀檔但面板播放中時檢查播放中那份;兩者皆無時出現選擇清單 —— 使用者於 `.vsix` 正式安裝的 VS Code 手動驗證通過
  - [x] extension 指令:診斷掛在導讀檔上(不是被導讀的程式碼檔),修正問題後重跑舊項目消失 —— 使用者以 `tests/fixtures/selfcheck-manual/broken.codewalk.json` 手動驗證通過(連帶驗出並修正上述 diff/anchor-absent bug)
  - [x] extension 指令執行後,面板停留的步驟與捲動位置不變 —— 使用者手動驗證通過(程式碼層面已確認 `selfCheckCommand.ts` 對 provider 只呼叫唯讀 getter,見任務 4.4)
  - [x] MCP:用 Inspector 呼叫 `codewalk_check_walk`,確認回傳結構與 CLI `--json` 逐欄一致;對不存在的路徑確認回傳可區分的「無法執行」結果 —— 使用者以 MCP Inspector(Streamable HTTP,連到探索檔記錄的 port)手動驗證通過
  - [x] 同一份導讀分別從三個入口跑一次,確認問題項目識別碼、位置、嚴重度完全一致(spec「三個入口的判定結果一致」)—— 使用者對同一份 `broken.codewalk.json` 分別從 CLI `--json`、extension 指令(Problems 面板)、MCP(`codewalk_check_walk`)三邊跑過,7 筆 finding(3 error + 4 warning)逐欄一致,手動驗證通過
