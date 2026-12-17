# Spec Delta

## MODIFIED Requirements

### Requirement: agent 可透過 URI 開啟指定導讀與步驟

系統 SHALL 註冊一個 URI handler,讓外部程序(如產生導讀的 agent)可以用單一 URI 直接開啟面板、載入指定的導讀檔,並可選擇性地跳到指定步驟。URI 的 scheme 與前綴依編輯器而定(VS Code 版為 `vscode://`,JetBrains 版見 `jetbrains-integration`),`open` 請求的參數語意在各編輯器一致:`walk` 參數 SHALL 解讀為 workspace 相對路徑;`step` 參數(選填)SHALL 採 0-based 索引,與導讀檔內部 `steps` 陣列的索引基準一致。URI 帶有本編輯器不使用的其他參數時,系統 SHALL 忽略該參數,SHALL NOT 因此拒絕請求。

#### Scenario: 未帶 step 參數,開啟導讀並停在第一步

- **GIVEN** 目前 workspace 的 `.codewalk/` 底下有一份有效的導讀檔
- **WHEN** 外部程序以帶 `walk=<相對路徑>`、不含 `step` 的 `open` URI 觸發
- **THEN** 面板開啟並載入該份導讀,停在第一步(索引 0)

#### Scenario: 帶 step 參數,開啟導讀並跳到指定步驟

- **GIVEN** 目前 workspace 的 `.codewalk/` 底下有一份至少 8 步的有效導讀檔
- **WHEN** 外部程序以帶 `walk=<相對路徑>&step=6` 的 `open` URI 觸發
- **THEN** 面板開啟並載入該份導讀,停在索引 6 對應的步驟(第 7 步)

#### Scenario: step 參數超出步驟範圍

- **GIVEN** 目前 workspace 的導讀檔只有 3 步(索引 0-2)
- **WHEN** 外部程序以 `step=99` 觸發 URI
- **THEN** 面板開啟並載入該份導讀,停在最後一個有效步驟(索引 2),不報錯、不中斷

#### Scenario: 沒有已開啟的 workspace

- **GIVEN** 目前的編輯器視窗沒有任何已開啟的 workspace
- **WHEN** 外部程序觸發任一 `open` URI
- **THEN** 系統顯示明確的錯誤提示,不嘗試以絕對路徑解讀 `walk` 參數,面板不進入任何載入中的狀態

#### Scenario: `walk` 參數指向不存在或格式錯誤的導讀檔

- **GIVEN** `walk` 參數指向的檔案不存在,或內容不符合導讀檔格式
- **WHEN** 外部程序觸發 `open` URI
- **THEN** 面板開啟並顯示與讀者手動選擇同一份壞掉檔案時相同的錯誤訊息,不靜默失敗

#### Scenario: `walk` 參數嘗試逸出 workspace

- **GIVEN** `walk` 參數帶有 `..` 或其他試圖指向 workspace 之外的路徑寫法
- **WHEN** 外部程序觸發 `open` URI
- **THEN** 系統拒絕解析為任何 workspace 外的檔案路徑,顯示明確的錯誤提示,不讀取或載入 workspace 之外的任何檔案

#### Scenario: URI 帶有本編輯器不使用的參數

- **GIVEN** 目前 workspace 的 `.codewalk/` 底下有一份有效的導讀檔
- **WHEN** 外部程序以 VS Code 版的 `open` URI 觸發,且除了 `walk` 之外還帶有 JetBrains 版用來指定專案的 `project` 參數
- **THEN** 面板照常開啟並載入 `walk` 指定的導讀,`project` 參數不影響結果、不顯示錯誤

### Requirement: URI 觸發的開啟不因面板尚未建立而遺失

面板在本次編輯器 session 尚未被開啟過時(面板內容尚未建立),系統 SHALL 保證 URI 觸發的開啟請求在面板建立完成後仍然生效,SHALL NOT 因為時序問題讓載入請求靜默遺失。

#### Scenario: 面板本次 session 尚未開啟過

- **GIVEN** 讀者這次開啟編輯器後從未點開過 CodeWalk 面板
- **WHEN** 外部程序觸發 `open` URI
- **THEN** 面板被建立、顯示,並正確載入 URI 指定的導讀與步驟——不是空白畫面或列表畫面

#### Scenario: 面板已經開啟且正在瀏覽其他導讀

- **GIVEN** 讀者的面板已開啟,正在瀏覽某份導讀的某一步
- **WHEN** 外部程序觸發指向另一份導讀的 `open` URI
- **THEN** 面板立即切換為載入 URI 指定的新導讀,取代原本瀏覽的內容

#### Scenario: URI 觸發開啟時,取代而非疊加原本的「接續上次進度」行為

- **GIVEN** 讀者曾經瀏覽過某份導讀並留有進度記錄,面板本次 session 尚未開啟過
- **WHEN** 外部程序觸發指向另一份導讀的 `open` URI
- **THEN** 面板載入的是 URI 指定的導讀與步驟,不是讀者上次瀏覽留下的進度

### Requirement: 查詢介面不啟動於沒有 workspace 的視窗

沒有已開啟的 workspace 時,系統 SHALL NOT 對外提供查詢介面。

#### Scenario: 視窗沒有已開啟的 workspace

- **GIVEN** 目前的編輯器視窗沒有任何已開啟的 workspace
- **WHEN** CodeWalk 啟動
- **THEN** 系統不對外提供任何可連線的查詢介面,且不顯示任何與此相關的錯誤提示——這是預期狀態,不是失敗

### Requirement: 同一個 workspace 被多個視窗同時開啟時,查詢介面不重複提供

同一個 workspace 被兩個以上的編輯器視窗同時開啟時——不論這些視窗屬於同一種編輯器,或分屬 VS Code 與 JetBrains IDE——系統 SHALL 確保任一時刻最多只有一個查詢介面對外服務該 workspace,且後啟動的視窗 SHALL 在判定已有其他視窗提供服務時明確告知讀者。以同一個絕對路徑開啟的目錄 SHALL 視為同一個 workspace,路徑結尾有無路徑分隔符 SHALL NOT 影響此判定。

#### Scenario: 第二個視窗開啟時,第一個視窗的服務仍在運作

- **GIVEN** 某個 workspace 已經有一個視窗在提供查詢介面
- **WHEN** 讀者開啟同一個 workspace 的第二個視窗
- **THEN** 第二個視窗不啟動自己的查詢介面,並明確告知讀者已有其他視窗在提供服務;第一個視窗的服務不受影響、agent 仍可正常查詢

#### Scenario: 前一個視窗異常結束後,新視窗接手服務

- **GIVEN** 某個 workspace 先前有視窗提供查詢介面,但該視窗已經關閉且未正常釋放
- **WHEN** 讀者開啟該 workspace 的新視窗
- **THEN** 新視窗判定舊服務已不可用,啟動自己的查詢介面接手服務,不需要讀者手動介入

#### Scenario: 同一個 repo 先在 VS Code 開啟,再在 JetBrains IDE 開啟

- **GIVEN** 某個 repo 已經在 VS Code 開啟,且 VS Code 視窗正在提供查詢介面
- **WHEN** 讀者在 JetBrains IDE 開啟同一個 repo
- **THEN** JetBrains IDE 不啟動自己的查詢介面,並明確告知讀者已有其他編輯器在提供服務;agent 查詢到的仍是 VS Code 視窗的閱讀狀態

#### Scenario: 提供服務的編輯器關閉後,另一個編輯器的新視窗接手

- **GIVEN** 某個 repo 先前由 JetBrains IDE 提供查詢介面,該 IDE 已關閉
- **WHEN** 讀者在 VS Code 開啟同一個 repo
- **THEN** VS Code 視窗判定舊服務已不可用,啟動自己的查詢介面接手服務,不需要讀者手動介入
