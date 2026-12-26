# CodeWalk

[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

**安裝：** [VS Code Marketplace](https://marketplace.visualstudio.com/items?itemName=properworkstudio.codewalk-reader) · [Open VSX](https://open-vsx.org/extension/properworkstudio/codewalk-reader) (Cursor, Windsurf, VSCodium)

[English](README.md) | 繁體中文

> **附註:** 擴充套件介面會跟隨 VS Code 的顯示語言（中文或英文）。導讀內容（敘述、quiz 題目等）由各份導讀的作者撰寫，原樣呈現，不受此設定影響。

想要快速讀懂一份程式碼，最快的方式就是有個小老師坐在旁邊邊指邊講。CodeWalk 把那個過程搬進 VS Code 側邊欄。

CodeWalk 會讀 repo 裡的導讀檔，一步一步帶著走：自動跳到對應的行號並 highlight、附上敘述和術語解釋，走完還能用 quiz 檢查自己有沒有真的看懂。

新人上手、接手不熟的模組、AI寫了一大堆檔案、送PR時讓 reviewer 先摸清一份大 diff——這些場合都用得上。

![示範：CodeWalk 逐步播放一份六步導讀——編輯器跟著跳到各個檔案、展開一則術語解釋，最後進入 quiz](docs/images/demo.gif)

![CodeWalk 面板停在第 3 步，左側顯示步驟敘述、術語與程式碼片段，右側編輯器同步跳到 shared/schema.ts 並選取對應的行號範圍](docs/images/panel-walking.png)

## 快速開始

**1. 安裝**

在 VS Code 的 Extensions 面板搜尋 `CodeWalk`。裝完左側活動列會多一個路徑圖示。

**用 JetBrains IDE？** IntelliJ IDEA、PyCharm 等 2024.2 以上的 JetBrains IDE 也能用。到 Settings → Plugins → **Marketplace** 搜尋 **CodeWalk Reader**（[外掛頁面](https://plugins.jetbrains.com/plugin/37440-codewalk-reader)）並安裝，重啟 IDE 後右側會出現 `CodeWalk` 工具視窗。連不上 Marketplace 時，可從 [GitHub Releases](https://github.com/properwork-studio/codewalk/releases) 下載 zip，再用 **Install Plugin from Disk…** 安裝。閱讀進度一樣會記住；用 Find Action 執行 **自檢這份導讀**，問題會列在底部的 `CodeWalk Self-Check` 工具視窗。唯讀的 MCP server 在 JetBrains IDE 一樣可用（見[「跟 agent 一起用」](#跟-agent-一起用)）。在終端機開啟導讀一樣可以（見[「跟 agent 一起用」](#跟-agent-一起用)）。框選內容問 AI 也能用：預設複製到剪貼簿，也可以改送進終端機或 AI 外掛（見[「跟 agent 一起用」](#跟-agent-一起用)）。

**2. 準備一份導讀**

在 repo 根目錄開一個 `.codewalk/` 資料夾，放進 `*.codewalk.json`（[格式見下方](#codewalkjson-格式)）。

建議放在根目錄的 `.codewalk/`，但不限於此：可以用 `.codewalk/onboarding/` 這類子資料夾分類，也可以放在 `packages/foo/.codewalk/` 這類子專案裡，面板會依資料夾分組。完整規則見[「導讀會從哪裡找」](#導讀會從哪裡找)。

不想手寫 JSON？[**產生導讀的指引**](docs/authoring-walks.zh-TW.md) 附了一份可直接交給任何 AI 的 prompt，涵蓋三種範圍：整個 codebase、目前的 git diff，或你指定的特定部分。

> CodeWalk 目前只播放，**不會幫你產生導讀**。檔案要自己來：手寫、請 AI 寫、用任何工具產都行，只要符合格式就可以使用。

**3. 開始走**

點活動列的路徑圖示，或執行指令 `CodeWalk: 開啟導讀`，選一份就可以開始了。

| 按鍵      | 動作                   |
| --------- | ---------------------- |
| `→` / `↓` | 下一步                 |
| `←` / `↑` | 上一步                 |
| `Home`    | 回到這一步的程式碼位置 |
| `Esc`     | 回導讀列表             |

在導讀列表中，焦點位於資料夾或導讀時：`↑`／`↓` 移動，`→`／`←` 展開與收合資料夾，`Enter` 開啟導讀。

快捷鍵要 CodeWalk 面板有焦點的狀態才會生效，點一下 CodeWalk 面板任何地方就有了。

## 功能

- **逐步走讀**——每一步自動開檔、選取、捲到對應的行號範圍。焦點會留在面板上，所以你的手不用離開方向鍵
- **術語卡**——作者可以幫每一步標註術語，點一下展開解釋，不佔版面
- **六種說明元件**——提示、常見誤解、待辦、外部連結、程式碼片段、差異比對，細節見下方[「六種說明元件」](#六種說明元件)
- **語法highlight跟著你的主題走**——用 Shiki，配色直接取自你當下的 VS Code 主題。支援 23 種語言，清單見下方[「支援語言」](#支援語言)
- **Quiz 自測**——走完導讀可以接著作 Quiz 檢視自己是否有真的理解。每個選項都寫了為什麼對、為什麼錯，沒過會建議你重讀一遍或重做一遍 Quiz
- **失準偵測**——導讀寫的是某個時間點的程式碼，隨著專案持續進行，遲早可能會對不上。CodeWalk 會逐步核對：程式碼只是位移就自動跟上新行號，內容真的改了才標示失準，並附上重新產生本導讀的方式，一鍵複製
- **記住讀到哪**——關掉編輯器再開，列表上還能接續上次的進度
- **為「邊讀邊問 agent」而設計**——在面板裡框選一段文字，就能連同這一步的脈絡一起送進編輯器的 chat 或剪貼簿；導讀可以用 URI 直接開啟；還有一個唯讀的本機 MCP server 讓 agent 查你讀到哪。詳見[「跟 agent 一起用」](#跟-agent-一起用)

## 跟 agent 一起用

CodeWalk 假設你讀 code 的時候旁邊就有一個 AI agent，並把兩者接在一起，共三個方向。

**針對正在讀的東西發問。** 在面板裡框選任何文字（敘述或程式碼都可以），會浮出兩顆按鈕。一顆把組好的 prompt 填進編輯器的 chat——只填入、不自動送出，你可以先改再送；另一顆把同一段 prompt 複製到剪貼簿給終端機的 agent 用。兩者的 prompt 都會帶上你框選的內容，加上目前這一步的標題、敘述與 `file:line`，所以你不必再重新交代自己讀到哪。編輯器沒有對應的 chat 指令時（例如較舊版的 Cursor），會自動退回剪貼簿。

**選擇提問送去哪裡。** 第一顆按鈕會送到你的「送出目標」，在 VS Code 設定裡用 `codewalk.askAgent.target` 指定，按鈕文字會跟著變。不管送到哪裡，提問都只會填入，不會有人替你按 Enter。

| `codewalk.askAgent.target` | 按鈕 | 會發生什麼 |
|---|---|---|
| `chat`（預設） | 送進 Chat | 填進編輯器內建 chat 的輸入框，行為如上所述。 |
| `terminal` | 送進終端機 | 把提問打進目前選取的終端機分頁，適合在那裡跑 Claude Code 或 Codex 的人。VS Code 無從得知終端機裡的程式能不能安全接收多行貼上，所以換行會變成空白，提問以單行送達。導讀標題裡夾帶的跳脫序列等控制字元會先被移除。沒有開啟的終端機時改為複製到剪貼簿，並告訴你原因。 |
| `command` | 送進〈標籤〉 | 先把提問複製到剪貼簿，再不帶參數執行 `codewalk.askAgent.commandId` 指定的命令，讓你在它開啟的畫面貼上。命令不存在或執行失敗時退回剪貼簿並說明原因。 |

AI 擴充套件有自己的面板時，到「喜好設定：開啟鍵盤快速鍵」找出開啟它的命令（按右鍵 →「複製命令 ID」），然後：

```jsonc
// settings.json
"codewalk.askAgent.target": "command",
"codewalk.askAgent.commandId": "workbench.action.chat.open",
"codewalk.askAgent.commandLabel": "Chat" // 按鈕顯示「送進 Chat」；留空則顯示「送進命令」
```

JetBrains IDE 的送出目標在 **Settings → Tools → CodeWalk** 設定，所有專案視窗共用。預設是剪貼簿，第一次使用時會跳出一則通知，附上這個設定頁的連結，只提醒一次。其他選項：

- **終端機**：把提問打進目前選取的 Terminal 分頁。在 classic terminal 裡，如果分頁中的程式接受 bracketed paste（zsh、bash 5.1 以上、fish 和多數 AI CLI），多行提問會整段貼進去；不接受的話什麼都不打，改為複製到剪貼簿。2025.x 的新版終端機則和 VS Code 一樣，換行會變成空白。貼進 classic terminal 要經過剪貼簿，所以會蓋掉你原本複製的內容。
- **AI 外掛**：裝了 GitHub Copilot、Claude Code、JetBrains AI Assistant 或 Junie 時會出現在清單裡。選了之後先複製提問，再開啟該外掛的對話視窗（Claude Code 是在終端機啟動 `claude`），讓你貼上。
- **IDE action**：先複製提問，再執行其他任一個 IDE action，讓你貼上。在 **自訂 action ID** 填入 action ID，按鈕會顯示該 action 自己的名稱。action 不存在或無法執行時退回剪貼簿，並說明原因。

**用 URI 直接開啟導讀。** 產生導讀的那一方可以順手幫你開起來：

```bash
code --open-url "vscode://properworkstudio.codewalk-reader/open?walk=.codewalk/2026-01-30-auth-flow.codewalk.json&step=3"
```

`walk` 是 repo 相對路徑，`step` 選填、0-based。Cursor 的話兩邊都要換：指令用 `cursor --open-url`、scheme 用 `cursor://`。這個 session 從沒開過面板也沒關係，面板會自己被叫起來。

JetBrains IDE 則由 IDE 的內建 server 接收同樣的參數，另外可以選填 `project`（repo 根目錄的絕對路徑），同時開著好幾個專案時用來指定視窗：

```bash
curl "http://127.0.0.1:63342/api/codewalk/open?walk=.codewalk/2026-01-30-auth-flow.codewalk.json&step=3"
```

成功會印出 `ok`，失敗則印出原因。有裝 JetBrains Toolbox App 的話，`jetbrains://idea/codewalk/open?…` 也行。同時執行好幾個 JetBrains IDE 時，只有第一個會在 63342 監聽，後面的用 63343 以上。細節見[撰寫導讀](docs/authoring-walks.zh-TW.md#產生之後)。

**讓 agent 看得到你讀到哪。** 有開啟 workspace 時，CodeWalk 會起一個唯讀的本機 MCP server（`127.0.0.1` 上的 Streamable HTTP），並把 port 以 `{"port": …, "pid": …}` 記在 `{tmpdir}/codewalk-mcp/{workspace 路徑的 sha256 前 16 碼}.json`。算 hash 前，workspace 路徑會去掉結尾的分隔符；Windows 上一律用反斜線、磁碟代號小寫（`c:\repo`）。VS Code 和 JetBrains IDE 會在同一個位置寫同一份檔案，agent 只要設定一次就兩邊通用。讓 agent 連上那個 port，就有三個工具可用：

| 工具                    | 回傳                                                                     |
| ----------------------- | ------------------------------------------------------------------------ |
| `codewalk_current_step` | 你正在看哪份導讀、第幾步與該步標題、對應的 `file` 與有效行號範圍、以及 anchor 是否仍相符 |
| `codewalk_list_walks`   | 這個 workspace 底下所有可播放的導讀，含路徑與標題                        |
| `codewalk_check_walk`   | 對指定導讀（`walk`：repo 相對路徑）執行自檢，回傳形狀與命令列 `--json` 相同 |

三個都是唯讀的——agent 看得到你的位置，但動不了它。同一個 workspace 被兩個視窗開著時，只有其中一個會提供服務，另一個會明講，而不是默默把它蓋掉。跨編輯器也一樣：同一個 repo 同時在 VS Code 和 JetBrains IDE 開著時，先啟動的那邊提供服務，agent 看到的是那個編輯器裡的閱讀位置。

## 用在 code review

把導讀 commit 進 PR 分支，等於交給 reviewer 一條走過這份 diff 的路，而不是一整片改動過的檔案。

1. 開 PR 之前，先為這個分支的 diff 產一份導讀——[產生導讀的指引](docs/authoring-walks.zh-TW.md)有 `git-diff` 這個範圍，就是為此而設
2. 把 `.codewalk/<日期>-<主題>.codewalk.json` 一起 commit 進 PR 分支
3. 在 PR 描述裡寫一句：*「先用 CodeWalk 走一遍」*
4. reviewer checkout 那個分支、打開面板，按方向鍵讓你的敘述陪著他走完這次變更

送審之前自己先作答 quiz：過不了，代表這個變更八成還不該送審。對 reviewer 則維持選配——review 的訴求是更快，強制作答跟這個目標打架。

## `.codewalk.json` 格式

型別定義在 [`shared/schema.ts`](shared/schema.ts)。最小範例:

```json
{
  "title": "範例導讀",
  "ref": "<釘住的 commit sha>",
  "steps": [
    {
      "title": "入口檔案",
      "file": "src/index.ts",
      "startLine": 1,
      "endLine": 1,
      "narration": "這是程式的入口點。",
      "terms": [{ "term": "entry point", "explanation": "程式開始執行的地方" }]
    }
  ],
  "quiz": [
    {
      "question": "...",
      "options": ["A", "B"],
      "correctIndex": 0,
      "optionExplanations": ["為什麼 A 錯", "為什麼 B 對"]
    }
  ]
}
```

### 主要欄位

| 欄位             | 說明                                                                                                                  |
| ---------------- | --------------------------------------------------------------------------------------------------------------------- |
| `ref`            | 產出這份導讀時的 commit sha                                                                                           |
| `steps[].anchor` | 選填，但**強烈建議填寫**：產出當下那幾行的程式碼原文。有了這個才有辦法做「失準偵測」，沒有的話就只能靠 `ref` 粗略比對 |
| `quiz`           | 至少 1 題。每題可以填 `optionExplanations`，長度要跟 `options` 一樣                                                   |
| `passThreshold`  | 過關題數，不填就是題數的簡單多數(e.g. 5 題預設過關題數為 3 題)                                                        |
| `regenerateHint` | 重新產生這份導讀的方式。偵測到失準時，面板會給一個複製按鈕                                                            |
| `steps[].items`  | 該步驟的補充說明元件陣列，見下方[「六種說明元件」](#六種說明元件) |

### 六種說明元件

`steps[].items` 陣列的每個元素用 `kind` 欄位區分，同一步驟內可自由交錯排列多個:

| kind        | 名稱       | 說明                                                                                      |
| ----------- | ---------- | ----------------------------------------------------------------------------------------- |
| `tip`       | 提示       | 一段補充說明文字，適合放輔助資訊或延伸建議                                                |
| `pitfall`   | 常見誤解   | 「誤解」與「其實」成對呈現，點出讀者對這段程式碼常見的認知落差                            |
| `todo`      | 待辦       | 提醒讀者接下來該做的事，例如「記得補上對應測試」                                          |
| `reference` | 外部連結   | 標籤 + URL，連到外部文件或資源                                                            |
| `snippet`   | 程式碼片段 | 額外引用另一段程式碼（檔案與行號可與該步驟主要顯示的範圍不同）,同樣套用語法高亮與失準偵測 |
| `diff`      | 差異比對   | 顯示某段程式碼異動前後的差異                                                              |

### 支援語言

`snippet` 與 `diff` 的程式碼高亮依檔案副檔名判定，目前支援 23 種語言:

- TypeScript
- JavaScript
- JSON
- Python
- Go
- Rust
- Java
- Kotlin
- Groovy
- Scala
- Dart
- Swift
- C#
- C
- C++
- PHP
- Ruby
- SQL
- CSS
- HTML
- Markdown
- Bash
- YAML

副檔名不在清單內時，CodeWalk 會原樣顯示純文字，暫不上色。

### Markdown 支援

`narration` 這類敘述欄位為避免整體導讀變得太過華麗，掩蓋了導讀程式碼的功能，因此只支援一組**封閉的 markdown 子集**，共六種語法：

- **行內程式碼**：`` `code` ``
- **粗體**：`**text**`
- **連結**：`[文字](https://...)`——僅 http/https 生效，其餘網址原樣顯示、不可點擊
- **無序清單**：`- 項目`（支援縮排巢狀）
- **有序清單**：`1. 項目`
- **二級小標**：`## 標題`（僅 depth 2；`#`、`###` 以下不支援）

其他語法（e.g. 表格、圖片、引用區塊、程式碼區塊、`#` 和 `###` 以下的標題、原始 HTML 等）一律**原樣顯示成純文字**，不會讓整份導讀讀不出來。標題、選項、術語名這類短欄位只支援前三種（行內程式碼、粗體、連結），清單與小標也同樣不生效。

哪個欄位屬於哪一級，[`shared/schema.ts`](shared/schema.ts) 各欄位的 JSDoc 有寫。

## 指令與快捷鍵

面板裡的方向鍵、`Home`、`Esc` 是 webview 自己監聽的，**不是 VS Code 的 keybinding**，在 `keybindings.json` 裡找不到，也不需要設定 when 條件——只要面板有焦點就會生效。

下面這四個是真正的 VS Code 指令，可以在指令面板搜尋，也可以自己綁快捷鍵:

| 指令 ID                      | 顯示名稱                   | 用途                           |
| ---------------------------- | -------------------------- | ------------------------------ |
| `codewalk.openWalk`          | CodeWalk: 開啟導讀         | 開啟（或聚焦）側邊面板         |
| `codewalk.nextStep`          | CodeWalk: 下一步           | 前進一步，面板沒有焦點時也有效 |
| `codewalk.prevStep`          | CodeWalk: 上一步           | 後退一步，面板沒有焦點時也有效 |
| `codewalk.revealCurrentStep` | CodeWalk: 回到本步專案位置 | 重新跳到目前這一步的程式碼     |

`nextStep` / `prevStep` 存在的理由是：在編輯器裡改東西改到一半，想往下走一步又不想把焦點移回面板。綁個快捷鍵就能直接走。

在 `keybindings.json` 裡這樣綁:

```json
{ "key": "ctrl+alt+right", "command": "codewalk.nextStep" },
{ "key": "ctrl+alt+left",  "command": "codewalk.prevStep" }
```

CodeWalk 目前沒有任何設定項（`contributes.configuration` 是空的）——配色跟著你的編輯器主題走，其餘行為都由導讀檔本身決定。

## 導讀會從哪裡找

CodeWalk 會列出 workspace 內所有以 `.codewalk.json` 結尾的檔案，但略過下列資料夾：

- `node_modules`、`dist`、`build`、`out`、`target`
- 名稱以 `.` 開頭的資料夾（例如 `.git`、`.github`），`.codewalk` 除外

`.codewalk/` 裡面的內容一律不略過，所以可以用 `.codewalk/build/` 當主題分類。指向資料夾的符號連結不會跟進去，但根目錄的 `.codewalk` 本身是連結時照常讀取。

**已知限制**：導讀裡的檔案路徑一律相對於你開啟的資料夾，不是相對於導讀檔。只開 `packages/foo` 時寫的導讀，改開整個 monorepo 時會出現在列表，但步驟無法跳到對應的檔案。

## 常見問題

**面板說「找不到導讀檔案」**
確認 workspace 裡有以 `.codewalk.json` 結尾的檔案，而且不在會被略過的資料夾裡（見[「導讀會從哪裡找」](#導讀會從哪裡找)）。

**跳出「行號可能漂移」的警告**
當下的 HEAD 跟導讀釘住的 `ref` 不一樣。如果導讀有填 `anchor`，CodeWalk 會改用逐步核對這種比較準的方式，這個警告就不會出現了。

**某一步標示「已與現行程式碼不符」**
那段程式碼是真的改了。面板會把產出當時的內容秀出來讓你對照，旁邊有按鈕可以開現行檔案。遇到這種情況建議重新產生導讀，不要手動去修行號——導讀本來就是用完即丟的東西，該讓它重新對齊最新程式碼，而不是手動修修補補。

**snippet 沒有顏色**
這個檔案的副檔名不在支援的 23 種語言裡。

## 維護開發

```bash
pnpm install
pnpm watch        # 編譯監看
pnpm test         # Vitest 單元測試
pnpm typecheck    # tsc --noEmit
pnpm format       # Prettier 全專案格式化
pnpm package      # 打包成 codewalk.vsix
```

在 VS Code 按 `F5` 啟動 Extension Development Host 除錯。

本機安裝 VSIX:

```bash
pnpm package
code --install-extension codewalk.vsix
```

### JetBrains 版

需要 JDK 17 以上與 pnpm。Gradle 會先執行 `pnpm build`，把 webview 打包進 plugin：

```bash
cd jetbrains
./gradlew runIde        # 開一個裝好 CodeWalk 的沙盒 IDE 除錯
./gradlew test          # Kotlin 測試（含與 VS Code 版共用的一致性 fixture）
./gradlew buildPlugin   # 產出 build/distributions/codewalk-<版本>.zip
```

## 關於這個專案

CodeWalk 目前由個人維護，不是商業產品。

**回報問題** — 歡迎開 [issue](https://github.com/properwork-studio/codewalk/issues)。我會盡量處理，但沒辦法保證回應時間。

**貢獻程式碼** — 送 PR 之前請先[開 issue](https://github.com/properwork-studio/codewalk/issues/new) 討論方向。這個 repo 用 [OpenSpec](https://github.com/Fission-AI/OpenSpec) 管理行為規格，沒討論過的實作很可能跟既有規格衝突，難以合併。

**支持這個專案** — 如果 CodeWalk 幫你省下了一些時間，可以請我[喝杯咖啡](https://ko-fi.com/properworkstudio)。純屬自由，也不會換到優先支援——上面那句「沒辦法保證回應時間」一樣適用。

## 授權

[MIT](LICENSE)
