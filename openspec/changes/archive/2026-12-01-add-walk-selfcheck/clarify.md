# Clarify — add-walk-selfcheck

脈絡來源:`docs/future-work.md` 第 3 項「產生器的行號與 anchor 正確性」的**第 2 層(產完自檢)**——
第 1 層(有 CodeGraph 時產生當下就填對行號)已完成,第 3 層(播放時偵測)是既有的 stale-step-detection。
這一項補的是**沒有 CodeGraph 時的退路**:導讀產完、交件前先驗一次。

## 既有現況(問答前先確認)

- `scripts/relocate-anchors.mjs` 是**本 repo 專用**:`REPO_ROOT` 由腳本位置推出、只掃自己的 `.codewalk/`,
  用途是維護 repo 自帶導讀,不是給外部使用者驗證剛產出的導讀。兩者不是同一支工具。
- 判定邏輯(matched / shifted / stale)已存在於 `src/anchorCheck.ts`,腳本刻意與它保持一致。

## 問答結果(2026-08-17)

| 問題 | 決定 |
|---|---|
| 交付形態 | **CLI + extension 指令兩者都做**(同一份核心邏輯,兩個入口) |
| 檢查範圍 | **四層全做**:anchor 與行號(核心)、schema 合法性、內容完整性(quiz 選項/解答對得上、無空 narration、diff item 檔案存在)、ref 有效性 |
| 失準時的處置 | **只報告,不自動改**;人看的輸出之外再吐一份**結構化 JSON**,讓產生它的 agent 自己讀結果去修那幾步 |
| 範圍邊界 | **一併更新兩份 `docs/authoring-walks`**(中英),加上「產完跑自檢再交件」的步驟——否則工具做了沒人呼叫 |

## 由上述決定衍生、待 design 收斂的點

- CLI 與 extension 指令共用的核心邏輯放哪一層(`shared/` 還是新模組),才不違反「webview 禁碰 vscode API」與 `shared/` 的定位
- CLI 怎麼被外部 repo 取用:VSIX 內附路徑、npx、還是 repo 內腳本(影響 `package.json` 的 `bin` / `files`)
- 自動修復(`--fix`)明確**不做**,但要不要在報告裡指出「這幾步只是位移,可機械對齊」
- extension 指令的結果呈現位置(Problems 面板 / 輸出頻道 / 導讀面板內)
