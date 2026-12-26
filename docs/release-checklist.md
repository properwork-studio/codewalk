# 發布檢查清單

> **最新發布(2026-12-27)。** v0.5.0 上線於 VS Code Marketplace 與 Open VSX(首次發布 2026-08-09,v0.1.1);JetBrains 版 0.2.0 已上傳 Marketplace、等待審核(目前公開的是 0.1.1),zip 掛在 GitHub Release;`codewalk-check` CLI 首次發佈到 npm(目前 0.1.1)。
> 決策背景見 `openspec/decisions.md` 的「發佈已定案」。

## 上線狀態

| 平台 | 版本 | 位址 |
|---|---|---|
| VS Code Marketplace | 0.5.0 | [properworkstudio.codewalk-reader](https://marketplace.visualstudio.com/items?itemName=properworkstudio.codewalk-reader) |
| Open VSX(Cursor) | 0.5.0 | [properworkstudio/codewalk-reader](https://open-vsx.org/extension/properworkstudio/codewalk-reader) |
| GitHub | tag `v0.5.0` | [properwork-studio/codewalk](https://github.com/properwork-studio/codewalk) |
| JetBrains Marketplace | 0.2.0 審核中(2026-12-27 上傳);目前公開 0.1.1(2026-12-22 上傳;0.1.0 於 2026-12-17 首次上傳,在 2026.3 以後工具視窗空白);顯示名稱「CodeWalk Reader」 | [37440-codewalk-reader](https://plugins.jetbrains.com/plugin/37440-codewalk-reader),plugin ID `com.properworkstudio.codewalk`(見下方「JetBrains 版」) |
| GitHub Release(JetBrains zip) | `jetbrains-v0.2.0` | [codewalk-0.2.0.zip](https://github.com/properwork-studio/codewalk/releases/tag/jetbrains-v0.2.0) |
| npm(`codewalk-check` CLI) | 0.1.1(2026-12-17;0.1.0 同日首次發佈) | [@properworkstudio/codewalk-check](https://www.npmjs.com/package/@properworkstudio/codewalk-check)(`npx @properworkstudio/codewalk-check <導讀>`) |

安裝:`code --install-extension properworkstudio.codewalk-reader`

**識別碼 `properworkstudio.codewalk-reader` 永久不可改。**

## 第三條管道:`codewalk-check` CLI(npm)

`add-walk-selfcheck` 引入的自檢 CLI 是**獨立套件、獨立版本號**,不跟 extension 綁在一起發布——見 `openspec/changes/add-walk-selfcheck/design.md` 決策 2。

**版號連動規則(唯一需要記住的事)**:

- extension 改 UI 文案、修 bug、加播放器功能 → **不必**動 CLI 版本
- `.codewalk.json` 格式合約變動(`shared/schema.ts` 欄位改名/刪除/新增必填)→ CLI 與 extension **都要**跟著 bump,因為 CLI 依賴同一份 `validateCodewalk`

**首次發佈(2026-12-17 已完成)**:npm organization `properworkstudio` 已建立(npm 帳號是 `properwork-studio`,有連字號,與 scope 名稱不同);`cli/package.json` 的 `publishConfig.access: "public"` 讓 scoped 套件公開。

**發佈會先進暫存區(staged publishing)**:`npm publish` 後新版本不會立刻上線,首次發佈時 registry 會先掛一個 `0.0.0-stage` 佔位版本。0.1.0 是過了幾分鐘(npm 跑完驗證與惡意程式掃描)後自動成為 `latest`,沒有手動核准。若久久沒上線,用 npm CLI 11.15+ 查暫存狀態:`npx npm@11 stage list`,必要時 `npx npm@11 stage approve <stage-id>`(需 2FA)。本機內建的 npm 10 沒有 `stage` 指令。帳號開了 2FA,`npm publish` 要帶 `--otp=<驗證碼>`。

**之後每次發佈 CLI 新版**:

```bash
# 1. 改 cli/package.json 的 version(獨立於根 package.json 的版本號)
# 2. 從 repo root 建置(esbuild 第三條 entry 產出 cli/dist/index.js)
pnpm build
# 3. 端到端跑一次確認可執行
node cli/dist/index.js .codewalk/*.codewalk.json
# 4. 發佈(進暫存區)
cd cli && npm publish --otp=<驗證碼>
# 5. 等暫存區放行(見上方說明),確認已上線
npm view @properworkstudio/codewalk-check version
```

## 第四條管道:JetBrains 版(zip + Marketplace)

`jetbrains/` 的 plugin **版本號獨立**(`jetbrains/gradle.properties` 的 `pluginVersion`),不跟 VS Code 版綁在一起。發佈路徑已定案:先發 zip,同時送 Marketplace 審核,通過後改由 Marketplace 發佈(`openspec/decisions.md`「JetBrains 版」)。

**plugin ID `com.properworkstudio.codewalk` 永久不可改**——從磁碟安裝 zip 的使用者靠它接上 Marketplace 的更新。

**版號連動規則**:

- 只改 `jetbrains/` 的 Kotlin → 只升 `pluginVersion`
- 改了 `ui/`(webview 兩版共用)→ 兩邊各自升版、各自發佈,不然其中一邊的使用者拿不到
- `.codewalk.json` 格式合約變動 → extension、CLI、JetBrains 版都要升

**首次發佈前置作業(HITL,只需做一次)**:

1. 到 [JetBrains Marketplace](https://plugins.jetbrains.com/) 用 JetBrains Account 登入,建立 vendor `Properwork Studio`(email 與 `plugin.xml` 的 `<vendor>` 一致)
2. 依下方「發布新版」的第 1–3 步產出 zip,在網頁 **Upload plugin** 手動上傳第一版(`publishPlugin` 只能更新既有 plugin,不能建立)
3. 同一份 zip 掛到 GitHub Release(tag `jetbrains-v0.1.0`),README 的「Install Plugin from Disk」指向它
4. 審核通過後:兩份 README 的 JetBrains 安裝段落改成 Marketplace 連結,上線狀態表補上網址

**Plugin 簽章**:Marketplace 會以 JetBrains 憑證替上架的 plugin 簽章,作者自簽是選用;目前不設 `signing`,有需要再補(憑證與密碼一律走環境變數)。

**發布新版時**:

```bash
# 1. 升 jetbrains/gradle.properties 的 pluginVersion;改寫 plugin.xml 的 <change-notes>,
#    CHANGELOG.md 的 JetBrains 段落改成新版號與日期
# 2. 驗證(test 含與 VS Code 版共用的一致性 fixture;verifyPlugin 對最低版本與最新正式版)
pnpm test && pnpm relocate-anchors
cd jetbrains && ./gradlew test verifyPlugin
# 3. 打包,產出 build/distributions/codewalk-<版本>.zip
./gradlew buildPlugin
# 4. 先 push(Marketplace 頁面的連結指向 GitHub)
git push
# 5. 發佈(首次之後)。token 在 Marketplace 的 My Tokens 產生,fish 用 read -sgx(輸入時不顯示),用完撤銷
read -sgx PUBLISH_TOKEN
./gradlew publishPlugin
git tag jetbrains-v<版本> && git push origin jetbrains-v<版本>
# 6. 同一份 zip 掛到 GitHub Release
gh release create jetbrains-v<版本> build/distributions/codewalk-<版本>.zip --verify-tag --title "JetBrains <版本>" --notes "<摘要>"
```

Marketplace 同樣不允許覆蓋同版本;每次上傳都要重新審核,通過前使用者看不到新版。

## 已完成

- `package.json` 上架欄位齊備:publisher `properworkstudio`、MIT、repository / bugs / homepage、categories、keywords、icon
- `LICENSE`(MIT)、`CHANGELOG.md`
- `resources/icon-128.png`(marketplace 圖示,128×128)
- README 改為使用者視角,含指令參考;拆為 `README.md`(英文為主,marketplace 預設顯示)與 `README.zh-TW.md`(繁中),開頭互相連結
- `vsce package` 零 warning、302 個測試通過
- 新增英文版自我指涉導讀 `.codewalk/2026-08-08-codebase-tour-en.codewalk.json`(`2026-08-07-codebase-tour.codewalk.json` 的完整翻譯,`file`/`startLine`/`endLine`/`anchor` 逐一對齊、`ref` 相同),供英文顯示語言下截圖用——此後兩份導讀需並行維護,`src`/`shared`/`ui` 有結構性改動時兩邊的錨點都要重新產生
- README 加 MIT License badge(靜態,讀 `LICENSE`,不依賴外部即時數據)。Marketplace 版本/安裝數/評分 badge 照下方「發布後可補」處理
- 英文版截圖 `docs/images/panel-walking-en.png`(commit `24bf00b`)
- 全專案 JSDoc 盤點補齊(commit `53af8de`),並新增 `pnpm relocate-anchors` 供日後維護時對齊自帶導讀的 anchor
- 贊助管道接上 Ko-fi:`package.json` 的 `sponsor.url`、`.github/FUNDING.yml`、兩份 README 的 Support 段落;`.vscodeignore` 補 `.github/**` 避免 FUNDING.yml 被打包進 VSIX。Ko-fi 頁面、PayPal 連結、玉山提領皆已確認
- `docs/authoring-walks.md` 與繁中版:交給 AI 產生導讀的 prompt,三種範圍(整個 codebase / git diff / 指定範圍),兩份 README 的 Quick Start 已接上入口
- 路徑逸出防護(commit `798a6de`):`file` 欄位擋下絕對路徑與 `..`,host 端解析後再圍堵一次;`capabilities.untrustedWorkspaces` 明確宣告
- GitHub repo 建立並 push、marketplace 與 Open VSX 發布、tag `v0.1.1`、截圖確認顯示正常
- 發布用的 Azure DevOps PAT 與 Open VSX token 皆已撤銷

## 發布新版時

```bash
# 1. 改版號與 CHANGELOG
# 2. 驗證
pnpm test && pnpm typecheck && pnpm format:check && pnpm relocate-anchors
# 3. 打包
pnpm package
# 4. 先 push 再發布——marketplace 的 README 圖片抓的是 GitHub 的 HEAD
git push
# 以下在 repo 根目錄執行(codewalk.vsix 在這裡,不在 jetbrains/)
read -sgx VSCE_PAT               # fish;輸入時不顯示。不要用 -p 傳,token 會留在畫面與 history
pnpm exec vsce publish --packagePath codewalk.vsix
read -sgx OVSX_PAT
npx ovsx publish codewalk.vsix
git tag v<版本> && git push origin v<版本>
# 5. 用完撤銷 token,清掉環境變數與 vsce 的明文儲存
set -e VSCE_PAT OVSX_PAT
rm -f ~/.vsce
```

Marketplace 不允許覆蓋同版本,發布後要修正任何東西都得升版號。頁面與版本
歷史有快取,剛發布時看到舊版屬正常,強制重新整理即可。

## 發布後可補

- README 加 marketplace badges(版本 / 安裝數 / 評分)——已經有數據,隨時可加

  ```markdown
  ![Version](https://img.shields.io/visual-studio-marketplace/v/properworkstudio.codewalk-reader)
  ![Installs](https://img.shields.io/visual-studio-marketplace/i/properworkstudio.codewalk-reader)
  ```

- 操作 GIF(README 目前只有靜態截圖)。錄製需要 `brew install gifski`;
  節奏建議人工掌握,機器模擬的鍵盤操作看起來像自動測試錄影
- ✅ Open VSX namespace 驗證:API 已回傳 `verified: true`(2026-12-27 確認)
