/*
 * `vscode://{publisher}.{name}/open?walk=<workspace 相對路徑>&step=<0-based 索引,選填>`
 * 的解析——agent 產完導讀後可以直接開面板並跳到指定步驟(design.md 決策 7)。
 * 路徑與 workspace 邊界的檢查全部交給 `WalkPlayerViewProvider.openWalkFromUri()`,
 * 這裡只做 URI 本身的語法解析,刻意不碰 `vscode` API 好讓解析邏輯可以獨立測試。
 */

import type { WalkPlayerViewProvider } from './viewProvider';

/** `vscode.Uri` 中這支函式實際用到的部分——用結構型別而非 import `vscode`,讓解析邏輯不依賴 vscode 模組。 */
export interface OpenUriLike {
  path: string;
  query: string;
}

/**
 * 解析出的 `open` 請求;`uri.path` 不是 `/open` 或缺少 `walk` 參數時為 `null`。
 * 其他參數(例如 JetBrains 版用來指定專案的 `project`)一律忽略。規則與 JetBrains 版
 * `OpenUri.kt` 相同,由 `tests/conformance/open-uri/` 鎖住。
 */
export function parseOpenUri(uri: OpenUriLike): { walk: string; stepIndex?: number } | null {
  if (uri.path !== '/open') return null;
  const params = new URLSearchParams(uri.query);
  const walk = params.get('walk');
  if (!walk) return null;
  const stepParam = params.get('step');
  // 只認十進位數字:`Number()` 會把空字串、`1e1`、`0x10` 也當成整數,JetBrains 版不必模仿這些 JS 特例
  if (stepParam === null || !/^\d+$/.test(stepParam)) return { walk };
  return { walk, stepIndex: Number(stepParam) };
}

/** 註冊給 `vscode.window.registerUriHandler` 的 handler 物件。 */
export function createUriHandler(provider: WalkPlayerViewProvider): { handleUri(uri: OpenUriLike): void } {
  return {
    handleUri(uri: OpenUriLike): void {
      const parsed = parseOpenUri(uri);
      if (!parsed) return;
      void provider.openWalkFromUri(parsed.walk, parsed.stepIndex);
    },
  };
}
