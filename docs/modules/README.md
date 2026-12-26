# 功能模組總覽(docs/modules/README.md 範本)

> 本頁是系統全貌的入口。由 `/sync-module-docs` 在每次 `/opsx:archive` 後自動更新;不手動編輯功能內容,手動只調整模組歸類。

## 模組索引

| 模組 | 狀態 | 一句話 | E2E 覆蓋 | 最後更新 |
|---|---|---|---|---|
| [walk-player](./walk-player.md) | 開發中 | 側邊面板播放 workspace 內的 `*.codewalk.json` 導讀,帶讀者逐步走 code(含介面雙語) | 無(手動 checklist) | 2026-12-27 |
| [agent-bridge](./agent-bridge.md) | 開發中 | 讀者一鍵把步驟脈絡交給 AI;agent 以 URI 開面板、以 MCP 查詢閱讀狀態(VS Code 與 JetBrains 兩版) | 無(單元測試 + 一致性 fixture + 手動 checklist) | 2026-12-27 |
| [walk-selfcheck](./walk-selfcheck.md) | 開發中 | 導讀交件前的自檢:CLI、編輯器指令、MCP 工具三個入口共用同一套判定 | 無(單元測試 + 一致性 fixture + 手動 checklist) | 2026-12-27 |
| [jetbrains-plugin](./jetbrains-plugin.md) | 開發中 | JetBrains IDE(IDEA、PyCharm 等 2024.2+)版播放器:Kotlin host + 共用 webview | 無(一致性 fixture + 單元測試 + 手動 checklist) | 2026-12-27 |

---

## 模組卡格式(docs/modules/<模組>.md)

```markdown
# {模組名稱}

**狀態**:開發中|**負責頁面/路由**:`/xxx`、`/xxx/:id`

## 用途

{2-3 句:這個模組解決什麼問題、給誰用}

## 功能清單

<!-- 每項一行,連到 spec;絕不複製 spec 內文 -->
- {功能一句話} → [spec]({相對路徑})
- {功能一句話} → [spec]({相對路徑})

## 主要流程

{1 個簡短的文字流程或 mermaid,只畫主路徑}

## 資料實體

{此模組擁有/使用的核心實體與擁有者,如:導讀檔(本模組擁有)、閱讀進度(進度模組擁有)}

## E2E 覆蓋

| Scenario 群 | 測試檔 | 狀態 |
|---|---|---|
| {group} | {file} | ✅/⚠️ 部分/❌ 無 |

## 已知限制與技術債

- {一行一項,含發現日期}

## 變更歷史

- 2026-07-XX `{change-name}` {一句話摘要}
```
