/** 面板 HTML 的結構:shim 必須比 webview.js 先執行,CSP 只放行帶 nonce 的 script。 */
package com.properworkstudio.codewalk.webview

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WebviewHtmlTest {
    private val nonce = "0123456789abcdef0123456789abcdef"

    private fun build(initialState: String? = null) = buildWebviewHtml(
        nonce = nonce,
        htmlLang = "zh-Hant",
        postMessageJs = "window.cefQuery_1({request: payload});",
        stateQueryJs = "window.cefQuery_2({request: stateJson});",
        themeVars = mapOf("--vscode-font-family" to "\"JetBrains Mono\", monospace"),
        dark = true,
        initialState = initialState,
    )

    private val html = build()

    /** 取出 shim 裡 `JSON.parse(...)` 的字串字面值並用 JSON 解回原文——JS 與 JSON 的字串跳脫規則在這裡相同。 */
    private fun injectedState(html: String): String? {
        val literal = Regex("""restoreState\((".*?(?<!\\)")\)""").find(html)?.groupValues?.get(1) ?: return null
        return Json.parseToJsonElement(literal).jsonPrimitive.content
    }

    @Test
    fun `the saved state is injected as an escaped string that cannot close the script`() {
        val state = """{"walkPath":"/a.codewalk.json","note":"</script><script>alert(1)</script>"}"""
        val withState = build(state)
        assertEquals(state, injectedState(withState))
        assertEquals(2, Regex("</script>").findAll(withState).count(), "only the two real script tags close")
        assertFalse(withState.contains("</script><script>alert"))
    }

    @Test
    fun `without a saved state the shim starts with undefined`() {
        assertNull(injectedState(html))
        assertTrue(html.contains("let state = undefined;"))
    }

    @Test
    fun `setState is sent to the host through its own query, throttled`() {
        assertTrue(html.contains("window.cefQuery_2({request: stateJson});"))
        assertTrue(html.contains("setTimeout"))
        assertTrue(html.contains("200"))
    }

    @Test
    fun `a page with injected state keeps the CSP and nonce rules`() {
        val withState = build("""{"a":1}""")
        assertTrue(withState.contains("script-src 'nonce-$nonce'"))
        assertEquals(2, Regex("<script nonce=\"$nonce\"").findAll(withState).count())
        assertEquals(2, Regex("<script").findAll(withState).count())
    }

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
