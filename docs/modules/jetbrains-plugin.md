# jetbrains-plugin

**狀態**:開發中|**負責介面**:JetBrains IDE 的 `CodeWalk` 工具視窗(`jetbrains/`,plugin ID `com.properworkstudio.codewalk`)、IDE 動作 `CodeWalk.OpenWalk`/`NextStep`/`PrevStep`/`RevealCurrentStep`

## 用途

讓以 IntelliJ 系列 IDE 為主力的讀者(以 Java 後端團隊為主)不必換編輯器,就能播放 `.codewalk/` 導讀。webview 與 VS Code 版共用同一份 bundle,host 以 Kotlin 重寫;播放行為以 [walk-player](./walk-player.md) 為準,本模組只負責平台整合。

## 功能清單

- 可安裝於 2024.2 以上、建構於 IntelliJ Platform 的 IDE(IDEA、PyCharm 等),過舊版本由 IDE 拒絕安裝 → [spec](../../openspec/specs/jetbrains-integration/spec.md)
- `CodeWalk` 工具視窗:列出專案 `.codewalk/` 的導讀,沒有導讀目錄時顯示與 VS Code 版相同的空狀態 → [spec](../../openspec/specs/jetbrains-integration/spec.md)
- 多個專案視窗各自獨立播放,互不影響 → [spec](../../openspec/specs/jetbrains-integration/spec.md)
- 「開啟、下一步、上一步、回到本步」註冊為 IDE 動作,可由 Find Action 觸發、在 Keymap 綁快捷鍵;沒有載入導讀時停用 → [spec](../../openspec/specs/jetbrains-integration/spec.md)
- 面板外觀跟隨 IDE 主題,切換主題不重載面板、停在原 step;第三方主題缺色時以符合深淺的預設值補上 → [spec](../../openspec/specs/jetbrains-integration/spec.md)
- snippet/diff 配色對應編輯器 color scheme(關鍵字、字串、註解、數字、型別、函式等),無對應類別用預設文字色,讀不到時依 IDE 深淺套用內建配色 → [spec](../../openspec/specs/jetbrains-integration/spec.md)
- 內嵌瀏覽器(JCEF)不可用時顯示原因與處理建議,不顯示空白面板 → [spec](../../openspec/specs/jetbrains-integration/spec.md)
- 介面語言跟隨 IDE 介面語言(中文語言包 → 繁中,其餘英文),動作名稱同樣雙語 → [spec](../../openspec/specs/interface-localization/spec.md)
- ask-agent 在本版只走退回剪貼簿路徑(「Chat」按鈕複製後提示沒有可用的 Chat)→ [spec](../../openspec/specs/ask-agent/spec.md)

## 主要流程

開啟 `CodeWalk` 工具視窗 → JCEF 載入 `http://codewalk.local/`(shim 提供 `acquireVsCodeApi`)→ webview 送 `webviewReady` → controller 回主題與導讀列表 → 讀者選導讀 → controller 讀檔、驗證、錨驗證、送 `walkLoaded` 並在編輯器跳到對應行段 → 逐步導覽與 quiz

## 資料實體

- `.codewalk.json`(由 [walk-player](./walk-player.md) 擁有,格式單點定義於 `shared/schema.ts`;Kotlin 端 `schema/` 為唯讀移植)
- postMessage 協定(`shared/protocol.ts` 為單一定義處;`protocol/Messages.kt` 照抄,不另行擴充)
- 作答紀錄(本模組擁有 JetBrains 版的儲存:`AttemptStore`,存在專案的 `.idea/workspace.xml`;與 VS Code 版不同步)
- 一致性 fixture `tests/conformance/`(兩版共用,TS 版算出預期結果)

## E2E 覆蓋

| Scenario 群 | 測試檔 | 狀態 |
|---|---|---|
| 移植的純邏輯(schema 驗證、錨驗證、snippet 預覽、ask-agent prompt、計分、語言與介面語言判定) | `ConformanceTest.kt` + `tests/conformance.test.ts`(同一組 fixture) | ⚠️ 部分 |
| 協定解析與序列化、主題變數對應、color scheme 轉換、作答紀錄、ref 漂移、面板 HTML 結構 | `jetbrains/src/test/`(Kotlin 單元) | ⚠️ 部分 |
| host 文案與 `shared/i18n.ts` 一致 | `tests/jetbrainsBundle.test.ts` | ⚠️ 部分 |
| 工具視窗、跳轉、主題切換、動作、JCEF 降級、多視窗、PyCharm | —(手動 checklist:`openspec/changes/archive/2026-12-16-add-jetbrains-player-core/tasks.md` 8.1,`runIde`/`runPyCharm`) | ❌ 無 |

## 已知限制與技術債

- 尚未支援閱讀進度與導讀自檢(排在 change ②)、可設定的 ask-agent 送出目標、MCP bridge、URI handler(排在 change ③)(2026-12-16)
- 尚未上架 Marketplace:目前以 zip 從磁碟安裝;Marketplace 描述的雙語與 plugin 簽章待上架前處理(2026-12-16)
- color scheme 對照只用跨語言通用的 key,上色比編輯器粗一些(例如 Java 專屬的語意分類不對應)(2026-12-16)
- 2026.2 有 2 處已棄用 API(`DynamicBundle(String)` 建構子、`openTextEditor`),替代 API 在 2024.2 不存在,待提高最低版本時一併更換(2026-12-16)
- 開發需兩套工具鏈(Node/pnpm + JDK 17+/Gradle);從 Gradle 啟動的沙盒 IDE 熱重載 plugin 失敗時會直接退出,改程式碼後需關掉再重跑(2026-12-16)

## 變更歷史

- 2026-12-16 `add-jetbrains-player-core` 新增 `jetbrains-integration` capability 與 JetBrains 版:Kotlin host(`jetbrains/`)以 JCEF 載入與 VS Code 版同一份 webview,透過 `acquireVsCodeApi` shim 說同一套協定,`ui/` 零修改;支援導讀列表、逐步導覽、跳轉、錨驗證、snippet 預覽、ref 漂移、quiz 與作答紀錄、ask-agent 退回剪貼簿、IDE 主題與 color scheme 配色、介面雙語、四個 IDE 動作。兩份 host 以一致性 fixture 防漂移,新增 repo 第一支 CI(含 `verifyPlugin` 對 2024.2 與最新正式版)。手動驗證時修正 Light 主題下術語卡變成深底(hover widget 改接 popup 色);verify 時修正讀不到 color scheme 時主題訊息送不出去
