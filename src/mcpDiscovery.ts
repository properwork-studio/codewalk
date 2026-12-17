/*
 * MCP server 的探索檔路徑計算——每個 workspace 一份,依 workspace 路徑算 hash
 * 命名(design.md 決策 3)。純函式,實際的檔案讀寫與網路 health check 留給
 * `mcpServer.ts`。JetBrains 版(`McpDiscovery.kt`)用同一套規則,同一個 repo
 * 在兩個編輯器開啟時才會找到同一份探索檔(由 `tests/conformance/mcp-discovery/` 鎖住)。
 */

import { createHash } from 'node:crypto';
import { join } from 'node:path';

/** 探索檔記錄的內容。 */
export interface McpDiscoveryInfo {
  port: number;
  pid: number;
}

/**
 * 探索檔目前的內容是否仍是自己寫的那份。停止時只刪自己的:先關的視窗若無條件刪檔,
 * 會把後來接手的視窗(可能是 JetBrains IDE)寫的探索檔一起刪掉(design.md 決策 8)。
 *
 * @param current - 停止當下讀到的探索檔內容;檔案不存在或無法解析時為 `null`
 */
export function isOwnDiscovery(current: McpDiscoveryInfo | null, own: McpDiscoveryInfo): boolean {
  return current !== null && current.port === own.port && current.pid === own.pid;
}

/**
 * 把 workspace 根目錄轉成 hash 前的正規形式,以 VS Code `fsPath` 的格式為準:
 * 去掉結尾分隔符(根目錄除外);Windows 上一律用 `\`、磁碟代號小寫。
 * 不解析 symlink——用哪個路徑開專案就 hash 哪個路徑。
 *
 * @param platform - 依執行平台判斷而非路徑長相,傳入參數讓測試能在 macOS 跑 Windows 的 case
 */
export function normalizeWorkspaceRoot(root: string, platform: string): string {
  if (platform === 'win32') {
    let path = root.replace(/\//g, '\\').replace(/^([A-Za-z]):/, (_, d: string) => `${d.toLowerCase()}:`);
    while (path.endsWith('\\') && !/^[a-z]:\\$/.test(path) && path !== '\\') {
      path = path.slice(0, -1);
    }
    return path;
  }
  let path = root;
  while (path.length > 1 && path.endsWith('/')) {
    path = path.slice(0, -1);
  }
  return path;
}

/** 探索檔的檔名(`<hash>.json`),不含目錄;兩個 host 的一致性 fixture 比對這一層。 */
export function computeDiscoveryFileName(workspaceRoot: string, platform: string): string {
  const hash = createHash('sha256')
    .update(normalizeWorkspaceRoot(workspaceRoot, platform))
    .digest('hex')
    .slice(0, 16);
  return `${hash}.json`;
}

/**
 * 算出某個 workspace 對應的探索檔絕對路徑。同一個 workspace 一律得到
 * 同一個路徑,不同 workspace 天生不會撞到同一份檔案。
 *
 * @param tmpDir - `os.tmpdir()` 的回傳值,呼叫端傳入以便測試不依賴實際檔案系統
 * @param platform - `process.platform`,決定路徑正規化規則
 */
export function computeDiscoveryFilePath(tmpDir: string, workspaceRoot: string, platform: string): string {
  return join(tmpDir, 'codewalk-mcp', computeDiscoveryFileName(workspaceRoot, platform));
}
