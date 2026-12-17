# Spec Delta

## MODIFIED Requirements

### Requirement: 把當前步驟交給 AI 助手的入口

走讀畫面 SHALL 提供明確且常駐的入口,讓讀者把目前所在步驟的脈絡交給自己的 AI 助手。該入口 SHALL 提供兩個等價的出口:送到讀者設定的**送出目標**(見「讀者可設定送出目標」),以及複製到剪貼簿。兩個出口 SHALL 產生**完全相同**的內容,且 SHALL NOT 呈現為主要路徑與備援路徑的主從關係——在終端機執行 agent 的讀者以剪貼簿為日常路徑。

送出目標出口的按鈕文字 SHALL 標示目前送出目標的名稱(如「送進終端機」「送進 Copilot」);host 未提供目標名稱時 SHALL 顯示「送進 Chat」。目標名稱取自外部(IDE action 的顯示名稱、讀者自訂的標籤)時 SHALL 原樣顯示,不翻譯。

入口 SHALL NOT 依讀者是否具備 AI 訂閱而隱藏或停用。

#### Scenario: 走讀畫面一律提供入口

- **GIVEN** 讀者正在瀏覽某份導讀的任一步驟
- **WHEN** 走讀畫面繪製完成
- **THEN** 畫面上有「送到送出目標」與「複製提問」兩個可觸發的操作,不論該步驟是否有框選內容

#### Scenario: 送進 Chat

- **GIVEN** 讀者的送出目標為編輯器內建 Chat,停在某份導讀的第 7 步
- **WHEN** 讀者觸發「送進 Chat」
- **THEN** 系統將組好的提問內容填入編輯器內建 Chat 的輸入框

#### Scenario: 按鈕文字標示送出目標

- **GIVEN** 讀者的送出目標為終端機
- **WHEN** 走讀畫面繪製完成
- **THEN** 送出目標出口的按鈕文字為「送進終端機」(英文介面為對應的英文文案)

#### Scenario: 未提供目標名稱時沿用原文案

- **GIVEN** host 未在面板狀態中提供送出目標名稱
- **WHEN** 走讀畫面繪製完成
- **THEN** 送出目標出口的按鈕文字為「送進 Chat」

#### Scenario: 複製到剪貼簿

- **GIVEN** 讀者停在某份導讀的第 7 步
- **WHEN** 讀者觸發「複製提問」
- **THEN** 系統將**與送到送出目標完全相同**的內容寫入剪貼簿,並在畫面上明確告知已複製

### Requirement: 提問填入 Chat 後不自動送出

交給任何送出目標時,系統 SHALL 只讓內容停在讀者可編輯的位置,SHALL NOT 代讀者送出:送進 Chat 時只填入輸入框;送進終端機時 SHALL NOT 送出 Enter 或任何會使前景程式執行輸入的按鍵;觸發 IDE 命令/action 時 SHALL NOT 把提問當作參數傳入。讀者在送出前必須能夠閱讀並修改該內容。

#### Scenario: 填入後停住等待讀者

- **GIVEN** 讀者觸發「送進 Chat」且編輯器具備可用的 Chat
- **WHEN** 內容填入 Chat 輸入框
- **THEN** 系統不代為送出,讀者可在輸入框中補充或修改後自行送出

#### Scenario: 終端機中不按 Enter

- **GIVEN** 讀者的送出目標為終端機,終端機中正執行一個已開啟 bracketed paste 模式的 AI CLI
- **WHEN** 讀者觸發送出目標出口
- **THEN** 提問整段出現在該 CLI 的輸入區,未被執行或送出,讀者可修改後自行按 Enter

### Requirement: Chat 不可用時退回剪貼簿並明確告知

送出目標無法完成交付時(編輯器沒有可用的內建 Chat、終端機無法安全寫入、IDE 命令/action 不存在或執行失敗),系統 SHALL 改將提問內容寫入剪貼簿,並**明確告知讀者已改用剪貼簿及其原因**。系統 SHALL NOT 靜默失敗,亦 SHALL NOT 在未實際交付的情況下表示已送出。

連剪貼簿也寫入失敗時,系統 SHALL 顯示錯誤提示,且 SHALL NOT 中斷讀者的閱讀流程。

#### Scenario: 編輯器沒有可用的 Chat

- **GIVEN** 讀者的送出目標為內建 Chat,但使用的編輯器不支援叫用內建 Chat
- **WHEN** 讀者觸發送出目標出口
- **THEN** 系統將提問內容寫入剪貼簿,並告知讀者此編輯器沒有可用的 Chat、內容已改為複製到剪貼簿

#### Scenario: 指定的命令不存在

- **GIVEN** 讀者的送出目標為 IDE 命令/action,但設定的命令 ID 在目前的編輯器中不存在
- **WHEN** 讀者觸發送出目標出口
- **THEN** 系統將提問內容寫入剪貼簿,並告知讀者找不到該命令、內容已改為複製到剪貼簿

#### Scenario: 剪貼簿也失敗

- **GIVEN** 剪貼簿寫入失敗
- **WHEN** 讀者觸發任一出口
- **THEN** 系統顯示錯誤提示,讀者仍停在原步驟、可繼續閱讀與切換步驟

## ADDED Requirements

### Requirement: 讀者可設定送出目標

系統 SHALL 讓讀者在編輯器設定中選擇送出目標,至少包含:剪貼簿、終端機、IDE 命令/action;編輯器具備內建 Chat 時另含內建 Chat。VS Code 版 SHALL 以 `codewalk.askAgent.target` 設定(`chat`、`terminal`、`command`,預設 `chat`),選 `command` 時以另一個設定指定命令 ID,並可選填按鈕標籤,未填時標籤為「送進命令」。設定變更 SHALL 在下次繪製走讀畫面時生效,不需重新載入編輯器。

#### Scenario: VS Code 預設送進 Chat

- **GIVEN** 讀者從未設定 `codewalk.askAgent.target`
- **WHEN** 讀者在 VS Code 觸發送出目標出口
- **THEN** 提問填入內建 Chat 輸入框,行為與本 change 之前相同

#### Scenario: 改設定後按鈕立即更新

- **GIVEN** 讀者正在走讀畫面,送出目標為 `chat`
- **WHEN** 讀者把 `codewalk.askAgent.target` 改為 `terminal`
- **THEN** 不需重新載入,面板上的按鈕文字變為「送進終端機」,下次觸發即送往終端機

#### Scenario: 命令目標使用自訂標籤

- **GIVEN** 送出目標為 `command`,命令 ID 已設定,按鈕標籤設為「送進 Codex」
- **WHEN** 走讀畫面繪製完成
- **THEN** 送出目標出口的按鈕文字為「送進 Codex」

#### Scenario: 命令目標未填標籤

- **GIVEN** 送出目標為 `command`,命令 ID 已設定,未填按鈕標籤
- **WHEN** 走讀畫面繪製完成
- **THEN** 送出目標出口的按鈕文字為「送進命令」

### Requirement: 送往終端機只在可安全貼上時寫入

送出目標為終端機時,系統 SHALL 把提問寫入編輯器中目前選取的終端機分頁。編輯器能得知前景程式的 bracketed paste 模式時,已開啟才以多行貼入,未開啟則依「Chat 不可用時退回剪貼簿並明確告知」處理;編輯器無從得知模式時,SHALL 把換行收成空白、以單行寫入。沒有任何終端機時同樣退回剪貼簿。系統 SHALL NOT 自行加上 bracketed paste 的起訖控制序列,SHALL NOT 開啟新終端機或啟動任何程式。

#### Scenario: 已開啟 bracketed paste 的終端機

- **GIVEN** 目前選取的終端機分頁中執行著一個已開啟 bracketed paste 模式的 AI CLI
- **WHEN** 讀者觸發「送進終端機」
- **THEN** 多行提問整段出現在 CLI 的輸入區,每一行都沒有被個別執行

#### Scenario: 終端機停在未開啟 bracketed paste 的程式

- **GIVEN** 目前選取的終端機分頁的前景程式未開啟 bracketed paste 模式
- **WHEN** 讀者觸發「送進終端機」
- **THEN** 終端機沒有收到任何輸入;提問寫入剪貼簿,並告知讀者此終端機目前無法安全貼上多行內容、已改為複製

#### Scenario: 編輯器無從得知模式狀態

- **GIVEN** 所用編輯器無法得知終端機前景程式是否開啟 bracketed paste 模式,目前選取的終端機分頁存在
- **WHEN** 讀者觸發「送進終端機」,提問共有多行
- **THEN** 終端機收到換行已收成空白的單行提問,停在輸入區未被執行

#### Scenario: 沒有開啟的終端機

- **GIVEN** 編輯器中沒有任何終端機分頁
- **WHEN** 讀者觸發「送進終端機」
- **THEN** 系統不開新的終端機;提問寫入剪貼簿,並告知讀者找不到終端機、已改為複製

### Requirement: 送往終端機的內容不含控制字元

送往終端機的提問 SHALL NOT 含有換行與 tab 以外的控制字元。提問引用自導讀的部分(步驟標題、框選內容)屬於不受信任的文字,其中的控制字元(含 ESC 開頭的終端機控制序列)SHALL 在寫入前移除,使導讀內容無法提前結束 bracketed paste 或讓終端機執行指令。剪貼簿與內建 Chat 出口的內容不受此限。

#### Scenario: 步驟標題夾帶終端機控制序列

- **GIVEN** 目前步驟的標題含有 `ESC[201~` 序列,後接一段 shell 指令與換行
- **WHEN** 讀者觸發「送進終端機」
- **THEN** 終端機收到的內容不含 ESC 字元,該段指令只出現在輸入區,沒有被執行

#### Scenario: 一般內容原樣送出

- **GIVEN** 目前步驟的標題與框選內容只含一般文字、換行與 tab
- **WHEN** 讀者觸發「送進終端機」
- **THEN** 終端機收到的提問與「複製提問」寫入剪貼簿的內容相同

### Requirement: 送往 IDE 命令/action 先複製再開啟

送出目標為 IDE 命令/action 時,系統 SHALL 先把提問寫入剪貼簿,成功後才觸發指定的命令/action,並告知讀者「已複製並開啟〈目標名稱〉,請貼上」。剪貼簿寫入失敗時 SHALL NOT 觸發命令/action。

#### Scenario: 命令存在且執行成功

- **GIVEN** 送出目標為某個 AI 工具的開啟命令,該命令在編輯器中存在
- **WHEN** 讀者觸發送出目標出口
- **THEN** 剪貼簿內容為提問,該 AI 工具被開啟,畫面顯示「已複製並開啟〈該工具名稱〉,請貼上」

#### Scenario: 命令執行失敗

- **GIVEN** 送出目標為某個命令,該命令存在但執行時拋出錯誤
- **WHEN** 讀者觸發送出目標出口
- **THEN** 剪貼簿內容為提問,畫面告知命令執行失敗、內容已複製到剪貼簿,不顯示「已開啟」
