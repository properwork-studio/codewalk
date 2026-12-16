**建議開發方式**:本 change 的元件分三類,各自對應不同做法:

- **移植的純邏輯**(驗證、錨驗證、snippet 預覽、計分、ask-agent prompt、語言判定):走 **tdd skill**(red-green-refactor)。紅燈的來源是 `tests/conformance/` 的共用 fixture 加上 Kotlin 單元測試,TS 原檔就是規格,逐函式對讀移植。
- **IDE 接線**(tool window、JCEF bridge、編輯器跳轉、動作、主題監聽):碰 IntelliJ Platform API 與真實 IDE 行程,**不新增 mock 基礎設施**,直接實作,在 `./gradlew runIde` 的沙盒 IDE 裡驗證,並收進任務 8.1 的手動 checklist。這和 VS Code 版 `viewProvider.ts` 的測試策略一致。
- **協定與 schema**:`shared/protocol.ts`、`shared/schema.ts` **本 change 不修改**,Kotlin 端照抄。過程中若發現必須改動,就停下來回到 design。

**切片順序**:任務群 1 結束時,沙盒 IDE 裡就有一個能列出導讀的 CodeWalk 面板,之後每一群都在這個面板上端到端加功能。先打通「面板 ⇄ host」這條管線,不是「先做完 API 再做 UI」:bridge 的時序問題(shim 必須比 `webview.js` 先執行)只有端到端才測得出來,越早暴露越好。

---

## 1. 第一個可跑的切片:面板開得起來、列得出導讀

對應 `jetbrains-integration`「可安裝的 IDE 範圍」「CodeWalk 面板入口」「內嵌瀏覽器不可用時的提示」,以及 `walk-player`「載入導讀檔案」的格式驗證。

- [x] 1.1(AFK)建立 `jetbrains/` Gradle 專案(design.md 決策 1):包含 Kotlin、IntelliJ Platform Gradle Plugin 2.x、目標平台 IC 2024.2、`sinceBuild = 242`、不設 `untilBuild`;`plugin.xml` 的 id 為 `com.properworkstudio.codewalk`,只依賴 `com.intellij.modules.platform`;`pluginIcon.svg` 沿用 `resources/icon.svg`。另外在 `.gitignore` 加 `jetbrains/build/`、`jetbrains/.gradle/`,在 `.vscodeignore` 加 `jetbrains/**`。**驗證**:`./gradlew buildPlugin` 產出 `jetbrains/build/distributions/*.zip`;`pnpm package` 產出的 VSIX 不含 `jetbrains/`(`unzip -l` 確認)。
- [x] 1.2(AFK)在 Gradle 新增 Exec task 執行 `pnpm build`,並讓 `processResources` 依賴它,把 `dist/{webview.js,webview.css,codicon.css,codicon.ttf}` 複製進 jar 的 `webview/`。**驗證**:`unzip -l` 檢查 plugin jar 內含這 4 個檔案。
- [x] 1.3(AFK, TDD)新增 `protocol/Messages.kt`,用 kotlinx.serialization 照搬 `shared/protocol.ts` 的兩個訊息方向。webview → host 的解析規則照抄 `parseWebviewToHostMessage`:型別不符回傳 null。**驗證**:單元測試涵蓋 14 種 webview 訊息各一筆合法輸入、欄位型別錯誤、未知 `type`,以及 host → webview 序列化後的欄位名與 TS 型別一致。
- [ ] 1.4(AFK)新增 `webview/WebviewHtml.kt`、`webview/WebviewPanel.kt`、`CodeWalkToolWindowFactory.kt`,以及只處理 `webviewReady` 的 `WalkPlayerController.kt`(project service)。內容依 design.md 決策 3:`http://codewalk.local/` 資源服務、照抄 CSP、`<head>` 第一個 nonce script 注入 `acquireVsCodeApi` shim、`JBCefJSQuery` 收訊息、`executeJavaScript` 派送 `message` 事件、`webviewReady` 之前不送任何訊息。`webviewReady` 先回一個空的 `walkFileList`。**驗證**:`runIde` 開一個沒有 `.codewalk/` 的專案,點 `CodeWalk` 工具視窗看到空狀態提示,DevTools console 沒有 CSP 或 `acquireVsCodeApi` 錯誤(`jetbrains-integration`「專案沒有導讀目錄」)。 **〔實作完成、自動化測試綠燈;`runIde` 驗證待做,沙盒 IDE 首次啟動需使用者同意 JetBrains 授權條款〕**
- [x] 1.5(AFK)建立一致性 fixture 基礎設施(design.md 決策 9):
  - 新增 `tests/conformance/` 目錄慣例,以及 TS 端的 runner `tests/conformance.test.ts`
  - 新增 Kotlin 端的 `ConformanceTest.kt`,由 Gradle 以 system property 傳入 fixture 路徑
  - 第一批 `schema/` case 從 `shared/schema.test.ts` 萃取,合法與不合法各至少 10 筆,不合法的 `expected.json` 帶逐字錯誤訊息
  - **同時更新 CLAUDE.md**:補一條「改到 schema/anchor/snippet/ask-agent prompt/language 行為必須新增或更新 fixture」的紀律,常用指令加上 `./gradlew runIde`、`./gradlew test`、`./gradlew buildPlugin`
  - **同時更新 `docs/glossary.md`**:新增「一致性 fixture」與「JetBrains 版/VS Code 版」兩個用詞

  **驗證**:`pnpm test` 中 conformance 全綠;Kotlin 端此時尚未實作,預期紅燈。
- [x] 1.6(AFK, TDD)新增 `schema/CodewalkFile.kt` 與 `schema/WalkValidator.kt`,移植 `validateCodewalk`。**驗證**:`./gradlew test` 中 conformance 的 `schema/` 全綠,錯誤訊息逐字相同。
- [ ] 1.7(AFK, TDD)新增 `WalkLoader.kt`,移植 `listWalkFiles`,並在 `webviewReady` 時送出真正的 `walkFileList`。**驗證**:用暫存目錄做單元測試,確認不合 schema 的檔案不列出;`runIde` 開本 repo,看到 `.codewalk/` 的導讀列表(`jetbrains-integration`「開啟面板看到導讀列表」)。 **〔實作完成、自動化測試綠燈;`runIde` 驗證待做,沙盒 IDE 首次啟動需使用者同意 JetBrains 授權條款〕**
- [ ] 1.8(AFK)在 `JBCefApp.isSupported()` 為 false 時改放 Swing 說明面板(design.md 決策 7),文字先寫死英文,任務 6.2 再接上 bundle。**驗證**:暫時讓判斷回 false 跑一次 `runIde`,面板顯示原因與建議,沒有例外通知(`jetbrains-integration`「執行環境不支援內嵌瀏覽器」)。 **〔實作完成、自動化測試綠燈;`runIde` 驗證待做,沙盒 IDE 首次啟動需使用者同意 JetBrains 授權條款〕**
- [x] 1.9(HITL)更新 `openspec/decisions.md` 與 CLAUDE.md 的定位和分層:
  - `decisions.md` 新增「JetBrains 版」段落:Kotlin 全部重寫、同 repo、`com.properworkstudio.codewalk` 永久不改、zip → Marketplace 的發佈路徑、2024.2+ 且只依賴 platform、一致性 fixture
  - CLAUDE.md 的一句話定位從「VS Code extension」改成多 IDE;分層規則加入 `jetbrains/`(Kotlin host)⇄ 同一套 postMessage 協定;技術棧表格加一列

  **驗證**:CLAUDE.md 仍在 120 行以內(`wc -l`),文案由使用者確認。

## 2. 播放主路徑:選導讀 → 逐步 → 跳檔

對應 `walk-player`「步驟導覽」「檔案行號跳轉」「回到本步專案位置」「程式碼片段引用」「改動片段呈現」「外部連結參考」「ref 漂移偵測」「從走讀畫面返回導讀列表」,以及 `stale-step-detection` 全部 requirement。

- [x] 2.1(AFK, TDD)新增 `Language.kt`,移植 `shared/language.ts`。**驗證**:conformance 的 `language/cases.json` 涵蓋 `.java`、`.kt`、`.ts`、`.py`、`.go`、無對應副檔名、大小寫等情況,TS 與 Kotlin 兩邊都綠。
- [x] 2.2(AFK, TDD)新增 `AnchorCheck.kt`,移植 `buildAnchorReport` 與 `checkAnchorAgainstLines`。**驗證**:`anchor/` fixture 從 `src/anchorCheck.test.ts` 萃取,涵蓋 matched、shifted、notFound、ambiguous、fileMissing、unanchored,兩邊都綠。
- [x] 2.3(AFK, TDD)新增 `SnippetPreview.kt`,移植 `buildSnippetPreviews`(含錨驗證後的行號與 anchor 內容退回)。**驗證**:`snippet-preview/` fixture 從 `src/snippetPreview.test.ts` 萃取,兩邊都綠。
- [x] 2.4(AFK, TDD)新增 `RefDrift.kt`(design.md 決策 8)與 `WorkspacePath.kt`。**驗證**:單元測試用 `@TempDir` 加 `git init` 建臨時 repo,涵蓋 HEAD 相同、不同、不是 repo 三種情況;`WorkspacePath` 涵蓋 `..` 逸出與絕對路徑。
- [ ] 2.5(AFK)controller 接上 `selectWalkFile`,依序讀檔 → 驗證 → ref 漂移 → 錨驗證 → snippet 預覽 → 送 `walkLoaded`;驗證失敗時送 `loadError`。接著接上 `nextStep`、`prevStep`、`jumpToStep`、`backToList`,送 `stepChanged`。**驗證**:`runIde` 載入本 repo 的導讀,能前後切換步驟;載入一份故意寫壞的導讀,顯示英文格式錯誤。 **〔實作完成、自動化測試綠燈;`runIde` 驗證待做,沙盒 IDE 首次啟動需使用者同意 JetBrains 授權條款〕**
- [ ] 2.6(AFK)新增 `FileJump.kt`,把切換步驟時的自動跳轉、`revealCurrentStep`、`jumpToSnippet` 都接上。位移的步驟用新行號,失準的步驟只開檔不選取,檔案不存在時送 `stepJumpError`。編輯器操作一律切回 EDT。**驗證**:`runIde` 中逐一走過 `walk-player`「回到本步專案位置」的 5 個 scenario,先在檔案頂端插入空行製造位移,再刪掉目標檔製造不存在。 **〔實作完成、自動化測試綠燈;`runIde` 驗證待做,沙盒 IDE 首次啟動需使用者同意 JetBrains 授權條款〕**
- [ ] 2.7(AFK)接上 `openReference`(`BrowserUtil.browse`,只接受 http/https)與 `copyRegenerateHint`(寫入剪貼簿)。**驗證**:`runIde` 點擊 reference 項目,系統瀏覽器開啟網址,面板停在原 step。 **〔實作完成、自動化測試綠燈;`runIde` 驗證待做,沙盒 IDE 首次啟動需使用者同意 JetBrains 授權條款〕**

## 3. Quiz 與作答紀錄

對應 `walk-player`「Quiz 自測與回饋」「Quiz 作答紀錄的留存」「導讀列表顯示作答紀錄」「清除單筆作答紀錄」。

- [x] 3.1(AFK, TDD)移植 `scoreQuiz` 與 `resolvePassThreshold`,放在 `schema/` 底下。**驗證**:conformance 新增 `quiz-score/` 類,從 `shared/schema.test.ts` 萃取,涵蓋預設門檻 `ceil(n/2)` 與自訂 `passThreshold`。
- [x] 3.2(AFK, TDD)新增 `AttemptStore.kt`,做成專案層級的 `PersistentStateComponent`,存進 workspace 檔,key 用導讀的相對路徑,同一份導讀只保留最後一次紀錄。**驗證**:單元測試涵蓋紀錄、覆蓋、清除、`ref` 不符時視為沒有紀錄。
- [ ] 3.3(AFK)controller 接上 `quizSubmitted`(計分 → 紀錄;紀錄失敗也不打斷流程)與 `clearAttempt`,`walkFileList` 附上 `lastAttempt`。**驗證**:`runIde` 作答一次後返回列表,看到分數與相對時間;清除後該筆消失;重啟沙盒 IDE 後紀錄仍在。 **〔實作完成、自動化測試綠燈;`runIde` 驗證待做,沙盒 IDE 首次啟動需使用者同意 JetBrains 授權條款〕**

## 4. ask-agent 的退回路徑

對應 design.md 決策 6,以及既有 `ask-agent` spec「Chat 不可用時退回剪貼簿並明確告知」。

- [x] 4.1(AFK, TDD)新增 `AskAgentPrompt.kt`,移植 `buildAskAgentPrompt`。**驗證**:`ask-agent-prompt/` fixture 從 `src/askAgentPrompt.test.ts` 萃取,涵蓋有無框選文字、步驟狀態為位移或失準,兩邊都綠。
- [ ] 4.2(AFK)controller 接上 `askAgent`:`clipboard` 回 `clipboard`;`chat` 複製後回 `chatUnavailable`;寫入剪貼簿失敗回 `failed`。**驗證**:`runIde` 分別點兩個按鈕,剪貼簿內容正確,`chat` 那顆顯示「沒有可用的 Chat,已改為複製」提示。 **〔實作完成、自動化測試綠燈;`runIde` 驗證待做,沙盒 IDE 首次啟動需使用者同意 JetBrains 授權條款〕**

## 5. 主題與程式碼配色

對應 `jetbrains-integration`「面板外觀跟隨 IDE 主題」「程式碼配色對應編輯器 color scheme」,`walk-player`「視覺跟隨編輯器主題」,`syntax-highlighting` 兩條 MODIFIED,`markdown-rendering`「行內程式碼與周圍敘述的視覺區隔」。

- [x] 5.1(AFK, TDD)新增 `theme/LafThemeVars.kt`(design.md 決策 4),用一張表對應 `ui/theme.css` 用到的 41 個 `--vscode-*` 變數,每列都有淺色與深色退回值。**驗證**:單元測試確認表中的變數集合與 `ui/theme.css` 實際用到的完全相等(測試直接讀 css 檔抽出變數名,`theme.css` 日後新增變數時這支測試會紅),而且來源取不到時每個變數都有值。
- [ ] 5.2(AFK)把變數注入 HTML 的 `<style id="codewalk-theme-vars">`,並訂閱 `LafManagerListener.TOPIC`,變動時替換 style 內容。**驗證**:`runIde` 停在第 4 步,在 Light 和 Darcula 之間切換,面板顏色跟著換,仍停在第 4 步;再裝一個第三方主題,確認面板可讀。 **〔實作完成、自動化測試綠燈;`runIde` 驗證待做,沙盒 IDE 首次啟動需使用者同意 JetBrains 授權條款〕**
- [x] 5.3(AFK, TDD)新增 `theme/ColorSchemeTheme.kt`(design.md 決策 5),把 color scheme 轉成 `ResolvedEditorTheme`,包含 `source` 預設規則與 bold/italic;讀取失敗回 null。**驗證**:單元測試用自建的 `EditorColorsScheme`,確認關鍵字、字串、註解、數字、型別、函式六類的顏色與 fontStyle,以及沒對應到的 key 落到預設前景色。
- [ ] 5.4(AFK)`webviewReady` 時送出 `themeChanged`,並訂閱 `EditorColorsManager.TOPIC`,color scheme 變動時重送(同時更新 5.2 的編輯器相關變數)。**驗證**:`runIde` 停在 Java snippet 那一步,自訂 color scheme 把關鍵字設為粗體橘色,snippet 跟著改變,step 與捲動位置不變。 **〔實作完成、自動化測試綠燈;`runIde` 驗證待做,沙盒 IDE 首次啟動需使用者同意 JetBrains 授權條款〕**

## 6. 介面語言與 IDE 動作

對應 `interface-localization` 三條 MODIFIED,以及 `jetbrains-integration`「CodeWalk 動作可由 IDE 的動作搜尋觸發」。

- [x] 6.1(AFK, TDD)Kotlin 端移植 `resolveLocale` 的判斷,輸入取自 `DynamicBundle.getLocale()`,結果寫入 `<html lang>`(design.md 決策 10)。**驗證**:conformance 新增 `locale/cases.json`(`zh-TW`、`zh-CN`、`zh`、`en`、`ja`、空字串),兩邊都綠。
- [x] 6.2(AFK)新增 `messages/CodeWalkBundle.properties` 與 `_zh.properties`,內含 4 個動作名稱、3 個 `host.*` 文案,以及 1.8 的 JCEF 說明文字;新增 Vitest 測試,比對 `host.*` 的兩種語言與 `shared/i18n.ts` 相同。**驗證**:`pnpm test` 綠燈;刻意改掉 properties 的一個字,確認測試會紅。
- [ ] 6.3(AFK)新增 4 個 `AnAction`(開啟、下一步、上一步、回到本步),在 `plugin.xml` 註冊並使用 bundle 的文字;沒有載入中的導讀時 `update()` 設為 disabled。**驗證**:`runIde` 用 Find Action 執行「下一步」,面板會前進;在列表畫面執行時沒有反應、也沒有錯誤;裝上中文語言包後,動作名稱顯示繁中。 **〔實作完成、自動化測試綠燈;`runIde` 驗證待做,沙盒 IDE 首次啟動需使用者同意 JetBrains 授權條款〕**

## 7. CI 與交付文件

- [ ] 7.1(AFK)新增 repo 的第一支 workflow `.github/workflows/ci.yml`(design.md 決策 9),包含 `node` 與 `jetbrains` 兩個 job,`verifyPlugin` 對 2024.2 與最新正式版檢查。**驗證**:在本機用 `act`,或推上分支後由使用者確認兩個 job 都綠。push 由使用者執行。
- [x] 7.2(HITL)README(中英兩份)新增 JetBrains 版的安裝段落(從磁碟安裝 zip、支援的 IDE 與版本),以及開發段落(需要 JDK 17+ 和 pnpm、`./gradlew runIde`)。**驗證**:由使用者確認文案;照 README 從零執行一次,能建出 zip。

## 8. 驗證通過

- [ ] 8.1(HITL)單元測試加上沙盒 IDE 手動驗證:
  - 全部通過:`pnpm test`、`pnpm typecheck`、`pnpm format:check`、`pnpm build`、`./gradlew test buildPlugin verifyPlugin`
  - `pnpm relocate-anchors` 確認 repo 自身的導讀沒有失準
  - VS Code 版快速回歸:Extension Development Host 開啟面板,載入一份導讀、切換主題,行為不變(`ui/` 未改,確認建置流程沒被動到)
  - 手動 checklist:在 `runIde`(IntelliJ IDEA)逐項確認,其中標 ★ 的項目要在 PyCharm 2024.2+ 再跑一次(`./gradlew runPyCharm --args=<專案路徑>`,自動下載,不必另外安裝)
    - [ ] ★ 從磁碟安裝 zip 成功,重啟後出現 `CodeWalk` 工具視窗(「在 IntelliJ IDEA 安裝」「在非 IDEA 的同平台 IDE 安裝」)
    - [ ] 在 2024.1 的 IDE 安裝會被拒絕(「版本過舊的 IDE」)
    - [ ] ★ 有導讀的專案列出導讀;沒有 `.codewalk/` 的專案顯示空狀態,沒有例外通知
    - [ ] ★ 方向鍵切換步驟;按住 Shift 加方向鍵是選取文字,不會切換步驟(「步驟導覽」)
    - [ ] ★ 自動跳轉與「回到本步專案位置」的 5 個 scenario(含位移、失準、檔案不存在、鍵盤觸發)
    - [ ] snippet 預覽與點擊跳轉;diff 的行號與 `+`/`-` 底色;reference 用系統瀏覽器開啟
    - [ ] ref 與 HEAD 不同時的漂移呈現,有 anchor 的導讀改為逐步顯示失準
    - [ ] ★ quiz 作答、結果頁、選項解釋;列表上的作答紀錄;清除紀錄的兩段式確認;重啟 IDE 後紀錄仍在
    - [ ] ask-agent 的兩顆按鈕都會寫入剪貼簿,`chat` 那顆顯示退回提示
    - [ ] ★ Light 與 Darcula 互切:面板與行內程式碼的顏色跟著換,停在原 step
    - [ ] 自訂 color scheme:六類語法顏色與粗體、斜體一致;切換 scheme 後重繪,step 與捲動位置不變
    - [ ] 第三方主題下面板可讀,沒有空白區塊
    - [ ] 兩個專案視窗各自播放不同導讀,互不影響(「多個專案視窗各自獨立」)
    - [ ] Find Action 的 4 個動作;在列表畫面觸發「下一步」沒有反應
    - [ ] 中文語言包:面板、動作名稱都是繁中;停用語言包並重啟後改為英文,作答紀錄仍在
    - [ ] JCEF 不可用時顯示說明面板(用 1.8 的暫時開關)

## Workflow follow-up

- 送審前由使用者人工審查 proposal、specs、design 與實作
- `/opsx:verify` → `/opsx:archive` → `/sync-module-docs`(`docs/modules/` 新增 JetBrains 版模組卡)
- 建議跑一次 architecture-reviewer,確認 Kotlin 端的元件邊界與 TS 端對讀一致
- 把 `jetbrains/build/distributions/*.zip` 交給團隊試用;註冊 JetBrains Marketplace vendor 並送審(簽章設定見 design.md Open Questions)
- 開 change ②(`reading-progress` + `walk-selfcheck` 的 JetBrains 版)
