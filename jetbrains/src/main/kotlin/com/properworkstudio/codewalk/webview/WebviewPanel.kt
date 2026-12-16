/**
 * 承載共用 webview 的 JCEF 瀏覽器,以及 host ⇄ webview 的 bridge(design.md 決策 3)。
 *
 * - 資源:`http://codewalk.local/` 底下的請求由 request handler 回應,`index.html` 是
 *   當下組出的 HTML,其餘對應到 jar 內 `webview/` 的檔案(`pnpm build` 的產物)
 * - JS → Kotlin:`JBCefJSQuery`,由 shim 的 `postMessage` 呼叫;另一個 query 由 shim 的 `setState` 呼叫
 * - Kotlin → JS:`executeJavaScript` 觸發 `message` 事件
 *
 * 只負責傳輸,不解讀訊息內容;分派與狀態都在 [com.properworkstudio.codewalk.WalkPlayerController]。
 */
package com.properworkstudio.codewalk.webview

import com.intellij.openapi.Disposable
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.util.Disposer
import com.intellij.ui.jcef.JBCefBrowser
import com.intellij.ui.jcef.JBCefBrowserBase
import com.intellij.ui.jcef.JBCefJSQuery
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.callback.CefCallback
import org.cef.handler.CefRequestHandlerAdapter
import org.cef.handler.CefResourceHandler
import org.cef.handler.CefResourceHandlerAdapter
import org.cef.handler.CefResourceRequestHandler
import org.cef.handler.CefResourceRequestHandlerAdapter
import org.cef.misc.BoolRef
import org.cef.misc.IntRef
import org.cef.misc.StringRef
import org.cef.network.CefRequest
import org.cef.network.CefResponse
import javax.swing.JComponent

private val LOG = logger<WebviewPanel>()

/**
 * @param htmlProvider 依 `JBCefJSQuery` 產生的送訊息與送 state 程式碼組出 HTML;每次載入頁面時呼叫,
 * 讓初始主題變數、介面語言與還原用的 state 取當下的值
 * @param onMessage webview 送來的原始 JSON 字串;在 JCEF 的執行緒上呼叫,不在 EDT
 * @param onState shim 的 `setState` 送來的 state(JSON 字串);同樣在 JCEF 的執行緒上呼叫
 */
class WebviewPanel(
    parent: Disposable,
    private val htmlProvider: (postMessageJs: String, stateQueryJs: String) -> String,
    private val onMessage: (String) -> Unit,
    private val onState: (String) -> Unit,
) : Disposable {
    private val browser = JBCefBrowser()
    private val query = JBCefJSQuery.create(browser as JBCefBrowserBase)
    private val stateQuery = JBCefJSQuery.create(browser as JBCefBrowserBase)

    /** tool window 要放的 Swing 元件。 */
    val component: JComponent get() = browser.component

    init {
        Disposer.register(parent, this)
        Disposer.register(this, browser)
        Disposer.register(this, query)
        Disposer.register(this, stateQuery)
        query.addHandler { message ->
            onMessage(message)
            null
        }
        stateQuery.addHandler { state ->
            onState(state)
            null
        }
        browser.jbCefClient.addRequestHandler(ResourceRequestHandler(), browser.cefBrowser)
        browser.loadURL("$RESOURCE_ORIGIN/index.html")
    }

    /** 送一則 host → webview 訊息(已序列化的 JSON)。可在任何執行緒呼叫。 */
    fun post(messageJson: String) = execute(dispatchMessageScript(messageJson))

    /** 執行一段 JS。可在任何執行緒呼叫。 */
    fun execute(script: String) {
        browser.cefBrowser.executeJavaScript(script, "$RESOURCE_ORIGIN/index.html", 0)
    }

    override fun dispose() = Unit

    /** 只服務 [RESOURCE_ORIGIN];其他請求照常走網路(實際上 CSP 已全部擋掉)。 */
    private inner class ResourceRequestHandler : CefRequestHandlerAdapter() {
        override fun onBeforeBrowse(
            browser: CefBrowser?,
            frame: CefFrame?,
            request: CefRequest,
            userGesture: Boolean,
            isRedirect: Boolean,
        ): Boolean = !request.url.startsWith("$RESOURCE_ORIGIN/") // 面板不允許導航到別的頁面

        override fun getResourceRequestHandler(
            browser: CefBrowser?,
            frame: CefFrame?,
            request: CefRequest,
            isNavigation: Boolean,
            isDownload: Boolean,
            requestInitiator: String?,
            disableDefaultHandling: BoolRef?,
        ): CefResourceRequestHandler? {
            if (!request.url.startsWith("$RESOURCE_ORIGIN/")) return null
            return object : CefResourceRequestHandlerAdapter() {
                override fun getResourceHandler(browser: CefBrowser?, frame: CefFrame?, request: CefRequest): CefResourceHandler =
                    resourceFor(request.url.removePrefix("$RESOURCE_ORIGIN/").substringBefore('?').substringBefore('#'))
            }
        }
    }

    private fun resourceFor(name: String): CefResourceHandler {
        if (name == "index.html") {
            return BytesResourceHandler(htmlProvider(query.inject("payload"), stateQuery.inject("stateJson")).toByteArray(Charsets.UTF_8), "text/html")
        }
        val mime = MIME_TYPES[name.substringAfterLast('.')]
        val bytes = if (mime != null && '/' !in name) {
            WebviewPanel::class.java.getResourceAsStream("/webview/$name")?.use { it.readBytes() }
        } else {
            null
        }
        if (bytes == null) LOG.warn("CodeWalk webview resource not found: $name")
        return BytesResourceHandler(bytes, mime ?: "text/plain")
    }

    private companion object {
        val MIME_TYPES = mapOf(
            "js" to "text/javascript",
            "css" to "text/css",
            "ttf" to "font/ttf",
        )
    }
}

/** 把一段位元組當成 HTTP 回應送出;[bytes] 為 null 時回 404。 */
private class BytesResourceHandler(private val bytes: ByteArray?, private val mime: String) : CefResourceHandlerAdapter() {
    private var offset = 0

    override fun processRequest(request: CefRequest, callback: CefCallback): Boolean {
        callback.Continue()
        return true
    }

    override fun getResponseHeaders(response: CefResponse, responseLength: IntRef, redirectUrl: StringRef?) {
        response.mimeType = mime
        response.status = if (bytes == null) 404 else 200
        responseLength.set(bytes?.size ?: 0)
    }

    override fun readResponse(dataOut: ByteArray, bytesToRead: Int, bytesRead: IntRef, callback: CefCallback): Boolean {
        val data = bytes ?: return false.also { bytesRead.set(0) }
        if (offset >= data.size) {
            bytesRead.set(0)
            return false
        }
        val count = minOf(bytesToRead, data.size - offset)
        System.arraycopy(data, offset, dataOut, 0, count)
        offset += count
        bytesRead.set(count)
        return true
    }
}
