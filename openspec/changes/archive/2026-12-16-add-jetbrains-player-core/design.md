# Design

## Context

動機與範圍見 proposal.md。以下只列會影響做法的現況:

- **webview 本來就和平台無關**:`ui/` 對外只有兩個依賴點。一是 `acquireVsCodeApi()`(`postMessage`/`getState`/`setState`),二是 `window` 的 `message` 事件(`ui/main.ts:347`)。協定型別集中在 `shared/protocol.ts`。
- **主題資料已經是平台中立的格式**:`themeChanged` 傳的是 `ResolvedEditorTheme`(TextMate scope 規則陣列),webview 直接把它餵給 Shiki(`ui/highlight.ts:85`)。所以 color scheme 只要轉成同一種格式,webview 不用改。
- **介面樣式靠 41 個不重複的 `--vscode-*` CSS 變數**:`ui/theme.css` 共引用 116 次,去重後是 41 個。
- **要移植的 host 純邏輯約 1,100 行**:`shared/schema.ts`(驗證,537 行)、`src/anchorCheck.ts`、`src/snippetPreview.ts`、`src/walkLoader.ts`、`src/attemptStore.ts`、`src/askAgentPrompt.ts`、`src/refDrift.ts`、`src/workspacePath.ts`、`shared/language.ts`。
- **host 端文案只有 3 個 key**(`host.fileNotFound`、`host.invalidWalkPath`、`host.noWorkspace`),其餘文案都在 webview,由 `shared/i18n.ts` 負責。
- **orchestrator 是 `src/viewProvider.ts`**(handleMessage 分派 14 種 webview 訊息)。JetBrains 版要有一個職責相同的對應物。

## Goals / Non-Goals

**Goals:**

- `ui/` 的 TypeScript 原始碼**零修改**,兩版共用同一份 `dist/webview.js` 與 `dist/webview.css`
- JetBrains 版 host 對 webview 說的話與 VS Code 版逐字相同(同一套 `shared/protocol.ts` 訊息)
- 移植過來的純邏輯和 TS 版跑同一組一致性 fixture
- plugin 只依賴 `com.intellij.modules.platform`

**Non-Goals:**

- 不把 TS 核心抽成平台無關層(grill-me 已選 Kotlin 全部重寫)
- 不做 IntelliJ Starter/Driver 自動化 UI 測試,IDE 內的端到端行為改用手動驗證 checklist(見決策 9)
- 不持久化閱讀進度(`reading-progress`,留給 change ②)。`WalkFileSummary.progress` 一律不送,webview 就不會出現接續入口

## Decisions

### 決策 1:目錄與建置——`jetbrains/` 獨立 Gradle 專案,吃 `pnpm build` 的產物

```
jetbrains/
├── build.gradle.kts              # IntelliJ Platform Gradle Plugin 2.x,Kotlin
├── settings.gradle.kts / gradle.properties
└── src/
    ├── main/kotlin/com/properworkstudio/codewalk/…
    ├── main/resources/
    │   ├── META-INF/plugin.xml   # id = com.properworkstudio.codewalk
    │   ├── META-INF/pluginIcon.svg
    │   └── messages/CodeWalkBundle{,_zh}.properties
    └── test/kotlin/…
```

- 目標平台設為 IntelliJ IDEA Community 2024.2。`sinceBuild = 242`,**不設 `untilBuild`**:不鎖上限,未來版本相容性改由 CI 的 `verifyPlugin` 對最新版把關。
- webview 資源**不提交進 `jetbrains/`**。Gradle 的 `processResources` 從 repo 根目錄 `dist/` 複製 `webview.js`、`webview.css`、`codicon.css`、`codicon.ttf` 到 jar 內的 `webview/`,並依賴一個執行 `pnpm build` 的 Exec task。
  - 替代方案:把 bundle 複製一份提交進 `jetbrains/`。**不採用**,因為兩份 bundle 一定會不同步,違背「同 repo 共用」的初衷。
- `.vscodeignore` 加上 `jetbrains/**`。根目錄 `.gitignore` 加上 `jetbrains/build/` 與 `jetbrains/.gradle/`。

### 決策 2:元件對照——一個 TS 檔對一個 Kotlin 檔,保持可對讀

套件根為 `com.properworkstudio.codewalk`。

| TS 來源 | Kotlin 對應 | 說明 |
|---|---|---|
| `src/extension.ts` + view 註冊 | `CodeWalkToolWindowFactory.kt` + `plugin.xml` | 建立 tool window。JCEF 不可用時改放說明面板(決策 7) |
| `src/viewProvider.ts` | `WalkPlayerController.kt` | `@Service(Service.Level.PROJECT)`:**每個專案一個實例**,自然滿足「多個專案視窗各自獨立」 |
| `getHtml()` + webview 生命週期 | `webview/WebviewPanel.kt`、`webview/WebviewHtml.kt` | JCEF 瀏覽器、資源服務、bridge(決策 3) |
| `shared/protocol.ts` | `protocol/Messages.kt` | sealed class,JSON 用 IDE 內建的 kotlinx-serialization-json tree API 手動讀寫(不用 serialization 編譯器外掛,plugin 不必另外打包依賴;導讀內容以原始 JSON 原封轉送)。`parseWebviewToHostMessage` 的驗證規則照搬:欄位型別不符就回 null 並丟棄該訊息;唯一刻意的差異是步驟與項目索引只接受整數 |
| `shared/schema.ts`(驗證) | `schema/WalkValidator.kt`、`schema/CodewalkFile.kt` | 錯誤訊息**逐字相同**(固定英文,`interface-localization`),由 fixture 比對 |
| `src/walkLoader.ts` | `WalkLoader.kt` | |
| `src/anchorCheck.ts` | `AnchorCheck.kt` | |
| `src/snippetPreview.ts`、`shared/language.ts` | `SnippetPreview.kt`、`Language.kt` | |
| `src/refDrift.ts` | `RefDrift.kt` | 和 TS 版一樣 shell out `git rev-parse HEAD`,不依賴 Git4Idea plugin(決策 8) |
| `src/attemptStore.ts` | `AttemptStore.kt` | 專案層級的 `PersistentStateComponent`,存進 workspace 檔(`.idea/workspace.xml`,通常不進版控)。資料結構同 TS 版:相對路徑 → `{ref, at, score, total, passed}` |
| `src/fileJump.ts` | `FileJump.kt` | `OpenFileDescriptor` 開檔、選取範圍並捲到中間 |
| `src/workspacePath.ts` | `WorkspacePath.kt` | 擋掉 `..` 逸出,專案根目錄取 `project.basePath` |
| `src/askAgentPrompt.ts` | `AskAgentPrompt.kt` | 見決策 6 |
| `src/themeSource.ts` + `themeParsing.ts` | `theme/LafThemeVars.kt`、`theme/ColorSchemeTheme.kt` | 見決策 4、5 |
| `src/extension.ts` 的指令 | `actions/{OpenWalk,NextStep,PrevStep,RevealCurrentStep}Action.kt` | 動作文字走 `CodeWalkBundle`。沒有載入中的導讀時,`update()` 把動作設為 disabled |

**執行緒規則**:檔案 IO 與 `git` 呼叫在背景執行緒;開檔、選取等編輯器操作切回 EDT;JCEF 的回呼不在 EDT 上,收到訊息後先轉交 controller 再分派。

### 決策 3:webview 載入與 bridge——自訂資源 origin + 注入 `acquireVsCodeApi` shim

- **資源服務**:用 `CefSchemeHandlerFactory` 把 `http://codewalk.local/` 對應到 jar 內的 `webview/`,`WebviewHtml.kt` 組出的 HTML 結構與 `getHtml()` 相同(codicon.css 先、theme.css 後,順序原因見 `getHtml()` 的註解)。CSP 照抄,只把 `webview.cspSource` 換成 `http://codewalk.local`,inline script 仍用 nonce。
  - 替代方案:用 `loadHTML()` 把 2.6 MB 的 JS inline 塞進 HTML。**不採用**,因為 CSP 要放寬,而且 codicon 字型無論如何都得有 URL 可以載入。
- **JS → Kotlin**:用 `JBCefJSQuery`。在 `<head>` 用一段帶 nonce 的 inline script 定義 `window.acquireVsCodeApi`,它必須比 `webview.js` 先執行,因為 `ui/main.ts` 在模組頂層就會呼叫它:

  ```js
  // shim(示意):postMessage 走 JBCefJSQuery;state 只存在這個 browser 的記憶體
  let state;
  window.acquireVsCodeApi = () => ({
    postMessage: (m) => { /* JBCefJSQuery.inject(JSON.stringify(m)) 產生的呼叫 */ },
    getState: () => state,
    setState: (s) => { state = s; },
  });
  ```

- **Kotlin → JS**:`executeJavaScript("window.dispatchEvent(new MessageEvent('message',{data:<json>}))")`。訊息一律等 webview 送出 `webviewReady` 之後才發,這條規則和 VS Code 版相同。
- **生命週期**:tool window 隱藏時 content 不會被 dispose,JCEF 瀏覽器活著,效果等同 VS Code 版的 `retainContextWhenHidden`;專案關閉時隨 `Disposable` 釋放。

### 決策 4:面板外觀——41 個 `--vscode-*` 變數全部顯式對應,每個都有淺色/深色退回值

- `LafThemeVars.kt` 用一張表把 41 個變數逐一對應到 IDE 顏色來源。來源包括:`UIManager`/`JBColor` 的 key、`JBUI.CurrentTheme.*`、`EditorColorsManager.getInstance().globalScheme` 的編輯器色(背景、前景、字型)。
  - 例:`--vscode-panel-border` → `JBColor.border()`
  - 例:`--vscode-editor-background` → `scheme.defaultBackground`
  - 例:`--vscode-editor-font-family` → `scheme.editorFontName`
  - 例:`--vscode-font-family` → `JBFont.label()`
- **每一列同時寫好淺色與深色的退回值**,取不到時依 `JBColor.isBright()` 選用。這直接對應 `jetbrains-integration`「第三方主題缺少部分顏色定義」的 scenario,也解掉 proposal Open Questions 的「注入粒度」:41 個全對應,不存在「只對應子集」的模糊地帶。
- **注入方式**:shim(帶 nonce 的第一個 script)以 CSSOM `document.documentElement.style.setProperty()` 寫入全部變數,並在 `<body>` 加上 `vscode-light`/`vscode-dark` class(`theme.css` 靠它選疊色)。訂閱 `LafManagerListener.TOPIC` 與 `EditorColorsManager.TOPIC`,變動時重算,透過 `executeJavaScript` 呼叫同一個函式更新。不重新載入頁面,所以畫面與 step 不變。
  - 原本規劃插入 `<style id="codewalk-theme-vars">` 再替換內容,實作時改用 CSSOM:CSP 的 `style-src` 只放行 `http://codewalk.local`,CSSOM 操作不受它限制,也和 VS Code 注入變數的方式相同。
  - `--vscode-editorHoverWidget-*` 對應 popup 的顏色,不對應 tooltip:新版 UI 的 Light 主題 tooltip 是深底,手動驗證時展開的術語卡因此變成深底深字。
- `theme.css` 一行都不改,沿用 `--vscode-*` 名稱。替代方案是全面改名成中立的 `--cw-*`,**不採用**:VS Code 端會多一層轉換,換來的只是名稱好看。

### 決策 5:程式碼配色——color scheme 轉成 `ResolvedEditorTheme`,沿用既有的 `themeChanged`

`ColorSchemeTheme.kt` 把 `DefaultLanguageHighlighterColors` 的通用 key 轉成 TextMate scope 規則(前景色 + fontStyle):

| TextAttributesKey | TextMate scope |
|---|---|
| `KEYWORD` | `keyword`, `storage`, `storage.type`, `storage.modifier` |
| `STRING` | `string` |
| `LINE_COMMENT` / `BLOCK_COMMENT` / `DOC_COMMENT` | `comment`, `comment.block`, `comment.block.documentation` |
| `NUMBER` | `constant.numeric` |
| `CONSTANT` | `constant`, `variable.other.constant` |
| `CLASS_NAME` / `INTERFACE_NAME` | `entity.name.type`, `entity.name.class`, `support.class` |
| `FUNCTION_DECLARATION` / `FUNCTION_CALL` | `entity.name.function`, `support.function` |
| `METADATA` | `meta.annotation`, `storage.type.annotation` |
| `OPERATION_SIGN` | `keyword.operator` |
| `INSTANCE_FIELD` / `STATIC_FIELD` | `variable.other.property`, `variable.other.member` |
| `LOCAL_VARIABLE` / `PARAMETER` | `variable`, `variable.parameter` |
| `MARKUP_TAG` / `MARKUP_ATTRIBUTE` | `entity.name.tag`, `entity.other.attribute-name` |

- 另外加一條 scope 為 `source` 的規則,前景色取 `scheme.defaultForeground`。對不到 key 的 token 會落到這條,滿足 spec「沒有對應定義的類別使用 color scheme 的預設文字色」。
- fontStyle:`TextAttributes.fontType` 的 BOLD/ITALIC 轉成 `"bold"`/`"italic"`。
- 對照表只用**跨語言通用**的 key,不讀 Java 專屬的 key(例如 `JavaHighlightingColors`)。原因:plugin 只依賴 platform,PyCharm 這類 IDE 沒有 Java 模組;而且通用 key 已經涵蓋 spec 要求的六個語法類別。
- 讀取 scheme 時拋出例外,就送 `theme: null`,webview 依現有邏輯套用內建的淺色/深色主題。這是 `syntax-highlighting` 既有的降級路徑,沒有新增行為。
- 替代方案:在 webview 端改用 IntelliJ 自己的 highlighter 產生 HTML。**不採用**,因為要改 `ui/`,而且 snippet 經常來自已經不存在的檔案版本(anchor 內容),沒有 PSI 可以上色。

### 決策 6:ask-agent 在 ① 先走既有的退回路徑

webview 的走讀畫面一律會顯示「問 AI」按鈕,① 不能讓它沒有反應。做法:

- `destination: 'clipboard'`:複製 prompt,回 `askAgentResult: clipboard`
- `destination: 'chat'`:JetBrains 沒有對應的 chat 命令,直接複製到剪貼簿,回 `chatUnavailable`。webview 會顯示現有的「這個編輯器沒有可用的 Chat,已改為複製到剪貼簿」文案,完全符合 `ask-agent` spec「Chat 不可用時退回剪貼簿並明確告知」

所以 `askAgentPrompt.ts` 要在 ① 移植(55 行,納入 fixture)。可設定目標(剪貼簿/終端機指令/IDE action ID)留給 change ③。

### 決策 7:JCEF 不可用時的降級

`JBCefApp.isSupported()` 為 false 時,tool window 不建立瀏覽器,改放一個 Swing 說明面板:顯示原因,並建議到 Help → Find Action → Choose Boot Java Runtime 改用內建的 JetBrains Runtime。說明文字走 `CodeWalkBundle`,和介面語言一致。

### 決策 8:ref 漂移照搬 TS 版的 `git` CLI 做法

在背景執行緒用 `GeneralCommandLine("git", "rev-parse", "HEAD")`,工作目錄設為 `project.basePath`。失敗(沒有 git、不是 repo)時回 null,行為同 `getWorkspaceHead()`。

不用 Git4Idea API 的原因:那是另一個 plugin,依賴它就不再是 platform-only;而且 `rev-parse` 的語意和 VS Code 版完全相同,零歧義。

### 決策 9:測試策略——一致性 fixture + Kotlin 單元測試 + 手動 checklist

- **一致性 fixture** 放在 `tests/conformance/`,每個 case 一個目錄,內含 `input`(walk JSON、目前的檔案內容等)與 `expected.json`:

  ```
  tests/conformance/
  ├── schema/<case>/{walk.json, expected.json}        # {"ok":true} 或 {"ok":false,"error":"<逐字英文訊息>"}
  ├── anchor/<case>/{walk.json, files/…, expected.json} # AnchorReport
  ├── snippet-preview/<case>/…                          # SnippetPreviewResult[]
  ├── ask-agent-prompt/<case>/…                         # prompt 全文
  ├── quiz-score/<case>/{walk.json, input.json, expected.json}  # 及格門檻與計分
  ├── language/cases.json                               # 副檔名 → 語言
  └── locale/cases.json                                 # IDE 語言標籤 → 介面語言
  ```

  - TS 端:新增 `tests/conformance.test.ts`,掃描 fixture 呼叫既有函式比對。`tests/` 已在 tsconfig 的 include 裡。
  - Kotlin 端:`ConformanceTest.kt`,Gradle 以 system property 把 `../tests/conformance` 的絕對路徑傳給測試。
  - **規則**:改 `shared/schema.ts`、`anchorCheck.ts`、`snippetPreview.ts`、`askAgentPrompt.ts`、`language.ts` 任一處行為時,必須新增或更新 fixture。這條會寫進 CLAUDE.md。
  - 第一批 case 先從既有 Vitest 測試裡的輸入萃取,不另外發明。
- **host 文案一致性**:Vitest 讀 `CodeWalkBundle.properties` 與 `_zh.properties`,比對 3 個 `host.*` key 的英文與繁中是否和 `shared/i18n.ts` 相同。避免為了 3 個字串引入建置期的產生器。
- **Kotlin 單元測試**:用來測不在 fixture 範圍內的部分,例如 `LafThemeVars` 每個變數都有退回值、`ColorSchemeTheme` 的對照、`Messages` 的解析與拒絕。
- **手動驗證 checklist**:寫在 tasks.md,逐條對應 `jetbrains-integration` 與 4 份 delta spec 的 scenario,在 `runIde` 中逐項勾選。至少要在 IntelliJ IDEA 和 PyCharm 各跑一次。
- **CI**:repo 目前**沒有任何 CI workflow**(`.github/` 只有 `FUNDING.yml`)。新增 repo 的第一支 workflow `.github/workflows/ci.yml`,兩個 job:`node`(`pnpm test`、`pnpm typecheck`、`pnpm format:check`)與 `jetbrains`(`pnpm build` → `./gradlew test buildPlugin verifyPlugin`)。fixture 要在兩邊同時把關才有意義,只跑 Gradle 那一邊等於只守一半。

### 決策 10:介面語言

- 判定來源是 `DynamicBundle.getLocale()`(IDE 目前的介面語言,不是 JVM 的預設 Locale)。取得的語言字串交給和 `resolveLocale()` 相同的規則:`zh` 開頭一律繁中,其他英文。這條規則在 Kotlin 端重寫(只有一行判斷),並納入 fixture 的 `language` 類。
- 判定結果寫進 HTML 的 `<html lang>`,webview 照現有方式讀回(`ui/main.ts:53`)。
- 動作名稱與 3 個 host 文案放 `CodeWalkBundle.properties`(英文)和 `CodeWalkBundle_zh.properties`(繁中)。目前的中文語言包是 `zh_CN`,會落到 `_zh`,這正是 spec 要的「中文一律繁中」。

## Risks / Trade-offs

- **[兩份實作漂移]** fixture 只保護已經寫進去的 case → 用規則強制「行為變更必須帶 fixture」(寫進 CLAUDE.md),code review 時檢查。第一批 case 直接從既有 Vitest 測試萃取,覆蓋面和現有測試相同。
- **[不設 `untilBuild`]** 未來某版 IDE 移除 API 時,使用者可能裝了才壞 → CI 的 `verifyPlugin` 對最新正式版與 EAP 檢查,有問題時再補上限或修正。
- **[每個專案視窗各一個 JCEF 瀏覽器]** 開很多專案時記憶體增加(每個約數十 MB)→ 可以接受;tool window 第一次開啟才建立瀏覽器,沒用過 CodeWalk 的專案零成本。
- **[color scheme 對照是近似]** IntelliJ 的語意分類(例如 Java 的 annotation 名稱)和 TextMate scope 不是一對一,面板上的上色會比編輯器粗一點 → spec 只要求六個主要類別一致;其餘落到預設文字色,不會出現突兀的配色。
- **[開發需要兩套工具鏈]** 建置 JetBrains 版需要 Node/pnpm 加上 JDK 17+/Gradle → README 的開發段落寫清楚;CI job 依序安裝兩套。
- **[JCEF 回呼不在 EDT]** 在回呼裡直接操作編輯器會造成 threading assertion → 決策 2 的執行緒規則統一由 controller 負責切換。
- **[shim 必須比 `webview.js` 先執行]** 順序錯了,`acquireVsCodeApi` 會是 undefined,面板整片空白 → shim 放在 `<head>` 的第一個 script,手動 checklist 的第一項就是「面板正常顯示列表」。

## Migration Plan

使用者端不需要遷移:VS Code 版行為與 `.codewalk.json` 都不變。交付順序:

1. 依 tasks 實作,通過 fixture、Kotlin 測試、手動 checklist
2. `./gradlew buildPlugin` 產出 `jetbrains/build/distributions/codewalk-<version>.zip`,交給團隊從磁碟安裝試用
3. 同步更新文件:CLAUDE.md(定位、分層規則、fixture 規則、指令)、`openspec/decisions.md`(Kotlin 重寫、同 repo、plugin ID、發佈路徑、最低版本)、`docs/glossary.md`(「JetBrains 版/VS Code 版」、「一致性 fixture」)、README 的安裝段落
4. 註冊 JetBrains Marketplace vendor 並送審。通過之後,從磁碟安裝的使用者會依 plugin ID 自動接上 Marketplace 的更新

回滾:JetBrains 版和 VS Code 版互相獨立,出問題時團隊解除安裝 plugin 即可,不影響 VS Code 使用者。

## Open Questions

- **Marketplace 描述的雙語**:JetBrains Marketplace 能不能依語言切換描述,上架前再查。spec 已經把這件事排除在規範範圍外,所以不影響實作。
- **plugin 簽章**:Marketplace 上架需要簽章憑證(`signPlugin`)。① 先交付未簽章的 zip,上架時再設定,不影響 tasks 的拆法。
