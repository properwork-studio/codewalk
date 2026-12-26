# Design

## Context

動機與範圍見 `proposal.md`。與設計有關的現況：

- 兩版各有一個 `findCodewalkFiles(workspaceRoot)`（`src/walkLoader.ts`、`WalkLoader.kt`），只讀根目錄 `.codewalk/` 第一層。面板列表、MCP `codewalk_list_walks`、自檢挑選清單都使用它，改這一處就會一起生效。
- 列表沒有快取：每次面板就緒、返回列表、清除作答紀錄都重新掃描。
- `WalkFileSummary.path` 是絕對路徑，合約約定 webview 原樣回傳、不自行解讀。
- webview 每次 `render()` 都重建整棵 DOM，焦點要自行還原（既有的 `restoreFileListFocus`）。
- `ui/` 由兩個編輯器共用，不能為 JetBrains 寫分支。

讀碼時發現三個既有問題，目前因為掃描很快、範圍很小而不明顯，擴大範圍後會被放大，本 change 一併處理：

1. **返回列表會先顯示「找不到導讀檔案」**：`ui/main.ts` 的 `onBackToList` 先畫空列表，再等 host 回覆。
2. **較慢的掃描結果可能蓋掉導讀（VS Code 版）**：host 並行處理訊息，`walkFileList` 若晚於 `walkLoaded` 抵達，畫面會被切回列表。JetBrains 版以單一佇列循序處理，沒有這個問題。
3. **一個檔案讀不到，整份列表就失敗（VS Code 版）**：`listWalkFiles` 的 `Promise.all` 沒有處理讀檔例外；JetBrains 版已有處理。

## Goals / Non-Goals

**Goals:**

- 兩版對同一個 workspace 得到相同的導讀集合與順序，並由 fixture 鎖住
- 只使用根目錄 `.codewalk/` 第一層的既有使用者，看到的列表外觀不變
- 樹狀呈現與掃描、協定脫鉤：退回單層標題時只需要改 `ui/`

**Non-Goals:**

- 檔案監看與自動更新：維持進入列表時重新掃描
- 掃描結果快取、數量上限、虛擬捲動
- 其餘見 `proposal.md` 的 Out of Scope

## Decisions

### 1. 自行走訪目錄，不用編輯器的檔案索引

兩版各自以標準檔案 API 遞迴走訪（Node `readdir({ withFileTypes: true })`、Java `Files.list`）。

- **不用 `vscode.workspace.findFiles` 與 IntelliJ `FilenameIndex`**：前者受使用者的 `files.exclude` 影響，後者受索引狀態與專案排除設定影響，兩版結果無法保證一致。`walkLoader.ts` 也會因此依賴 `vscode`，失去單元測試能力。
- **不用 glob 套件**：規則只有「檔名結尾＋略過目錄」，不值得新增依賴。

以原型實測（2026-12-26，開發機、本機磁碟）：

| 目錄 | 套用排除 | 走訪目錄數 | 耗時 |
|---|---|---|---|
| 本 repo | 是 | 390 | 3–4 ms |
| 本 repo | 否 | 6,093 | 91 ms |
| 多個專案的上層目錄 | 是 | 4,628 | 38–99 ms |
| 多個專案的上層目錄 | 否 | 90,920 | 約 1.8 s |

排除規則是效能的關鍵；套用後不需要快取或上限。

### 2. 納入與排除規則

走訪時依下列順序判斷：

1. 檔名以 `.codewalk.json` 結尾的檔案納入。同名結尾的**目錄**不是導讀。
2. 名為 `.codewalk` 的目錄一律進入，其下所有層級**不套用排除規則**。讀者可能用 `.codewalk/build/` 當作「建置系統」主題的分類。
3. 其他目錄符合任一條件就略過（名稱完全相符、區分大小寫）：
   - `node_modules`、`dist`、`build`、`out`、`target`
   - 名稱以 `.` 開頭
4. 不跟隨指向目錄的 symbolic link，避免循環與重複。例外是根目錄的 `.codewalk` 本身，因為現況可以是連結。指向檔案的連結照常納入，與現況相同。
5. 無法讀取的目錄安靜略過，不影響其他結果。

**為什麼排除所有點開頭的目錄，而不是逐一列舉**：`.git`、`.gradle`、`.venv`、`.next`、`.idea` 都是工具產物，逐一列舉會一直補不完。`.claude/worktrees/` 這類 git worktree 更會帶來整份重複的導讀。代價是放在 `.github/` 等目錄的導讀不會列出，但可以改放任一 `.codewalk/`。

**為什麼不排除 `vendor`、`bin`、`coverage`**：這些名稱也常是正式的原始碼目錄。漏掉使用者的導讀，比多列出幾份更難察覺。

排除名稱定義在 `src/walkLoader.ts` 與 `WalkLoader.kt`，各一個常數，由 fixture 確保一致。

**排序**：以 workspace 相對路徑（正斜線）依 UTF-16 code unit 比較。這與目前檔名排序的規則相同，因此既有列表的順序不變。

### 3. 協定新增 `relativePath`

`shared/protocol.ts` 的 `WalkFileSummary` 新增必填欄位，由 host 以既有的 `toWorkspaceRelativePath` 計算：

```json
{
  "type": "walkFileList",
  "files": [
    {
      "path": "/repo/packages/foo/.codewalk/tour.codewalk.json",
      "relativePath": "packages/foo/.codewalk/tour.codewalk.json",
      "title": "foo 模組導讀",
      "progress": { "stepIndex": 3 }
    }
  ]
}
```

錯誤情境：

| 情境 | 結果 |
|---|---|
| 格式錯誤，或掃描後檔案被刪除、讀不到 | 仍列出，`title` 退回檔名；點入顯示既有的錯誤畫面 |
| 整個 workspace 沒有導讀 | `files: []`，顯示空狀態 |
| 沒有開啟 workspace | 沿用既有的 `loadError` |

- `path` 仍是唯一的選取識別，`relativePath` 只供顯示與分組。
- **不由 host 送出樹狀結構**：樹是呈現方式。送平面清單，退回單層標題時就不必改協定與兩份 host，也不用維護兩份建樹邏輯。
- 協定是 host 與同版 webview 之間的內部訊息，新增必填欄位沒有相容問題。`codewalk_list_walks` 的回傳形狀不變。

### 4. 樹由 `ui/` 的純函式建立

新增 `ui/walkTree.ts`，輸入 `WalkFileSummary[]`，輸出資料夾與導讀節點。規則：

1. **省略共同的根**：所有導讀都在根目錄 `.codewalk/` 之下時，不顯示 `.codewalk` 這一層。全部在第一層時就是現在的平面列表；有子資料夾時，子資料夾直接出現在最外層。
2. **合併單一路徑**：資料夾只有一個子資料夾、且本身沒有導讀時，合併成一列，例如 `packages/foo/.codewalk`。
3. 同一層先列資料夾、再列導讀，各自維持 host 給的順序。

`FileListState` 只保留 `files` 與收合狀態，樹在渲染時推導，不另存一份。

### 5. 展開與收合狀態

- 預設全部展開。記錄「已收合的資料夾路徑」而不是「已展開的」，新出現的資料夾才會自然展開。
- 狀態放在 `ui/main.ts` 的模組變數，跨越列表重新載入與進出導讀。`createFileListState` 每次收到列表都會重建，不能只放在裡面。
- 不寫入 `setState`：該處只存單一份 `PersistedUiState`（綁定導讀的 `ref`）。webview 真的被重建時回到全部展開，屬可接受的退化。
- 收合資料夾時，若其中有展開的「更多動作」選單，一併關閉。

### 6. 列表的互動與視覺

**鍵盤**（焦點在列表的資料夾列或導讀標題上時）：

| 按鍵 | 行為 |
|---|---|
| ↑／↓ | 移到上一個／下一個可見項目 |
| → | 展開資料夾；已展開時移到第一個子項目 |
| ← | 收合資料夾；已收合或在導讀上時移到上層資料夾 |
| Enter／Space | 資料夾切換展開；導讀開啟（原生 `<button>` 行為） |

- 按住修飾鍵時不攔截，與走讀畫面的既有規則一致。「更多動作」選單展開時也不攔截。
- `render()` 後依項目路徑還原焦點，擴充既有的 `restoreFileListFocus`。
- **不使用 ARIA `tree` role**：導讀列內含接續、選單等多個按鈕，與 `treeitem` 的單一焦點模型衝突。採用巢狀 `<ul>`，資料夾列為帶 `aria-expanded` 的 `<button>`。

**視覺**：

- 導讀列沿用 `.codewalk-file-item-row` 及其作答、接續、選單元件。寬度不足時，這三個元件整組移到標題下一行（決策 7 的結論）。
- 資料夾列為新樣式：codicon `chevron-right`／`chevron-down` 加資料夾名稱，文字色 `--vscode-descriptionForeground`，焦點框 `--vscode-focusBorder`，hover 底色沿用 `--codewalk-hover-overlay`。都是既有變數，`LafThemeVars.kt` 不需新增對應。
- 每層縮排 `0.75rem`。合併後的長路徑可換行，完整路徑放在 `title`。

### 7. 退回單層標題的檢查點

樹狀版可操作後，在兩個編輯器約 300px 寬的側邊欄，以含有 monorepo 子專案與 `.codewalk/` 子資料夾的範例 workspace 人工檢視。符合任一情況就退回：

- 最深一層的導讀標題被擠成每行只剩幾個字
- 從開啟面板到點進常用導讀，需要反覆收合或捲動

**結論（2026-12-27）：保留樹狀，寬度不足時按鈕換行。** 以 300px 寬實測，同時有作答紀錄與進度的導讀，標題在第 3 層只剩 44px。主因是右側按鈕佔 121px：完全不縮排也只有 80px，退回單層無法解決。按鈕整組移到下一行後，標題不再與按鈕搶寬度。

若日後仍需退回單層，改動只在 `ui/walkTree.ts` 的輸出與樣式：每個含導讀的資料夾一個標題，顯示相對路徑，可收合。決策 1–3、5、8 與 fixture 都不受影響，但要同步修改 `walk-player` 的 spec。

### 8. 處理被放大的時序問題

- **載入中狀態**：`FileListState.files` 改為可為 `null`，代表尚未收到結果，此時顯示「正在尋找導讀…」。只有收到空陣列才顯示空狀態。
- **過期結果不送出（VS Code 版）**：`viewProvider` 為列表請求編號，掃描完成時若已有更新的列表請求，或已開始載入導讀，就捨棄結果。JetBrains 版循序處理，不需要。
- **面板重建時先還原導讀**：host 仍持有導讀時直接還原，不先掃描列表；讀者返回列表時本來就會重新請求。兩版一致。
- **單一檔案讀取失敗不影響整份列表**：VS Code 版比照 JetBrains 版處理讀檔例外。

### 9. 自檢挑選清單

VS Code 版 QuickPick 的說明文字由絕對路徑改為 workspace 相對路徑，讓不同子專案的同名檔案容易分辨。JetBrains 版已是相對路徑。檢查規則與檢查對象的判定不變。

### 10. 一致性 fixture

新增類別 `tests/conformance/walk-discovery/`，由 `scripts/gen-conformance-fixtures.ts` 產生。每個案例只存描述，兩邊的 runner 在暫存目錄建出檔案後執行：

```json
{
  "input": { "files": [".codewalk/a.codewalk.json", "node_modules/x/b.codewalk.json"] },
  "expected": [".codewalk/a.codewalk.json"]
}
```

**不把實際的 `*.codewalk.json` 放進 fixture 目錄**：它們會出現在本 repo 自己的導讀列表，而 `build/`、`node_modules/` 之類的案例也會被 `.gitignore` 擋掉。

案例涵蓋：多層子資料夾、`.codewalk/` 以外的位置、每一種排除、`.codewalk/build/` 不排除、同名結尾的目錄、排序、沒有任何導讀。symbolic link 與無權限目錄依賴作業系統，由兩邊各自的單元測試覆蓋。

### 修改清單

| 路徑 | 變更 |
|---|---|
| `src/walkLoader.ts` | 遞迴探索、排除規則、`relativePath`、讀檔例外處理 |
| `src/viewProvider.ts` | 捨棄過期列表、重建時先還原 |
| `src/selfCheckCommand.ts` | 挑選清單顯示相對路徑 |
| `shared/protocol.ts`、`shared/i18n.ts` | `relativePath`；載入中文案、空狀態文案不再提 `.codewalk/` |
| `ui/walkTree.ts`（新增） | 建樹純函式 |
| `ui/render/fileList.ts`、`ui/state.ts`、`ui/main.ts`、`ui/theme.css` | 樹狀渲染、收合狀態、鍵盤與焦點、載入中 |
| `jetbrains/…/WalkLoader.kt`、`WalkPlayerController.kt`、`protocol/Messages.kt` | 對應上述 host 變更 |
| `scripts/gen-conformance-fixtures.ts`、`tests/conformance.test.ts`、`ConformanceTest.kt` | 新 fixture 類別 |
| `openspec/decisions.md`、`docs/modules/`、README | 存放位置改為建議、已知限制 |

列表文案由 webview 顯示，只存在 `shared/i18n.ts`，JetBrains 版的 `CodeWalkBundle` 不需修改。

## Risks / Trade-offs

- **[網路磁碟或超大型 repo 掃描較慢]** → 有載入中狀態，且過期結果會被捨棄，不會誤顯示空列表或蓋掉導讀。實際遇到再評估快取。JetBrains 版掃描期間，面板的其他操作會排隊等待。
- **[固定清單誤排除正常導讀]**，例如放在 `build/` 原始碼目錄旁 → 放進任何未被排除位置的 `.codewalk/` 即可；規則寫進 README。
- **[列出測試樣本等非給讀者看的導讀]** → 這是選擇掃描整個 workspace 的代價；樹狀分組讓它們集中在各自的資料夾，可以收合。
- **[子專案導讀列得出來卻無法跳轉]** → 已定案不改路徑基準，寫進 README 已知限制。沿用既有的跳轉失敗訊息。
- **[列表畫面新增方向鍵行為]** → 只在焦點位於列表項目時生效，不影響走讀畫面的快捷鍵。
- **[兩版走訪實作不同步]** → 由 `walk-discovery` fixture 把關。

## Migration Plan

沒有資料遷移。作答紀錄與閱讀進度的識別方式不變，既有紀錄繼續有效。需要回復時，還原程式碼即可，使用者的導讀檔不受影響。

## Open Questions

（無。proposal 的六題已由決策 1、2、4、5、8 與「錯誤情境」表定案；樹狀或單層標題由決策 7 的檢查點決定。）
