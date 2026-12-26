# walk-selfcheck

**狀態**:開發中|**負責介面**:CLI `@properworkstudio/codewalk-check`(`cli/`)、編輯器指令 `codewalk.selfCheckWalk`(Problems 面板;JetBrains 版為動作 `CodeWalk.SelfCheckWalk` + `CodeWalk Self-Check` 工具視窗)、MCP 工具 `codewalk_check_walk`

## 用途

導讀產出後、交到讀者手上之前的自動檢查關卡。不論導讀是哪個 AI 或人手寫的,作者與產生導讀的 agent 都能在交件前驗一次「導讀指向的位置對不對」,不必等讀者播放時才發現行號或錨定內容錯了。只驗位置,不驗敘述是否正確。

## 功能清單

- 結構與必填欄位檢查,判定標準與播放器載入時相同;JSON 語法錯誤與結構錯誤分開回報,所有問題一次列完並各自帶位置 → [spec](../../openspec/specs/walk-selfcheck/spec.md)
- 位置檢查:步驟、snippet、diff 引用的檔案是否存在、行號是否超出檔案實際行數(沒填錨點的步驟也會檢查)→ [spec](../../openspec/specs/walk-selfcheck/spec.md)
- 錨定檢查:與播放時的失準偵測共用同一套判定;位移報警告並給出實際行號,找不到或出現多處報錯誤,沒填錨點報警告;diff 項目依格式本來就沒有錨點,不檢查 → [spec](../../openspec/specs/walk-selfcheck/spec.md)
- ref 檢查:`ref` 不是現存 commit、或不等於目前 HEAD 時報警告;不是 git repo 時整層跳過 → [spec](../../openspec/specs/walk-selfcheck/spec.md)
- 診斷結構:每筆問題帶嚴重度、穩定的問題識別碼(對外合約)、JSON 路徑、程式碼位置與說明;附錯誤/警告統計與通過判定(只看錯誤),單份與多份的輸出形狀一致 → [spec](../../openspec/specs/walk-selfcheck/spec.md)
- 自檢不判斷敘述、術語註解或 quiz 內容是否正確 → [spec](../../openspec/specs/walk-selfcheck/spec.md)
- CLI:可一次檢查多份導讀,退出碼 0 為通過、1 為導讀有錯誤、2 為工具本身沒跑成;支援 `--json`(結構化輸出)、`--strict`(警告也視為不通過)、`--root`(手動指定 repo 根目錄);輸出固定英文 → [spec](../../openspec/specs/walk-selfcheck/spec.md)
- 編輯器指令:依序檢查編輯中的 `.codewalk.json`、播放中的導讀,兩者都沒有時讓讀者從清單選一份(涵蓋整個 workspace,以相對路徑分辨同名檔案);診斷掛在導讀檔上(不掛程式碼檔),重跑時清掉舊結果,不影響面板播放狀態;讀者取消選擇時不執行、舊結果不動。VS Code 版與 JetBrains 版各有一個,判定規則相同 → [spec](../../openspec/specs/walk-selfcheck/spec.md)
- MCP 工具 `codewalk_check_walk`:唯讀,回傳與 CLI `--json` 完全相同的結構;導讀不存在時回傳可區分的「無法執行」結果 → [spec](../../openspec/specs/walk-selfcheck/spec.md)
- 三個入口共用同一個核心(`src/selfCheck/`),同一份導讀的判定結果必須一致;JetBrains 版的 Kotlin 移植以一致性 fixture 對齊 → [spec](../../openspec/specs/walk-selfcheck/spec.md)

## 主要流程

產生導讀(AI 或人手寫)→ 跑自檢(`npx @properworkstudio/codewalk-check <導讀>`、編輯器指令或 MCP 工具)→ 依問題識別碼與 JSON 路徑修正 → 重跑到沒有錯誤 → 作者仍自己讀一遍敘述 → 交件

## 資料實體

- `.codewalk.json`(由 [walk-player](./walk-player.md) 擁有,格式單點定義於 `shared/schema.ts`;本模組唯讀取用,不改檔)
- 診斷結果 `WalkCheckResult` / `Finding`(本模組擁有,定義於 `src/selfCheck/findings.ts`):問題識別碼清單是對外合約,新增或更名視同破壞性變更
- 錨定判定邏輯(與 [walk-player](./walk-player.md) 共用 `src/anchorCheck.ts` 的 `checkAnchorAgainstLines`)

## E2E 覆蓋

| Scenario 群 | 測試檔 | 狀態 |
|---|---|---|
| 四層檢查(結構、位置、錨定、ref)與只驗位置的界線 | `src/selfCheck/index.test.ts`(單元,每個測試各自建臨時 git repo) | ⚠️ 部分 |
| CLI 退出碼、`--json`/`--strict`/`--root`、多份輸出 | `src/cli.test.ts`(單元)、`src/cli.build.test.ts`(bundle 不含 `vscode`) | ⚠️ 部分 |
| 編輯器指令的檢查對象判定 | `src/selfCheckTarget.test.ts`(單元) | ⚠️ 部分 |
| JetBrains 版與 CLI 判定一致 | `tests/conformance/selfcheck/`(16 案,`tests/conformance.test.ts` + `ConformanceTest.kt`) | ⚠️ 部分 |
| 編輯器指令呈現、MCP 工具、三入口一致 | —(手動 checklist:`openspec/changes/archive/2026-12-01-add-walk-selfcheck/tasks.md` 7.1,以 `.vsix` 正式安裝驗證) | ❌ 無 |

## 已知限制與技術債

- Problems 面板的診斷全部掛在導讀檔第 1 行,只靠訊息文字帶 JSON 路徑,人工修正要自己找位置;已排入 `docs/future-work.md` 第 4 項(2026-12-01)
- CLI 的 npm scope 註冊與首次 `npm publish` 尚未執行,需人工完成(見 `docs/release-checklist.md`)(2026-12-01)
- 結構錯誤一律歸成單一識別碼 `schema-invalid`,不再細分;有實際需求再拆(design.md Open Question 2)
- `scripts/relocate-anchors.mjs` 仍保有一份錨定判定的 JS 複本,沒有收斂;第三份實作出現時再處理(design.md 決策 11)
- 自檢通過不代表敘述正確——這是工具本質上的界線,不是缺陷

## 變更歷史

- 2026-12-01 `add-walk-selfcheck` 新增 `walk-selfcheck` capability:交件前自檢,四層檢查(結構、位置、錨定、ref)全部復用既有判定,只補上檔案存在與行號超界這塊;診斷以穩定的問題識別碼作為對外合約,退出碼把「導讀有問題」(1)與「工具沒跑成」(2)分開。三個入口共用 `src/selfCheck/` 核心:獨立 npm 套件 CLI(esbuild 第三條 entry,單檔零依賴,建置期擋住誤引入 `vscode`)、編輯器指令(Problems 面板)、MCP 唯讀工具 `codewalk_check_walk`。手動驗證時修正 diff 項目被誤報缺錨點的 bug;verify 時修正檔案不存在又有錨點的步驟被重複計成兩個錯誤的問題
- 2026-12-17 `reading-progress` 修改兩條 requirement 為雙平台措辭:編輯器指令補上 JetBrains 版與「讀者取消選擇」scenario,三入口一致補上 JetBrains 版與 CLI 對齊的 scenario。`checkWalk`/`checkRef` 改吃可注入的 git 查詢(預設行為不變),供一致性 fixture 以假 git 重現 ref 層(JetBrains 版本身見 [jetbrains-plugin](./jetbrains-plugin.md) 模組卡)
- 2026-12-27 `expand-walk-discovery` 編輯器指令的挑選清單隨尋找範圍擴大到整個 workspace,VS Code 版的說明文字由絕對路徑改為相對路徑;檢查規則與 spec 不變(見 [walk-player](./walk-player.md) 模組卡)
