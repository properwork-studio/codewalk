/** 面板 HTML 的結構:shim 必須比 webview.js 先執行,CSP 只放行帶 nonce 的 script。 */
package com.properworkstudio.codewalk.webview

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WebviewHtmlTest {
    private val nonce = "0123456789abcdef0123456789abcdef"
    private val html = buildWebviewHtml(
        nonce = nonce,
        htmlLang = "zh-Hant",
        postMessageJs = "window.cefQuery_1({request: payload});",
        themeVars = mapOf("--vscode-font-family" to "\"JetBrains Mono\", monospace"),
        dark = true,
    )

    @Test
    fun `the acquireVsCodeApi shim runs before the webview bundle`() {
        val shim = html.indexOf("window.acquireVsCodeApi")
        val bundle = html.indexOf("src=\"$RESOURCE_ORIGIN/webview.js\"")
        assertTrue(shim in 0 until bundle, "shim must come first")
        assertTrue(html.indexOf("<script") < html.indexOf("codicon.css"), "shim is the first script in <head>")
    }

    @Test
    fun `every script carries the nonce the CSP allows`() {
        assertTrue(html.contains("script-src 'nonce-$nonce'"))
        assertEquals(2, Regex("<script nonce=\"$nonce\"").findAll(html).count())
        assertEquals(2, Regex("<script").findAll(html).count())
    }

    @Test
    fun `codicon css loads before the theme css and the lang attribute is set`() {
        assertTrue(html.indexOf("codicon.css") < html.indexOf("webview.css"))
        assertTrue(html.contains("<html lang=\"zh-Hant\">"))
        assertTrue(html.contains("window.cefQuery_1({request: payload});"))
    }

    @Test
    fun `host messages are dispatched as window message events`() {
        assertEquals(
            "window.dispatchEvent(new MessageEvent('message', { data: {\"type\":\"nextStep\"} }));",
            dispatchMessageScript("{\"type\":\"nextStep\"}"),
        )
    }
}
