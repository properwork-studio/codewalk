## MODIFIED Requirements

### Requirement: agent 可列出目前 workspace 可播放的導讀

系統 SHALL 提供一個唯讀查詢介面,讓 agent 可以取得目前 workspace 下所有可播放導讀的路徑與標題清單。涵蓋範圍 SHALL 與 `walk-player`「載入導讀檔案」及「導讀探索的排除範圍」一致。

#### Scenario: workspace 下有可播放的導讀

- **GIVEN** 目前 workspace 的 `.codewalk/` 底下有數份有效的導讀檔
- **WHEN** agent 查詢導讀清單
- **THEN** 回傳每份導讀的 workspace 相對路徑與標題,清單內容與面板列表畫面顯示的一致

#### Scenario: 導讀分散在子資料夾與子專案

- **GIVEN** 目前 workspace 有 `.codewalk/onboarding/a.codewalk.json` 與 `packages/foo/.codewalk/b.codewalk.json`
- **WHEN** agent 查詢導讀清單
- **THEN** 回傳這兩份導讀的 workspace 相對路徑與標題,且該路徑可直接作為 `open` URI 的 `walk` 參數使用

#### Scenario: workspace 下沒有任何導讀

- **GIVEN** 目前 workspace 的尋找範圍內沒有任何導讀檔
- **WHEN** agent 查詢導讀清單
- **THEN** 回傳空清單,不是報錯
