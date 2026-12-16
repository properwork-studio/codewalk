# Spec Delta

## MODIFIED Requirements

### Requirement: 程式碼配色跟隨讀者當前的編輯器主題

系統 SHALL 讓 snippet 與 diff 的程式碼內容,依讀者所用編輯器當前定義的 token 顏色與字型樣式(粗體、斜體)上色,使面板內的程式碼與編輯器內同一段程式碼呈現一致的配色。配色來源依平台而定:VS Code 版為目前的佈景主題,JetBrains 版為目前的編輯器 color scheme(語法類別的對應規則見 `jetbrains-integration` capability)。

當系統無法取得當前主題的配色定義時,系統 SHALL 降級為預設配色並照常顯示程式碼,不得中斷走讀流程、不得顯示錯誤訊息、不得留下空白區塊。

#### Scenario: 讀者使用非預設主題

- **GIVEN** 讀者的 VS Code 使用一個非預設的佈景主題,且該主題定義了程式碼 token 的顏色
- **WHEN** 讀者瀏覽含 snippet 或 diff 的 step
- **THEN** 程式碼的關鍵字、字串、型別等 token 依該主題定義的顏色顯示,包含該主題指定的粗體與斜體樣式

#### Scenario: JetBrains 版讀者使用非預設 color scheme

- **GIVEN** 讀者的 JetBrains IDE 使用一個非預設的編輯器 color scheme,且該 color scheme 定義了關鍵字、字串、型別的顏色
- **WHEN** 讀者瀏覽含 snippet 或 diff 的 step
- **THEN** 程式碼的關鍵字、字串、型別依該 color scheme 定義的顏色顯示,包含其指定的粗體與斜體樣式

#### Scenario: 無法辨識當前主題

- **GIVEN** 讀者當前設定的主題無法被系統辨識(例如主題已被移除、或設定值找不到對應的主題定義)
- **WHEN** 讀者瀏覽含 snippet 或 diff 的 step
- **THEN** 系統以預設配色顯示程式碼,依編輯器當前為淺色或深色套用對應的預設配色,走讀流程不受影響

#### Scenario: 主題定義檔無法解析

- **GIVEN** 讀者當前主題的定義檔存在但內容無法解析(格式錯誤、缺少 token 顏色定義,或繼承層數過深)
- **WHEN** 讀者瀏覽含 snippet 或 diff 的 step
- **THEN** 系統以預設配色顯示程式碼,不顯示錯誤訊息,讀者仍可繼續下一步

### Requirement: 切換主題時重繪已顯示的程式碼

系統 SHALL 在讀者切換編輯器的配色來源(VS Code 版為佈景主題,JetBrains 版為 IDE 主題或編輯器 color scheme)時,更新面板上已顯示的 snippet 與 diff 配色,不需讀者重新開啟面板或重新載入導讀。

#### Scenario: 切換主題後程式碼配色更新

- **GIVEN** CodeWalk 面板正顯示一個含 snippet 的 step
- **WHEN** 讀者在 VS Code 切換到另一個佈景主題
- **THEN** 面板上該 snippet 的程式碼配色更新為新主題的配色,且目前所在的 step 與捲動位置不變

#### Scenario: JetBrains 版切換 color scheme 後程式碼配色更新

- **GIVEN** JetBrains IDE 中的 CodeWalk 面板正顯示一個含 snippet 的 step
- **WHEN** 讀者在 IDE 設定中切換到另一個編輯器 color scheme 並套用
- **THEN** 面板上該 snippet 的程式碼配色更新為新 color scheme 的配色,且目前所在的 step 與捲動位置不變

#### Scenario: 切換到無法辨識的主題

- **GIVEN** CodeWalk 面板正顯示一個含 snippet 的 step,且目前配色來自可辨識的主題
- **WHEN** 讀者切換到一個系統無法辨識配色定義的主題
- **THEN** 面板上的程式碼降級為預設配色,走讀流程不受影響
