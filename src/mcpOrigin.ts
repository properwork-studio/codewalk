/*
 * MCP server 的 Origin 檢查。純函式,由 `mcpServer.ts` 在交給 transport 前呼叫;
 * JetBrains 版同一套規則在 `McpProtocol.kt` 的 `isAllowedOrigin`
 * (jetbrains-agent-bridge design.md 決策 5)。
 */

const LOOPBACK_HOSTS = new Set(['localhost', '127.0.0.1', '[::1]']);

/**
 * 請求的 `Origin` 是否可接受:沒帶(agent、curl 等非瀏覽器 client)或來自本機才放行。
 * 擋的是 DNS rebinding——惡意網頁把自己的網域解析到 127.0.0.1 後,瀏覽器會帶上它自己的 Origin。
 */
export function isAllowedOrigin(origin: string | undefined): boolean {
  if (origin === undefined) return true;
  try {
    return LOOPBACK_HOSTS.has(new URL(origin).hostname.toLowerCase());
  } catch {
    return false;
  }
}
