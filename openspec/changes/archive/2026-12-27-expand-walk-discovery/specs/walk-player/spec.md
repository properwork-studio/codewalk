## MODIFIED Requirements

### Requirement: 載入導讀檔案
系統 SHALL 在目前開啟的 workspace 中尋找所有檔名以 `.codewalk.json` 結尾的導讀檔案,不限所在目錄與層數,將其列出並讓讀者選擇一份載入到側邊面板播放。哪些目錄不列入尋找範圍,見「導讀探索的排除範圍」。

內容不符合格式的導讀檔案 SHALL 仍以檔名列出,讓讀者選擇後能看到錯誤原因,SHALL NOT 安靜消失。任何單一檔案或目錄無法讀取時,SHALL NOT 影響其他導讀的列出。

#### Scenario: 正常載入導讀
- **GIVEN** workspace 的 `.codewalk/` 目錄下存在至少一份格式正確的 `*.codewalk.json`
- **WHEN** 讀者開啟 CodeWalk 側邊面板並選擇該檔案
- **THEN** 系統顯示該導讀的第一個 step

#### Scenario: 導讀放在 `.codewalk/` 的子資料夾
- **GIVEN** workspace 有 `.codewalk/onboarding/backend/tour.codewalk.json`,格式正確
- **WHEN** 讀者開啟 CodeWalk 側邊面板
- **THEN** 列表包含這份導讀,選擇後顯示其第一個 step

#### Scenario: 導讀放在 `.codewalk/` 以外的位置
- **GIVEN** workspace 有 `packages/foo/.codewalk/tour.codewalk.json` 與 `docs/intro.codewalk.json`,格式皆正確
- **WHEN** 讀者開啟 CodeWalk 側邊面板
- **THEN** 列表包含這兩份導讀

#### Scenario: 目錄不存在或無可用檔案
- **GIVEN** 整個 workspace 的尋找範圍內沒有任何 `*.codewalk.json`
- **WHEN** 讀者開啟 CodeWalk 側邊面板
- **THEN** 系統顯示「找不到導讀檔案」的提示,不拋出未處理例外

#### Scenario: 檔案格式不符 schema
- **GIVEN** 選定的 `.codewalk.json` 內容不符合 `shared/schema.ts` 定義的格式
- **WHEN** 系統嘗試載入該檔案
- **THEN** 系統顯示格式錯誤訊息並中止載入,不使 extension 崩潰

#### Scenario: 其中一份導讀無法讀取
- **GIVEN** workspace 有 3 份導讀檔案,其中 1 份因權限不足而無法讀取
- **WHEN** 讀者開啟 CodeWalk 側邊面板
- **THEN** 另外 2 份照常列出且可播放,無法讀取的那份以檔名列出,選擇後顯示錯誤訊息

#### Scenario: 其中一個目錄無法讀取
- **GIVEN** workspace 有一個因權限不足而無法讀取的目錄,其他位置有 2 份導讀
- **WHEN** 讀者開啟 CodeWalk 側邊面板
- **THEN** 這 2 份導讀照常列出,不顯示錯誤

## ADDED Requirements

### Requirement: 導讀探索的排除範圍
系統尋找導讀時 SHALL 略過下列目錄及其下所有內容,避免列出依賴套件、建置產物與工具資料中的導讀:

- 名稱為 `node_modules`、`dist`、`build`、`out`、`target` 的目錄
- 名稱以 `.` 開頭的目錄,但 `.codewalk` 除外

任何位於尋找範圍內的 `.codewalk` 目錄 SHALL 完整納入,其下各層子資料夾 SHALL NOT 套用上述排除規則。目錄名稱的比對 SHALL 區分大小寫,且須完全相符。

系統 SHALL NOT 進入指向目錄的符號連結,但 workspace 根目錄的 `.codewalk` 本身為符號連結時 SHALL 照常納入。

VS Code 版與 JetBrains 版對同一個 workspace SHALL 得到相同的導讀集合與順序。

#### Scenario: 略過依賴套件與建置產物
- **GIVEN** workspace 有 `.codewalk/a.codewalk.json`、`node_modules/pkg/.codewalk/b.codewalk.json` 與 `dist/c.codewalk.json`
- **WHEN** 系統列出導讀
- **THEN** 只列出 `.codewalk/a.codewalk.json`

#### Scenario: 略過點開頭的目錄
- **GIVEN** workspace 有 `.codewalk/a.codewalk.json` 與 `.claude/worktrees/x/.codewalk/a.codewalk.json`
- **WHEN** 系統列出導讀
- **THEN** 只列出 `.codewalk/a.codewalk.json`,不出現重複的導讀

#### Scenario: `.codewalk` 內的子資料夾不受排除規則影響
- **GIVEN** 讀者以 `.codewalk/build/pipeline.codewalk.json` 存放建置系統主題的導讀
- **WHEN** 系統列出導讀
- **THEN** 列表包含這份導讀

#### Scenario: 名稱只是相似的目錄不排除
- **GIVEN** workspace 有 `builders/tour.codewalk.json`
- **WHEN** 系統列出導讀
- **THEN** 列表包含這份導讀

#### Scenario: 名稱以 `.codewalk.json` 結尾的目錄不是導讀
- **GIVEN** workspace 有一個名為 `samples.codewalk.json` 的目錄
- **WHEN** 系統列出導讀
- **THEN** 列表不包含該目錄,其他導讀照常列出

#### Scenario: 符號連結形成循環
- **GIVEN** workspace 的 `docs/loop` 是指回 workspace 根目錄的符號連結,`.codewalk/` 下有 1 份導讀
- **WHEN** 系統列出導讀
- **THEN** 尋找正常結束,該導讀只列出一次

### Requirement: 導讀列表依資料夾樹狀呈現
導讀列表 SHALL 依導讀所在的資料夾以樹狀分層呈現,且 SHALL 只顯示含有導讀的資料夾。同一層 SHALL 先列資料夾、再列導讀。

為減少縮排與點擊:

- 所有導讀都位於 workspace 根目錄的 `.codewalk/` 之下時,SHALL NOT 顯示 `.codewalk` 這一層
- 資料夾之下只有一個子資料夾、且本身沒有導讀時,SHALL 與該子資料夾合併為一列,顯示合併後的路徑

資料夾分層 SHALL NOT 改變導讀項目既有的行為,包括作答紀錄、接續入口與「更多動作」選單。面板寬度不足以並排標題與這些入口時,入口 SHALL 整組移到標題下一行,SHALL NOT 把標題擠成每行只剩幾個字。

#### Scenario: 只有根目錄 `.codewalk/` 第一層有導讀
- **GIVEN** workspace 的所有導讀都直接放在根目錄 `.codewalk/` 之下
- **WHEN** 讀者檢視導讀列表
- **THEN** 導讀直接列出,不顯示任何資料夾

#### Scenario: `.codewalk/` 內以子資料夾分類
- **GIVEN** workspace 只有 `.codewalk/intro.codewalk.json` 與 `.codewalk/onboarding/api.codewalk.json`
- **WHEN** 讀者檢視導讀列表
- **THEN** 最外層依序是資料夾 `onboarding` 與 `intro` 這份導讀,`api` 這份導讀位於 `onboarding` 之下,不顯示 `.codewalk` 這一層

#### Scenario: 合併只有單一子資料夾的路徑
- **GIVEN** workspace 有 `.codewalk/a.codewalk.json` 與 `packages/foo/.codewalk/b.codewalk.json`,`packages` 之下沒有其他導讀
- **WHEN** 讀者檢視導讀列表
- **THEN** 最外層有 `.codewalk` 與 `packages/foo/.codewalk` 兩個資料夾,各自包含其導讀

#### Scenario: 共同上層之下有多個子專案
- **GIVEN** workspace 有 `packages/foo/.codewalk/a.codewalk.json` 與 `packages/bar/.codewalk/b.codewalk.json`
- **WHEN** 讀者檢視導讀列表
- **THEN** 最外層是資料夾 `packages`,其下有 `bar/.codewalk` 與 `foo/.codewalk` 兩個資料夾

#### Scenario: 資料夾內的導讀保留既有入口
- **GIVEN** 某份位於子資料夾的導讀同時有作答紀錄與第 12 步的閱讀進度
- **WHEN** 讀者檢視導讀列表
- **THEN** 該導讀項目顯示作答結果、接續入口與「更多動作」選單,操作結果與位於最外層的導讀相同

#### Scenario: 窄面板中的長標題
- **GIVEN** 面板寬約 300px,一份標題較長的導讀位於第 3 層資料夾,同時有作答紀錄與閱讀進度
- **WHEN** 讀者檢視導讀列表
- **THEN** 標題使用整列寬度,作答結果、接續入口與「更多動作」選單顯示在標題下一行

### Requirement: 展開與收合導讀列表的資料夾
讀者 SHALL 能展開與收合列表中的資料夾。資料夾預設 SHALL 為展開。面板內容未被重建時,系統 SHALL 在讀者進出導讀與列表更新後保留各資料夾的收合狀態。展開或收合狀態 SHALL 能被輔助科技辨識。

#### Scenario: 收合資料夾
- **GIVEN** 列表中的資料夾 `onboarding` 為展開狀態,其下有 2 份導讀
- **WHEN** 讀者點擊該資料夾
- **THEN** 這 2 份導讀隱藏,資料夾顯示為收合狀態,其他資料夾不受影響

#### Scenario: 進出導讀後保留收合狀態
- **GIVEN** 讀者已收合資料夾 `onboarding`
- **WHEN** 讀者播放另一份導讀後返回列表
- **THEN** `onboarding` 仍為收合狀態

#### Scenario: 新出現的資料夾預設展開
- **GIVEN** 讀者已收合資料夾 `onboarding`,之後 workspace 新增了 `.codewalk/advanced/tour.codewalk.json`
- **WHEN** 讀者再次進入導讀列表
- **THEN** 資料夾 `advanced` 為展開狀態,`onboarding` 仍為收合狀態

#### Scenario: 收合含有開啟中選單的資料夾
- **GIVEN** 資料夾內某份導讀的「更多動作」選單已開啟,並處於確認清除的狀態
- **WHEN** 讀者收合該資料夾後再展開
- **THEN** 選單為關閉狀態,作答紀錄未被清除

### Requirement: 以鍵盤操作導讀列表
焦點位於列表的資料夾或導讀標題時,讀者 SHALL 能以方向鍵移動與展開收合,不需要滑鼠介入:

- 上／下:移到上一個／下一個可見項目,到達首尾時停在原處
- 右:展開收合中的資料夾;資料夾已展開時移到其第一個子項目
- 左:收合展開中的資料夾;資料夾已收合或焦點在導讀上時,移到上層資料夾
- Enter 或空白鍵:資料夾切換展開狀態;導讀則載入播放

按住任何修飾鍵,或「更多動作」選單開啟時,系統 SHALL NOT 攔截方向鍵。操作後焦點 SHALL 停留在對應項目上,SHALL NOT 因列表更新畫面而遺失。

#### Scenario: 以方向鍵略過收合的內容
- **GIVEN** 焦點在已收合的資料夾 `onboarding`,其後是導讀 `intro`
- **WHEN** 讀者按下「下」
- **THEN** 焦點移到 `intro`,不經過 `onboarding` 內隱藏的導讀

#### Scenario: 以方向鍵收合並展開
- **GIVEN** 焦點在資料夾 `onboarding` 內的一份導讀
- **WHEN** 讀者依序按下「左」「左」「右」
- **THEN** 焦點先移到 `onboarding`,接著該資料夾收合、再次展開,焦點全程停留在 `onboarding`

#### Scenario: 按住修飾鍵時不攔截
- **GIVEN** 焦點在某份導讀的標題
- **WHEN** 讀者按下 Shift 加「下」
- **THEN** 焦點不移動,資料夾狀態不變

### Requirement: 尋找導讀期間的畫面狀態
系統尚未取得尋找結果時,導讀列表 SHALL 顯示尋找中的提示,SHALL NOT 顯示「找不到導讀檔案」。較早開始的尋找若較晚完成,其結果 SHALL NOT 覆蓋讀者之後已開啟的導讀或較新的列表。

#### Scenario: 返回列表時尚未取得結果
- **GIVEN** 讀者正在播放某份導讀,workspace 內有可播放的導讀
- **WHEN** 讀者返回導讀列表,而系統仍在尋找
- **THEN** 畫面顯示尋找中的提示,完成後顯示導讀列表,過程中不出現「找不到導讀檔案」

#### Scenario: 尋找期間開啟了導讀
- **GIVEN** 系統仍在尋找導讀
- **WHEN** 外部程序以 `open` URI 開啟一份導讀,之後尋找才完成
- **THEN** 面板維持顯示該導讀,不被切回列表
