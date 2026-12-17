/**
 * 手寫的最小 MCP(Streamable HTTP、stateless JSON 回應)分派邏輯。純函式:輸入 request body,
 * 輸出 HTTP 狀態碼與 response body,網路層留給 `McpServer`(jetbrains-agent-bridge design.md 決策 5)。
 *
 * 不用官方 Kotlin SDK:它帶入 ktor 與 kotlinx-coroutines,會和 IDE 自帶的版本衝突。只實作 agent
 * 查詢三個唯讀工具會用到的方法,其他一律 method not found。
 */
package com.properworkstudio.codewalk.mcp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** 支援的 MCP 協定版本,新到舊;client 要求的不在清單內時回第一個。與 VS Code 版使用的 TS SDK 對齊。 */
val SUPPORTED_PROTOCOL_VERSIONS = listOf("2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05")

/** 一次 POST 的處理結果;[body] 為 null 時不送內容(用於 notification 的 202)。 */
data class McpHttpResponse(val status: Int, val body: String?)

/**
 * 三個工具的實作。回傳值會被序列化成 `content[0].text`,與 VS Code 版 `JSON.stringify` 的做法相同。
 * 都在 HTTP server 的執行緒上呼叫,不能直接碰 controller 的可變狀態(design.md 決策 7)。
 */
class McpTools(
    val currentStep: () -> JsonElement,
    val listWalks: () -> JsonElement,
    /** 參數是導讀檔的 workspace 相對路徑;找不到檔案或自檢失敗時回 `{toolError, message}`。 */
    val checkWalk: (walk: String) -> JsonElement,
)

private const val PARSE_ERROR = -32700
private const val INVALID_REQUEST = -32600
private const val METHOD_NOT_FOUND = -32601
private const val INVALID_PARAMS = -32602
private const val INTERNAL_ERROR = -32603

private val EMPTY_INPUT_SCHEMA = buildJsonObject {
    put("type", "object")
    put("properties", JsonObject(emptyMap()))
}

// name、title、description 與 src/mcpServer.ts 逐字一致,由 McpProtocolTest 比對原始碼鎖住
private val TOOL_DEFINITIONS = JsonArray(
    listOf(
        tool(
            "codewalk_current_step",
            "CodeWalk current step",
            "取得讀者目前在 CodeWalk 面板瀏覽到哪一份導讀、第幾步(唯讀,不改變面板狀態)。",
            EMPTY_INPUT_SCHEMA,
        ),
        tool("codewalk_list_walks", "CodeWalk list walks", "列出目前 workspace 下可播放的導讀(路徑與標題)。", EMPTY_INPUT_SCHEMA),
        tool(
            "codewalk_check_walk",
            "CodeWalk check walk",
            "對指定的導讀執行 walk-selfcheck(唯讀,只報告不修復——不會修改導讀檔或任何被引用的程式碼)。" +
                "回傳結構與命令列 `--json` 輸出完全相同(單一物件包在陣列中),不需要為兩個來源各寫一套解析。",
            buildJsonObject {
                put("type", "object")
                put(
                    "properties",
                    buildJsonObject {
                        put(
                            "walk",
                            buildJsonObject {
                                put("type", "string")
                                put("description", "導讀檔的 workspace 相對路徑")
                            },
                        )
                    },
                )
                put("required", JsonArray(listOf(JsonPrimitive("walk"))))
                put("\$schema", "http://json-schema.org/draft-07/schema#")
            },
        ),
    ),
)

private fun tool(name: String, title: String, description: String, inputSchema: JsonObject) = buildJsonObject {
    put("name", name)
    put("title", title)
    put("description", description)
    put("inputSchema", inputSchema)
}

private val LOOPBACK_HOSTS = setOf("localhost", "127.0.0.1", "[::1]", "::1")

/**
 * 請求的 `Origin` 是否可接受:沒帶(agent、curl 等非瀏覽器 client)或來自本機才放行。
 * 擋的是 DNS rebinding——惡意網頁把自己的網域解析到 127.0.0.1 後,瀏覽器會帶上它自己的 Origin。
 */
fun isAllowedOrigin(origin: String?): Boolean {
    if (origin == null) return true
    val host = try {
        java.net.URI(origin).host
    } catch (_: java.net.URISyntaxException) {
        null
    }
    return host != null && host.lowercase() in LOOPBACK_HOSTS
}

private class RpcError(val code: Int, override val message: String) : Exception(message)

/**
 * 處理一個 POST 進來的 JSON-RPC 訊息。
 *
 * 不支援批次(2025-06-18 起的規格已移除);沒有 `id` 的訊息視為 notification,一律回 202。
 * 工具 handler 丟出的例外轉成 internal error,不讓它逃到 HTTP 層。
 */
fun handleMcpPost(body: String, tools: McpTools): McpHttpResponse {
    val message = try {
        Json.parseToJsonElement(body)
    } catch (_: Exception) {
        return McpHttpResponse(400, errorBody(JsonNull, PARSE_ERROR, "Parse error"))
    }
    if (message !is JsonObject || message["method"] !is JsonPrimitive) {
        return McpHttpResponse(400, errorBody(JsonNull, INVALID_REQUEST, "Invalid Request"))
    }
    val id = message["id"] ?: return McpHttpResponse(202, null)
    val method = (message.getValue("method") as JsonPrimitive).content
    val params = message["params"] as? JsonObject ?: JsonObject(emptyMap())

    return try {
        McpHttpResponse(200, resultBody(id, dispatch(method, params, tools)))
    } catch (e: RpcError) {
        McpHttpResponse(200, errorBody(id, e.code, e.message))
    } catch (e: Exception) {
        McpHttpResponse(200, errorBody(id, INTERNAL_ERROR, e.message ?: "Internal error"))
    }
}

private fun dispatch(method: String, params: JsonObject, tools: McpTools): JsonElement = when (method) {
    "initialize" -> {
        val requested = (params["protocolVersion"] as? JsonPrimitive)?.content
        buildJsonObject {
            put("protocolVersion", if (requested in SUPPORTED_PROTOCOL_VERSIONS) requested else SUPPORTED_PROTOCOL_VERSIONS.first())
            put("capabilities", buildJsonObject { put("tools", JsonObject(emptyMap())) })
            put(
                "serverInfo",
                buildJsonObject {
                    put("name", "codewalk-reader")
                    put("version", "1.0.0")
                },
            )
        }
    }
    "ping" -> JsonObject(emptyMap())
    "tools/list" -> buildJsonObject { put("tools", TOOL_DEFINITIONS) }
    "tools/call" -> callTool(params, tools)
    else -> throw RpcError(METHOD_NOT_FOUND, "Method not found: $method")
}

private fun callTool(params: JsonObject, tools: McpTools): JsonElement {
    val name = (params["name"] as? JsonPrimitive)?.content
    val arguments = params["arguments"] as? JsonObject ?: JsonObject(emptyMap())
    val value = when (name) {
        "codewalk_current_step" -> tools.currentStep()
        "codewalk_list_walks" -> tools.listWalks()
        "codewalk_check_walk" -> {
            val walk = (arguments["walk"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                ?: throw RpcError(INVALID_PARAMS, "Missing required argument: walk")
            tools.checkWalk(walk)
        }
        else -> throw RpcError(INVALID_PARAMS, "Tool $name not found")
    }
    return buildJsonObject {
        put(
            "content",
            JsonArray(
                listOf(
                    buildJsonObject {
                        put("type", "text")
                        put("text", value.toString())
                    },
                ),
            ),
        )
    }
}

private fun resultBody(id: JsonElement, result: JsonElement): String = buildJsonObject {
    put("jsonrpc", "2.0")
    put("id", id)
    put("result", result)
}.toString()

private fun errorBody(id: JsonElement, code: Int, message: String): String = buildJsonObject {
    put("jsonrpc", "2.0")
    put("id", id)
    put(
        "error",
        buildJsonObject {
            put("code", code)
            put("message", message)
        },
    )
}.toString()
