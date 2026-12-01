## Context

### 現況:三個判定邏輯已經存在,只是沒有一個入口把它們組成「交件前的檢查」

自檢要驗的東西,repo 裡多半已有實作,散在三處:

| 既有元件 | 提供什麼 | 缺什麼 |
|---|---|---|
| `shared/schema.ts` 的 `validateCodewalk` | 結構、型別、quiz `correctIndex` 範圍、`optionExplanations` 長度、`diffText` 至少一行增刪、`file` 路徑不得逸出 workspace | **完全不碰檔案系統**——不知道 `file` 指的檔案存不存在,也不知道 `endLine` 有沒有超出實際行數 |
| `src/anchorCheck.ts` 的 `checkAnchorAgainstLines` / `buildAnchorReport` | `matched` / `shifted` / `stale(fileMissing\|notFound\|ambiguous)` 四種判定,每檔只讀一次 | 判定結果是給**播放面板**用的(`AnchorReport` 走 `shared/protocol.ts`),不是給人或 agent 看的診斷清單 |
| `src/refDrift.ts` | `getWorkspaceHead` + `isRefDrifted` | 只答「ref 跟 HEAD 一不一樣」,不答「ref 是不是一個真的存在的 commit」 |

所以本 change 的核心工作**不是重寫判定,是組裝與補洞**:把三者串成一份診斷報告,補上「檔案存不存在、行號有沒有超界」這塊誰都沒管的地方。

`scripts/relocate-anchors.mjs` 是第四處——它把 `anchorCheck.ts` 的判定用純 JS 重寫過一遍(腳本註解明寫「與 `src/anchorCheck.ts` 一致」),因為 `.mjs` 腳本不經過建置、沒法 import TypeScript。這是既有的重複,本 change 不動它(見決策 11)。

### 約束

- **CLI 不能 `import vscode`**;`shared/` 供 webview 使用,**不能碰 `node:fs`**。核心邏輯要同時服務 CLI、extension host、MCP server 三個消費端,落點必須同時滿足這兩條(決策 1)
- **`.codewalk.json` 格式不變**——自檢純讀取,不新增欄位
- **`src/` 目前 30+ 個原始檔**,`decisions.md` 的「不依功能分組」出場條件是「單一目錄超過 20 個原始檔」——已經超過,但那條決策的判斷依據(`viewProvider.ts` 是 orchestrator、放哪組都不對)未變,本 change 不順手重組目錄,只把自檢自己的檔案收在一起(決策 1)
- 產生器(agent)拿到的必須是**可程式判讀**的結果,不是要它去 parse 人類文案(決策 4)

### 已定案的前提(clarify + 本次問答)

- 四層檢查全做:schema / anchor 與行號 / 內容完整性 / ref
- 只報告不自動修
- **三個入口**:CLI(獨立 npm 套件走 `npx`)、extension 指令、MCP 工具
- 一併更新兩份 `docs/authoring-walks`
- **不拆 change**——核心只寫一份,三個入口都是薄層

## Goals / Non-Goals

**Goals:**

- 一份導讀交件前能被**任何產生方式**(有無 CodeGraph、AI 或人手寫)驗過一次
- 診斷結果對 **agent 可程式判讀**(穩定的 `code` 欄位 + severity),對人可讀(終端機輸出)
- **exit code 能區分三種狀態**:導讀沒問題 / 導讀有問題 / 工具本身沒跑成——agent 才不會把「工具壞了」誤判成「導讀壞了」
- 判定邏輯與播放端**同源**:自檢說 `stale` 的,播放面板一定也說 `stale`

**Non-Goals:**

- 自動修復(`--fix`)——修不修交給 agent 或作者
- 語意正確性——自檢驗的是「敘述指向的位置對不對」,不驗「敘述說得對不對」。narration 胡說八道但行號正確,自檢一律放行
- 覆蓋率報表、批次統計
- CI 設定範本
- `scripts/relocate-anchors.mjs` 的收斂或改寫

## Decisions

### 決策 1:核心住 `src/selfCheck/`,不搬 `shared/`,不為它另立 package

**選 `src/`。** 三個消費端(CLI、extension host、MCP server)之中,兩個活在 extension host 內,只有 CLI 在外面;而 `src/anchorCheck.ts` 已經是「用 `node:fs`、不 import `vscode`」的先例,自檢核心跟它是同一類東西,放同一層才一致。

- **不放 `shared/`**:`shared/` 的定位是 host 與 webview 的共用層,webview 沒有 `node:fs`。自檢必須讀檔,放進去等於在共用層埋一顆 webview 端會炸的地雷
- **不另立 `packages/core/`**:核心要 import `shared/schema.ts` 與 `src/anchorCheck.ts`,搬進獨立 package 會讓 extension 反過來依賴它——依賴方向從「`src/` → `shared/`」變成三向,為了一支 CLI 付這個代價不划算(`decisions.md` 已量過依賴圖乾淨,不該用一個新功能破壞它)

檔案落點:`src/selfCheck/`(`index.ts` 匯出入口、`checks.ts` 四層檢查、`findings.ts` 診斷型別與 `code` 常數、`format.ts` 人可讀輸出)。這是 `src/` 底下第一個子目錄,理由不是「依功能分組」,是自檢本身就是 5-6 個檔案的一組東西,散在 `src/` 根層會讓已經 30+ 檔的目錄更難讀。

**核心是純函式 + 明確的 IO 邊界**:讀檔與跑 git 的部分集中在一處,判定本身全部可測試。

### 決策 2:CLI 走 esbuild 第三個 entry,發成獨立 npm 套件,版本與 extension 脫鉤

```
src/cli.ts  --esbuild bundle-->  cli/dist/index.js  --npm publish-->  @properworkstudio/codewalk-check
```

- **bundle 成單檔、零 runtime 依賴**:核心只用 `node:fs` / `node:child_process`,bundle 後不需要 `node_modules`,`npx` 首次執行只下載一個檔
- **`external: ['vscode']` 不適用於 CLI**——CLI 這條 entry 若不小心 import 到任何碰 `vscode` 的模組,建置階段就該炸。**這是要在 tasks 裡明確驗的一件事**(決策 12)
- **獨立版本號**:CLI 是獨立產品,跟著 extension 版本走會出現「extension 改個 UI 文案就要 bump CLI」的荒謬。`.codewalk.json` 格式才是兩者的共同合約,格式沒變就不必連動
- **`cli/package.json` 自成一份**(`name` / `version` / `bin` / `files: ["dist"]`),根 `package.json` 是 VSIX 的 manifest,兩者不混

**代價講清楚**:發佈管道從兩條(Marketplace、Open VSX)變三條,`docs/release-checklist.md` 必須加上 CLI 的發佈步驟與「格式合約有變才需連動 bump」的判斷。這是選 `npx` 換來 agent 一行可跑的代價,不是免費的。

### 決策 3:repo root 由 walk 檔往上找 `.git` 決定,`--root` 可覆寫

`.codewalk.json` 的 `file` 欄位是 **workspace 相對路徑**,自檢要讀那些檔就得先知道基準在哪。extension 有 `getWorkspaceRoot()`,CLI 沒有。

**做法**:從導讀檔所在目錄逐層往上找最近的 `.git`;找到就當 root,找不到就報「工具無法定位 repo」(exit 2,不是導讀的錯),並提示用 `--root` 指定。

- **不用「導讀檔的上上層」這種位置推斷**:`.codewalk/` 住 repo root 是慣例不是規則,推斷錯了會讀到錯的檔,而錯誤訊息會指向完全無關的地方
- `--root` 保留給 monorepo 或非 git 目錄的手動指定

### 決策 4:診斷模型——穩定的 `code`,而不是可讀的 message

一筆 finding:

```json
{
  "severity": "error",
  "code": "anchor-stale",
  "path": "steps[3]",
  "file": "src/viewProvider.ts",
  "startLine": 120,
  "endLine": 138,
  "message": "Anchor text no longer appears in the file.",
  "detail": { "reason": "notFound" }
}
```

整份輸出:

```json
{
  "walk": ".codewalk/2026-08-17-add-walk-selfcheck.codewalk.json",
  "ok": false,
  "summary": { "errors": 2, "warnings": 3 },
  "findings": [ /* … */ ]
}
```

- **`code` 是對外合約,`message` 不是**:agent 依 `code` 分支處理(`anchor-stale` 要重新定位、`schema-invalid` 要改結構),文案怎麼寫都不該影響它。`code` 的清單進 spec,新增要走 change
- **`path` 用 `validateCodewalk` 既有的 JSON path 慣例**(`steps[2].narration`)——同一份導讀的兩種錯誤用同一套定位語彙,agent 不必學兩套
- **`file` / `startLine` / `endLine` 指向**被導讀的程式碼**,不是導讀檔內的位置(見決策 8)

### 決策 5:嚴重度分級與 exit code——**warning 存在的意義是「不擋交件」**

| 判定 | 分級 | 理由 |
|---|---|---|
| JSON 語法錯 / `validateCodewalk` 失敗 | **error** | 播放器根本載不進去 |
| 引用的檔案不存在 | **error** | 讀者按下去會開不了檔 |
| `endLine` 超出檔案實際行數 | **error** | 行號明確錯,不是漂移 |
| anchor `stale`(`notFound` / `ambiguous`) | **error** | 產完當下就對不上,是產生錯誤,不是時間造成的漂移 |
| anchor `shifted` | **warning** | 內容逐字對得上,只是行號差幾行;播放端會自動跟過去,讀者體驗無損 |
| step / snippet **缺 `anchor`** | **warning** | 導讀仍可播,但等於放棄第 3 層播放時偵測——該提醒,不該擋 |
| `ref` 不是有效 commit | **warning** | 導讀仍可播;可能是還沒 commit 就先產了導讀,是合理的工作流 |
| `ref` ≠ HEAD | **warning** | 見決策 7 |
| 非 git repo | **不報** | 整層跳過。沒有 git 不是導讀的問題 |

**exit code**:`0` = 無 error;`1` = 有 error;`2` = 工具自己沒跑成(檔案讀不到、參數錯、找不到 repo root)。`--strict` 讓 warning 也回 1。

**為什麼要有 exit 2**:agent 看到非零就會去修導讀。如果「路徑打錯」也回 1,agent 會開始改一份根本沒問題的導讀。**把工具的失敗和導讀的失敗分開,是這個工具能不能被自動化流程信任的關鍵。**

### 決策 6:四層檢查全部復用既有判定,只補「碰檔案系統」那塊

| 層 | 復用 | 新寫 |
|---|---|---|
| schema | `validateCodewalk` 原封不動 | 只把 `errors: string[]` 轉成 findings(從 `steps[2].narration must be…` 反解出 `path`) |
| anchor | `checkAnchorAgainstLines`(逐項呼叫,自行管檔案快取) | 把四種 `AnchorStatus` 映射到 severity 與 `code` |
| 行號與檔案 | —— | **檔案存在、`endLine` ≤ 實際行數**:兩者都是 schema 與 anchorCheck 之間的縫。注意無 `anchor` 的步驟只有這層在保護它 |
| ref | `getWorkspaceHead` 的 exec 模式 | `git cat-file -e <ref>^{commit}` 判斷 commit 是否存在 |

**不改 `buildAnchorReport`**:它的回傳型別 `AnchorReport` 服務的是 webview 協定,自檢有自己的輸出形狀。共用的是**下面那顆純函式** `checkAnchorAgainstLines`,不是上層的組裝。

### 決策 7:`ref` 檢查在自檢與播放是**不同語意**,必須寫進文件

播放時 `ref` ≠ HEAD 是**正常**的——導讀是快照,時間往前走本來就會漂移,面板顯示提示即可。

但**產完當下** `ref` ≠ HEAD 幾乎一定是產生錯誤:AI 把 `ref` 填成別的東西、或填了字面上的 `"HEAD"`。同一個判定在兩個時間點的意義相反,所以自檢報 warning、播放器不報錯,兩邊都對。這件事不寫下來,日後一定有人來問「為什麼播放器不管,自檢要管」。

### 決策 8:extension 指令用 Problems 面板,診斷掛在**導讀檔**上,MVP 不做 JSON 內精確定位

- **掛導讀檔不掛程式碼檔**:問題出在導讀寫錯,不是程式碼寫錯。掛在 `src/viewProvider.ts` 上會讓讀者以為自己的程式碼有問題
- **MVP 全部掛在導讀檔第 1 行**,`message` 帶上 `steps[3]` 路徑。要精確指到 JSON 內第幾行,得換一個能回報位置的 parser(`src/jsonc.ts` 的 `parseJsonc` 只剝註解,不給 offset),為此引入 `jsonc-parser` 是本 change 撐不起的成本——**列為後續,不是遺漏**
- 另出一則摘要通知(`N errors, M warnings`),因為 Problems 面板不會自己跳出來

### 決策 9:MCP 工具 `codewalk_check_walk` 唯讀,回傳與 CLI 完全相同的 JSON

參數:`walk`(workspace 相對路徑)。回傳:決策 4 的那份 JSON,一字不差。

- **同一份輸出**意味著 agent 不論從 MCP 還是 CLI 拿結果,處理程式碼只寫一次
- **唯讀,不改檔、不動面板狀態**——完全落在 `decisions.md`「pull 唯讀、不做寫入類工具」的既有界線內,不需要重開那個決策
- 工具描述要明寫「唯讀,不會修改導讀」,否則 agent 可能以為呼叫完就修好了

### 決策 10:CLI 輸出固定英文,extension 端走既有 i18n

CLI 的讀者是 **agent 與 CI log**,不是坐在編輯器前的人;`.codewalk.json` 與 `docs/authoring-walks` 的對外語言也是英文。為 CLI 接一套語言偵測,是為了一個不存在的使用者付複雜度。

extension 指令的訊息是給人看的,照既有 `shared/i18n.ts` 雙語機制走,無例外。

### 決策 11:不收斂 `scripts/relocate-anchors.mjs`

判定邏輯會變成第三份實作(`anchorCheck.ts` 純函式、`relocate-anchors.mjs` 的 JS 複製、自檢核心——但自檢**復用**第一份,所以實際仍是兩份)。

不收斂的理由:relocate-anchors 是**寫入**工具、只服務本 repo、且刻意不經建置(改完直接 `pnpm relocate-anchors`,不必先 build)。讓它去 import 打包後的產物,是拿它最大的優點去換一致性。

**但要留一條線**:自檢核心一旦改動 anchor 判定,`relocate-anchors.mjs` 的註解已寫明兩者必須一致——tasks 要有一條「確認腳本註解中的同步約定仍成立」。第三次出現同樣邏輯時再收斂(rule of three)。

### 決策 12:建置階段就要擋住 CLI 誤引入 `vscode`

CLI 的 import 圖只要有一條路徑碰到 `vscode`,esbuild 會嘗試 bundle 一個 runtime 不存在的模組。這種錯誤在開發機不一定會被發現(extension host 裡跑得好好的),而是在使用者第一次 `npx` 時炸。

做法:CLI 那條 entry **不設 `external: ['vscode']`**,讓它一旦引入就在建置階段解析失敗;再加一個測試斷言 bundle 產物不含 `require("vscode")`。

## Risks / Trade-offs

- **[多一條 npm 發佈管道,版本與流程會漂]** → `docs/release-checklist.md` 加入 CLI 段落,明寫「只有 `.codewalk.json` 格式合約變動才需要跟 extension 連動 bump」;CLI 的 `package.json` 獨立,避免誤把 VSIX 欄位帶上 npm
- **[warning 太吵,agent 學會忽略整份輸出]** → 分級刻意保守:只有「播放器一定會出事」的才是 error。`shifted` 與缺 `anchor` 之所以是 warning,正是因為它們不影響讀者;若日後發現 agent 連 error 都忽略,那是文件與提示詞的問題,不該靠調高分級解決
- **[schema 錯誤訊息反解 `path` 是字串處理,容易脆]** → `validateCodewalk` 的 errors 都以 JSON path 開頭是既有慣例,但那是**約定不是型別保證**。反解失敗時 `path` 留空、`message` 原文照登——寧可少一個欄位,不可讓自檢自己炸掉
- **[CLI bundle 悄悄拉進 `vscode`]** → 決策 12 的建置期失敗 + 產物斷言
- **[自檢通過 ≠ 導讀是對的]** → 這是這個工具的本質邊界,不是缺陷。它驗位置不驗語意。`docs/authoring-walks` 的措辭必須寫「自檢過了只代表指向正確,敘述對不對仍要作者自己讀一遍」,避免作者把它當成品質背書
- **[三個入口,行為漂成三套]** → 三者都呼叫同一個核心函式、回傳同一份結構;入口只負責「怎麼呈現」與「exit code / 通知」。tasks 要確保沒有任何判定邏輯寫在入口層

## Migration Plan

純新增,無破壞性變更:`.codewalk.json` 格式不變、播放行為不變、既有指令不變。

- extension 端:新增一個指令與一個 MCP 工具,舊版 extension 不受影響
- CLI 端:首次發佈,無舊版本相容性問題
- 回退:MCP 工具與 extension 指令可獨立移除而不影響播放;CLI 是獨立套件,不發佈或 deprecate 都不動 extension

## Open Questions

1. **CLI 要不要支援一次吃多個路徑 / 整個 `.codewalk/` 目錄**——實作成本低(迴圈),但輸出形狀會從單一物件變成陣列,影響 agent 的處理程式碼。**傾向支援,但輸出恆為陣列**(單檔也是長度 1),讓 agent 只寫一套解析——tasks 階段定案
2. **`code` 的完整清單**——決策 5 的表格已涵蓋所有已知判定,但 `validateCodewalk` 的 error 種類多達數十種,是全部歸成一個 `schema-invalid`,還是再分(`schema-missing-field` / `schema-type` / `schema-path-escape`)?**傾向先全歸一個**,agent 拿 `message` 就夠修;細分等有實際需求
3. **extension 指令的觸發對象**——目前播放中的導讀、命令面板選一份、還是編輯器裡打開的 `.codewalk.json`?三者都合理,spec 階段依 scenario 收斂
