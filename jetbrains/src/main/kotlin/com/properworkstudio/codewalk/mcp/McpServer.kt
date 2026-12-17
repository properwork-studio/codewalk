/**
 * MCP server 的生命週期,職責對應 `src/mcpServer.ts`:啟動前的讓位判斷、JDK `HttpServer`、
 * 探索檔讀寫、專案關閉時的清理(jetbrains-agent-bridge design.md 決策 5、8)。協定分派在
 * [handleMcpPost],這裡只接網路與 IDE。
 *
 * 失敗隔離:啟動的任何一步出錯都只寫 log,不跳通知也不丟例外——查詢介面起不來不能影響
 * 面板與 IDE(jetbrains-integration「查詢介面啟動失敗不影響 IDE 與面板」)。
 */
package com.properworkstudio.codewalk.mcp

import com.intellij.DynamicBundle
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.Disposable
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity
import com.properworkstudio.codewalk.HostText
import com.properworkstudio.codewalk.WalkPlayerController
import com.properworkstudio.codewalk.buildAgentWalkList
import com.properworkstudio.codewalk.computeDiscoveryFilePath
import com.properworkstudio.codewalk.listWalkFiles
import com.properworkstudio.codewalk.resolveInWorkspace
import com.properworkstudio.codewalk.resolveLocale
import com.properworkstudio.codewalk.selfcheck.checkWalk
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

private val HEALTH_CHECK_TIMEOUT: Duration = Duration.ofMillis(300)

/** 探索檔記錄的內容,與 VS Code 版的 `McpDiscoveryInfo` 同形。 */
private data class DiscoveryInfo(val port: Int, val pid: Long)

/** 一個專案的 MCP server。專案關閉時由平台 dispose。 */
@Service(Service.Level.PROJECT)
class McpServer(private val project: Project) : Disposable {
    private var server: HttpServer? = null
    private var executor: ExecutorService? = null
    private var ownDiscovery: Pair<Path, DiscoveryInfo>? = null

    /** 在背景執行緒呼叫(會做網路 health check 與檔案 IO)。重複呼叫不會開第二個 server。 */
    @Synchronized
    fun start() {
        if (server != null) return
        runCatching { startUnsafe() }.onFailure { thisLogger().info("CodeWalk MCP server did not start", it) }
    }

    private fun startUnsafe() {
        // 沒有 workspace 是預期狀態,不是失敗(agent-bridge「查詢介面不啟動於沒有 workspace 的視窗」)
        val root = project.basePath ?: return
        val discoveryPath = computeDiscoveryFilePath(root)
        val existing = readDiscovery(discoveryPath)
        if (existing != null && isServerAlive(existing.port)) {
            // 同一個 repo 已由另一個視窗(可能是 VS Code)服務:讓位,只告知一次
            NotificationGroupManager.getInstance()
                .getNotificationGroup(NOTIFICATION_GROUP)
                .createNotification(hostText().t("mcp.anotherWindowServing"), NotificationType.INFORMATION)
                .notify(project)
            return
        }

        val pool = Executors.newSingleThreadExecutor { r -> Thread(r, "CodeWalk MCP").apply { isDaemon = true } }
        val http = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        http.executor = pool
        http.createContext("/") { exchange -> exchange.use { respond(it, root) } }
        http.start()

        val info = DiscoveryInfo(http.address.port, ProcessHandle.current().pid())
        try {
            Files.createDirectories(discoveryPath.parent)
            Files.writeString(discoveryPath, buildJsonObject { put("port", info.port); put("pid", info.pid) }.toString())
        } catch (e: Exception) {
            http.stop(0)
            pool.shutdownNow()
            throw e
        }
        server = http
        executor = pool
        ownDiscovery = discoveryPath to info
    }

    private fun respond(exchange: HttpExchange, root: String) {
        val method = exchange.requestMethod
        if (method == "GET" && exchange.requestURI.path == "/health") {
            return send(exchange, 200, "ok", "text/plain")
        }
        if (!isAllowedOrigin(exchange.requestHeaders.getFirst("Origin"))) {
            return send(exchange, 403, "Forbidden", "text/plain")
        }
        // stateless JSON 回應,不開 SSE 串流:GET(訂閱)與 DELETE(結束 session)都不支援
        if (method != "POST") return send(exchange, 405, "Method Not Allowed", "text/plain")

        val body = exchange.requestBody.readAllBytes().toString(Charsets.UTF_8)
        val response = handleMcpPost(body, tools(root))
        if (response.body == null) {
            exchange.sendResponseHeaders(response.status, -1)
        } else {
            send(exchange, response.status, response.body, "application/json")
        }
    }

    private fun tools(root: String) = McpTools(
        currentStep = { WalkPlayerController.getInstance(project).currentStepSnapshot.toJson() },
        listWalks = { buildAgentWalkList(listWalkFiles(root), root) },
        checkWalk = { walk -> checkWalkTool(root, walk) },
    )

    /** 回傳形狀與 VS Code 版相同:成功是 `[result]`,找不到或自檢失敗是 `{toolError, message}`。 */
    private fun checkWalkTool(root: String, walk: String): JsonElement {
        val absPath = resolveInWorkspace(root, walk)
        if (absPath == null || !Files.exists(Path.of(absPath))) return toolError("Walk not found: $walk")
        return try {
            JsonArray(listOf(checkWalk(absPath, root).toJson()))
        } catch (e: Exception) {
            toolError(e.message ?: e.toString())
        }
    }

    private fun toolError(message: String) = buildJsonObject {
        put("toolError", true)
        put("message", message)
    }

    /** 停止 server,並只刪自己寫的探索檔——已被後來接手的視窗(可能是 VS Code)覆寫就留著。 */
    override fun dispose() {
        server?.stop(0)
        executor?.shutdownNow()
        server = null
        executor = null
        val (path, info) = ownDiscovery ?: return
        ownDiscovery = null
        runCatching { if (readDiscovery(path) == info) Files.deleteIfExists(path) }
    }

    private fun hostText() = HostText(resolveLocale(DynamicBundle.getLocale().toLanguageTag()))

    companion object {
        private const val NOTIFICATION_GROUP = "CodeWalk"

        /** 取得專案的 MCP server service。 */
        fun getInstance(project: Project): McpServer = project.service()
    }
}

/** 專案開啟後在背景啟動 MCP server。 */
class McpServerStartup : ProjectActivity {
    override suspend fun execute(project: Project) {
        withContext(Dispatchers.IO) { McpServer.getInstance(project).start() }
    }
}

private fun readDiscovery(path: Path): DiscoveryInfo? = runCatching {
    val json = Json.parseToJsonElement(Files.readString(path)).jsonObject
    DiscoveryInfo(json.getValue("port").jsonPrimitive.int, json.getValue("pid").jsonPrimitive.long)
}.getOrNull()

private fun isServerAlive(port: Int): Boolean = runCatching {
    val client = HttpClient.newBuilder().connectTimeout(HEALTH_CHECK_TIMEOUT).build()
    val request = HttpRequest.newBuilder(URI("http://127.0.0.1:$port/health")).timeout(HEALTH_CHECK_TIMEOUT).GET().build()
    client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() == 200
}.getOrDefault(false)

private fun send(exchange: HttpExchange, status: Int, body: String, contentType: String) {
    val bytes = body.toByteArray(Charsets.UTF_8)
    exchange.responseHeaders.set("Content-Type", "$contentType; charset=utf-8")
    exchange.sendResponseHeaders(status, bytes.size.toLong())
    exchange.responseBody.use { it.write(bytes) }
}
