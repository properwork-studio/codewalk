# Tasks

**建議開發方式**：

- **純邏輯**（探索規則、建樹、列表狀態）：走 **tdd skill**（red-green-refactor）。跨版行為以 `tests/conformance/walk-discovery/` 為共同的紅燈來源。
- **協定與 schema**：`shared/protocol.ts` 只新增 `relativePath`；`shared/schema.ts` 除了檔案位置的說明註解，不修改。過程中若發現必須改動 schema，先停下來回到 design。
- **webview UI**：DOM 渲染以 jsdom 測試（比照 `ui/render/fileList.test.ts`）；視覺直接實作，由 HITL 任務檢視。
- **編輯器接線**（`viewProvider.ts`、`WalkPlayerController.kt`）：碰平台 API，不新增 mock 基礎設施；能獨立判斷的邏輯抽成純函式測試，其餘收進 6.2、6.3 的手動 checklist。

**切片順序**：群 1、2 完成後，兩版都找得到所有導讀（列表仍是平面）。群 3 做出最小可操作的樹，**3.3 是決定樹狀或退回單層標題的檢查點，通過前不做群 4**，避免退回時白做。

**每個任務收工前**：跑 `pnpm test`、`pnpm typecheck`、`pnpm format`（動到 Kotlin 時加 `./gradlew test`），並同步更新 JSDoc／KDoc。若 `tests/repoWalks.test.ts` 因 anchor 失準變紅，以 `pnpm relocate-anchors --write` 對齊。

**VS Code 版一律安裝 VSIX 驗證，不用 F5**：這台機器的 Extension Development Host 會載入已安裝的舊版。執行 `pnpm build && pnpm package && code --install-extension codewalk.vsix --force`，再執行 Developer: Reload Window。

---

## 1. VS Code 版找得到所有導讀

對應 `walk-player`「載入導讀檔案」「導讀探索的排除範圍」，以及 `agent-bridge`「agent 可列出目前 workspace 可播放的導讀」。

- [x] 1.1（AFK, TDD）新增 fixture 類別 `walk-discovery`，並改寫 `src/walkLoader.ts` 的 `findCodewalkFiles`，使探索與排除的 scenario 可通過（design 決策 1、2、10）：
  - `scripts/gen-conformance-fixtures.ts` 產生案例；`tests/conformance.test.ts` 的 runner 在暫存目錄建檔後執行。
  - 案例涵蓋 design 決策 10 所列全部情境，每一個排除名稱至少一例。
  - **驗證**：fixture 全綠；repo 內沒有因 fixture 新增任何實際的 `*.codewalk.json`。
- [x] 1.2（AFK, TDD）補上依賴作業系統的單元測試與處理，使「符號連結形成循環」「其中一個目錄無法讀取」「其中一份導讀無法讀取」可通過：
  - 根目錄 `.codewalk` 本身為符號連結、指向檔案的連結，兩者照常納入。
  - `listWalkFiles` 處理讀檔例外，讀不到的檔案以檔名列出。
  - **驗證**：`src/walkLoader.test.ts` 對應測試綠燈。
- [x] 1.3（AFK）接上使用探索結果的兩個功能，使「導讀分散在子資料夾與子專案」可通過：
  - 以測試確認 `codewalk_list_walks` 回傳的路徑可被 `open` URI 的 `walk` 參數解析。
  - `src/selfCheckCommand.ts` 挑選清單的說明改為 workspace 相對路徑（design 決策 9）。
  - 空狀態文案（`shared/i18n.ts`，中英文）不再寫只找 `.codewalk/`。
  - **驗證**：`pnpm test` 綠燈；安裝 VSIX 後，子專案的導讀出現在列表並可載入。

## 2. JetBrains 版找得到相同的導讀

對應 `jetbrains-integration`「CodeWalk 面板入口」，以及「兩版得到相同的導讀集合與順序」。

- [x] 2.1（AFK, TDD）改寫 `WalkLoader.kt` 的 `findCodewalkFiles`，使「列出子專案的導讀」可通過：
  - `ConformanceTest.kt` 新增 `walk-discovery` runner，與 TS 版跑同一組案例。
  - 符號連結與無權限目錄補 Kotlin 單元測試，情境與 1.2 相同。
  - **驗證**：`./gradlew test` 綠燈；`./gradlew runIde` 中，同一個 workspace 列出的導讀與 VS Code 版相同。

## 3. 可操作的樹狀列表與形式檢查點

對應 `walk-player`「導讀列表依資料夾樹狀呈現」與「展開與收合導讀列表的資料夾」。

- [x] 3.1（AFK, TDD）`WalkFileSummary` 新增 `relativePath`，並新增 `ui/walkTree.ts` 建樹，使「樹狀呈現」中關於分層、省略 `.codewalk` 與合併路徑的 scenario 可通過（design 決策 3、4）：
  - 同步更新 `shared/protocol.ts`、`src/walkLoader.ts`、`Messages.kt`、`WalkLoader.kt` 與受影響的測試。
  - **驗證**：`ui/walkTree.test.ts` 對 spec 的四個分層 scenario 各有測試；`MessagesTest` 驗證新欄位。
- [x] 3.2（AFK, TDD）`ui/render/fileList.ts` 渲染樹並可點擊展開收合，使「收合資料夾」「進出導讀後保留收合狀態」「新出現的資料夾預設展開」「收合含有開啟中選單的資料夾」「資料夾內的導讀保留既有入口」可通過（design 決策 5、6）：
  - 資料夾列為帶 `aria-expanded` 的 `<button>`，樣式只使用既有變數。
  - 收合狀態轉移寫成 `ui/state.ts` 的純函式。
  - **驗證**：jsdom 與狀態測試綠燈；只有根目錄第一層導讀時，產生的列表結構與改動前相同。
- [x] 3.3（**HITL**）檢查點：決定保留樹狀，或退回單層標題（design 決策 7）：
  - 在 scratch 目錄準備範例 workspace：多個 monorepo 子專案、`.codewalk/` 內兩層子資料夾、長中文標題，部分導讀帶有作答紀錄與進度。
  - 在 VS Code（VSIX）與 `runIde` 中，以約 300px 寬的側邊欄檢視。
  - **保留樹狀**：記錄結論，繼續群 4。
  - **結論（2026-12-27）**：保留樹狀；寬度不足時，導讀列的按鈕移到標題下一行（design 決策 7）。
  - **退回單層**：先改寫 `walk-player` 的「樹狀呈現」與鍵盤 requirement、design 決策 4、6，並改寫群 4 的任務，再調整 `ui/walkTree.ts` 的輸出。

## 4. 鍵盤操作

對應 `walk-player`「以鍵盤操作導讀列表」。**3.3 完成後才開始。**

- [x] 4.1（AFK, TDD）實作方向鍵移動、展開與收合，使該 requirement 的三個 scenario 可通過：
  - 「目前焦點＋按鍵 → 下一個焦點或收合動作」寫成純函式測試，含到達首尾停在原處。
  - `ui/main.ts` 接線：修飾鍵按下或「更多動作」選單開啟時不攔截；不影響走讀畫面的快捷鍵。
  - 擴充 `restoreFileListFocus`，重繪後焦點回到同一項目。
  - **驗證**：純函式與 jsdom 測試綠燈；安裝 VSIX 後，只用鍵盤可完成「收合資料夾 → 移到導讀 → 開啟」。

## 5. 尋找期間的畫面狀態

對應 `walk-player`「尋找導讀期間的畫面狀態」。

- [x] 5.1（AFK, TDD）列表狀態區分「尚未收到結果」與「沒有導讀」，使「返回列表時尚未取得結果」可通過：
  - `FileListState.files` 可為 `null`，顯示尋找中的提示；`shared/i18n.ts` 新增中英文文案。
  - **驗證**：狀態與渲染測試涵蓋 `null`、空陣列、有導讀三種情況。
- [x] 5.2（AFK, TDD）捨棄過期的尋找結果，使「尋找期間開啟了導讀」可通過（design 決策 8）：
  - 是否送出結果的判斷抽成純函式測試；`viewProvider.ts` 在開始載入導讀與發出新的列表請求時，都讓先前的請求失效。
  - 面板重建且 host 仍持有導讀時，兩版都直接還原，不先掃描列表。
  - **驗證**：純函式測試綠燈；`reading-progress` 的既有測試維持綠燈；`runIde` 中重新載入面板頁面，仍回到原本的步驟。

## 6. 文件與驗證

- [x] 6.1（AFK）更新文件，讓使用者知道導讀可以放在哪裡：
  - `README.md` 與 `README.zh-TW.md`：建議位置仍是根目錄 `.codewalk/`；補上可用子資料夾分類、排除規則、「步驟路徑一律相對於 workspace 根目錄」的已知限制；修正疑難排解段落。
  - `docs/authoring-walks.md` 與中文版：檢查存放位置的說明，必要時同步修改。
  - `openspec/decisions.md`：「格式檔存目標 repo 的 `.codewalk/`」改為建議位置，並記錄排除規則的理由。
  - 檢查本 repo `.codewalk/` 導讀的敘述是否仍寫著「只讀 `.codewalk/`」；若已過時，列出位置交給使用者決定，不自行重新產生。
  - `docs/modules/` 留待封存後以 `/sync-module-docs` 更新。
- [x] 6.2（AFK）自動化驗證全部通過，並逐項回報結果：
  - `pnpm test`、`pnpm typecheck`、`pnpm format:check`、`cd jetbrains && ./gradlew test`
  - `pnpm relocate-anchors` 沒有待對齊的項目
  - `openspec validate expand-walk-discovery --strict`
- [x] 6.3（**HITL**）驗證通過（單元測試＋編輯器手動 checklist）。VS Code 版安裝 VSIX，JetBrains 版用 `runIde`，兩版各確認一次：
  - [x] 本 repo 的列表外觀與改動前相同，沒有資料夾列
  - [x] 範例 workspace 的導讀集合與順序兩版一致，`node_modules`、`dist`、`.claude` 內的導讀不出現
  - [x] 收合資料夾後播放其他導讀再返回，收合狀態仍在
  - [x] 子資料夾內的導讀：作答紀錄、接續入口、清除 Quiz 紀錄都正常
  - [x] 只用鍵盤可收合資料夾並開啟導讀；在走讀畫面，方向鍵仍為上一步／下一步
  - [x] 返回列表時不會閃過「找不到導讀檔案」
  - [x] 以 `open` URI 開啟子專案的導讀，面板停在該導讀
  - [x] 自檢挑選清單能分辨不同子專案的同名導讀
  - [x] 壞掉的導讀檔以檔名列出，點入顯示錯誤並可返回列表
  - [x] 淺色與深色主題下，資料夾列與焦點框都清楚可見
