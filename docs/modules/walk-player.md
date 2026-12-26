# walk-player

**狀態**:開發中|**負責介面**:CodeWalk 側邊面板(活動列容器 `codewalk`,webview view `codewalk.playerView`)

## 用途

互動式 codebase 導讀播放器。讀取 workspace 內的導讀檔案(`*.codewalk.json`,建議放在根目錄 `.codewalk/`),在 VS Code 側邊面板帶讀者逐步走過 code——取代只能啃 diff 或聽口頭講解的現況,讓「帶讀 code」變成可重複執行、可互動自測的體驗。

## 功能清單

- 列出整個 workspace 的 `*.codewalk.json` 並載入,不限資料夾與層數,含格式驗證與錯誤處理;格式錯誤或讀不到的檔案以檔名列出,不影響其他導讀 → [spec](../../openspec/specs/walk-player/spec.md)
- 尋找時略過依賴套件、建置產物與點開頭的資料夾,`.codewalk` 之下一律納入;VS Code 與 JetBrains 兩版的結果與順序相同 → [spec](../../openspec/specs/walk-player/spec.md)
- 導讀列表依資料夾樹狀呈現:只有根目錄 `.codewalk/` 有導讀時省略該層,單一路徑合併成一列;面板太窄時,列上的按鈕移到標題下一行 → [spec](../../openspec/specs/walk-player/spec.md)
- 資料夾可展開與收合(預設展開),進出導讀後保留收合狀態 → [spec](../../openspec/specs/walk-player/spec.md)
- 導讀列表可用方向鍵移動、展開與收合資料夾 → [spec](../../openspec/specs/walk-player/spec.md)
- 尋找導讀期間顯示尋找中的提示;較晚完成的舊結果不會蓋掉已開啟的導讀或較新的列表 → [spec](../../openspec/specs/walk-player/spec.md)
- 步驟導覽(上一步/下一步,鍵盤方向鍵操作;按住修飾鍵時不攔截,讓讀者能用鍵盤在面板內選取文字)→ [spec](../../openspec/specs/walk-player/spec.md)
- 檔案行號跳轉並高亮對應程式碼範圍,含檔案不存在的錯誤處理;錨驗證判定為位移時改用新行號跳轉,判定為失準時只開檔不選取任何行 → [spec](../../openspec/specs/walk-player/spec.md)
- 可收合術語註解 → [spec](../../openspec/specs/walk-player/spec.md)
- Quiz 自測與回饋,過關門檻可由 `.codewalk.json` 的 `passThreshold` 設定(省略時預設題數簡單多數)→ [spec](../../openspec/specs/walk-player/spec.md)
- Quiz 每個選項可選填 `optionExplanations` 解釋為什麼對/為什麼錯,結果頁列出全部選項解釋並標示正確選項與讀者的選擇,長度需與 `options` 相符 → [spec](../../openspec/specs/walk-player/spec.md)
- ref 漂移偵測:比對 workspace HEAD 與導讀釘住的 commit,不符時顯示警告;導讀含錨時改以逐步失準狀態呈現,整份警告僅在完全無錨時作為退路 → [spec](../../openspec/specs/walk-player/spec.md)
- 視覺跟隨編輯器主題(讀 VS Code CSS 變數渲染介面,JetBrains 版由 host 注入同名變數;程式碼片段的語法配色一併跟隨,見下方語法高亮條目)→ [spec](../../openspec/specs/walk-player/spec.md)
- 敘述欄位支援封閉子集 markdown 語法(行內程式碼、粗體、連結、無序/有序清單含巢狀、二級小標),依長文欄位(narration 等)/短欄位(quiz 題目等)分級;不支援或格式錯誤的語法一律原樣顯示為純文字,不中止導讀播放 → [spec](../../openspec/specs/markdown-rendering/spec.md)
- 敘述欄位中的內嵌連結限 http/https 才可點擊,點擊以外部瀏覽器開啟且面板不導航離開;非法網址原樣顯示、不可點擊 → [spec](../../openspec/specs/markdown-rendering/spec.md)
- Step 內顯示提示/陷阱警告/待辦標記(annotation:tip/pitfall/todo)→ [spec](../../openspec/specs/walk-player/spec.md)
- Step 內顯示外部連結參考,點擊開啟外部瀏覽器 → [spec](../../openspec/specs/walk-player/spec.md)
- Step 內顯示程式碼片段引用(snippet),語法高亮預覽並可點擊跳轉編輯器;位移時預覽新位置內容,失準時改顯示錨定的產出當時原文 → [spec](../../openspec/specs/walk-player/spec.md)
- Step 內顯示改動片段(diff),逐行以背景色與 `+`/`-` 標記字元呈現新增/刪除/context,同時顯示舊版與新版雙欄行號並套用語法高亮,點擊可跳轉編輯器 → [spec](../../openspec/specs/walk-player/spec.md)
- snippet/diff 的語法高亮配色跟隨讀者當前的編輯器主題(VS Code 版讀主題 tokenColors,JetBrains 版轉換編輯器 color scheme);無法解析當前主題、或讀者切換主題時降級/即時重繪為內建預設配色,不中斷走讀 → [spec](../../openspec/specs/syntax-highlighting/spec.md)
- 上述說明元件(annotation/reference/snippet/diff)依 `.codewalk.json` 的 `items` 陣列原始順序自由交錯顯示 → [spec](../../openspec/specs/walk-player/spec.md)
- Quiz 作答紀錄:送出後留存該導讀最後一次的時間與結果(不寫入 `.codewalk.json`,存於 workspace 狀態),導讀列表顯示通過圖示、分數與相對時間,無紀錄不顯示;`ref` 變更(導讀重新產生)後舊紀錄失效;不阻擋重新走讀或重新作答 → [spec](../../openspec/specs/walk-player/spec.md)
- 列表上每筆作答紀錄可透過 `⋮`「更多動作」選單清除,選單內「清除 Quiz 紀錄」文字明確、兩段式確認(點兩下才真的刪)避免誤觸,同時只有一份導讀的選單能展開 → [spec](../../openspec/specs/walk-player/spec.md)
- 走讀畫面可隨時透過「返回列表」按鈕或 Esc 直接回到導讀選擇畫面,不需先走完全部步驟,也不會留下作答紀錄 → [spec](../../openspec/specs/walk-player/spec.md)
- 走讀畫面提供「回到本步專案位置」動作(按鈕與 Home 鍵),把編輯器帶回目前步驟對應的程式碼位置,規則與自動跳轉一致(位移跟新行號、失準只開檔不選取)→ [spec](../../openspec/specs/walk-player/spec.md)
- 面板因側邊面板隱藏/重建而暫離導讀畫面時,自動還原到離開前的畫面與位置(走讀 step、quiz 作答中的已選答案、quiz 結果頁),不會被誤帶回導讀列表;連帶保留捲動位置與已展開的術語註解 → [spec](../../openspec/specs/reading-progress/spec.md)
- 每份導讀各自留存讀者最後讀到的步驟,跨 VS Code 重啟仍在;導讀列表為有進度的項目顯示接續入口,觸發後直接停在留存的步驟(沿用既有錨驗證流程,超出範圍時夾到最後一步),不會自動搶走編輯器;`ref` 變更(導讀重新產生)後視同無進度;走完 quiz 後自動清除該份進度 → [spec](../../openspec/specs/reading-progress/spec.md)
- 產生器可為每個 step 與 `kind: 'snippet'` 項目存入錨(產出當下的程式碼原文);載入時逐一驗證錨與現行程式碼,判定為相符/位移/失準/未錨定四態之一 → [spec](../../openspec/specs/stale-step-detection/spec.md)
- 失準的 step/snippet 顯示產出當時的錨定原文(明確標示非現行版本),並提供「開啟現行檔案」動作(只開檔、不選取任何行),不中斷導覽與 Quiz 作答 → [spec](../../openspec/specs/stale-step-detection/spec.md)
- 介面語言跟隨編輯器顯示語言(JetBrains 版為 IDE 介面語言,變更後需重啟 IDE):中文(任何地區變體)用繁體中文,其餘一律英文;切換語言後重新載入視窗即生效,不需重裝或清設定 → [spec](../../openspec/specs/interface-localization/spec.md)
- 播放器自身文案(標題、操作名稱、步驟計數、狀態提示、作答時間的相對顯示)隨介面語言呈現,導讀內容維持作者原文不翻譯 → [spec](../../openspec/specs/interface-localization/spec.md)
- 指令名稱與擴充套件描述(擴充套件檢視、Marketplace 頁面)雙語提供,顯示名稱固定為 `CodeWalk` → [spec](../../openspec/specs/interface-localization/spec.md)
- `.codewalk.json` 格式驗證錯誤固定英文,不隨介面語言變動(格式合約的診斷輸出,常被貼進 issue 或 log)→ [spec](../../openspec/specs/interface-localization/spec.md)
- 導讀含任一失準步驟時面板顯示重生提示;`.codewalk.json` 提供 `regenerateHint` 時額外顯示「複製重生指令」動作,一鍵複製到剪貼簿(extension 本身不執行任何產生行為)→ [spec](../../openspec/specs/stale-step-detection/spec.md)

## 主要流程

開啟面板 → 選擇 `.codewalk.json` → 逐步瀏覽(每步自動跳轉高亮程式碼,可隨時返回列表)→ 走到最後一步 → 進入 Quiz 自測 → 顯示分數與(未達門檻時的)重走建議 → 可重新挑戰 Quiz / 重新走一次 / 回到導讀列表。

## 資料實體

- `.codewalk.json`(本模組擁有,格式單點定義於 `shared/schema.ts`):對外開放格式,欄位改名/刪除視同破壞性變更
- postMessage 協定(本模組擁有,單點定義於 `shared/protocol.ts`):extension host ⇄ webview 的訊息合約

## E2E 覆蓋

無自動化 E2E——VS Code extension 的 host↔webview↔vscode API 整合行為改走 Extension Development Host 手動驗證 checklist(見 `openspec/changes/archive/2026-08-01-walk-player/tasks.md` 第 10、11 節,`items` 相關 checklist 見 `openspec/changes/archive/2026-08-01-add-step-items/tasks.md`,`diff` 相關 checklist 見 `openspec/changes/archive/2026-08-01-add-diff-item/tasks.md` 第 6、7 節,語法高亮換 Shiki 與跟隨編輯器主題相關 checklist 見 `openspec/changes/archive/2026-08-03-switch-to-shiki-highlighter/tasks.md`,失準偵測相關 checklist 見 `openspec/changes/archive/2026-08-05-add-stale-step-detection/tasks.md` 第 9 節,markdown 渲染相關 checklist 見 `openspec/changes/archive/2026-08-06-add-markdown-rendering/tasks.md` 第 6、7 節,閱讀進度還原/接續相關 checklist 見 `openspec/changes/archive/2026-08-06-resume-walk-progress/tasks.md` 第 8 節,介面雙語相關 checklist 見 `openspec/changes/archive/2026-08-08-add-interface-localization/tasks.md`,導讀樹狀列表與鍵盤操作相關 checklist 見 `openspec/changes/archive/2026-12-27-expand-walk-discovery/tasks.md` 6.3);純邏輯(schema 驗證、協定序列化、quiz 計分、ref 比對、錨驗證與失準判定、snippet 讀檔、Shiki 語言註冊、主題檔 JSONC 解析與 `include` 繼承、diff 逐行分類與雙欄行號計算、markdown 子集解析與降級規則、閱讀進度儲存與 ref 比對、面板重建回灌訊息的建構、作答時間雙語相對顯示、導讀尋找規則、建樹、列表方向鍵規則)由 Vitest 單元測試覆蓋。

## 已知限制與技術債

- Quiz 選擇題與結果頁尚未做視覺美化(目前是 vanilla TS 的陽春樣式),使用者已確認排入下一步待辦(2026-08-01)
- schema 的 `startLine`/`endLine` 目前僅支援單行高亮(`startLine === endLine`),多行反白渲染邏輯尚未實作,欄位形狀已預留(2026-07-31)
- 沒有 `@vscode/test-electron` 整合測試,MVP 階段刻意選擇手動驗證 checklist(design.md 決策 4),回頭條件:出現第二個貢獻者或手動測試單輪超過 ~15 分鐘
- 作答紀錄與閱讀進度都存於 VS Code workspace 狀態,換機器、重裝 VS Code 或清除 extension 狀態即歸零,且無法手動編輯;導讀 `ref` 變更後舊紀錄/舊進度不再顯示,但不做垃圾回收(殘留量級是每份導讀一筆、幾十 bytes,不值得處理;`.codewalk.json` 被刪除後兩者殘留條目的清理留待日後與此問題一併處理,見 2026-08-06 resume-walk-progress design.md Open Questions)
- 產生器(`.claude/skills/explain-change/` 或其他來源)未寫入 `anchor` 時,失準偵測形同未啟用,全部判為未錨定、行為與加入前完全相同;短或高度重複的錨(如只錨一行 `}`)容易被判為失準(ambiguous),是刻意保守的設計取捨(2026-08-05)
- 步驟的檔案路徑一律相對於 workspace 根目錄:只開子專案時寫的導讀,改從 monorepo 根目錄開啟會列得出來,但步驟無法跳轉(2026-12-27)
- 導讀不快取也不監看檔案,每次進入列表都重新尋找;排除清單固定,不可設定,也不讀 `.gitignore`(2026-12-27)
- 資料夾的收合狀態只存在 webview 記憶體,面板重建後回到全部展開(2026-12-27)
- 只處理第一個 workspace 資料夾,不支援 multi-root(2026-12-27 記錄,既有限制)

## 變更歷史

- 2026-08-01 `walk-player` 新增 walk-player capability:VS Code extension MVP 播放器(步驟導覽、檔案跳轉、術語註解、Quiz 自測含可設定過關門檻、ref 漂移警告),含手動驗證階段追加的多項 bug 修復(quiz 結果頁/作答中無法離開、術語收合誤觸發、鍵盤快捷鍵失焦、檔案不存在錯誤未顯示)
- 2026-08-01 `add-step-items` 新增 `CodewalkStep.items`:tip/pitfall/todo/reference/snippet 五種說明元件(discriminated union,依陣列順序交錯顯示),snippet 支援語法高亮預覽(highlight.js 官方色票,`codewalk.snippetTheme` 設定可選 10 種主題)與點擊跳轉編輯器
- 2026-08-01 `quiz-option-explanations` 新增 `CodewalkQuizQuestion.optionExplanations`(選填字串陣列,索引對齊 `options`,長度不符即載入失敗):結果頁列出每個選項為什麼對/錯,答對與答錯的題目都會顯示,省略欄位時行為完全不變
- 2026-08-01 `add-diff-item` 新增 `CodewalkItem` 第 6 種 kind `diff`:呈現既有檔案內一段程式碼的改動前後差異,逐行以背景色、`+`/`-` 標記字元、舊版/新版雙欄行號呈現新增/刪除/context 並套用語法高亮,點擊沿用既有跳轉機制;`diffText` 只存 hunk 本體,validator 要求至少一行加減行且 `oldStartLine` 為正整數;不新增 postMessage 協定訊息
- 2026-08-03 `quiz-attempt-record` 新增 quiz 作答紀錄:送出後留存該導讀最後一次的時間與結果(存於 workspace 狀態,不寫入 `.codewalk.json`),導讀列表顯示過關圖示、分數、相對時間(無紀錄不顯示),`ref` 變更後舊紀錄自動失效;每筆紀錄可透過 `⋮`「更多動作」選單清除,選單內兩段式確認;不阻擋既有重走/重測流程。手動驗證階段一併補上走讀畫面的「返回列表」按鈕與 Esc 快捷鍵(既有 MVP 缺口),並歷經多輪修正列表項目 hover 對比度問題
- 2026-08-03 `switch-to-shiki-highlighter` 新增 `syntax-highlighting` capability,語法高亮引擎由 highlight.js 換成 Shiki(與 VS Code 編輯器同源的 TextMate grammar):snippet/diff 配色改讀讀者當前 VS Code 主題的 tokenColors,無法解析時降級為內建 dark-plus/light-plus,讀者切換主題時即時重繪、不需重開面板;**BREAKING**:移除 `codewalk.snippetTheme` 設定(MVP 未發佈無實際使用者)。不追求與編輯器 100% 一致——semantic tokens(語言伺服器提供的細分色)落在 TextMate 方案能力範圍外,已實測確認換 grammar 來源也無法解決,判定為長期限制
- 2026-08-05 `add-stale-step-detection` 新增 `stale-step-detection` capability:以產出當下存下的程式碼原文(錨)在載入時逐 step 驗證是否與現行程式碼相符(相符/位移/失準/未錨定四態);位移(內容逐字相同但位置改變)時自動跟隨新行號,不顯示任何提示;失準時顯示產出當時的原文並標示非現行版本,提供「開啟現行檔案」動作(只開檔不選取),不中斷導覽與 Quiz 作答。導讀含任一失準步驟時面板顯示重生提示,`.codewalk.json` 提供 `regenerateHint` 時額外顯示「複製重生指令」動作(extension 本身不執行任何產生行為)。同時修改既有 `ref` 漂移偵測、檔案行號跳轉、程式碼片段引用三條 requirement 以支援位移跟隨與失準呈現——導讀含錨時整份 `refDrifted` 警告降為退路,僅在完全無錨時顯示;無錨導讀(含既有 5 份)行為完全不變。產生器(`.claude/skills/explain-change/`)同批更新為輸出含 `anchor`/`regenerateHint` 的 CodeWalk 格式
- 2026-08-06 `add-markdown-rendering` 新增 `markdown-rendering` capability:敘述欄位支援封閉子集 markdown 語法(行內程式碼、粗體、連結、無序/有序清單含巢狀、二級小標 `##`),依長文欄位(`narration`、`term.explanation`、`tip.text`、`todo.text`、`pitfall.misconception`/`.reality`、`quiz.optionExplanations[]`)/短欄位(`quiz.question`、`quiz.options[]`、`item.label`、`term.term`、`walk.title`、`step.title`)分級,短欄位只吃行內語法;不支援或格式錯誤的語法一律原樣顯示為純文字,不中止導讀可播放性。內嵌連結沿用既有 `openReference` 外部連結路徑(限 http/https,渲染為按鈕而非 `<a href>`),非法網址原樣顯示不可點擊;單一換行維持斷行語意。解析只用 marked 的 Lexer 取 token、手動建 DOM,維持全檔零 `innerHTML` 的既有紀律。非 BREAKING,既有 6 份導讀檔零遷移成本;`.codewalk/2026-08-03-codebase-tour.codewalk.json` 同批重生 10 個 step 作為 dogfooding 驗收
- 2026-08-06 `resume-walk-progress` 新增 `reading-progress` capability,解決「切走側邊面板再回來被彈回導讀列表」的痛點:webview 因面板隱藏而重建時(`retainContextWhenHidden` 生效前的既有行為),同 session 內自動回灌並還原離開前的畫面(走讀 step、quiz 作答中答案、quiz 結果頁)與細節狀態(捲動位置、展開中的術語),不搶編輯器;每份導讀的閱讀進度另存 workspace 狀態,跨 VS Code 重啟仍在,導讀列表為有進度的項目顯示接續入口,`ref` 變更後視同無進度,走完 quiz 即清除。同批修改 `walk-player` 新增「回到本步專案位置」動作(按鈕 + Home 鍵,`R` 備用鍵——實測中文輸入法作用中時字母鍵快捷鍵會被攔截組字,故不用字母鍵當主鍵)。手動驗收過程中一併修掉三個既有/新增 bug:`walkLoaded` 訊息處理未使用 host 送出的 `stepIndex` 導致接續一律跳回第一步、導讀列表「更多動作」選單首次展開被下一列項目蓋住(既有 bug,無明確堆疊層級)、作答狀態徽章的自製 tooltip 置中對齊在面板右側會超出邊界
- 2026-08-08 `add-interface-localization` 新增 `interface-localization` capability:介面雙語(繁中/英文),依 `vscode.env.language` 判定,`zh-*` 用繁中、其餘一律英文;`shared/i18n.ts` 單一翻譯表由 host 與 webview 共用,不引入第三方套件,webview 由 `<html lang>` 取得 locale、不新增 postMessage 欄位;manifest 文案改走 nls(預設英文、繁中覆蓋);`shared/schema.ts` 的格式驗證錯誤改寫為固定英文。同批修改 `walk-player`「作答時間的相對顯示」為語言中立描述並補上英文介面行為。0.1.0 首發即雙語
- 2026-08-15 `add-ask-agent-from-panel` 修改 `walk-player`「步驟導覽」:快捷鍵僅在未按修飾鍵時生效,修正走讀畫面無法用鍵盤選字的既有問題(該 change 的主體「問 AI」入口見 [agent-bridge](./agent-bridge.md) 模組卡)
- 2026-12-16 `add-jetbrains-player-core` 修改 `walk-player`「視覺跟隨編輯器主題」、`syntax-highlighting` 兩條、`interface-localization` 三條、`markdown-rendering` 一條為平台中立措辭並補上 JetBrains 版 scenario;VS Code 版行為不變(JetBrains 版本身見 [jetbrains-plugin](./jetbrains-plugin.md) 模組卡)
- 2026-12-17 `reading-progress` 修改 `reading-progress` 兩條 requirement 為平台中立措辭,補上 JetBrains 版的頁面重新載入還原、關掉 IDE 後進度仍在、兩版進度各自留存三個 scenario;VS Code 版行為不變(JetBrains 版本身見 [jetbrains-plugin](./jetbrains-plugin.md) 模組卡)
- 2026-12-27 `expand-walk-discovery` 導讀的尋找範圍由根目錄 `.codewalk/` 第一層擴大到整個 workspace(含固定排除清單),列表改為可收合、可用鍵盤操作的資料夾樹;協定的 `WalkFileSummary` 新增 `relativePath`,樹由 webview 建立(`ui/walkTree.ts`);新增 `tests/conformance/walk-discovery/` 鎖住兩版的尋找結果。同批修正返回列表時閃過「找不到導讀檔案」、較慢的列表結果蓋掉導讀、單一檔案讀不到就整份列表失敗三個既有問題
