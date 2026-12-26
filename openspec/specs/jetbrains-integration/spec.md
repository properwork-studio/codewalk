# jetbrains-integration Specification

## Purpose

JetBrains 版特有的平台整合行為合約——可安裝的 IDE 範圍、面板入口與動作、面板外觀與程式碼配色如何取用 IDE 的主題與編輯器 color scheme、內嵌瀏覽器不可用時的降級。讓使用 IntelliJ 系列 IDE 的讀者不必換編輯器,就能用與 VS Code 版一致的方式播放專案內的導讀檔案(`*.codewalk.json`)。播放本身的行為(步驟導覽、跳轉、quiz 等)仍以 `walk-player` 等既有 capability 為準,本 capability 只規範平台差異。
## Requirements
### Requirement: 可安裝的 IDE 範圍

JetBrains 版 SHALL 可安裝於 2024.2 以上、建構於 IntelliJ Platform 的 JetBrains IDE,不限 IntelliJ IDEA——PyCharm、WebStorm、GoLand 等同平台 IDE 一體適用。低於 2024.2 的 IDE SHALL 由 IDE 本身判定為不相容而拒絕安裝,SHALL NOT 安裝後才在執行時失敗。

#### Scenario: 在 IntelliJ IDEA 安裝

- **GIVEN** 讀者使用 IntelliJ IDEA 2024.2 以上版本
- **WHEN** 讀者從磁碟安裝 JetBrains 版的 plugin 檔
- **THEN** 安裝成功,重啟 IDE 後可開啟 CodeWalk 面板

#### Scenario: 在非 IDEA 的同平台 IDE 安裝

- **GIVEN** 讀者使用 PyCharm 2024.2 以上版本
- **WHEN** 讀者安裝 JetBrains 版
- **THEN** 安裝成功,CodeWalk 面板的播放行為與在 IntelliJ IDEA 上相同

#### Scenario: 版本過舊的 IDE

- **GIVEN** 讀者使用 2024.1 版的 IntelliJ IDEA
- **WHEN** 讀者嘗試安裝 JetBrains 版
- **THEN** IDE 顯示此 plugin 與目前版本不相容並拒絕安裝,不留下半安裝狀態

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

### Requirement: 多個專案視窗各自獨立

讀者同時開啟多個專案視窗時,每個視窗的 CodeWalk 面板 SHALL 只列出並播放該視窗所屬專案的導讀;一個視窗中的播放位置、作答與跳轉 SHALL NOT 影響其他視窗。

#### Scenario: 兩個專案視窗分別播放

- **GIVEN** 讀者開著專案 A 與專案 B 兩個視窗,A 正播放某份導讀的第 3 步
- **WHEN** 讀者在 B 的 CodeWalk 面板開啟另一份導讀並前進到第 5 步
- **THEN** A 的面板仍停在原導讀第 3 步,且 B 的跳轉只在 B 的編輯器開啟檔案

### Requirement: CodeWalk 動作可由 IDE 的動作搜尋觸發

JetBrains 版 SHALL 將「開啟 CodeWalk」、「下一步」、「上一步」、「回到本步專案位置」、「自檢導讀」註冊為 IDE 動作,讓讀者可透過 IDE 的動作搜尋(Find Action)觸發,也可自行在 IDE 的 Keymap 設定中綁定快捷鍵。動作觸發的結果 SHALL 與在面板上操作的結果相同。「自檢導讀」不依賴面板是否已載入導讀,在專案開啟時 SHALL 一律可觸發。

#### Scenario: 從動作搜尋前進到下一步

- **GIVEN** 讀者正在播放某份導讀的第 N 步(N 小於總步數),焦點在編輯器
- **WHEN** 讀者用 Find Action 執行 CodeWalk 的「下一步」
- **THEN** 面板切換到第 N+1 步,並依該步定位程式碼位置

#### Scenario: 尚未載入導讀時觸發步驟動作

- **GIVEN** CodeWalk 面板停在導讀列表,尚未載入任何導讀
- **WHEN** 讀者用 Find Action 執行「下一步」
- **THEN** 系統不切換任何畫面、不顯示錯誤,IDE 不跳出例外通知

#### Scenario: 尚未載入導讀時仍可自檢

- **GIVEN** CodeWalk 面板停在導讀列表,尚未載入任何導讀,編輯器中開著一份 `.codewalk.json`
- **WHEN** 讀者用 Find Action 執行「自檢導讀」
- **THEN** 系統對編輯器中的那份導讀執行自檢並呈現結果

### Requirement: 面板外觀跟隨 IDE 主題

JetBrains 版的 CodeWalk 面板 SHALL 以讀者目前 IDE 主題(外觀/Look and Feel)的顏色與字型呈現背景、文字、強調色、邊框與按鈕,不使用自帶的固定配色。讀者切換 IDE 主題後,面板 SHALL 隨之更新,不需重新開啟面板、不需重啟 IDE,且目前所在畫面與 step 不變。

#### Scenario: 切換淺色與深色主題

- **GIVEN** CodeWalk 面板正顯示某份導讀的第 4 步,IDE 使用淺色主題
- **WHEN** 讀者把 IDE 主題切換為 Darcula
- **THEN** 面板背景、文字與強調色更新為深色主題的配色,面板仍停在第 4 步

#### Scenario: 第三方主題缺少部分顏色定義

- **GIVEN** 讀者使用的第三方 IDE 主題沒有定義面板所需的某些顏色
- **WHEN** 讀者開啟 CodeWalk 面板
- **THEN** 缺少的顏色以符合目前主題深淺的預設值補上,面板文字維持可讀、不出現空白區塊或錯誤訊息

### Requirement: 程式碼配色對應編輯器 color scheme

JetBrains 版 SHALL 依讀者目前的編輯器 color scheme 為 snippet 與 diff 上色:關鍵字、字串、註解、數字、型別、函式等語法類別,SHALL 採用 color scheme 為對應類別定義的前景色與粗體/斜體樣式;color scheme 無對應定義的類別 SHALL 採用該 color scheme 的預設文字色,SHALL NOT 使用與 color scheme 無關的固定色票。

#### Scenario: 使用自訂 color scheme

- **GIVEN** 讀者的編輯器 color scheme 把關鍵字設為粗體橘色、字串設為綠色
- **WHEN** 讀者瀏覽含 Java snippet 的 step
- **THEN** snippet 中的關鍵字以粗體橘色、字串以綠色顯示,與編輯器中同一段程式碼一致

#### Scenario: 切換 color scheme 後重繪

- **GIVEN** CodeWalk 面板正顯示含 snippet 的 step
- **WHEN** 讀者在 IDE 設定中切換為另一個 color scheme 並套用
- **THEN** 面板上的 snippet 配色更新為新 color scheme 的配色,目前 step 與捲動位置不變

#### Scenario: 無法讀取 color scheme

- **GIVEN** 系統無法取得讀者目前 color scheme 的配色定義
- **WHEN** 讀者瀏覽含 snippet 的 step
- **THEN** 系統依 IDE 目前為淺色或深色套用對應的預設配色顯示程式碼,不顯示錯誤訊息,讀者可繼續下一步

### Requirement: 內嵌瀏覽器不可用時的提示

當 IDE 的執行環境不支援內嵌瀏覽器(例如使用不含內嵌瀏覽器的 Java 執行環境)時,CodeWalk 面板 SHALL 顯示說明文字,告知讀者面板無法顯示的原因與可行的處理方式;SHALL NOT 顯示空白面板,SHALL NOT 讓 IDE 跳出例外錯誤報告。

#### Scenario: 執行環境不支援內嵌瀏覽器

- **GIVEN** 讀者的 IDE 以不支援內嵌瀏覽器的 Java 執行環境啟動
- **WHEN** 讀者開啟 CodeWalk 面板
- **THEN** 面板顯示無法載入的原因與處理建議(改用 IDE 內建的執行環境),IDE 不跳出例外錯誤報告

### Requirement: 自檢結果呈現在專屬的結果清單

JetBrains 版 SHALL 將自檢結果呈現在一個專屬的結果清單中:清單 SHALL 顯示受檢導讀的名稱、錯誤數與警告數的摘要,並依嚴重度分組列出每個問題項目的識別碼、欄位路徑與說明。讀者選取問題項目時,系統 SHALL 在編輯器開啟該導讀檔,SHALL NOT 開啟被導讀的程式碼檔案。每次執行自檢 SHALL 以本次結果完整替換清單內容,SHALL NOT 殘留前一次的項目。

#### Scenario: 有問題的導讀顯示分組清單

- **GIVEN** 一份含有 1 個錯誤與 2 個警告的導讀
- **WHEN** 讀者對它執行「自檢導讀」
- **THEN** 結果清單顯示該導讀名稱與「1 個錯誤、2 個警告」的摘要,錯誤與警告分組列出,每項帶有識別碼、欄位路徑與說明

#### Scenario: 通過檢查的導讀

- **GIVEN** 一份沒有任何錯誤與警告的導讀
- **WHEN** 讀者對它執行「自檢導讀」
- **THEN** 結果清單顯示該導讀通過檢查,不列出任何問題項目,不顯示空白或錯誤畫面

#### Scenario: 選取問題項目開啟導讀檔

- **GIVEN** 結果清單列出某個步驟的「檔案不存在」錯誤
- **WHEN** 讀者在清單中選取該項目
- **THEN** 編輯器開啟受檢的 `.codewalk.json`,不嘗試開啟那個不存在的程式碼檔案

#### Scenario: 重跑自檢替換舊結果

- **GIVEN** 結果清單顯示某份導讀的 3 個問題,讀者隨後修正其中 2 個並存檔
- **WHEN** 讀者再次執行「自檢導讀」
- **THEN** 結果清單只顯示剩下的 1 個問題,先前已修正的項目不再出現

#### Scenario: 自檢工具本身無法執行

- **GIVEN** 受檢的導讀檔在執行前被刪除,或無法讀取
- **WHEN** 讀者執行「自檢導讀」
- **THEN** 系統顯示「無法執行自檢」並說明原因,與「導讀有問題」的結果明確區分,IDE 不跳出例外通知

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

### Requirement: JetBrains 版的送出目標設定

JetBrains 版 SHALL 在 IDE 設定的 Tools → CodeWalk 提供送出目標設定,屬 IDE 層級,對所有專案視窗一體適用。選項 SHALL 包含:剪貼簿(預設)、終端機、經驗證可開啟的 AI 工具(僅列出已逐一驗證其 action ID 者)、自訂 action ID。選擇 AI 工具或自訂 action 時,按鈕文字 SHALL 取該 action 在 IDE 中的顯示名稱;action 不存在時依 `ask-agent`「Chat 不可用時退回剪貼簿並明確告知」處理。

#### Scenario: 預設為剪貼簿

- **GIVEN** 讀者安裝 JetBrains 版後從未變更送出目標設定
- **WHEN** 讀者在走讀畫面觸發送出目標出口
- **THEN** 提問寫入剪貼簿,畫面告知已複製

#### Scenario: 選擇已驗證的 AI 工具

- **GIVEN** 讀者在 Tools → CodeWalk 選擇清單中的某個 AI 工具,該工具的 plugin 已安裝
- **WHEN** 讀者回到走讀畫面並觸發送出目標出口
- **THEN** 按鈕文字為該工具 action 的顯示名稱;提問寫入剪貼簿,該工具被開啟,畫面提示請貼上

#### Scenario: 設定套用到所有專案視窗

- **GIVEN** 讀者開著專案 A 與專案 B 兩個視窗
- **WHEN** 讀者在 A 的 IDE 設定中把送出目標改為終端機
- **THEN** B 的走讀畫面按鈕也變為「送進終端機」

#### Scenario: 自訂 action 不存在

- **GIVEN** 讀者設定的自訂 action ID 在目前 IDE 中不存在(例如對應 plugin 已被移除)
- **WHEN** 讀者觸發送出目標出口
- **THEN** 提問寫入剪貼簿,並告知讀者找不到該 action、內容已改為複製

### Requirement: 未設定送出目標時提示一次設定入口

JetBrains 版的讀者未曾設定送出目標時,每次 IDE 執行期間第一次觸發送出目標出口 SHALL 額外顯示一則 IDE 通知,說明可改送到終端機或 AI 工具,並附「設定送出目標」連結直接開啟 Tools → CodeWalk。同一次 IDE 執行期間 SHALL NOT 再次顯示;讀者明確選定任一目標(含剪貼簿)後 SHALL NOT 再顯示。

#### Scenario: 第一次觸發時提示

- **GIVEN** 讀者從未設定送出目標,這次開啟 IDE 後尚未觸發過送出目標出口
- **WHEN** 讀者觸發送出目標出口
- **THEN** 提問寫入剪貼簿,並出現一則附「設定送出目標」連結的通知;點擊連結開啟 Tools → CodeWalk 設定頁

#### Scenario: 同一次執行期間不重複提示

- **GIVEN** 讀者這次開啟 IDE 後已看過該通知
- **WHEN** 讀者再次觸發送出目標出口
- **THEN** 提問寫入剪貼簿並告知已複製,不再出現設定提示通知

#### Scenario: 明確選擇剪貼簿後不提示

- **GIVEN** 讀者已在 Tools → CodeWalk 明確選擇剪貼簿為送出目標
- **WHEN** 讀者重新開啟 IDE 並觸發送出目標出口
- **THEN** 提問寫入剪貼簿並告知已複製,不出現設定提示通知

