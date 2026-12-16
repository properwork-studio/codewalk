# jetbrains-integration Specification

## Purpose

JetBrains 版特有的平台整合行為合約——可安裝的 IDE 範圍、面板入口與動作、面板外觀與程式碼配色如何取用 IDE 的主題與編輯器 color scheme、內嵌瀏覽器不可用時的降級。讓使用 IntelliJ 系列 IDE 的讀者不必換編輯器,就能用與 VS Code 版一致的方式播放 `.codewalk/` 導讀。播放本身的行為(步驟導覽、跳轉、quiz 等)仍以 `walk-player` 等既有 capability 為準,本 capability 只規範平台差異。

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

JetBrains 版 SHALL 在 IDE 的工具視窗列提供名為 `CodeWalk` 的面板入口。讀者開啟面板後,系統 SHALL 依 `walk-player`「載入導讀檔案」的規則,列出目前專案 `.codewalk/` 目錄中符合 schema 的導讀檔案。

#### Scenario: 開啟面板看到導讀列表

- **GIVEN** 目前開啟的專案根目錄有 `.codewalk/` 目錄,內含 2 份符合 schema 的導讀檔案
- **WHEN** 讀者點擊工具視窗列的 `CodeWalk`
- **THEN** 面板開啟並列出這 2 份導讀

#### Scenario: 專案沒有導讀目錄

- **GIVEN** 目前開啟的專案沒有 `.codewalk/` 目錄
- **WHEN** 讀者開啟 CodeWalk 面板
- **THEN** 面板顯示與 VS Code 版相同的空狀態提示,不顯示錯誤、IDE 不跳出例外通知

### Requirement: 多個專案視窗各自獨立

讀者同時開啟多個專案視窗時,每個視窗的 CodeWalk 面板 SHALL 只列出並播放該視窗所屬專案的導讀;一個視窗中的播放位置、作答與跳轉 SHALL NOT 影響其他視窗。

#### Scenario: 兩個專案視窗分別播放

- **GIVEN** 讀者開著專案 A 與專案 B 兩個視窗,A 正播放某份導讀的第 3 步
- **WHEN** 讀者在 B 的 CodeWalk 面板開啟另一份導讀並前進到第 5 步
- **THEN** A 的面板仍停在原導讀第 3 步,且 B 的跳轉只在 B 的編輯器開啟檔案

### Requirement: CodeWalk 動作可由 IDE 的動作搜尋觸發

JetBrains 版 SHALL 將「開啟 CodeWalk」、「下一步」、「上一步」、「回到本步專案位置」註冊為 IDE 動作,讓讀者可透過 IDE 的動作搜尋(Find Action)觸發,也可自行在 IDE 的 Keymap 設定中綁定快捷鍵。動作觸發的結果 SHALL 與在面板上操作的結果相同。

#### Scenario: 從動作搜尋前進到下一步

- **GIVEN** 讀者正在播放某份導讀的第 N 步(N 小於總步數),焦點在編輯器
- **WHEN** 讀者用 Find Action 執行 CodeWalk 的「下一步」
- **THEN** 面板切換到第 N+1 步,並依該步定位程式碼位置

#### Scenario: 尚未載入導讀時觸發步驟動作

- **GIVEN** CodeWalk 面板停在導讀列表,尚未載入任何導讀
- **WHEN** 讀者用 Find Action 執行「下一步」
- **THEN** 系統不切換任何畫面、不顯示錯誤,IDE 不跳出例外通知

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
