## MODIFIED Requirements

### Requirement: CodeWalk 面板入口

JetBrains 版 SHALL 在 IDE 的工具視窗列提供名為 `CodeWalk` 的面板入口。讀者開啟面板後,系統 SHALL 依 `walk-player`「載入導讀檔案」與「導讀探索的排除範圍」的規則,列出目前專案中的導讀檔案。

#### Scenario: 開啟面板看到導讀列表

- **GIVEN** 目前開啟的專案根目錄有 `.codewalk/` 目錄,內含 2 份符合 schema 的導讀檔案
- **WHEN** 讀者點擊工具視窗列的 `CodeWalk`
- **THEN** 面板開啟並列出這 2 份導讀

#### Scenario: 列出子專案的導讀

- **GIVEN** 目前開啟的專案有 `.codewalk/a.codewalk.json` 與 `packages/foo/.codewalk/b.codewalk.json`,皆符合 schema
- **WHEN** 讀者點擊工具視窗列的 `CodeWalk`
- **THEN** 面板列出這 2 份導讀,資料夾分層與 VS Code 版相同

#### Scenario: 專案沒有導讀目錄

- **GIVEN** 目前開啟的專案在尋找範圍內沒有任何導讀檔案
- **WHEN** 讀者開啟 CodeWalk 面板
- **THEN** 面板顯示與 VS Code 版相同的空狀態提示,不顯示錯誤、IDE 不跳出例外通知
