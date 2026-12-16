# Proposal

## Why

JetBrains 版(change ① `add-jetbrains-player-core`)已經能播放導讀，但有兩個缺口:

- 讀者每次重開 IDE 都得從第一步重新找回位置，導讀列表也沒有「接續上次」的入口。VS Code 版從 `reading-progress` 上線後就沒有這個問題。
- 以 IntelliJ 為主力的作者寫完或改完導讀後，在 IDE 裡沒辦法驗證「導讀指向的位置對不對」,只能切到終端機跑 CLI,或交給讀者時才發現跳轉失準。

本 change 是 JetBrains 版三個 change 中的第二個(① 骨架 + 核心播放 → **② 閱讀進度 + 自檢** → ③ ask-agent + MCP + URI handler)。

## What Changes

- **閱讀進度(JetBrains 版)**:行為與 VS Code 版一致，具體包括:
  - 每份導讀各自留存讀者最後所在的步驟，重開 IDE 後仍在，並與導讀的 `ref` 一併留存
  - 導讀列表為有進度的導讀顯示「接續」入口，觸發後直接停在該步，不改動編輯器
  - `ref` 不符時視同沒有進度;步驟超出範圍時夾到最接近的有效步
  - 送出 quiz 後清除進度
  - 留存或清除失敗時一律靜默，不中斷閱讀
  - 進度只存在 IDE 的專案層設定，不寫入 `.codewalk.json`,也不與 VS Code 版同步
- **面板重建後還原閱讀位置(JetBrains 版)**:
  - 已有能力:tool window 隱藏與再顯示時，畫面與細節狀態(步驟、quiz 作答、捲動、展開的術語)已經由內嵌瀏覽器保留
  - 本 change 補上:面板頁面真的被重新載入時(例如內嵌瀏覽器重新整理或渲染程序重啟)也能還原，不退回導讀選擇畫面
- **導讀自檢(JetBrains 版)**:
  - 新增 IDE 動作「自檢導讀」,執行與 CLI 完全相同的四層檢查(結構、程式碼位置、錨定內容、釘住的 commit)
  - 檢查對象依序取:目前編輯器開著的 `.codewalk.json` → 面板正在播放的導讀 → 讓讀者從清單選擇
  - 結果呈現在專屬的「CodeWalk Self-Check」清單:
    - 依錯誤與警告分組，附數量摘要
    - 點選項目會開啟該導讀檔
    - 重跑時整份替換，舊結果不殘留
  - 自檢不改變面板播放狀態，不修改任何檔案
- **一致性 fixture 擴充**:新增自檢類別，讓 VS Code 版(TS)與 JetBrains 版(Kotlin)跑同一組輸入與預期問題項目。問題識別碼、位置與嚴重度兩版必須逐項一致。

無 **BREAKING** 變更:`.codewalk.json` 格式、`shared/protocol.ts` 訊息定義、自檢問題識別碼都不變，VS Code 版的可觀察行為也不變。

## Capabilities

### New Capabilities

(無)

### Modified Capabilities

- `jetbrains-integration`:
  - 新增「自檢結果在 JetBrains 版的呈現位置」requirement:專屬清單、分組摘要、點選開檔、重跑替換
  - 「CodeWalk 動作可由 IDE 的動作搜尋觸發」補上自檢動作。自檢動作不受「沒有載入導讀時停用」的限制，因為它可以檢查編輯器中的導讀檔或讓讀者挑選
- `walk-selfcheck`:
  - 「三個入口的判定結果一致」擴為涵蓋 JetBrains 版的編輯器動作，與 VS Code 版指令、CLI 得到相同的問題項目集合與通過判定
  - 「編輯器內可對導讀執行自檢並看到結果」的措辭維持平台中立，補上 JetBrains 版的 scenario
- `reading-progress`:各 requirement 已是平台中立措辭，預期只補 JetBrains 版的 scenario,尤其是「關閉 IDE 後進度仍在」與「面板內容重建後還原」。spec 階段若確認現有 scenario 已足以涵蓋，就不列 delta

## Out of Scope / Non-goals

- agent 透過查詢介面(MCP)執行自檢:JetBrains 版的 MCP bridge 留給 change ③。在 ③ 之前，walk-selfcheck「三個入口」在 JetBrains 版只有編輯器動作這一個入口，CLI 是跨平台的 Node 工具，不需要 JetBrains 版
- ask-agent 可設定的送出目標、URI handler:留給 change ③
- JetBrains 版自己的命令列自檢入口:CLI 已可在任何環境執行
- VS Code 版與 JetBrains 版之間同步閱讀進度或作答紀錄
- 自檢問題在 `.codewalk.json` 內的精確行號定位:VS Code 版也只指到檔案開頭，再靠欄位路徑找位置，兩版一致
- 編輯器內即時標註(annotator):不在打字時自動檢查，只在讀者觸發動作時執行
- 自檢的自動修復:自檢只報告，不修改導讀或程式碼
- 產生導讀(沿用 MVP 期禁令)

## Open Questions

- **自檢 fixture 的 git 層**:commit 檢查依賴真實 git repo 狀態，fixture 難以靜態描述。要在 fixture 中略過這一層、改由各自的單元測試覆蓋，還是用 fixture 描述「假的 git 查詢結果」?design 階段決定
- **面板內容重建的還原機制**:JCEF 的 `getState`/`setState` 目前只存在瀏覽器記憶體。內容真的重建時，狀態要改存在 project service 的記憶體(同一個 IDE 工作階段內有效即可，與 spec「同一個編輯器工作階段內」一致)還是其他位置?design 階段決定
- **自檢清單 tool window 的形式**:要獨立成一個 tool window,還是作為 CodeWalk tool window 的第二個分頁?獨立的 tool window 預設位置在底部，與 Problems 面板同區。design 階段決定
- **進度留存位置**:沿用 `AttemptStore` 的做法存在專案的 `.idea/workspace.xml`(預期如此),design 階段確認

## Impact

- **JetBrains host(`jetbrains/`)**:
  - 新增 `ProgressStore.kt`,對應 `src/progressStore.ts`
  - 新增 `selfcheck/`,對應 `src/selfCheck/` 的 checks、findings、errors、index
  - 新增自檢動作與結果清單 UI
  - 修改 `WalkPlayerController.kt`:
    - 列表帶上 `progress`
    - 處理接續、步驟變更與 quiz 送出時的進度留存
    - 在面板重建時提供還原狀態
  - 修改 `webview/WebviewHtml.kt`:shim 的 `getState`/`setState`
  - 修改 `plugin.xml`:新動作、可能新增 tool window
  - 修改 `CodeWalkBundle{,_zh}.properties`:新文案
- **一致性 fixture**:`tests/conformance/` 新增自檢類別，修改 `scripts/gen-conformance-fixtures.ts`、`tests/conformance.test.ts`、`ConformanceTest.kt`
- **webview(`ui/`)與協定**:預期零修改。接續入口與 `progress` 欄位是既有協定，VS Code 版已在使用
- **文件**:`docs/modules/jetbrains-plugin.md`(功能清單、已知限制移除「尚未支援閱讀進度與自檢」)、README 的 JetBrains 段落
- **不影響**:`.codewalk.json` 格式合約、自檢問題識別碼(對外合約)、VS Code 版行為
