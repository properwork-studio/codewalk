# Proposal

## Why

讀者卡住時想問的 AI 助手不一定是編輯器內建的 Chat:有人在終端機跑 Claude Code 或 Codex,有人用 JetBrains 的 AI Assistant、Junie 或 Copilot 外掛。現在的「送進 Chat」只認 VS Code 內建 Chat,JetBrains 版永遠退回剪貼簿,這些讀者每次都得自己切視窗、找到輸入框、再貼上。本 change 讓讀者指定提問要送去哪裡,一鍵就停在自己慣用的助手面前。

本 change 由 JetBrains 支援的 ③ 拆出(grill-me 2026-12-17 定案),需求在 `/kickoff ask-agent-targets` 的 grill-me 收斂。

## What Changes

- **可設定的送出目標**:「送進 Chat」改為送到讀者設定的**送出目標**,共三種:
  - 剪貼簿。
  - 終端機:貼進目前選取的終端機分頁。
  - IDE 命令/action:VS Code 的 command,或 JetBrains 的 action。
  - VS Code 的「內建 Chat」維持現行行為,是預設目標。
- **終端機目標**:
  - 只把提問貼進目前選取的終端機分頁,不按 Enter、不啟動任何 CLI。
  - 終端機前景程式已開啟 bracketed paste 模式時才寫入,讓多行提問整段停在輸入框。
  - 未開啟時退回剪貼簿並說明原因。若兩個 host 都讀不到這個模式狀態,改為把換行收成空白、以單行送出(見 Open Questions)。
  - 系統不自行包 `ESC[200~`,避免在不支援的程式裡變成亂碼或觸發執行。
- **IDE 命令/action 目標**:
  - 兩個 host 一致:先把提問寫入剪貼簿,再觸發指定的命令/action,接著提示「已複製並開啟 X,請貼上」。
  - 找不到命令或執行失敗時,沿用既有的「退回剪貼簿並明確告知」。
- **按鈕顯示目標名稱**:
  - host 以協定訊息告知目前的送出目標(design 決策 1 改為新增一則訊息),webview 依此顯示「送進終端機」「送進 Copilot」等文字。
  - 沒帶這個欄位時維持「送進 Chat」。
  - 這推翻了 grill-me 前期「不動 `ui/`」的假設;webview 與兩個 host 同版發佈,協定不需相容舊版。
- **VS Code 設定**:
  - `codewalk.askAgent.target`,值為 `chat` / `terminal` / `command`,預設 `chat`。
  - 指定 command ID 的設定。
  - 選填的 `codewalk.askAgent.commandLabel`,未填時按鈕顯示「送進命令」。
- **JetBrains 設定頁**:
  - 位在 Settings → Tools → CodeWalk,為 app 層級設定。
  - 下拉選單只列出 design 階段實際驗證過 action ID 的 AI 工具,候選為 AI Assistant、Junie、Copilot、Claude Code 外掛。
  - 另外提供終端機、剪貼簿,以及自訂 action ID。
  - 按鈕文字取 action 本身的顯示名稱。
  - JetBrains 預設目標為剪貼簿。
- **JetBrains 首次退回剪貼簿時的提示**:每個 session 第一次退回剪貼簿時顯示一則通知,附「設定送出目標」連結。
- **不改的部分**:「複製提問」按鈕與提問內容都不變,兩個出口產生的內容仍完全相同。
- 新名詞「送出目標」寫入 `docs/glossary.md`。

## Capabilities

### New Capabilities

(無)

### Modified Capabilities

- `ask-agent`:
  - 「把當前步驟交給 AI 助手的入口」:Chat 出口改為送到設定的送出目標,按鈕文字隨目標名稱顯示。
  - 「提問填入 Chat 後不自動送出」:擴及所有目標,終端機不按 Enter,命令/action 只複製並開啟。
  - 「Chat 不可用時退回剪貼簿並明確告知」:擴及終端機未開 bracketed paste、命令/action 找不到或失敗的情境。
  - 新增終端機目標與命令/action 目標各自的 requirement。
  - 新增「讀者可設定送出目標」的編輯器中立 requirement。
- `jetbrains-integration`:
  - 新增 JetBrains 版的送出目標設定頁,含預設選項、驗證過的 AI 工具清單與自訂 action ID。
  - 預設目標為剪貼簿。
  - 每個 session 第一次退回剪貼簿時通知一次並附設定連結。

`interface-localization` 不列入:按鈕的固定文案走既有雙語機制;action 顯示名稱與自訂標籤屬於外部提供的文字,不翻譯,在 `ask-agent` 內敘明即可。

## Impact

- **VS Code host(`src/`)**:
  - 送出目標的分派:chat、terminal、command。
  - 終端機寫入與 bracketed paste 偵測。
  - 命令觸發與退回剪貼簿。
  - `package.json` 新增三個設定與雙語描述(`package.nls*.json`)。
- **JetBrains host(`jetbrains/`)**:
  - 設定頁:`Configurable`,加上 app 層級的 `PersistentStateComponent`。
  - 終端機寫入:需同時處理 2024.2 classic 與 2025.x reworked terminal API。
  - action 觸發。
  - 首次退回剪貼簿的通知。
  - `plugin.xml` 新增對應擴充點。
- **協定(`shared/protocol.ts`)**:新增 host → webview 的 `askAgentTarget` 訊息;`askAgent` 的 `destination` 與 `askAgentResult` 的結果值調整(design 決策 1、2)。
- **webview(`ui/`)**:按鈕文字改讀目標名稱欄位,沒有該欄位時沿用現行文案。
- **文案(`shared/i18n.ts`)**:新增按鈕與提示文案;JetBrains 端的同步由 `tests/jetbrainsBundle.test.ts` 把關。
- **測試**:提問組裝的 fixture 不變;新增終端機文字清理的一致性 fixture(`tests/conformance/terminal-text/`,design 決策 5);兩個 host 各自補分派與退回邏輯的單元測試。
- **文件**:
  - `docs/glossary.md`:新增「送出目標」。
  - `docs/modules/agent-bridge.md`。
  - `docs/modules/jetbrains-plugin.md`。
  - README 補上設定說明。
- **不動**:提問內容的組裝與其一致性 fixture、`.codewalk.json` 格式、URI 與 MCP。
- **審查**:會把不受信任的文字(導讀標題、框選內容)送進終端機,verify 階段建議走雙輪深審。

## Out of Scope / Non-goals

- 修改提問內容或「複製提問」按鈕。
- 啟動 CLI、自動按 Enter、代讀者送出。任何目標都只填不送。
- 把提問當參數傳給命令/action。外部命令的參數格式各家不一,統一走剪貼簿。
- MCP push,也就是主動把提問推給 agent。
- 依專案分別設定送出目標。JetBrains 版只有 app 層級設定,VS Code 版沿用其設定範圍機制,本 change 不另外處理。
- 為未經驗證的 AI 外掛內建預設選項。這類外掛請讀者用自訂 action ID。

## Open Questions

- **兩個 host 能否讀到終端機的 bracketed paste 模式狀態**:VS Code 的 xterm、JetBrains 的 JediTerm 分別測,JetBrains 的 classic 與 reworked terminal 也要分開測。design 階段 spike 決定走「偵測後寫入」還是「收成單行」。
- **JetBrains AI 外掛 action ID 是否穩定**:AI Assistant、Junie、Copilot、Claude Code 外掛的 action ID 跨版本可能變動。design 階段逐一驗證,只有驗證過的才進下拉選單。
- **終端機前景程式不是 AI CLI 時的行為**:例如 shell 本身或 `vim`。前景程式開了 bracketed paste,系統就會照樣貼入;是否需要額外提示,design 決定。
