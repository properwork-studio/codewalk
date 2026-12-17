/** `McpProtocol` 的 JSON-RPC 分派:每個支援的方法與錯誤路徑各一個 case,工具定義對照 VS Code 版原始碼。 */
package com.properworkstudio.codewalk.mcp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Paths

class McpProtocolTest {
    private var checkedWalk: String? = null

    private val tools = McpTools(
        currentStep = { buildJsonObject { put("active", false) } },
        listWalks = { buildJsonObject { put("walks", JsonArray(emptyList())) } },
        checkWalk = { walk ->
            checkedWalk = walk
            JsonArray(listOf(buildJsonObject { put("ok", true) }))
        },
    )

    private fun post(body: String): McpHttpResponse = handleMcpPost(body, tools)

    private fun result(body: String): JsonObject {
        val res = post(body)
        assertEquals(200, res.status, res.body)
        val json = Json.parseToJsonElement(res.body!!).jsonObject
        assertEquals("2.0", json.getValue("jsonrpc").jsonPrimitive.content)
        return json.getValue("result").jsonObject
    }

    private fun errorCode(body: String): Int {
        val json = Json.parseToJsonElement(post(body).body!!).jsonObject
        return json.getValue("error").jsonObject.getValue("code").jsonPrimitive.int
    }

    /** `tools/call` 的結果是 `content[0].text` 裡的 JSON 字串,與 VS Code 版相同。 */
    private fun toolText(result: JsonObject): JsonElement =
        Json.parseToJsonElement(result.getValue("content").jsonArray[0].jsonObject.getValue("text").jsonPrimitive.content)

    @Test
    fun `initialize echoes a supported protocol version`() {
        val r = result("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26"}}""")
        assertEquals("2025-03-26", r.getValue("protocolVersion").jsonPrimitive.content)
        assertEquals("codewalk-reader", r.getValue("serverInfo").jsonObject.getValue("name").jsonPrimitive.content)
        assertTrue("tools" in r.getValue("capabilities").jsonObject)
    }

    @Test
    fun `initialize answers the latest version when the requested one is unknown`() {
        val r = result("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"1999-01-01"}}""")
        assertEquals(SUPPORTED_PROTOCOL_VERSIONS.first(), r.getValue("protocolVersion").jsonPrimitive.content)
    }

    @Test
    fun `notifications get 202 without a body`() {
        val res = post("""{"jsonrpc":"2.0","method":"notifications/initialized"}""")
        assertEquals(202, res.status)
        assertNull(res.body)
    }

    @Test
    fun `ping returns an empty result and keeps a string id`() {
        val res = post("""{"jsonrpc":"2.0","id":"abc","method":"ping"}""")
        val json = Json.parseToJsonElement(res.body!!).jsonObject
        assertEquals(JsonPrimitive("abc"), json["id"])
        assertEquals(JsonObject(emptyMap()), json["result"])
    }

    @Test
    fun `tools list matches the VS Code tool definitions verbatim`() {
        val ts = Files.readString(Paths.get(System.getProperty("codewalk.mcpServerTs") ?: error("codewalk.mcpServerTs is not set")))
        val expected = Regex("""registerTool\(\s*'([^']+)',\s*\{\s*title:\s*'([^']+)',\s*description:\s*((?:'[^']*'\s*\+?\s*)+)""")
            .findAll(ts)
            .map { m ->
                Triple(m.groupValues[1], m.groupValues[2], Regex("'([^']*)'").findAll(m.groupValues[3]).joinToString("") { it.groupValues[1] })
            }
            .toList()
        assertEquals(3, expected.size, "expected three registerTool calls in mcpServer.ts")

        val listed = result("""{"jsonrpc":"2.0","id":2,"method":"tools/list"}""").getValue("tools").jsonArray.map { it.jsonObject }
        assertEquals(
            expected,
            listed.map {
                Triple(it.getValue("name").jsonPrimitive.content, it.getValue("title").jsonPrimitive.content, it.getValue("description").jsonPrimitive.content)
            },
        )

        val walkDescription = Regex("""walk:\s*z\.string\(\)\.describe\('([^']*)'\)""").find(ts)!!.groupValues[1]
        val checkSchema = listed.first { it.getValue("name").jsonPrimitive.content == "codewalk_check_walk" }.getValue("inputSchema").jsonObject
        assertEquals(walkDescription, checkSchema.getValue("properties").jsonObject.getValue("walk").jsonObject.getValue("description").jsonPrimitive.content)
        assertEquals(JsonArray(listOf(JsonPrimitive("walk"))), checkSchema["required"])
    }

    @Test
    fun `tools call dispatches by name and wraps the result as JSON text`() {
        val current = result("""{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"codewalk_current_step","arguments":{}}}""")
        assertEquals(buildJsonObject { put("active", false) }, toolText(current))

        val list = result("""{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"codewalk_list_walks"}}""")
        assertEquals(buildJsonObject { put("walks", JsonArray(emptyList())) }, toolText(list))

        val check = result("""{"jsonrpc":"2.0","id":5,"method":"tools/call","params":{"name":"codewalk_check_walk","arguments":{"walk":".codewalk/a.codewalk.json"}}}""")
        assertEquals(".codewalk/a.codewalk.json", checkedWalk)
        assertTrue(toolText(check) is JsonArray)
    }

    @Test
    fun `check walk without the walk argument is invalid params`() {
        assertEquals(-32602, errorCode("""{"jsonrpc":"2.0","id":6,"method":"tools/call","params":{"name":"codewalk_check_walk","arguments":{}}}"""))
    }

    @Test
    fun `unknown tool is invalid params`() {
        assertEquals(-32602, errorCode("""{"jsonrpc":"2.0","id":7,"method":"tools/call","params":{"name":"nope"}}"""))
    }

    @Test
    fun `unknown method is method not found`() {
        assertEquals(-32601, errorCode("""{"jsonrpc":"2.0","id":8,"method":"resources/list"}"""))
    }

    @Test
    fun `malformed JSON is a parse error with HTTP 400`() {
        val res = post("{not json")
        assertEquals(400, res.status)
        assertEquals(-32700, Json.parseToJsonElement(res.body!!).jsonObject.getValue("error").jsonObject.getValue("code").jsonPrimitive.int)
    }

    @Test
    fun `a non-object body is an invalid request with HTTP 400`() {
        val res = post("""[{"jsonrpc":"2.0","id":1,"method":"ping"}]""")
        assertEquals(400, res.status)
        assertEquals(-32600, Json.parseToJsonElement(res.body!!).jsonObject.getValue("error").jsonObject.getValue("code").jsonPrimitive.int)
    }

    @Test
    fun `only absent or loopback origins are allowed`() {
        listOf(null, "http://localhost", "http://localhost:3000", "http://127.0.0.1:8080", "http://[::1]:5173")
            .forEach { assertTrue(isAllowedOrigin(it), "$it should be allowed") }
        listOf("https://evil.example", "http://localhost.evil.example", "null", "not a url", "http://127.0.0.2")
            .forEach { assertTrue(!isAllowedOrigin(it), "$it should be rejected") }
    }

    @Test
    fun `a failing tool handler becomes an internal error instead of escaping`() {
        val failing = McpTools(currentStep = { error("boom") }, listWalks = { JsonArray(emptyList()) }, checkWalk = { JsonArray(emptyList()) })
        val res = handleMcpPost("""{"jsonrpc":"2.0","id":9,"method":"tools/call","params":{"name":"codewalk_current_step"}}""", failing)
        assertEquals(-32603, Json.parseToJsonElement(res.body!!).jsonObject.getValue("error").jsonObject.getValue("code").jsonPrimitive.int)
    }
}
