# Spec Delta

## ADDED Requirements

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
