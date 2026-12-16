# Spec Delta

## MODIFIED Requirements

### Requirement: 介面語言跟隨編輯器顯示語言

系統 SHALL 依讀者所用編輯器目前的顯示語言決定介面語言(VS Code 版為 VS Code 的顯示語言,JetBrains 版為 IDE 的介面語言):顯示語言為中文(不論任何地區變體)時 SHALL 使用繁體中文,其餘一切語言 SHALL 使用英文。無法取得顯示語言時 SHALL 使用英文。

系統 SHALL NOT 提供獨立於編輯器顯示語言的語言設定項,讀者 SHALL NOT 需要在 CodeWalk 內另外選擇語言。

#### Scenario: 繁體中文編輯器

- **GIVEN** 讀者的 VS Code 顯示語言為繁體中文
- **WHEN** 讀者開啟 CodeWalk 面板
- **THEN** 面板上的畫面標題、操作名稱與狀態提示皆以繁體中文呈現

#### Scenario: 英文編輯器

- **GIVEN** 讀者的 VS Code 顯示語言為英文
- **WHEN** 讀者開啟 CodeWalk 面板
- **THEN** 面板上的畫面標題、操作名稱與狀態提示皆以英文呈現

#### Scenario: 簡體中文編輯器歸入中文

- **GIVEN** 讀者的 VS Code 顯示語言為簡體中文
- **WHEN** 讀者開啟 CodeWalk 面板
- **THEN** 面板以繁體中文呈現,不以英文呈現

#### Scenario: 系統未提供對應語言時降級為英文

- **GIVEN** 讀者的 VS Code 顯示語言為系統未提供翻譯的語言(例如日文、德文)
- **WHEN** 讀者開啟 CodeWalk 面板
- **THEN** 面板以英文呈現,不出現空白文字、未翻譯的識別字或錯誤訊息

#### Scenario: 無法取得顯示語言

- **GIVEN** 系統無法取得編輯器目前的顯示語言設定
- **WHEN** 讀者開啟 CodeWalk 面板
- **THEN** 面板以英文呈現,不中斷面板載入、不顯示錯誤訊息

#### Scenario: JetBrains IDE 使用中文語言包

- **GIVEN** 讀者的 JetBrains IDE 已安裝並啟用中文語言包,IDE 介面以中文顯示
- **WHEN** 讀者開啟 CodeWalk 面板
- **THEN** 面板上的畫面標題、操作名稱與狀態提示皆以繁體中文呈現

#### Scenario: JetBrains IDE 介面為英文而作業系統為中文

- **GIVEN** 讀者的 JetBrains IDE 介面為英文(未啟用中文語言包),但作業系統語言為繁體中文
- **WHEN** 讀者開啟 CodeWalk 面板
- **THEN** 面板以英文呈現,與 IDE 其他介面的語言一致

### Requirement: 指令與擴充套件描述的雙語

系統 SHALL 讓 CodeWalk 的指令名稱隨編輯器顯示語言呈現對應語言——VS Code 版為指令面板中的指令,JetBrains 版為動作搜尋(Find Action)與 Keymap 設定中的 CodeWalk 動作。VS Code 版擴充套件在擴充套件檢視與 Marketplace 頁面上的描述 SHALL 同樣隨顯示語言呈現;JetBrains 版 plugin 描述的語言呈現不在本 requirement 規範範圍。擴充套件(plugin)與面板的顯示名稱 SHALL 維持 `CodeWalk` 不隨語言變動。

#### Scenario: 英文編輯器的指令名稱

- **GIVEN** 讀者的 VS Code 顯示語言為英文
- **WHEN** 讀者開啟指令面板並搜尋 CodeWalk 的指令
- **THEN** 指令名稱以英文顯示

#### Scenario: 繁體中文編輯器的指令名稱

- **GIVEN** 讀者的 VS Code 顯示語言為繁體中文
- **WHEN** 讀者開啟指令面板並搜尋 CodeWalk 的指令
- **THEN** 指令名稱以繁體中文顯示

#### Scenario: JetBrains IDE 的動作名稱

- **GIVEN** 讀者的 JetBrains IDE 介面為中文
- **WHEN** 讀者以 Find Action 搜尋 CodeWalk 的動作
- **THEN** 「下一步」、「上一步」等動作名稱以繁體中文顯示,工具視窗名稱維持 `CodeWalk`

### Requirement: 變更顯示語言後的行為

讀者變更編輯器顯示語言並依編輯器要求重新載入(VS Code 版為重新載入視窗,JetBrains 版為重啟 IDE)後,系統 SHALL 以新語言呈現全部介面文案,SHALL NOT 要求讀者重新安裝擴充套件或清除任何設定才能套用。

留存資料 SHALL NOT 因介面語言變更而遺失或失效:各導讀的閱讀進度、作答紀錄與其接續入口 SHALL 在語言變更後維持原狀。

#### Scenario: 變更語言後介面隨之改變

- **GIVEN** 讀者原本以繁體中文介面使用 CodeWalk
- **WHEN** 讀者將 VS Code 顯示語言改為英文並重新載入視窗,再開啟 CodeWalk 面板
- **THEN** 面板上的畫面標題、操作名稱與狀態提示皆改以英文呈現

#### Scenario: 變更語言不影響留存的進度與紀錄

- **GIVEN** 某份導讀留有第 12 步的進度與一筆作答紀錄,讀者原本使用繁體中文介面
- **WHEN** 讀者將顯示語言改為英文並重新載入視窗,開啟導讀選擇畫面
- **THEN** 該導讀的接續入口仍顯示並標示第 12 步,作答紀錄的分數與時間仍顯示,兩者皆以英文呈現其文案

#### Scenario: JetBrains IDE 停用中文語言包後重啟

- **GIVEN** 讀者原本以中文介面的 JetBrains IDE 使用 CodeWalk,某份導讀留有一筆作答紀錄
- **WHEN** 讀者停用中文語言包並重啟 IDE,再開啟 CodeWalk 面板
- **THEN** 面板文案改以英文呈現,該導讀的作答紀錄仍顯示
