# Design

## Context

動機見 proposal.md「Why」,行為合約見 `specs/ask-agent/spec.md` 與 `specs/jetbrains-integration/spec.md`。

現況:

- **協定**:`shared/protocol.ts`
  - `askAgent { destination: 'chat' | 'clipboard', selection? }`:webview 送給 host。
  - `askAgentResult { outcome: 'chat' | 'clipboard' | 'chatUnavailable' | 'failed' }`:host 回給 webview。
  - host 目前沒有任何訊息會把「設定」告訴 webview,所以按鈕文字寫死在 `ui/render/walking.ts`(`t('askAgent.sendToChat')`)。
- **VS Code**:`src/viewProvider.ts` 的 `handleAskAgent()` 以 `workbench.action.chat.open` 帶 `isPartialQuery: true` 填入 Chat。第一次會補送一次;失敗就退回剪貼簿。
- **JetBrains**:`WalkPlayerController.handleAskAgent()` 一律複製到剪貼簿,`chat` 出口回報 `CHAT_UNAVAILABLE`。
- **提問組裝**:`src/askAgentPrompt.ts` 與 `AskAgentPrompt.kt` 已由一致性 fixture 鎖住,本 change 不動。

兩個 host 共用同一份 `dist/webview.js`,一起發版,所以協定不需要考慮新舊版本混用。

## Goals / Non-Goals

**Goals:**

- 兩個 host 用同一套協定表達「目前目標」與「交付結果」,`ui/` 不為任一 host 寫分支。
- 不受信任的文字進終端機前,兩個 host 用同一套規則清理,並以 fixture 鎖住。
- 從終端機 API 讀不讀得到 bracketed paste 模式,到 AI 外掛的 action ID 存不存在,這些不確定性都由 spike 在動手前定案。spike 的結果只決定「走哪條已設計好的分支」,不改 spec,也不改 tasks 結構。

**Non-Goals:**

- 不在 webview 做設定 UI。設定一律在編輯器原生的設定介面。
- 不支援同時設定多個目標,也不讓讀者每次臨時挑目標。
- 不偵測終端機前景程式是哪一個 CLI(見決策 6)。

## Decisions

### 決策 1:以新訊息 `askAgentTarget` 告知 webview 目前目標,不把欄位塞進既有訊息

grill-me 原本的結論是「在既有訊息加選填欄位」。實際對照協定後發現,沒有一則既有訊息適合承載設定:

- `walkLoaded` 與 `walkRestored` 只在載入時送,讀者改了設定不會再送一次。
- spec 要求改設定後不需重新載入就生效。

因此新增一則 host 送給 webview 的訊息:

```jsonc
// host → webview;host 在 webviewReady 後送一次,設定變更時再送
{ "type": "askAgentTarget", "kind": "chat" | "terminal" | "clipboard" | "command", "name": "Copilot" /* 選填 */ }
```

- **webview 組按鈕文字**:依 `kind` 從 `shared/i18n.ts` 取:
  - `chat` 顯示「送進 Chat」。
  - `terminal` 顯示「送進終端機」。
  - `clipboard` 顯示「送到剪貼簿」。
  - `command` 有 `name` 時顯示「送進 {name}」,沒有 `name` 時顯示「送進命令」。
- **為什麼由 webview 組文字**:固定文案走既有雙語機制;`name` 是外部文字,原樣插入。
- **收到訊息之前**:webview 視為 `chat`,對應 spec「未提供目標名稱時沿用原文案」。
- **否決的替代方案**:
  - host 直接送組好的整句文字:host 也得懂 webview 的語系,職責會重疊。
  - 放進 `walkLoaded`:設定變更無法即時反映。

### 決策 2:`destination` 改名為 `target`,結果改成 `outcome` 加 `reason`

```jsonc
// webview → host
{ "type": "askAgent", "destination": "target" | "clipboard", "selection": "…" }

// host → webview
{ "type": "askAgentResult",
  "outcome": "delivered" | "commandOpened" | "clipboard" | "fallback" | "failed",
  "reason": "chatUnavailable" | "noTerminal" | "pasteUnsafe" | "commandNotFound" | "commandFailed", // 僅 fallback
  "name": "Copilot" /* 僅 commandOpened、commandNotFound、commandFailed */ }
```

各 `outcome` 在 webview 的回饋:

- `delivered`(已送進 Chat 或終端機):按鈕暫時顯示「已送出」1.5 秒,沿用 `copied` 的計時器模式。
- `commandOpened`:提示「已複製並開啟 {name},請貼上」,屬於暫時性訊息。
- `fallback`:沿用現行 `chatUnavailable` 的警示區塊,文字依 `reason` 選擇,一直保留到換步驟。
- `failed`:不變。

`'chat'` 改名為 `'target'`,因為它已不再代表 Chat。`parseWebviewToHostMessage` 與 Kotlin 的 `Messages.kt` 同步更新;兩個 host 和 webview 一起發版,不留舊值相容。

### 決策 3:目標的設定與解析

**VS Code**:在 `package.json` 的 `contributes.configuration` 新增三個設定,說明走 `package.nls*.json`。

| key | 型別 | 預設 |
|---|---|---|
| `codewalk.askAgent.target` | `"chat" \| "terminal" \| "command"` | `"chat"` |
| `codewalk.askAgent.commandId` | string | `""` |
| `codewalk.askAgent.commandLabel` | string | `""` |

- 新增 `src/askAgentTarget.ts`:
  - 純函式 `resolveAskAgentTarget(config)`:把設定值轉成 `{ kind, name?, commandId? }`。
  - 遇到非法值視為 `chat`。`command` 沒填 `commandId` 時照樣解析成 `command`,交付時再回報 `commandNotFound`,讓讀者看得到錯誤,而不是默默改走 Chat。
- `viewProvider` 監聽 `onDidChangeConfiguration('codewalk.askAgent')`,有變動就重送 `askAgentTarget`。

**JetBrains**:

- 新增 `settings/CodeWalkSettings.kt`:app 層級的 `PersistentStateComponent`,存在 `codewalk.xml`。
  - 狀態為 `{ target: String? = null, actionId: String? = null }`。
  - `target == null` 代表讀者從未設定,行為等同剪貼簿,但會觸發決策 8 的提示。
- 新增 `settings/CodeWalkConfigurable.kt`:以 `applicationConfigurable parentId="tools"` 掛在 Tools → CodeWalk。
  - 介面是一個 ComboBox,選項依序為:剪貼簿、終端機、預設 AI 工具,以及「自訂 action ID」(選這項時會顯示文字欄位)。
  - 按下 apply 後,在 application message bus 發布 `AskAgentTargetListener` topic;每個專案的 `WalkPlayerController` 收到後重送 `askAgentTarget`,對應 spec「設定套用到所有專案視窗」。
- 新增 `askagent/AskAgentPresets.kt`:驗證過的 AI 工具清單,每筆是 `{ actionId }`。
  - 顯示名稱一律從 `ActionManager.getAction(id).templatePresentation.text` 取,不另外寫死。
  - 設定頁只列出目前 IDE 裡實際存在的 action。讀者已選定的項目即使後來不存在,仍保留顯示,避免設定被默默改掉。

### 決策 4:終端機多行貼入一律走終端機自己的 paste 路徑,不自行包控制序列

bracketed paste 的保護來自終端機把貼上內容包在 `ESC[200~` 和 `ESC[201~` 之間。「讀到模式已開啟」本身並不安全:如果只是讀到模式後用 `sendText` 把多行原文送出去,換行照樣會被當成 Enter 執行。

另一個做法是自己包控制序列,但 grill-me 已經排除:在不支援的程式裡會變成亂碼,包錯了還可能觸發執行。所以多行內容只能交給終端機自己的 paste 實作,由它依模式決定要不要包。

各 host 的路徑:

| host | 讀模式 | 多行(模式開啟時) | 單行(無從得知模式時) |
|---|---|---|---|
| VS Code | 預期讀不到(extension API 沒有暴露 xterm 的 modes),由 spike S1 確認 | — | `window.activeTerminal.sendText(line, false)` |
| JetBrains classic(JediTerm) | spike S2 | widget 本身的 paste 實作,由它負責包控制序列 | `TtyConnector.write(line)` |
| JetBrains reworked(2025.x) | 只能靠反射讀 internal 欄位,不採用(S3) | — | `TerminalWidget.getTtyConnector().write(line)` |

- **「目前選取的終端機分頁」**:
  - VS Code 取 `window.activeTerminal`。
  - JetBrains 取 Terminal 工具視窗目前選取的 content。
  - 兩邊都不存在時回報 `noTerminal`。
- **寫入成功後**:把終端機帶到前景。VS Code 呼叫 `terminal.show(false)`,JetBrains 啟用 Terminal 工具視窗,讓讀者直接看到內容。
- **JetBrains 的 Terminal plugin 是選用依賴**:用 `<depends optional="true" config-file="codewalk-terminal.xml">org.jetbrains.plugins.terminal</depends>` 宣告,終端機交付的實作只放在這份設定檔裡。IDE 停用 Terminal plugin 時,交付一律回報 `noTerminal`。
- **否決的替代方案**:VS Code 的 `workbench.action.terminal.paste`(先寫剪貼簿再貼)。它會依 xterm 的模式正確地包控制序列,但我們事前不知道模式;模式關閉時多行會被逐行執行,只能靠 VS Code 的多行貼上警告擋住,而讀者可能已經把這個警告關掉。spec 要求的是「不安全就不寫」,這個做法做不到。

### 決策 5:終端機文字清理放在 shared 純函式,加一致性 fixture

- 新增 `shared/terminalText.ts`,Kotlin 對應檔為 `TerminalText.kt`,內含兩個函式:
  - `sanitizeForTerminal(text)`:
    - 先把 `\r\n` 與 `\r` 統一成 `\n`。
    - 再移除 C0 控制字元(保留 `\n`、`\t`)、DEL(`\x7F`)與 C1 控制字元(`\x80`–`\x9F`)。
    - ESC 被移除後,`[201~` 只剩一般文字,無法結束 bracketed paste。
  - `toSingleLine(text)`:先做 `sanitizeForTerminal`,再把每段含 `\n` 的連續空白收成一個空白,並去掉頭尾空白。
- 清理範圍是整份提問,不只引用自導讀的部分。提問骨架只含一般文字,清理對它是 no-op;這樣做比區分來源簡單,也不會漏掉。
- **一致性 fixture**:新增 `tests/conformance/terminal-text/`,同時涵蓋兩個函式,由 `scripts/gen-conformance-fixtures.ts` 產生。
  - 這推翻了 grill-me F 的「不新增 fixture」。F 當時的前提是提問內容不變;清理規則是後來在 spec 階段加入的跨 host 行為,依 CLAUDE.md 的一致性 fixture 紀律必須上 fixture。

### 決策 6:不偵測前景程式是不是 AI CLI

grill-me 的未決事項 3 在此定案:不做額外提示。理由:

- 會開啟 bracketed paste 的前景程式(zsh、bash 5.1+、fish、vim 插入模式)收到貼上內容都只會停在輸入區,不會執行,剩下的風險只是「貼錯地方」。讀者看得到,也刪得掉。
- 要判斷前景程式是哪個 CLI,只能從行程名稱猜,不準,而且每個平台做法不同。
- 單行模式也一樣:內容不含 Enter,不會被執行。

### 決策 7:IDE 命令/action 的交付

兩個 host 的流程相同:

1. 寫入剪貼簿。失敗就回報 `failed`,不觸發命令。
2. 檢查命令是否存在。不存在就回報 `fallback/commandNotFound`;此時剪貼簿已經寫好,符合「退回剪貼簿」。
3. 觸發命令。拋錯就回報 `fallback/commandFailed`,成功則回報 `commandOpened`。

各 host 的做法:

- **VS Code**:
  - 用 `vscode.commands.getCommands(true)` 判斷命令是否存在。
  - 用 `executeCommand(id)` 觸發,不帶參數,對應 spec「不把提問當參數傳入」。
  - 先查存在,才分得出 notFound 與 failed;只靠 `executeCommand` 拋出的錯誤字串判斷太脆弱。
- **JetBrains**:
  - 用 `ActionManager.getAction(id)` 判斷 action 是否存在。
  - 在 EDT 上以專案主視窗為 context component 呼叫 `ActionManager.tryToExecute`。
  - 它會先跑 `update()`,presentation 不是 enabled 時把回傳的 callback 設為 rejected,這種情況視為 `commandFailed`。5 秒內沒有結果也視為 `commandFailed`,避免卡住訊息佇列。
  - 不用 `ActionUtil.invokeAction`:它沒有回傳值,呼叫端分不出成功或停用。
- **`name` 的來源**:VS Code 用 `commandLabel`,沒填就不帶;JetBrains 用 action 的 `templatePresentation.text`。

### 決策 8:JetBrains 未設定時的提示

- `AskAgentNudge`(application service)用一個記憶體旗標記錄這次 IDE 執行期間是否已提示過,不落地。
- 觸發條件:`CodeWalkSettings.target == null`,且這次執行期間還沒提示過。
- 內容是一則 `CodeWalk` 通知群組的 INFORMATION 通知,附一個 action,呼叫 `ShowSettingsUtil.showSettingsDialog(project, CodeWalkConfigurable::class.java)`。
- 讀者在設定頁按 apply 後,`target` 就不再是 null,即使選的是剪貼簿也一樣。之後就不會再提示,對應 spec「明確選擇剪貼簿後不提示」。

### 決策 9:元件清單

| 路徑 | 動作 |
|---|---|
| `shared/protocol.ts` | 修改:`askAgentTarget` 訊息、`destination: 'target'`、新的 `outcome` 與 `reason` |
| `shared/terminalText.ts` | 新增:`sanitizeForTerminal`、`toSingleLine` |
| `shared/i18n.ts` | 修改:按鈕文案(終端機、剪貼簿、命令,以及含 `{name}` 的版本)、「已送出」「已複製並開啟」,以及 4 個 fallback 原因 |
| `ui/render/walking.ts`、`ui/main.ts` | 修改:依 `askAgentTarget` 決定按鈕文字;新增 `delivered` 與 `commandOpened` 的回饋。框選後浮出的入口與常駐入口共用同一個值 |
| `src/askAgentTarget.ts` | 新增:設定解析與三種交付方式(Chat 沿用現行邏輯,從 `viewProvider` 移過來) |
| `src/viewProvider.ts` | 修改:`handleAskAgent` 改為分派;送出 `askAgentTarget`;監聽設定變更 |
| `package.json`、`package.nls*.json` | 修改:三個設定 |
| `jetbrains/…/protocol/Messages.kt` | 修改:對應協定 |
| `jetbrains/…/TerminalText.kt` | 新增:對應 `shared/terminalText.ts` |
| `jetbrains/…/settings/CodeWalkSettings.kt`、`CodeWalkConfigurable.kt` | 新增 |
| `jetbrains/…/askagent/AskAgentDelivery.kt`、`AskAgentPresets.kt`、`AskAgentNudge.kt` | 新增:剪貼簿與 action 交付、預設 AI 工具清單、未設定提示 |
| `jetbrains/…/askagent/TerminalDelivery.kt` | 新增:只由 `codewalk-terminal.xml` 註冊 |
| `jetbrains/…/WalkPlayerController.kt` | 修改:分派交付;訂閱設定 topic |
| `plugin.xml`、`codewalk-terminal.xml`、`CodeWalkBundle*.properties` | 修改或新增 |
| `tests/conformance/terminal-text/`、`scripts/gen-conformance-fixtures.ts` | 新增 fixture |
| `docs/glossary.md` | 新增「送出目標」 |

## Spike(實作前先做,結果回填本節)

- **S1 VS Code**:確認 extension API(含 `Terminal.state`、shell integration)讀不讀得到 xterm 的 bracketed paste 模式。預期讀不到,結論就是 VS Code 一律走單行。
  - **結論(2026-12-17)**:讀不到,VS Code 一律走單行。
    - `@types/vscode` 1.90 的 `TerminalState` 只有 `isInteractedWith`;較新版本多了 `shell`,同樣不含 xterm 的 DECSET 模式。
    - shell integration(`TerminalShellIntegration`)只提供 cwd 與命令執行,不提供模式。
    - proposed API 也沒有對應功能,而且上架的 extension 本來就不能啟用 proposed API。
- **S2 JetBrains classic**:在 2024.2 的 JediTerm 上確認:
  - 能不能以公開 API 讀到 bracketed paste 模式。
  - widget 的 paste 實作能不能由程式呼叫。
  - 兩者都可以才走多行,否則走單行。
  - **結論(2026-12-17,IDEA Community 2024.2.6 沙盒)**:兩者都可以,classic terminal 走多行。
    - 讀模式:`TerminalToolWindowManager.getWidgetByContent(selectedContent)` 取得 `JBTerminalWidget`,把 `widget.terminal` 轉型成 `JediTerminal`,呼叫 `isModelEnabled(TerminalMode.BracketedPasteMode)`。這是公開方法,但只在 `JediTerminal` 上,`Terminal` 介面沒有。zsh 提示字元下讀到 `true`,執行 `cat` 時讀到 `false`。
    - 呼叫 paste:`widget.terminalPanel.actions` 裡的 Paste 是 `TerminalAction`,`actionPerformed(null)` 會走 `TerminalPanel.pasteFromClipboard`,依模式包 `ESC[200~`/`ESC[201~`。zsh 下兩行停在輸入區沒有執行,`cat` 下逐行印回,行為符合預期。
    - 群 8 要處理的兩點:
      - Paste 只讀剪貼簿,走多行會覆寫讀者的剪貼簿,和命令目標的代價相同。
      - spike 以 mnemonic `VK_P` 找出 Paste,太脆弱。正式實作改比對 `getPasteActionPresentation()` 的名稱,找不到就降級為單行。上述 API 有沒有被標成 deprecated 或 internal,以 `verifyPlugin` 為準。
- **S3 JetBrains reworked**:在 2025.2 以上的 reworked terminal 上確認同樣兩點。如果需要的 API 是 `@ApiStatus.Experimental`,以 `verifyPlugin` 的結果決定能不能用;不能用就走單行。
  - **結論(2026-12-17,IDEA Community 2025.2.6.5 沙盒,`runIde2025`)**:reworked terminal 走單行,寫入只用公開介面。
    - 多行**技術上可行但不採用**。
      - 以 DataContext 的字串 key `"TerminalInput"` 取得 `com.intellij.terminal.frontend.TerminalInput`。
      - 讀模式要經過私有欄位 `sessionModel`,它的型別 `TerminalSessionModel` 標了 `@ApiStatus.Internal`。
      - `sendBracketedString` 依模式包控制序列,不經剪貼簿;zsh 和 `cat` 兩種情況都符合預期。
      - 這些類別都在 terminal 外掛的 content module `intellij.terminal.frontend` 裡,以 2024.2 編譯的本專案只能用反射取得。
    - `verifyPlugin` 對 2024.2 與 2026.3.1 都判定 Compatible,但它看不到反射呼叫,不能為上面那條路背書。依本節規則,改走單行。
    - 單行:`TerminalToolWindowManager.findWidgetByContent(selectedContent)` 取得 `TerminalWidget`,呼叫 `getTtyConnector()?.write(toSingleLine(prompt))`。
      - 這是公開介面,2024.2 也有,沒有 Internal 或 Experimental 標記。
      - 在 reworked terminal 實測：文字停在輸入區，沒有執行。
      - `ttyConnector` 為 null 時回報 `noTerminal`。
    - 群 8 判斷分頁類型的方式:`TerminalToolWindowManager.getWidgetByContent` 拿得到 `JBTerminalWidget` 的,就是 classic,走 S2 的多行;其餘走上述單行。
- **S4 AI 外掛的 action ID**:在 2025.x 上安裝 AI Assistant、Junie、GitHub Copilot、Claude Code 外掛,記錄各自「開啟對話視窗」的 action ID,確認觸發後真的會開啟輸入區,再寫入 `AskAgentPresets.kt`。驗證不過的工具不列入清單。
  - **結果**(2026-12-17,ID 取自各外掛 Marketplace 版本〔build IU-252〕的 plugin.xml):
    - AI Assistant 和 Junie 要綁信用卡才能用，無法實測。使用者決定仍然收錄，依據是 plugin.xml 的定義。
    - GitHub Copilot 和 Claude Code 已在 2025.2 實測：設定頁會出現這兩個選項，送出後會開啟工具，提問可以貼上。

    | 工具 | action ID | 依據 | 實測 |
    |---|---|---|---|
    | AI Assistant | `AIAssistant.ToolWindow.ShowOrFocus` | Tools 選單的 show-or-focus | 未實測(需付費) |
    | Junie | `ActivateElectroJunToolWindowToolWindow` | 外掛覆寫平台替 `ElectroJunToolWindow` 產生的 Activate action | 未實測(需付費) |
    | GitHub Copilot | `ActivateGitHubCopilotChatToolWindow` | 平台替 `GitHub Copilot Chat` 工具視窗產生的 Activate action | 2025.2 實測通過 |
    | Claude Code | `com.anthropic.code.plugin.actions.OpenClaudeInTerminalAction` | 外掛沒有對話視窗，這個 action 會在內建終端機啟動 `claude` | 2025.2 實測通過 |

    - Copilot 不用外掛自己的 `copilot.chat.show`:它是 `ToggleChatVisibilityAction`,對話視窗已開時會被收起來。
    - Claude Code 的 `SendToClaudeAction` 送的是編輯器選取範圍，不是剪貼簿，所以不適用。

## Risks / Trade-offs

- **[導讀內容夾帶控制序列,注入終端機]** → 決策 5 的清理規則加上 fixture 鎖住兩邊實作;verify 階段走雙輪深審,特別檢查「每條寫入終端機的路徑都先經過清理」。
- **[VS Code 只能單行,長提問可讀性較差]** → 提問本來就只帶指標,不帶 narration,單行仍讀得懂;需要多行的讀者可以改用「複製提問」。
- **[JetBrains reworked terminal API 變動快]** → 所有終端機呼叫都集中在 `TerminalDelivery.kt`;拿不到需要的 API 時降級為單行或 `noTerminal`,不會讓整個 plugin 載入失敗。
- **[AI 外掛 action ID 跨版本改名]** → 設定頁只列出目前存在的 action;已選定的 action 消失時,交付回報 `commandNotFound` 並退回剪貼簿,讀者會看到原因。
- **[命令目標會覆寫讀者原本的剪貼簿]** → 這是先複製再開啟的必要代價,「已複製並開啟」的提示已經講明。
- **[協定改名(`chat` 改成 `target`)]** → webview 與兩個 host 都在同一個 repo、同一次發版,沒有混版風險;協定單元測試同步更新。

## Migration Plan

- **VS Code**:預設 `chat`,讀者看到的行為和現在相同。
- **JetBrains**:預設剪貼簿。行為和現在實質相同(現在是「送進 Chat」失敗後退回剪貼簿),差別有兩點:
  - 按鈕改為「送到剪貼簿」。
  - 多了一次設定提示。
- 不需要資料遷移;rollback 直接 revert。

## Open Questions

- ~~預設 AI 工具清單最後收錄哪幾個,以及對應的 action ID,由 S4 決定。~~ 已由 S4 定案，見上表。
