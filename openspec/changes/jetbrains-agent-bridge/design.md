# Design

## Context

動機見 proposal.md。這裡只列影響做法的現況:

- **VS Code 版的 agent-bridge**(`2026-08-17-add-mcp-bridge` design.md):
  - 傳輸用官方 TS SDK 的 Streamable HTTP,`listen(0, '127.0.0.1')`。除了 `GET /health`,其他路徑都交給 transport。
  - 探索檔寫在 `{tmpdir}/codewalk-mcp/{sha256(workspaceRoot)[0:16]}.json`,內容是 `{port, pid}`。
  - 啟動前用 300ms 的 health check 判斷要讓位還是接手。
  - 有三個工具:`codewalk_current_step`、`codewalk_list_walks`,以及 walk-selfcheck 加的 `codewalk_check_walk`。回傳內容是 `JSON.stringify` 後放進 `content[0].text`,形狀由 `currentStepSnapshot.ts`、`agentWalkList.ts` 這兩個純函式決定。
  - URI 用 `parseOpenUri()` 解析成 `openWalkFromUri()`。面板還沒建立時,用 `pendingOpenRequest` 等 `webviewReady` 再處理。
- **VS Code 的 `workspaceRoot`** 取自 `workspaceFolders[0].uri.fsPath`,有兩個特性:
  - 不會有結尾分隔符。
  - Windows 上是反斜線,而且磁碟代號是**小寫**(`c:\repo`)。
- **JetBrains 版**:
  - `WalkPlayerController` 是 project service。所有 webview 訊息和 IDE 動作都丟進同一個 `inbox`,由單一 coroutine 依序處理(① design 決策 2)。
  - `ready` 旗標擋住 `webviewReady` 之前的訊息。
  - `project.basePath` 一律用正斜線,磁碟代號是**大寫**(`C:/repo`)。
  - 已經移植了 `resolveInWorkspace`、`toWorkspaceRelativePath`、自檢核心 `checkWalk`、`findCodewalkFiles`。
- **限制**:
  - plugin 只依賴 `com.intellij.modules.platform`,支援 2024.2 以上。
  - 不要把 kotlinx-coroutines 或 ktor 打包進 plugin,IDE 自帶的版本會衝突。
  - `ui/` 與協定都不能動。

## Goals / Non-Goals

**Goals:**

- agent 用和 VS Code 版相同的探索方式與工具名稱，就能查詢 JetBrains 版，兩邊回傳的 JSON 形狀逐字相同，由一致性 fixture 鎖住。
- URI 入口的最終形狀在第一個 task 用 spike 決定。後續的 task 不受 spike 結果影響，因為解析、路由、開啟三層都和入口的形狀無關。
- 兩個 host 對「同一個 workspace」的判定一致，也就是會算出同一份探索檔。

**Non-Goals:**

- 不做 MCP 的 session 管理與 SSE 串流。工具都是同步唯讀，不需要伺服器主動推播。
- 不追求完整實作 MCP 協定。只實作 agent 查詢這三個工具會用到的方法，其他方法一律回 JSON-RPC 的 method not found。
- 不處理「多個 JetBrains IDE 行程同時執行」時 URI 該送到哪一個行程，列為已知限制，見 Risks。

## Decisions

### 決策 1:URI 入口兩案並列，第一個 task 用 spike 選定

spec 要求入口可以用一行終端機指令觸發，而且不能要求讀者安裝 Toolbox。兩個候選：

| | A:`JBProtocolCommand` | B:IDE 內建 web server 的 `RestService` |
|---|---|---|
| 指令 | `open "jetbrains://idea/codewalk/open?walk=…"`(Linux 用 `xdg-open`,Windows 用 `start`) | `curl "http://127.0.0.1:63342/api/codewalk/open?walk=…"` |
| 優點 | 形狀和 `vscode://` 對稱，不用知道 port | 不依賴作業系統的 URL scheme 註冊 |
| 疑慮 | 沒裝 Toolbox 時，作業系統是否把 `jetbrains://` 交給 IDE | port 不固定，被佔用時會往上遞增;要確認 `RestService` 對沒有 Origin 的本機請求不會跳出信任確認 |

**spike 判定標準**:在 macOS 上，用 JetBrains 官網的 dmg 安裝 IntelliJ IDEA,不裝 Toolbox、IDE 正在執行，在終端機用 `open` 觸發 A。能送到 plugin 就選 A,否則選 B。B 也要實測兩件事：用 `curl` 不帶 Origin 呼叫時不會跳確認;對 IDE 沒開的 `project` 會走到 plugin 的錯誤路徑。Linux 與 Windows 不在 spike 範圍，結果寫進已知限制。

兩案都只是很薄的一層進入點：把參數交給決策 2 的解析，再交給決策 3 的路由，最後丟進決策 4 的開啟流程。所以 spike 的結果只影響一個檔案和 `plugin.xml` 的一行。

**spike 結果(2026-12-17,macOS、IntelliJ IDEA 2025.3、build 0.1.0 加暫時進入點)**:

- **靜態檢查**:`lsregister -dump` 顯示 `jetbrains:` 只由 Toolbox 註冊(「JetBrains Toolbox URL Handler」)。IDE 的 `Info.plist` 只宣告 `idea:`。IDE 內部只有 `JBProtocolHandler`(scheme `jetbrains`)會分派 `JBProtocolCommand`。所以**原 A 案 `open "jetbrains://…"` 在沒裝 Toolbox 時，作業系統找不到處理程式**,不符合 spec。
- **A′ `open -a "IntelliJ IDEA" "jetbrains://idea/codewalk/open?walk=x&step=2"`**:直接指定 app,不經過 Toolbox。log 收到 `target=open params={walk=x, step=2}`,沒有確認對話框。限制：只適用 macOS,而且要知道 app 名稱。
- **B `curl -i "http://127.0.0.1:63342/api/codewalk/open?walk=x&step=2"`**:回 `200`,log 收到 `origin=null params={walk=[x], step=[2]}`,沒有信任確認對話框。
- **選定：兩個都做**。B(`RestService`,service 名稱 `codewalk`)是主要入口，文件優先列出，因為它跨平台，也不需要知道 app 名稱。另外註冊 `JBProtocolCommand("codewalk")`,有 Toolbox 的使用者可以用 `jetbrains://`,macOS 也可以用 A′。兩個進入點都只把參數轉成 `{path, query}`,交給同一條解析、路由、開啟流程。B 的回應:
  - 成功時 `200`。
  - 解析失敗時 `400`,回應內容是錯誤訊息，讓 agent 在終端機看得到。
  - 路由錯誤照常跳 IDE 通知，同時回 `404`。
- **B 沒有自動把 IDE 帶到前景**:由開啟流程聚焦目標專案的 frame,沿用 `RestService.activateLastFocusedFrame` 的做法改成聚焦目標專案。
- **已知限制**:多個 JetBrains IDE 行程同時執行時，內建 server 的 port 會從 63342 往上遞增，見 Risks。

**不採用的方案**:

- 把 `/open` 掛在自己的 MCP HTTP server 上。路由問題會因為探索檔而自動解決，但有三個缺點：
  - 一行指令得先算 sha256,才能找到探索檔。
  - 同一個 repo 由 VS Code 提供服務時,`/open` 會打到 VS Code。
  - 等於讓 MCP 那條通道多了一個寫入入口，違背 agent-bridge「查詢介面唯讀」的定位。

### 決策 2:URI 參數的解析移植成純函式，納入 fixture

`OpenUri.kt` 移植 `parseOpenUri`:

- path 必須是 `/open`,`walk` 不能是空的。
- `step` 必須是非負整數，否則忽略。
- 另外讀出選填的 `project`。

VS Code 版 `parseOpenUri` 的回傳型別不加 `project`,保持現狀。spec 要求「不使用的參數忽略」,`URLSearchParams` 本來就會這樣處理，只要補一個測試鎖住。

fixture 放在 `tests/conformance/open-uri/<case>/{input.json, expected.json}`:

- input 是 `{path, query}`。
- expected 是 `{walk, stepIndex?}` 或 `null`,只比對兩邊共有的欄位。
- 另外加一組 `workspace-path/` fixture,專門鎖「`walk` 逸出 workspace」的判定。`resolveInWorkspace` 雖然已經移植，但目前沒有獨立的 fixture。

### 決策 3:專案路由是 Kotlin 專屬的純函式

```
selectTargetProject(
  projectParam: String?,
  candidates: List<{ root, walkExists, lastFocusedAt }>
) → Target(root) | NotOpen | WalkNotFound
```

- 有 `projectParam`:正規化後(決策 6)和各 candidate 的 root 比對。
  - 比對到 → 用該專案;比對不到 → `NotOpen`。
  - 比對到的專案裡沒有這份 walk 時，照樣交給該專案開啟，由既有的「找不到檔案」錯誤處理。
- 沒有 `projectParam`:
  - 只取 `walkExists` 的 candidate。
  - 0 個 → `WalkNotFound`;1 個 → 用它;多個 → 取 `lastFocusedAt` 最大的。

**`lastFocusedAt` 的來源**:新增 app service `ProjectFocusHistory`,用 `ApplicationActivationListener` 加上各專案 frame 的 `WindowFocusListener`,記錄每個專案視窗最後一次取得焦點的時間。為什麼不直接用 `IdeFocusManager.lastFocusedFrame`?它只知道最後一個視窗。spec 的情境是「多個都符合時選最近的」,而最近聚焦的專案可能剛好沒有這份 walk,這時需要完整的先後順序。

這段只在 JetBrains 有，用 Kotlin 單元測試，不做 fixture。錯誤情況用 IDE 通知顯示，文案走 `HostText`,新增兩個 key:`uri.projectNotOpen`、`uri.walkNotFound`。

### 決策 4:開啟流程走 controller 的 inbox,面板沒建立時先暫存

`WalkPlayerController` 新增一個公開方法 `openFromUri(absPath, stepIndex)`,把 `OpenFromUri` 訊息丟進 `inbox`,和 IDE 動作同一個模式。處理這個訊息時：

1. 用 `ToolWindowManager` 打開 `CodeWalk` 工具視窗，第一次打開時會建立 JCEF。
2. 依 `ready` 決定:
   - 已經 ready → 直接 `loadWalk(path, resume = false)`,再 `setStep(stepIndex)`。
   - 還沒 ready → 存進 `pendingOpen`。等 `WebviewReady` 分支在送完 `sendFileList()` 後取出，用來取代 `sendRestoreIfActive()`。

這一步滿足 spec「取代而非疊加接續上次進度」。`resume = false` 的作用是開啟後會跳轉編輯器，和讀者從列表選導讀時一樣。

`walk` 逸出、或沒有 `basePath` 時，在路由層就擋下來改成通知，不會進 inbox。這和 VS Code 的 `pendingOpenError` 不同：那邊要把錯誤顯示在 webview 裡，是因為 VS Code 沒有適合的通知位置。JetBrains 這邊兩種錯誤都在面板開啟之前就判定了，用 IDE 通知更直接,spec 只要求「明確的錯誤提示」。

### 決策 5:MCP server 手寫最小 JSON-RPC,用 JDK `HttpServer`

`McpServer.kt` 是 project service,在 `ProjectActivity` 啟動，專案關閉時 dispose。

- **監聽**:`HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0))`。executor 用單執行緒，請求量極小。
- **路由**:
  - `GET /health` → 200 `ok`。
  - `POST` 任何其他路徑 → 解析 JSON-RPC,沿用 VS Code「除了 /health 都交給 transport」的寬鬆做法，agent 設定的路徑可以照抄。
  - 其他方法 → 405。
- **支援的 JSON-RPC 方法**:
  - `initialize`:回 `protocolVersion`(client 要求的版本如果在支援清單裡就照回，否則回清單裡最新的一版)、`capabilities: {tools: {}}`、`serverInfo: {name: "codewalk-reader", version}`。
  - `notifications/*`:回 202,沒有 body。
  - `tools/list`:回三個工具的定義，`name`、`description`、`inputSchema` 逐字對齊 VS Code 版。
  - `tools/call`:依工具名稱分派。
  - `ping`:回 `{}`。
- **回應格式**:一律是 `Content-Type: application/json` 的單一回應，不開 SSE,也不發 `Mcp-Session-Id`(stateless)。Streamable HTTP 規格允許伺服器這樣做，官方 client 都能接受。
- **安全**:請求如果帶著非 localhost 的 `Origin` 標頭，回 403,防止 DNS rebinding 讓網頁讀到本機狀態。VS Code 版目前沒有這層，在同一個 change 裡用 SDK 的 `allowedOrigins`(或在 `createServer` 前面先檢查)補上，兩邊的行為保持一致。

**不採用的方案**:

- 官方 Kotlin MCP SDK:會帶入 ktor 和 coroutines,和 IDE 衝突,verifyPlugin 的風險高。
- 掛進 IDE 2025.2 起內建的 MCP server:不支援 2024.2。

### 決策 6:探索檔路徑的正規化，以 VS Code 現行格式為準

兩邊在 hash 之前，都先把 workspace 路徑轉成 VS Code `fsPath` 的格式:

1. 去掉結尾分隔符，根目錄除外。
2. Windows 上(依執行平台判斷，不看路徑長相):把 `/` 換成 `\`,磁碟代號轉小寫。

**不解析 symlink**:用哪個路徑開專案，就 hash 哪個路徑。這樣 VS Code 端只有第 1 步是新的，而 `fsPath` 本來就不會有結尾分隔符，所以對既有使用者是 no-op,不會讓已經設定好的 agent 失效。

兩邊各實作一個 `normalizeWorkspaceRoot(root, platform)`,把平台當參數傳進去，讓 fixture 在 macOS 的 CI 上也能跑 Windows 的 case。

fixture 放在 `tests/conformance/mcp-discovery/<case>/`:input 是 `{root, platform}`,expected 是 `{fileName}`,也就是 `<hash>.json`。tmpdir 不放進 fixture:Kotlin 用 `System.getProperty("java.io.tmpdir")`,Node 用 `os.tmpdir()`。兩者在 macOS 上是同一個 `$TMPDIR`,在 Windows 上都是 `%TEMP%`,這點列入手動驗證。

### 決策 7:工具的回傳形狀由純函式決定，納入 fixture

- `CurrentStepSnapshot.kt`、`AgentWalkList.kt` 分別移植對應的 TS 檔。
- `codewalk_check_walk` 直接重用已經移植的 `checkWalk`,外面包成 `[result]`,錯誤時回 `{toolError: true, message}`,和 TS 版一致。
- fixture 放在 `tests/conformance/agent-tools/<case>/`:
  - input 是 walk、stepIndex、AnchorStatus 和 walk 清單。
  - expected 是工具回傳的 JSON。
  - 比對的是解析後的 JSON 結構，不比對字串，避免欄位順序造成假失敗。

**執行緒**:`HttpServer` 的執行緒不能直接讀 controller 的可變狀態。做法是 controller 每次狀態改變後(載入、換步、回到列表),把 `CurrentStepSnapshot` 存進一個 `@Volatile` 欄位，工具 handler 只讀這個欄位。這樣做有兩個好處：滿足 spec「查詢不改變面板狀態」;查詢也不必排在 inbox 後面等。

### 決策 8:啟動、讓位與失敗隔離

`ProjectActivity` 在背景執行緒:

1. `basePath` 是 null → 直接 return。
2. 讀探索檔，對裡面記錄的 port 用 `java.net.http.HttpClient` 打 300ms 的 health check。
3. 對方活著 → 發一次 IDE 通知，文案是 `mcp.anotherWindowServing`,沿用 `shared/i18n.ts` 既有的 key,讓 `HostText` 補上對應的條目。然後 return。
4. 否則就啟動 server,寫入探索檔 `{port, pid: ProcessHandle.current().pid()}`。

整段包在 `runCatching` 裡，失敗只寫 `thisLogger().info`,不跳通知也不丟例外，滿足 spec「啟動失敗不影響 IDE 與面板」。

專案關閉時 dispose:先 `server.stop(0)`,再刪除探索檔。只刪自己寫的那份：刪除前讀檔確認 pid 和 port 都是自己的，避免把後來接手的 VS Code 寫的檔刪掉。這一點 VS Code 版也有同樣的漏洞，一併修正。

### 決策 9:文件的開啟指令在文件 task 決定

`docs/authoring-walks*.md` 要教 agent 依環境挑選開啟指令。這是文件寫法的問題，不影響 spec 和程式。等 spike 選定 URI 形狀後，在文件 task 一起寫。方向是兩種指令都列出來，並附上判斷依據，例如看哪個 IDE 正在執行。

## Risks / Trade-offs

- **[多個 JetBrains IDE 行程同時執行]**:URI 只會送到其中一個 IDE。走 A 時，取決於作業系統把 scheme 綁給哪個 IDE;走 B 時，取決於誰拿到 63342。如果收到的 IDE 沒開那個專案，讀者會看到「專案未開啟」或「找不到導讀」的通知，不會靜默失敗。→ 記為已知限制，寫進模組卡與 README。
- **[手寫 MCP 跟不上協定演進]**:MCP 新版如果要求 session 或其他握手,client 可能連不上。→ 用 `protocolVersion` 協商回報支援的版本;加一條整合測試，以真實的 JSON-RPC 往返覆蓋 `initialize`、`tools/list`、`tools/call`;手動驗證用 Claude Code 實際連一次。
- **[跨編輯器共用探索檔時，agent 看到的不是讀者正在用的那個編輯器]**:這是 grill-me 的定案,spec 已經寫明「後啟動的讓位並通知」。讀者想切換，關掉先開的那個再重開另一個即可。
- **[tmpdir 在兩個執行環境不同]**:JetBrains 以自帶的 JBR 啟動時,`java.io.tmpdir` 理論上可能和終端機的 `$TMPDIR` 不一樣。→ 手動驗證：在 macOS 上確認兩邊寫入同一個目錄。如果不一樣，改用環境變數 `TMPDIR`。
- **[VS Code 版行為小幅變動]**:三處都是安全面的收緊或 no-op,但仍會動到 VS Code 的程式。→ 都有單元測試，並照記憶裡的做法，裝 VSIX 手動驗證一次。三處是:
  - Origin 檢查。
  - 刪探索檔前先比對 pid。
  - 路徑正規化的第 1 步。

## Migration Plan

- 只有新增功能，沒有資料遷移。探索檔格式不變。VS Code 端的路徑正規化對既有路徑是 no-op。
- rollback:JetBrains 版退回上一個 zip;VS Code 版的三處收緊各自獨立，可以個別 revert。

## Open Questions

(無。URI 形狀由 tasks 第一項的 spike 決定，判定標準見決策 1;文件寫法見決策 9。)
