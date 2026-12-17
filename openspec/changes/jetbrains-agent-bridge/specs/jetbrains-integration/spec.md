# Spec Delta

## ADDED Requirements

### Requirement: JetBrains 版提供 URI 開啟入口

JetBrains 版 SHALL 提供一個 `open` URI 入口,其 `walk`、`step` 參數與開啟行為遵循 `agent-bridge`「agent 可透過 URI 開啟指定導讀與步驟」與「URI 觸發的開啟不因面板尚未建立而遺失」。外部程序 SHALL 能以一行終端機指令觸發此入口;此入口 SHALL NOT 要求讀者另外安裝 JetBrains IDE 以外的工具(例如 JetBrains Toolbox App)。

#### Scenario: 以終端機指令開啟導讀

- **GIVEN** 讀者在 JetBrains IDE 開著某個專案,其 `.codewalk/` 底下有一份有效的導讀檔,且這台電腦沒有安裝 JetBrains Toolbox App
- **WHEN** agent 在終端機執行文件所列的 JetBrains 版開啟指令,帶入該導讀的相對路徑與 `step=2`
- **THEN** 該專案視窗的 CodeWalk 面板開啟,載入該導讀並停在索引 2 對應的步驟

#### Scenario: 面板尚未開啟過時以 URI 開啟

- **GIVEN** 讀者這次開啟 IDE 後從未點開過 CodeWalk 工具視窗
- **WHEN** 外部程序觸發 JetBrains 版的 `open` URI
- **THEN** CodeWalk 工具視窗被開啟,面板直接顯示 URI 指定的導讀與步驟,不是列表畫面

### Requirement: URI 開啟請求路由到正確的專案

一個 JetBrains IDE 同時開著多個專案時,`open` URI SHALL 接受選填的 `project` 參數(專案根目錄的絕對路徑)指定目標專案。帶有 `project` 時,系統 SHALL 只在根目錄與之相符的已開啟專案中開啟導讀;未帶 `project` 時,系統 SHALL 在已開啟專案中找出 `walk` 所指檔案存在者,恰有一個就用它,多個都存在時 SHALL 選最近一次取得焦點的專案視窗。找不到目標專案時 SHALL 顯示明確的錯誤提示,SHALL NOT 開啟或建立任何專案。

#### Scenario: 帶 project 參數指定已開啟的專案

- **GIVEN** IDE 同時開著專案 A 與專案 B,兩者的 `.codewalk/` 底下都有同名的導讀檔
- **WHEN** 外部程序以帶有 `project=<專案 B 的絕對路徑>` 的 `open` URI 觸發
- **THEN** 專案 B 視窗的面板載入該導讀;專案 A 視窗的面板狀態不變

#### Scenario: 帶 project 參數但該專案沒有開啟

- **GIVEN** IDE 開著專案 A,`project` 參數指向一個目前沒有在 IDE 開啟的目錄
- **WHEN** 外部程序觸發該 `open` URI
- **THEN** 系統顯示明確的錯誤提示,說明指定的專案沒有開啟;不開啟該專案,專案 A 的面板狀態不變

#### Scenario: 未帶 project 參數,只有一個專案有這份導讀

- **GIVEN** IDE 同時開著專案 A 與專案 B,只有專案 B 的 `.codewalk/` 底下有 `walk` 指定的檔案
- **WHEN** 外部程序以不帶 `project` 的 `open` URI 觸發,且目前取得焦點的是專案 A 視窗
- **THEN** 專案 B 視窗的面板載入該導讀

#### Scenario: 未帶 project 參數,多個專案都有這份導讀

- **GIVEN** IDE 同時開著專案 A 與專案 B,兩者都有 `walk` 指定的檔案,讀者最近一次操作的是專案 B 視窗
- **WHEN** 外部程序以不帶 `project` 的 `open` URI 觸發
- **THEN** 專案 B 視窗的面板載入該導讀

#### Scenario: 未帶 project 參數,沒有任何專案有這份導讀

- **GIVEN** IDE 開著的專案中,沒有任何一個存在 `walk` 指定的檔案
- **WHEN** 外部程序以不帶 `project` 的 `open` URI 觸發
- **THEN** 系統顯示明確的錯誤提示,說明找不到這份導讀;各專案面板狀態不變

### Requirement: JetBrains 版提供與 VS Code 版相同的查詢介面

JetBrains 版 SHALL 為每個開啟中的專案提供 `agent-bridge` 與 `walk-selfcheck` 所規範的唯讀查詢介面(目前閱讀狀態、可播放導讀清單、對指定導讀執行自檢),其連線方式、探索位置與回傳內容的結構 SHALL 與 VS Code 版相同,讓 agent 端不需因讀者使用的編輯器不同而改變設定或解讀方式。

#### Scenario: agent 以同一份設定查詢 JetBrains 版的閱讀狀態

- **GIVEN** 讀者在 JetBrains IDE 的 CodeWalk 面板停在某份導讀的第 3 步,且該 repo 沒有在其他編輯器開啟
- **WHEN** agent 以查詢 VS Code 版時相同的探索方式與工具名稱查詢目前的閱讀狀態
- **THEN** 回傳該導讀的路徑、標題、目前步驟索引與標題、檔案與行號範圍、錨驗證狀態,欄位結構與 VS Code 版相同

#### Scenario: 多個專案視窗各自提供查詢介面

- **GIVEN** IDE 同時開著專案 A 與專案 B,讀者在兩個視窗的面板分別停在不同導讀
- **WHEN** agent 分別對專案 A 與專案 B 查詢目前的閱讀狀態
- **THEN** 各自回傳該專案視窗的閱讀狀態,不會互相混用

#### Scenario: 查詢介面啟動失敗不影響 IDE 與面板

- **GIVEN** 查詢介面因故無法啟動
- **WHEN** 讀者開啟專案並照常使用 CodeWalk 面板
- **THEN** 面板所有功能正常,IDE 不跳出例外錯誤報告
