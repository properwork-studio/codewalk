# Proposal

## Why

使用 IntelliJ 系列 IDE 的團隊成員(以 Java 後端為主)目前無法播放 `.codewalk/` 導讀:CodeWalk 只有 VS Code 版,他們要讀導讀就得另開一個不熟的編輯器,或回頭啃 JSON 原文。部分專案即將改以 IntelliJ 為主要開發環境,這群讀者會在短期內出現,所以要盡快讓他們在自己的 IDE 裡讀得到導讀。

本 change 是 JetBrains 版三個 change 中的第一個(① 骨架 + 核心播放 → ② 閱讀進度 + 自檢 → ③ ask-agent + MCP + URI handler)。目標是做完後就能打包 zip 給團隊試用,同時送審 JetBrains Marketplace。

## What Changes

- 新增 **JetBrains 版** plugin(plugin ID `com.properworkstudio.codewalk`,支援 2024.2 以上、僅依賴 platform 模組的 JetBrains IDE),以 tool window 形式提供 CodeWalk 面板
- 面板 UI 重用既有 webview(`ui/`),在 JetBrains IDE 內嵌的瀏覽器中執行;host 端邏輯以 Kotlin 重新實作
- JetBrains 版首批支援的播放行為與 VS Code 版一致:
  - 導讀列表與載入(含 schema 格式驗證)
  - 逐步導覽與快捷鍵
  - 檔案行號跳轉、回到本步專案位置
  - 可收合術語註解、tip/pitfall/todo/reference/snippet/diff 各項目
  - Markdown 呈現
  - Quiz 自測、選項解釋、作答紀錄的留存/顯示/清除
  - ref 漂移偵測
  - **錨驗證與失準判定**(`stale-step-detection`,原排在 ②,提前進來,否則程式碼一改動,跳轉就會落在錯誤的行)
- 面板配色跟隨 IDE 的外觀主題(Look and Feel);snippet/diff 的程式碼 token 配色跟隨讀者目前的**編輯器 color scheme**
- 介面語言跟隨 **IDE 顯示語言**,判定規則沿用 VS Code 版:中文一律顯示繁中,其餘顯示英文
- 新增兩版共用的**一致性 fixture**:一組「輸入 → 預期結果」的 golden 測試資料,涵蓋 schema 驗證與錨驗證,VS Code 版(Vitest)與 JetBrains 版(Kotlin 測試)都跑同一組,避免兩份 host 實作行為漂移
- 既有 spec 中寫死「VS Code」的 requirement 改寫為平台中立的「編輯器/IDE」措辭,並為 JetBrains 版補上 scenario
- 交付方式:先產出可從磁碟安裝的 plugin zip;Marketplace 審核通過後改由 Marketplace 發佈(plugin ID 不變,已安裝的使用者會自動接上 Marketplace 的更新)

無 **BREAKING** 變更:`.codewalk.json` 格式不變,VS Code 版的可觀察行為不變。

## Capabilities

### New Capabilities

- `jetbrains-integration`:JetBrains 版特有的平台整合行為,包括可安裝的 IDE 範圍、tool window 入口與快捷鍵、面板外觀如何取用 IDE 主題、編輯器 color scheme 如何對應到程式碼 token 配色,以及無法對應時的降級方式

### Modified Capabilities

- `walk-player`:「視覺跟隨編輯器主題」原本寫死讀取 VS Code CSS 變數,改為平台中立措辭,並補上 JetBrains 版的 scenario
- `syntax-highlighting`:「程式碼配色跟隨讀者當前的編輯器主題」與「切換主題時重繪已顯示的程式碼」的配色來源改為平台中立(VS Code 為佈景主題,JetBrains 為編輯器 color scheme),並補上 JetBrains 版的 scenario
- `interface-localization`:「介面語言跟隨編輯器顯示語言」、「指令與擴充套件描述的雙語」、「變更顯示語言後的行為」三條改為涵蓋 JetBrains IDE(IDE 顯示語言、action 名稱、plugin 描述、切換語言需重啟 IDE)
- `markdown-rendering`:「行內程式碼與周圍敘述的視覺區隔」的 scenario 寫死「在 VS Code 切換主題」,改為平台中立措辭

## Out of Scope / Non-goals

- 閱讀進度(`reading-progress`)與導讀自檢(`walk-selfcheck`),留給 change ②
- ask-agent 的可設定送出目標、MCP bridge(`agent-bridge`)、URI handler,留給 change ③(① 只走 ask-agent 既有的「退回剪貼簿」路徑,讓 webview 上的按鈕有作用,見 design.md 決策 6)
- Eclipse、Visual Studio、Fleet、JetBrains Gateway/遠端開發
- Android Studio:平台上相容,但不保證也不驗證
- VS Code 版與 JetBrains 版之間的作答紀錄或進度同步
- 產生導讀(沿用 MVP 期禁令)
- 從 `shared/schema.ts` 自動產生 JSON Schema;一致性靠共用 fixture,Kotlin 端手寫對應
- Marketplace 上架本身(送審是這個 change 完成後的發佈動作,不列為 change 的交付內容)

## Open Questions

- **整合測試方式**:要用 IntelliJ Starter/Driver 自動化 UI 測試,還是手動驗證 checklist?(VS Code 版也還沒定,design 階段決定)
- **color scheme 與 Shiki token 的對照**:IntelliJ 的 `TextAttributesKey` 分類和 TextMate scope 對不齊,對照表的粒度與缺漏時的降級規則,在 design 階段決定(建議找 architecture-advisor)
- **Marketplace 描述的雙語**:JetBrains Marketplace 的 plugin 描述是否支援依語言切換仍待查證;若不支援,`interface-localization`「擴充套件描述雙語」在 JetBrains 版的對應行為要怎麼定
- **webview bundle 進 Gradle 建置的方式**:Gradle 要怎麼取得 `pnpm` 的產物,以及 CI 是否加 Gradle job
- **主題變數注入的粒度**:`theme.css` 用了 116 處 `--vscode-*` 變數,要全部對應到 LAF 顏色,還是只對應實際用到的子集、其餘給退回值

## Impact

- **新增目錄**:`jetbrains/`(Gradle + Kotlin,IntelliJ Platform Gradle Plugin 2.x)
- **webview(`ui/`)**:改由 host 注入 `acquireVsCodeApi` 相容 shim,`ui/` 程式碼原則上不改;`theme.css` 沿用 `--vscode-*` 變數名,由 JetBrains host 注入對應值
- **共用測試資料**:新增一致性 fixture 目錄,Vitest 端加一支讀取 fixture 的測試
- **建置**:esbuild 產出的 webview bundle 要能被 Gradle 打包;`.vscodeignore` 排除 `jetbrains/`
- **文件**:CLAUDE.md(產品定位從「VS Code extension」擴為多 IDE、分層規則新增 JetBrains host)、`openspec/decisions.md`(Kotlin 重寫、同 repo、plugin ID、發佈路徑、最低版本)、`docs/glossary.md`(「JetBrains 版/VS Code 版」、「一致性 fixture」)、README、`docs/modules/`
- **不影響**:`.codewalk.json` 格式合約、`shared/protocol.ts` 訊息定義(JetBrains host 實作同一套協定)
