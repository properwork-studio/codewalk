# Proposal

## Why

讀者目前只看得到 workspace 根目錄 `.codewalk/` 第一層的導讀。只要把導讀放進子資料夾分類，或放在 monorepo 的子專案裡，它就不會出現在列表，也沒有任何提示，讀者會以為導讀不存在。

導讀變多之後，單一平面列表也很難看出哪一份屬於哪個主題或模組。

## What Changes

- **擴大探索範圍**：列出 workspace 內所有檔名以 `.codewalk.json` 結尾的檔案，不限於 `.codewalk/` 目錄，也不限層數。
- **固定排除清單**：掃描時略過 `node_modules`、`.git`、`dist`、`build` 等依賴套件、版控與建置產物目錄。根目錄的 `.codewalk/` 一律掃描。兩個編輯器版本使用同一份清單。
- **導讀列表改為樹狀巢狀**：依導讀所在的資料夾分層，資料夾可展開與收合，操作方式比照編輯器的檔案總管，並可用鍵盤操作。
  - 只顯示含有導讀的資料夾
  - 既有的作答結果、接續入口與選單維持在各導讀項目上，行為不變
  - **退路**：完成可操作的版本後，在實際側邊欄寬度下人工檢視；若縮排太深或點擊次數太多，改為「單層標題（顯示相對路徑）、可收合」，並同步修改 spec
- **共用同一份探索結果的功能一併擴大**：agent 查詢導讀清單、自檢指令的挑選清單，與面板列出的導讀一致。
- **VS Code 版與 JetBrains 版同步支援**，以一致性 fixture 鎖住探索規則（納入、排除、排序）。

無 **BREAKING** 變更：`.codewalk.json` 格式不變，既有 `.codewalk/` 第一層的導讀照常列出。

## Capabilities

### New Capabilities

（無）

### Modified Capabilities

- `walk-player`：
  - 「載入導讀檔案」的掃描範圍由 `.codewalk/` 目錄改為整個 workspace，並加入排除規則；空狀態的條件改為「整個 workspace 找不到任何導讀」
  - 新增導讀列表依資料夾樹狀呈現、展開與收合的 requirement
- `jetbrains-integration`：「CodeWalk 面板入口」與其 scenario 目前寫明只列出 `.codewalk/` 目錄，改為依 `walk-player` 的新規則
- `agent-bridge`：「agent 可列出目前 workspace 可播放的導讀」的 scenario 以 `.codewalk/` 為前提，改為整個 workspace，並維持與面板列表一致

`walk-selfcheck` 的檢查規則不變，預期不需要 delta；spec 階段確認挑選清單的措辭後定案。

## Out of Scope / Non-goals

- **改變步驟檔案路徑的基準**：`file` 仍一律相對於 workspace 根目錄。已知限制：只開啟子專案時寫的導讀，改從 monorepo 根目錄開啟會列得出來，但步驟無法跳轉
- 排除規則的使用者設定，以及讀取 `.gitignore`
- multi-root workspace：維持只處理第一個 workspace 資料夾的現況
- 在列表中搜尋、篩選、重新命名、搬移或刪除導讀
- 改變導讀的建議存放位置：產生器仍應寫入根目錄的 `.codewalk/`
- 產生導讀（沿用 MVP 期禁令）

## Open Questions

以下留待 design 階段決定，括號內為目前傾向：

- **排除清單的完整內容**：除了上述四個，還要包含哪些目錄（例如 `out`、`target`、`.gradle`、`.venv`）？名稱太通用的目錄可能誤排除正常的導讀
- **樹的預設狀態**：初次開啟時全部展開或收合？收合狀態要記住多久？（傾向預設全部展開，同一個編輯器工作階段內記住）
- **減少縮排的方式**：中間只有單一子資料夾時，是否合併成一列（如 `packages/foo/.codewalk`）？（傾向合併，可直接降低觸發退路的機會）
- **只有根目錄 `.codewalk/` 有導讀時**：是否省略資料夾層，維持現在的平面外觀？（傾向省略，既有使用者不會多一次點擊）
- **大型 repo 的掃描成本**：是否需要載入中狀態、快取或數量上限？symbolic link 是否跟隨？（傾向不跟隨，避免循環）
- **格式錯誤的檔案**：目前會以檔名列出，點入可看到錯誤。範圍擴大後是否沿用？（傾向沿用）

## Impact

- **VS Code host（`src/`）**：`walkLoader.ts` 的 `findCodewalkFiles` 改為遞迴掃描；`viewProvider.ts`、`mcpServer.ts`、`selfCheckCommand.ts` 都使用它的結果。自檢挑選清單目前以檔名為主要標示，同名導讀變多後需確認是否容易分辨
- **JetBrains host（`jetbrains/`）**：`WalkLoader.kt` 對應修改；`WalkPlayerController.kt`、`McpServer.kt`、`SelfCheckService.kt` 使用它的結果
- **協定（`shared/protocol.ts`）**：`WalkFileSummary` 只有絕對路徑，且約定 webview 不自行解讀，因此預期要新增供分組用的相對路徑資訊
- **webview（`ui/`）**：`render/fileList.ts`、`state.ts`、`main.ts`、`theme.css`；兩個編輯器共用同一份。若新增 `--vscode-*` 變數，要同步更新 `LafThemeVars.kt`
- **一致性 fixture**：`tests/conformance/` 新增導讀探索類別，連同產生腳本與兩邊的測試
- **repo 內部工具**：`scripts/relocate-anchors.mjs` 與 `tests/repoWalks.test.ts` 寫死根目錄 `.codewalk/`；本 repo 的導讀都在該處，預期不改
- **文件**：
  - `openspec/decisions.md`：「格式檔存目標 repo 的 `.codewalk/` 目錄」改為建議位置，不再是能否被讀到的條件
  - `docs/modules/`、README 中關於掃描位置的說明，並補上子專案路徑基準的已知限制
