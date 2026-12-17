# Tasks

**建議開發方式**:本 change 的元件分四類:

- **協定與 schema**:走 **tdd skill**。
  - 範圍:`shared/protocol.ts` 的 `askAgentTarget` 訊息、`destination: 'target'`、`outcome` 與 `reason`。
  - 先改 `parseWebviewToHostMessage` 與 Kotlin `Messages.kt` 的測試,再改實作。
- **純邏輯**:走 **tdd skill**(red-green-refactor)。
  - 範圍:`shared/terminalText.ts` 與 `TerminalText.kt`、`resolveAskAgentTarget`、交付結果的分派。
  - 兩個 host 共有的清理規則,紅燈來源是 `tests/conformance/terminal-text/` 的共用 fixture(TS 版是規格)。
- **webview UI**:走 **tdd skill**,在既有的 `ui/render/walking.test.ts` 加案例。
  - 範圍:按鈕文字、`delivered` 與 `commandOpened` 的回饋。
  - 視覺沿用現有的按鈕與警示區塊,不新增 design token。
- **extension host 與 IDE 接線**:直接實作,不新增 mock 基礎設施。
  - 範圍:VS Code 的終端機與命令、JetBrains 的設定頁、action、Terminal plugin。
  - VS Code 以打包的 VSIX 安裝驗證(F5 dev host 目前失效),JetBrains 以 `./gradlew runIde` 驗證,都收進最後一群的手動 checklist。

**切片順序**:

- 群 1:spike 先定下各 host 的終端機分支與預設 AI 工具清單。
- 群 2:協定與按鈕文字端到端走通。完成後,改設定按鈕文字就會跟著變,行為仍是原本的 Chat 或剪貼簿。
- 群 3:終端機文字清理,以兩邊共用的 fixture 鎖住。
- 群 4、5:VS Code 的終端機目標、命令目標,各自可以 demo。
- 群 6、7、8:JetBrains 的設定頁與提示、action 目標、終端機目標,各自可以 demo。

每一群各自帶自己的測試與文件。改到 `.ts` 後跑 `pnpm format`;改到被 `.codewalk/` 引用的程式碼(例如 `src/viewProvider.ts`)後跑 `pnpm relocate-anchors`。

---

## 1. Spike:終端機模式與預設 AI 工具

判定標準見 design.md「Spike」一節與決策 4。結果只決定走哪條既有分支,不改 spec。

- [x] 1.1(AFK)S1:確認 VS Code extension API 讀不讀得到 xterm 的 bracketed paste 模式。
  - 要查的地方:`Terminal.state`、shell integration、`vscode.d.ts`、proposed API。
  - **驗證**:結論寫回 design.md「Spike」的 S1,並註明 VS Code 走單行或多行。
- [x] 1.2(HITL)S2:在 2024.2 沙盒 IDE 的 classic terminal 確認兩點,做法是寫一個暫時的 action 印出結果。
  - 能不能用公開 API 讀到 JediTerm 的 bracketed paste 模式。
  - widget 的 paste 能不能由程式呼叫。
  - **驗證**:在終端機執行 `zsh`(會開啟 bracketed paste)與 `cat`(不會)兩種情況下各觀察一次,結論寫回 S2,然後拿掉暫時的程式碼。
- [x] 1.3(HITL)S3:在 2025.2 以上的 reworked terminal 做與 1.2 相同的確認。
  - 另外以 `./gradlew verifyPlugin` 確認用到的 API 不是 Experimental 或 Internal,否則不能用。
  - **驗證**:結論寫回 S3。
- [x] 1.4(HITL)S4:在 2025.x 安裝 AI Assistant、Junie、GitHub Copilot、Claude Code 外掛,記錄各自「開啟對話輸入區」的 action ID。
  - **驗證**:用 Find Action 觸發每個 action 後,輸入區真的打開;結果寫回 S4,並列出收錄的清單。驗證不過的工具不收錄。
  - 進度:四個 ID 已從 plugin.xml 讀出並填入 `AskAgentPresets.kt`(見 S4)。AI Assistant 和 Junie 需要付費帳號，經使用者同意不實測、直接收錄。Copilot 和 Claude Code 已在 2025.2 實測通過。

## 2. 協定與按鈕文字(兩個 host,行為暫不變)

對應 `ask-agent`「把當前步驟交給 AI 助手的入口」的按鈕文字 scenario,以及「讀者可設定送出目標」的「VS Code 預設送進 Chat」「改設定後按鈕立即更新」。

- [x] 2.1(AFK)把 `shared/protocol.ts` 改成 design 決策 1、2 的形狀:
  - 新增 `askAgentTarget` 訊息。
  - `destination` 改為 `'target' | 'clipboard'`。
  - `AskAgentOutcome` 改為 `delivered`、`commandOpened`、`clipboard`、`fallback`、`failed`,另加 `reason` 與 `name`。
  - 同步更新 JSDoc。
  - **驗證**:協定解析的 Vitest 測試涵蓋新舊 `destination`,舊值 `'chat'` 會被拒絕。
- [x] 2.2(AFK)`Messages.kt` 對應 2.1。
  - **驗證**:`./gradlew test` 裡的訊息序列化與解析測試通過。
- [x] 2.3(AFK)`ui/render/walking.ts` 與 `ui/main.ts` 依 `askAgentTarget` 組出按鈕文字,常駐入口和就近浮出的入口共用同一個值;沒收到訊息時視為 `chat`。`shared/i18n.ts` 補上按鈕文案。
  - **驗證**:`walking.test.ts` 涵蓋四種 `kind`,以及 `command` 有 `name` 和沒有 `name` 兩種情況。
- [x] 2.4(AFK)webview 依新的 `outcome` 顯示回饋:
  - `delivered` 與 `commandOpened` 是暫時性訊息。
  - `fallback` 的文字依 `reason` 選擇。
  - `shared/i18n.ts` 補上 5 個原因與「已複製並開啟 {name},請貼上」的文案。
  - **驗證**:`walking.test.ts` 每種 `outcome` 至少一個案例;`tests/jetbrainsBundle.test.ts` 通過。
- [x] 2.5(AFK)VS Code 端:
  - `package.json` 新增三個 `codewalk.askAgent.*` 設定,並在 `package.nls*.json` 補上雙語說明。
  - 新增 `src/askAgentTarget.ts` 的 `resolveAskAgentTarget`。
  - `viewProvider` 在 webviewReady 之後與設定變更時送出 `askAgentTarget`。
  - 原本的 Chat 交付移進 `askAgentTarget.ts`,改回報 `delivered` 或 `fallback/chatUnavailable`。
  - **驗證**:`resolveAskAgentTarget` 的單元測試涵蓋預設值、非法值、`command` 沒填 ID 三種情況;`pnpm test` 全綠。
- [x] 2.6(AFK)JetBrains 端:`WalkPlayerController` 在 webviewReady 後送出 `askAgentTarget(kind=clipboard)`,`target` 出口改為寫入剪貼簿並回報 `clipboard`。
  - **驗證**:`./gradlew test` 通過;在 `runIde` 中按鈕顯示「送到剪貼簿」。
  - 進度:`./gradlew test` 已通過;`runIde` 目視確認併入 9.3。
- [x] 2.7(AFK)在 `docs/glossary.md` 新增「送出目標」。
  - **驗證**:定義與 spec 用詞一致,全 repo 沒有其他說法(例如「送出對象」)。

## 3. 終端機文字清理(兩個 host 共用的合約)

對應 `ask-agent`「送往終端機的內容不含控制字元」,以及「送往終端機只在可安全貼上時寫入」的單行規則;規則見 design.md 決策 5。

- [x] 3.1(AFK)TDD 實作 `shared/terminalText.ts` 的 `sanitizeForTerminal` 與 `toSingleLine`,並在 `scripts/gen-conformance-fixtures.ts` 產生 `tests/conformance/terminal-text/`。
  - 案例涵蓋:`ESC[201~` 注入、C1 控制字元、`\r\n`、tab、只有一般文字的原樣保留、多行收成單行。
  - **驗證**:`tests/conformance.test.ts` 跑新的 fixture 全綠。
- [x] 3.2(AFK)實作 Kotlin 版 `TerminalText.kt`。
  - **驗證**:`ConformanceTest.kt` 跑同一組 fixture 全綠。

## 4. VS Code:終端機目標

對應 `ask-agent`「送往終端機只在可安全貼上時寫入」(依 S1 的結論,VS Code 走多行或單行)、「提問填入 Chat 後不自動送出」的「終端機中不按 Enter」。

- [x] 4.1(AFK)在 `askAgentTarget.ts` 加入終端機交付:
  - 取 `window.activeTerminal`,沒有就回報 `fallback/noTerminal`,並把提問寫入剪貼簿。
  - 有的話,依 S1 的結論以 `toSingleLine`(或多行分支)處理後呼叫 `sendText(…, false)`,再呼叫 `show(false)`,回報 `delivered`。
  - 寫入前一定先經過 `terminalText` 清理。
  - **驗證**:分派邏輯抽成純函式,用單元測試涵蓋「沒有終端機」「有終端機」兩條路徑,並斷言 `sendText` 的第二個參數是 `false`。
- [x] 4.2(AFK)在 README 的設定說明補上 `codewalk.askAgent.target: terminal` 的用法與單行限制。
  - **驗證**:README 的描述與實際行為一致。

## 5. VS Code:命令目標

對應 `ask-agent`「送往 IDE 命令/action 先複製再開啟」,以及「Chat 不可用時退回剪貼簿並明確告知」的「指定的命令不存在」。

- [x] 5.1(AFK)在 `askAgentTarget.ts` 加入命令交付,依 design.md 決策 7 的順序:
  - 先寫剪貼簿,失敗就回報 `failed`。
  - 用 `getCommands(true)` 查命令是否存在,不存在回報 `fallback/commandNotFound`。
  - 不帶參數執行 `executeCommand(id)`,拋錯回報 `fallback/commandFailed`,成功回報 `commandOpened`(帶 `name`)。
  - **驗證**:單元測試涵蓋剪貼簿失敗時不執行命令、命令不存在、執行拋錯、成功四條路徑。
- [x] 5.2(AFK)README 補上 `command` 目標與 `commandLabel` 的設定範例。
  - **驗證**:範例中的命令 ID 是 VS Code 內建、實際可執行的命令。

## 6. JetBrains:設定頁與未設定提示

對應 `jetbrains-integration`「JetBrains 版的送出目標設定」(預設為剪貼簿、設定套用到所有專案視窗)與「未設定送出目標時提示一次設定入口」。

- [x] 6.1(AFK)實作 `CodeWalkSettings`(app 層級)、`CodeWalkConfigurable`(Tools → CodeWalk)、設定變更 topic,並在 `plugin.xml` 註冊。
  - 選單依 S4 的清單過濾「目前存在的 action」;讀者已選定的項目即使已不存在仍保留顯示。
  - `CodeWalkBundle*.properties` 補上設定頁文案。
  - **驗證**:
    - Kotlin 單元測試涵蓋「`target == null` 視為剪貼簿」與狀態序列化。
    - 在 `runIde` 中開兩個專案,改設定後兩邊的按鈕文字都更新。
  - 進度:單元測試已通過;預設 AI 工具清單已由 1.4 填入;`runIde` 目視確認併入 9.3。
- [x] 6.2(AFK)實作 `AskAgentNudge`,依 design.md 決策 8。
  - **驗證**:
    - 單元測試涵蓋「未設定時第一次觸發會提示」「同一次執行期間不重複」「明確設定後不提示」。
    - 在 `runIde` 中點通知上的連結,會開啟 Tools → CodeWalk。
  - 進度:單元測試已通過;`runIde` 目視確認併入 9.3。
- [x] 6.3(AFK)在 `docs/modules/jetbrains-plugin.md` 的已知限制中移除「ask-agent-targets 待做」;`plugin.xml` 的 description 補一行送出目標的說明。
  - **驗證**:文件與設定頁的實際選項一致。

## 7. JetBrains:action 目標

對應 `ask-agent`「送往 IDE 命令/action 先複製再開啟」,以及 `jetbrains-integration` 的「選擇已驗證的 AI 工具」「自訂 action 不存在」。

- [x] 7.1(AFK)實作 `AskAgentDelivery.kt` 的 action 交付,依 design.md 決策 7:
  - 先寫剪貼簿。
  - 用 `ActionManager.getAction` 判斷 action 是否存在。
  - 在 EDT 上呼叫 `ActionManager.tryToExecute`;callback 被 rejected(presentation 不是 enabled)時視為 `commandFailed`。
  - `askAgentTarget.name` 取 action 的 `templatePresentation.text`。
  - **驗證**:
    - 分派邏輯以介面隔開 IntelliJ API,單元測試涵蓋四條路徑。
    - 在 `runIde` 中以自訂 action ID `ActivateProjectToolWindow` 確認會出現「已複製並開啟」;填一個不存在的 ID,確認會退回剪貼簿並顯示原因。
  - 進度:四條路徑的單元測試已通過;`runIde` 實機確認併入 9.3。

## 8. JetBrains:終端機目標

對應 `ask-agent`「送往終端機只在可安全貼上時寫入」的全部 scenario;分支依 S2、S3 的結論。

- [x] 8.1(AFK)在 `plugin.xml` 以選用依賴宣告 `org.jetbrains.plugins.terminal`,另建 `codewalk-terminal.xml`,只在這份檔案註冊 `TerminalDelivery`。Terminal plugin 停用時,交付回報 `noTerminal`。
  - **驗證**:`./gradlew verifyPlugin` 沒有新的違規;停用 Terminal plugin 後觸發「送進終端機」,會退回剪貼簿並顯示原因。
- [x] 8.2(AFK)實作 classic terminal 的交付:
  - 取 Terminal 工具視窗目前選取的分頁。
  - 依 S2 的結論決定:讀得到模式時,模式開啟才走 widget 的 paste,關閉就回報 `fallback/pasteUnsafe`;讀不到模式時用 `toSingleLine` 寫入。
  - 一律先經過 `TerminalText` 清理,最後啟用 Terminal 工具視窗。
  - **驗證**:在 `runIde`(2024.2)中分別以 `zsh`、`cat`、沒有分頁三種情況觸發,結果符合 spec 對應的 scenario。
- [x] 8.3(AFK)依 S3 的結論實作 reworked terminal 的交付:一律用 `TerminalWidget.getTtyConnector()` 寫入 `toSingleLine` 的結果,`ttyConnector` 為 null 時回報 `noTerminal`。不用反射取 `TerminalInput`。
  - **驗證**:在 `./gradlew runIde2025` 重做 8.2 的三種情況;`zsh` 與 `cat` 都應收到單行且沒有執行。
  - 進度:8.1–8.3 的分派由 `AskAgentDeliveryTest` 涵蓋;停用 Terminal plugin、`runIde` 與 `runIde2025` 的實機三種情況併入 9.3。

## 9. 驗證通過

- [x] 9.1(AFK)跑完所有自動化檢查。
  - 結果(2026-12-17):`pnpm test` 730 項通過;`./gradlew test` 通過;`verifyPlugin` 在 2024.2 與 2026.3 都相容，只剩兩個原本就有的 deprecated 用法;anchor 全部相符;`pnpm format` 沒有 diff。
  - **驗證**:`pnpm test`、`cd jetbrains && ./gradlew test verifyPlugin`、`pnpm relocate-anchors` 全綠,`pnpm format` 之後沒有 diff。
- [x] 9.2(HITL)VS Code 手動驗證 checklist。用 `pnpm package` 打包 VSIX 安裝(F5 dev host 目前失效),逐一確認:
  - 預設送進 Chat。
  - 改為 `terminal` 後按鈕立即更新。
  - 在 Claude Code CLI 中收到提問,且沒有按 Enter。
  - 沒有終端機時退回剪貼簿並顯示原因。
  - `command` 目標的成功與命令不存在兩種情況。
  - 導讀標題含 `ESC[201~` 時沒有東西被執行(用含此字元的暫存導讀檔測試)。
  - 「複製提問」的內容與改動前相同。
- [ ] 9.3(HITL)JetBrains 手動驗證 checklist,分別在 `runIde` 的 2024.2 與 2025.2 上執行,逐一確認:
  - 預設剪貼簿與第一次的設定提示。
  - 預設 AI 工具與自訂 action 兩種目標。
  - 終端機的三種情況。
  - 兩個專案視窗的設定同步。
  - 控制序列注入測試。
  - **延後(2026-12-17)**:使用者決定先歸檔，不在本 change 實測。以上行為目前只有單元測試與 conformance fixture 涵蓋。
    - 補測時優先做兩項：終端機三種情況、控制序列注入。
    - 注入測試的做法：自備一份導讀，在標題與 narration 裡夾 `\u001b[201~echo PWNED` 和 `\u009b201~`,終端機停在 zsh 時送出，確認沒有東西被執行。
    - 已實測過的部分:1.4 的 Copilot 與 Claude Code 預設工具(2025.2)。

## Workflow follow-up

- verify 階段走雙輪深審:這個 change 會把不受信任的文字送進終端機。
- 封存後跑 `/sync-module-docs`,更新 `docs/modules/agent-bridge.md` 與 `docs/modules/jetbrains-plugin.md`。
