# Spec Delta

## MODIFIED Requirements

### Requirement: 行內程式碼與周圍敘述的視覺區隔

系統 SHALL 讓行內程式碼以與周圍敘述文字可辨識區隔的樣式呈現,至少包含等寬字體與底色。該樣式 SHALL 取自編輯器目前主題,不使用與主題無關的固定色票;主題切換時 SHALL 一併更新,不需重新載入面板。

#### Scenario: 行內程式碼與周圍文字可分辨

- **GIVEN** 某 step 的 `narration` 為中文敘述句中夾帶一段行內程式碼
- **WHEN** 讀者瀏覽該 step
- **THEN** 該段程式碼以等寬字體與底色呈現,與周圍中文敘述在視覺上可分辨

#### Scenario: 隨主題切換更新

- **GIVEN** CodeWalk 面板已開啟並顯示含行內程式碼的 step
- **WHEN** 讀者在編輯器切換淺色/深色主題(VS Code 版為佈景主題,JetBrains 版為 IDE 主題)
- **THEN** 行內程式碼的底色與文字色一併更新為新主題的配色,不需重新載入面板
