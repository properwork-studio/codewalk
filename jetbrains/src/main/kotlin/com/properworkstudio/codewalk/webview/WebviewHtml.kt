/**
 * 組出 JCEF 載入的 HTML,結構對應 VS Code 版 `viewProvider.ts` 的 `getHtml()`(design.md 決策 3)。
 *
 * 和 VS Code 版的差別只有兩處:資源 origin 換成 [RESOURCE_ORIGIN],以及 `<head>` 的第一個
 * script 是 `acquireVsCodeApi` 相容 shim——`ui/main.ts` 在模組頂層就呼叫它,shim 必須比
 * `webview.js` 先執行,否則面板整片空白。
 */
package com.properworkstudio.codewalk.webview

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.security.SecureRandom

/** webview 資源的虛擬 origin,由 [WebviewPanel] 的 request handler 對應到 jar 內的 `webview/`。 */
const val RESOURCE_ORIGIN = "http://codewalk.local"

/** 產生 CSP 用的 nonce(32 個十六進位字元,和 VS Code 版相同長度)。 */
fun newNonce(): String {
    val bytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
    return bytes.joinToString("") { "%02x".format(it) }
}

/**
 * @param postMessageJs 把 JS 變數 `payload`(字串)送給 host 的程式碼,即 `JBCefJSQuery.inject("payload")` 的結果
 * @param themeVars 初始的 `--vscode-*` 變數值;之後的更新走 [themeUpdateScript]
 * @param dark 初始深淺,決定 `<body>` 的 `vscode-dark`/`vscode-light` class(`theme.css` 靠它選疊色)
 */
fun buildWebviewHtml(
    nonce: String,
    htmlLang: String,
    postMessageJs: String,
    themeVars: Map<String, String>,
    dark: Boolean,
): String = """<!DOCTYPE html>
<html lang="$htmlLang">
<head>
  <meta charset="UTF-8" />
  <meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src $RESOURCE_ORIGIN; font-src $RESOURCE_ORIGIN; script-src 'nonce-$nonce';" />
  <script nonce="$nonce">
${shimScript(postMessageJs, themeVars, dark)}
  </script>
  <!-- codicon.css 要先載入,theme.css 排在後面,尺寸覆寫才會生效(原因見 viewProvider.ts 的 getHtml())。 -->
  <link href="$RESOURCE_ORIGIN/codicon.css" rel="stylesheet" />
  <link href="$RESOURCE_ORIGIN/webview.css" rel="stylesheet" />
</head>
<body>
  <div id="app" tabindex="0"></div>
  <script nonce="$nonce" src="$RESOURCE_ORIGIN/webview.js"></script>
</body>
</html>"""

/**
 * shim:提供 `acquireVsCodeApi()`,以及 host 更新主題用的 `window.__codewalkApplyTheme`。
 *
 * 主題變數用 CSSOM(`style.setProperty`)寫在 `<html>` 上,不插入 `<style>` 元素——
 * CSP 只允許 nonce script,CSSOM 操作不受 `style-src` 限制,和 VS Code 注入變數的方式相同。
 * `getState`/`setState` 只存在這個瀏覽器的記憶體;tool window 隱藏時瀏覽器不會被釋放,效果等同 `retainContextWhenHidden`。
 */
private fun shimScript(postMessageJs: String, themeVars: Map<String, String>, dark: Boolean): String = """
(function () {
  let state;
  const api = {
    postMessage: function (message) {
      const payload = JSON.stringify(message);
      $postMessageJs
    },
    getState: function () { return state; },
    setState: function (s) { state = s; },
  };
  window.acquireVsCodeApi = function () { return api; };

  let pendingDark = ${dark};
  function applyBodyClass() {
    if (!document.body) return;
    document.body.classList.toggle('vscode-dark', pendingDark);
    document.body.classList.toggle('vscode-light', !pendingDark);
  }
  window.__codewalkApplyTheme = function (vars, dark) {
    const style = document.documentElement.style;
    for (const name in vars) style.setProperty(name, vars[name]);
    pendingDark = dark;
    applyBodyClass();
  };
  document.addEventListener('DOMContentLoaded', applyBodyClass);
  window.__codewalkApplyTheme(${JsonObject(themeVars.mapValues { JsonPrimitive(it.value) })}, ${dark});
})();
"""

/** host → webview 的訊息派送,和 VS Code 的 `webview.postMessage` 一樣觸發 `window` 的 `message` 事件。 */
fun dispatchMessageScript(messageJson: String): String =
    "window.dispatchEvent(new MessageEvent('message', { data: $messageJson }));"

/** 主題變動時替換變數與 body class,不重新載入頁面,所以停在原本的 step。 */
fun themeUpdateScript(themeVars: Map<String, String>, dark: Boolean): String =
    "window.__codewalkApplyTheme && window.__codewalkApplyTheme(" +
        "${JsonObject(themeVars.mapValues { JsonPrimitive(it.value) })}, $dark);"
