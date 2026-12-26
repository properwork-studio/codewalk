# 變更紀錄

本檔案格式參考 [Keep a Changelog](https://keepachangelog.com/zh-TW/1.1.0/)，版本號遵循 [語意化版本](https://semver.org/lang/zh-TW/)。

## [0.5.0] - 2026-12-27

### 新增

- **導讀可以放在 workspace 的任何位置**：列出所有 `*.codewalk.json`，包括 `.codewalk/` 的子資料夾與 monorepo 的子專案，不再限於根目錄 `.codewalk/` 第一層。略過 `node_modules`、`dist`、`build`、`out`、`target` 與點開頭的資料夾（`.codewalk` 除外）
- **導讀列表依資料夾分組**：以樹狀呈現，資料夾可收合，也可用方向鍵移動、展開與收合。只使用根目錄 `.codewalk/` 第一層時，列表仍是原本的平面樣子

### 變更

- 面板太窄時，導讀列上的按鈕移到標題下一行，不再把標題擠成逐字換行
- MCP 工具 `codewalk_list_walks` 與「自檢導讀」的挑選清單，範圍跟著擴大到整個 workspace；挑選清單改顯示相對路徑，方便分辨同名檔案

### 修正

- 返回列表時會閃過「找不到導讀檔案」
- 列表載入較慢時，可能蓋掉剛開啟的導讀
- 只要有一份導讀讀不到（例如權限不足），整份列表就無法顯示

### 已知限制

- 導讀裡的檔案路徑一律相對於開啟的資料夾。只開子專案時寫的導讀，改開整個 monorepo 時會出現在列表，但步驟無法跳到對應的檔案

## [JetBrains 0.2.0] - 2026-12-27

### 新增

- **導讀可以放在專案的任何位置**：列出所有 `*.codewalk.json`，包括 `.codewalk/` 的子資料夾與 monorepo 的子專案，不再限於根目錄 `.codewalk/` 第一層。略過 `node_modules`、`dist`、`build`、`out`、`target` 與點開頭的資料夾（`.codewalk` 除外）
- **導讀列表依資料夾分組**：以樹狀呈現，資料夾可收合，也可用方向鍵移動、展開與收合。只使用根目錄 `.codewalk/` 第一層時，列表仍是原本的平面樣子

### 變更

- 面板太窄時，導讀列上的按鈕移到標題下一行，不再把標題擠成逐字換行
- MCP 工具 `codewalk_list_walks` 與「自檢這份導讀」的挑選清單，範圍跟著擴大到整個專案

### 修正

- 返回列表時會閃過「找不到導讀檔案」

### 已知限制

- 導讀裡的檔案路徑一律相對於開啟的資料夾。只開子專案時寫的導讀，改開整個 monorepo 時會出現在列表，但步驟無法跳到對應的檔案

## [JetBrains 0.1.1] - 2026-12-22

### 修正

- **IntelliJ IDEA 2026.3 以後工具視窗空白**：2026.3 把內嵌瀏覽器（JCEF）從平台核心拆成內建 plugin「Web Browser (JCEF)」，0.1.0 沒宣告依賴，開啟 `CodeWalk` 工具視窗時載不到 JCEF 類別，只剩 IDE 的「Nothing to show」。改為對該 plugin 宣告選用依賴，2024.2–2025.3 不受影響
- 讀者停用「Web Browser (JCEF)」plugin 時，工具視窗改顯示 JCEF 不可用的說明，不再空白

### 變更

- 介面文案 bundle 改用新版 `DynamicBundle` 建構子，消除 2026.3 的過時 API 警告

## [codewalk-check 0.1.1] - 2026-12-17

自檢 CLI `@properworkstudio/codewalk-check` 的版本號與 extension 各自獨立。0.1.0 於同日首次發佈到 npm。

### 新增

- 套件附上 README,npm 頁面可看到用法、檢查項目、選項、退出碼與 `--json` 輸出格式

## [0.4.0] - 2026-12-17

### 新增

- **問 AI 可設定送出目標**：設定 `codewalk.askAgent.target` 選擇送進 chat（預設）、終端機，或任何 VS Code 命令（`codewalk.askAgent.commandId`，按鈕文字可用 `codewalk.askAgent.commandLabel` 自訂）。送進終端機前會濾掉控制字元，避免導讀內容夾帶的控制序列被終端機執行
- **跨編輯器讓位**：同一個 repo 同時在 VS Code 與 JetBrains IDE 開啟時，由先啟動的一方提供 MCP 服務，另一方明確回報而不默默搶走

## [JetBrains 0.1.0] - 2026-12-17

JetBrains 版首次發佈，支援 IntelliJ IDEA、PyCharm 等 2024.2 以後的 JetBrains IDE。版本號與 VS Code 版各自獨立；plugin ID `com.properworkstudio.codewalk` 永久不改。

### 新增

- **CodeWalk 工具視窗**：與 VS Code 版共用同一份面板，逐步帶讀、跳到對應程式碼、術語註解、quiz、過時偵測；配色跟隨 IDE 主題與編輯器 color scheme，介面語言依 IDE 顯示語言切換繁中或英文
- **閱讀進度**：記住每份導讀讀到哪一步，可從清單接續
- **導讀自檢**：「Self-check this walk」動作把問題列在底部的 `CodeWalk Self-Check` 工具視窗
- **唯讀 MCP server**：探索檔與 VS Code 版同一個位置，agent 設定一次兩邊通用
- **從外部開啟導讀**：IDE 內建 server 的 `/api/codewalk/open`，或 `jetbrains://…/codewalk/open`
- **問 AI**：框選文字後送到剪貼簿（預設）、終端機，或執行 IDE action（設定頁內建 GitHub Copilot、Claude Code、JetBrains AI Assistant、Junie 的選項，只列已安裝的）；在 **Settings → Tools → CodeWalk** 設定

### 已知限制

- PyCharm 上未實機驗證 MCP 與從外部開啟導讀
- JetBrains AI Assistant、Junie 兩個預設選項未實測（需付費帳號）

## [0.3.0] - 2026-12-16

### 新增

- **導讀交件前自檢**：在導讀交給讀者之前先驗一次，涵蓋四層檢查——結構（schema 合法性）、位置（被引用的檔案是否存在、行號是否超出檔案範圍）、錨定（anchor 是否仍對得上，以及缺 anchor 的步驟）、ref（是否為存在的 commit、是否與目前 HEAD 相同）。只回報問題、不改檔。三個入口共用同一個核心：
  - 編輯器指令「CodeWalk: 自檢導讀」，結果列在 Problems 面板
  - MCP 唯讀工具 `codewalk_check_walk`，讓產生導讀的 agent 產完直接自檢、依診斷修正
  - 獨立 CLI `@properworkstudio/codewalk-check`（`--json` 輸出結構化診斷；退出碼 1 表示導讀有錯、2 表示工具沒跑成），將另行發佈至 npm
- `docs/authoring-walks` 中英文版在產生流程末端加入「產完跑自檢」的步驟

## [0.2.0] - 2026-08-17

### 新增

- **面板內框選追問**：在走讀面板的敘述或程式碼片段內框選一段文字，浮出兩顆按鈕——一顆把組好的 prompt（選取文字 + 當前步驟的標題/敘述/檔案位置 + 導讀標題）送進 VS Code / Cursor 的 chat（只填入不自動送出），一顆複製到剪貼簿供終端機 agent 使用；找不到對應指令時（如舊版 Cursor）自動退回剪貼簿
- **agent 可透過 URI 直接開啟指定導讀**：註冊 `vscode://properworkstudio.codewalk-reader/open?walk=<workspace 相對路徑>&step=<0-based 索引，選填>`，供產生導讀的流程（如 `explain-change` skill）產完直接開面板並跳到指定步驟
- **agent 可透過 MCP 查詢讀者的閱讀狀態**：extension 啟動時（有已開啟的 workspace 才會啟動）在本機起一個唯讀的 MCP server，提供 `codewalk_current_step`（讀者目前在看哪份導讀、第幾步、對應檔案與行號、錨驗證狀態）與 `codewalk_list_walks`（目前 workspace 下可播放的導讀清單）兩個工具；同一個 workspace 被多個視窗同時開啟時，以健康檢查判斷由哪個視窗提供服務，避免服務被默默覆蓋卻毫無所覺

### 修正

- 窄面板下，英文文案可能撐破按鈕版面

## [0.1.1] - 2026-08-09

### 修正

- `repository`／`homepage`／`bugs` 與 README 內的連結原本指向 `github.com/properworkstudio`，實際的 GitHub 組織是 `properwork-studio`（有連字號）。0.1.0 的 marketplace 頁面因此截圖破圖、Repository 與 Issues 連結皆為 404

### 變更

- extension 識別碼為 `properworkstudio.codewalk-reader`、顯示名稱為「CodeWalk Reader」——`codewalk` 與 `CodeWalk` 在 Marketplace 上都已被他人保留（VS Code Marketplace 的 `name` 與 `displayName` 皆需全域唯一）

## [0.1.0] - 2026-08-09

首個版本。純播放器，不含產生功能——`.codewalk.json` 需另外準備（人工撰寫或由其他工具產生）。

### 新增

- **導讀播放**：讀取 workspace 的 `.codewalk/*.codewalk.json`，在側邊面板逐步播放。每步自動跳轉並高亮對應的程式碼範圍，方向鍵即可前進後退
- **六種說明元件**：提示（tip）、常見誤解（pitfall）、待辦（todo）、外部連結（reference）、程式碼片段（snippet）、差異比對（diff）
- **可收合術語卡**：每步可附術語解釋，點擊展開
- **Quiz 自測**：走完導讀後可作答，附每個選項的對錯說明；過關門檻可用 `passThreshold` 指定，省略時為題數的簡單多數
- **作答紀錄**：導讀列表顯示上次的作答結果，可手動清除
- **語法高亮**：採用 Shiki，配色跟隨讀者當前的 VS Code 主題；支援 23 種語言，未支援的語言退回純文字而不猜色
- **導讀失準偵測**：`.codewalk.json` 的 `anchor` 欄位記錄產出當下的程式碼原文，載入時逐步比對現行檔案。單純位移會自動跟隨新行號，內容真的改動才標示失準，並可透過 `regenerateHint` 提供重新產生的方式
- **敘述 markdown 渲染**：`narration` 等欄位支援一組封閉的 markdown 子集（行內程式碼、粗體、連結、清單、二級小標），不支援的語法原樣顯示為純文字
- **閱讀進度**：讀到第幾步會留存，跨 VS Code 重啟仍可從導讀列表接續；作答完成後自動清除

### 已知限制

- 沒有內建的導讀產生器，需自行準備 `.codewalk.json`
- 導讀檔案的行號以 `ref` 釘住的 commit 為準；未提供 `anchor` 的導讀只能做粗略的 ref 比對
