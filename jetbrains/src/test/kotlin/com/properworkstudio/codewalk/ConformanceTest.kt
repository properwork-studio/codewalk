/**
 * 一致性 fixture 的 Kotlin 端 runner,和 Vitest 的 `tests/conformance.test.ts` 跑同一組
 * `tests/conformance/` case(design.md 決策 9)。fixture 路徑由 Gradle 以 system property 傳入。
 */
package com.properworkstudio.codewalk

import com.properworkstudio.codewalk.protocol.AnchorStatus
import com.properworkstudio.codewalk.protocol.StaleReason
import com.properworkstudio.codewalk.protocol.WalkFileSummary
import com.properworkstudio.codewalk.schema.CodewalkFile
import com.properworkstudio.codewalk.schema.ValidationResult
import com.properworkstudio.codewalk.schema.resolvePassThreshold
import com.properworkstudio.codewalk.schema.scoreQuiz
import com.properworkstudio.codewalk.schema.validateCodewalk
import com.properworkstudio.codewalk.selfcheck.GitQueries
import com.properworkstudio.codewalk.selfcheck.checkWalk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

class ConformanceTest {
    private val root: Path = Paths.get(
        System.getProperty("codewalk.conformanceDir") ?: error("system property codewalk.conformanceDir is not set"),
    )

    private fun readJson(path: Path): JsonElement = Json.parseToJsonElement(String(Files.readAllBytes(path), Charsets.UTF_8))

    private fun caseDirs(category: String): List<Path> =
        Files.list(root.resolve(category)).use { s -> s.filter { Files.isDirectory(it) }.sorted().toList() }

    private fun validWalk(path: Path): CodewalkFile =
        (validateCodewalk(readJson(path)) as ValidationResult.Valid).value

    /** JSON 數值比較要忽略 `1` 與 `1.0` 這類字面差異,所以先把數字正規化。 */
    private fun normalize(e: JsonElement): JsonElement = when (e) {
        is JsonObject -> JsonObject(e.mapValues { normalize(it.value) })
        is JsonArray -> JsonArray(e.map { normalize(it) })
        is JsonPrimitive -> if (!e.isString && e.booleanOrNull == null && e.doubleOrNull != null) {
            JsonPrimitive(e.doubleOrNull)
        } else {
            e
        }
    }

    private fun assertJsonEquals(expected: JsonElement, actual: JsonElement, message: String) =
        assertEquals(normalize(expected), normalize(actual), message)

    @TestFactory
    fun schema(): List<DynamicTest> = caseDirs("schema").map { dir ->
        DynamicTest.dynamicTest(dir.fileName.toString()) {
            val actual = when (val result = validateCodewalk(readJson(dir.resolve("walk.json")))) {
                is ValidationResult.Valid -> buildJsonObject { put("ok", true) }
                is ValidationResult.Invalid -> buildJsonObject {
                    put("ok", false)
                    put("errors", JsonArray(result.errors.map { JsonPrimitive(it) }))
                }
            }
            assertJsonEquals(readJson(dir.resolve("expected.json")), actual, dir.fileName.toString())
        }
    }

    @TestFactory
    fun anchor(): List<DynamicTest> = caseDirs("anchor").map { dir ->
        DynamicTest.dynamicTest(dir.fileName.toString()) {
            val report = buildAnchorReport(dir.resolve("files").toString(), validWalk(dir.resolve("walk.json")))
            assertJsonEquals(readJson(dir.resolve("expected.json")), report.toJson(), dir.fileName.toString())
        }
    }

    @TestFactory
    fun snippetPreview(): List<DynamicTest> = caseDirs("snippet-preview").map { dir ->
        DynamicTest.dynamicTest(dir.fileName.toString()) {
            val workspace = dir.resolve("files").toString()
            val walk = validWalk(dir.resolve("walk.json"))
            val report = buildAnchorReport(workspace, walk)
            val text = HostText(UiLocale.EN)
            val perStep = JsonArray(
                walk.steps.mapIndexed { i, step ->
                    JsonArray(readSnippetPreviews(workspace, step.items, report.steps[i].items, text).map { it.toJson() })
                },
            )
            assertJsonEquals(readJson(dir.resolve("expected.json")), perStep, dir.fileName.toString())
        }
    }

    @TestFactory
    fun askAgentPrompt(): List<DynamicTest> {
        val walk = validWalk(root.resolve("ask-agent-prompt/walk.json"))
        return caseDirs("ask-agent-prompt").map { dir ->
            DynamicTest.dynamicTest(dir.fileName.toString()) {
                val input = readJson(dir.resolve("input.json")).jsonObject
                val locale = if (input.getValue("locale").jsonPrimitive.content == "zh-tw") UiLocale.ZH_TW else UiLocale.EN
                val prompt = buildAskAgentPrompt(
                    walk = walk,
                    walkPath = input.getValue("walkPath").jsonPrimitive.content,
                    workspaceRoot = input["workspaceRoot"]?.jsonPrimitive?.content,
                    stepIndex = input.getValue("stepIndex").jsonPrimitive.intOrNull!!,
                    stepStatus = parseStatus(input.getValue("stepStatus").jsonObject),
                    selection = input["selection"]?.jsonPrimitive?.content,
                    text = HostText(locale),
                )
                assertEquals(String(Files.readAllBytes(dir.resolve("expected.txt")), Charsets.UTF_8), prompt)
            }
        }
    }

    private fun parseStatus(json: JsonObject): AnchorStatus = when (json.getValue("kind").jsonPrimitive.content) {
        "matched" -> AnchorStatus.Matched
        "shifted" -> AnchorStatus.Shifted(
            json.getValue("startLine").jsonPrimitive.intOrNull!!,
            json.getValue("endLine").jsonPrimitive.intOrNull!!,
        )
        "stale" -> AnchorStatus.Stale(StaleReason.entries.first { it.wire == json.getValue("reason").jsonPrimitive.content })
        else -> AnchorStatus.Unanchored
    }

    @TestFactory
    fun quizScore(): List<DynamicTest> = caseDirs("quiz-score").map { dir ->
        DynamicTest.dynamicTest(dir.fileName.toString()) {
            val walk = validWalk(dir.resolve("walk.json"))
            val answers = (readJson(dir.resolve("input.json")).jsonObject.getValue("answers") as JsonArray)
                .map { it.jsonPrimitive.doubleOrNull!! }
            val score = scoreQuiz(walk, answers)
            val actual = buildJsonObject {
                put("threshold", resolvePassThreshold(walk))
                put("score", score.score)
                put("total", score.total)
                put("passed", score.passed)
            }
            assertJsonEquals(readJson(dir.resolve("expected.json")), actual, dir.fileName.toString())
        }
    }

    @TestFactory
    fun selfcheck(): List<DynamicTest> = caseDirs("selfcheck").map { dir ->
        DynamicTest.dynamicTest(dir.fileName.toString()) {
            val git = readJson(dir.resolve("git.json")).jsonObject
            val commits = (git.getValue("commits") as JsonArray).map { it.jsonPrimitive.content }
            val head = git.getValue("head").let { if (it is JsonPrimitive && it.isString) it.content else null }
            val fakeGit = GitQueries(
                isRepo = { git.getValue("isRepo").jsonPrimitive.booleanOrNull!! },
                commitExists = { it in commits },
                head = { head },
            )
            val result = checkWalk(dir.resolve("walk.txt").toString(), dir.resolve("files").toString(), fakeGit)
            assertJsonEquals(
                readJson(dir.resolve("expected.json")),
                result.toJson(includeWalk = false, includeMessage = false),
                dir.fileName.toString(),
            )
        }
    }

    @TestFactory
    fun agentTools(): List<DynamicTest> {
        val walk = validWalk(root.resolve("agent-tools/walk.json"))
        return caseDirs("agent-tools").map { dir ->
            DynamicTest.dynamicTest(dir.fileName.toString()) {
                val input = readJson(dir.resolve("input.json")).jsonObject
                val workspaceRoot = input["workspaceRoot"]?.jsonPrimitive?.content
                val actual = if (input.getValue("tool").jsonPrimitive.content == "current_step") {
                    val active = input.getValue("active").jsonPrimitive.booleanOrNull!!
                    buildCurrentStepSnapshot(
                        walk = if (active) walk else null,
                        walkPath = if (active) input.getValue("walkPath").jsonPrimitive.content else null,
                        workspaceRoot = workspaceRoot,
                        stepIndex = input.getValue("stepIndex").jsonPrimitive.intOrNull!!,
                        stepStatus = parseStatus(input.getValue("stepStatus").jsonObject),
                    ).toJson()
                } else {
                    val files = (input.getValue("files") as JsonArray).map {
                        val f = it.jsonObject
                        val path = f.getValue("path").jsonPrimitive.content
                        // fixture 只描述 agent 用得到的欄位,relativePath 不影響結果
                        WalkFileSummary(path, relativePath = path, title = f.getValue("title").jsonPrimitive.content)
                    }
                    buildAgentWalkList(files, workspaceRoot)
                }
                assertJsonEquals(readJson(dir.resolve("expected.json")), actual, dir.fileName.toString())
            }
        }
    }

    @TestFactory
    fun openUri(): List<DynamicTest> = caseDirs("open-uri").map { dir ->
        DynamicTest.dynamicTest(dir.fileName.toString()) {
            val input = readJson(dir.resolve("input.json")).jsonObject
            val request = parseOpenRequest(
                input.getValue("path").jsonPrimitive.content,
                parseQuery(input.getValue("query").jsonPrimitive.content),
            )
            // expected 只含兩邊共有的欄位;project 是 JetBrains 專屬,不比對
            val actual = if (request == null) {
                JsonNull
            } else {
                buildJsonObject {
                    put("walk", request.walk)
                    request.stepIndex?.let { put("stepIndex", it) }
                }
            }
            assertJsonEquals(readJson(dir.resolve("expected.json")), actual, dir.fileName.toString())
        }
    }

    @TestFactory
    fun workspacePath(): List<DynamicTest> = caseDirs("workspace-path").map { dir ->
        DynamicTest.dynamicTest(dir.fileName.toString()) {
            val input = readJson(dir.resolve("input.json")).jsonObject
            val resolved = resolveInWorkspace(input.getValue("root").jsonPrimitive.content, input.getValue("file").jsonPrimitive.content)
            val actual = buildJsonObject { put("resolved", resolved) }
            assertJsonEquals(readJson(dir.resolve("expected.json")), actual, dir.fileName.toString())
        }
    }

    @TestFactory
    fun terminalText(): List<DynamicTest> = caseDirs("terminal-text").map { dir ->
        DynamicTest.dynamicTest(dir.fileName.toString()) {
            val text = readJson(dir.resolve("input.json")).jsonObject.getValue("text").jsonPrimitive.content
            val actual = buildJsonObject {
                put("sanitized", sanitizeForTerminal(text))
                put("singleLine", toSingleLine(text))
            }
            assertJsonEquals(readJson(dir.resolve("expected.json")), actual, dir.fileName.toString())
        }
    }

    @TestFactory
    fun walkDiscovery(): List<DynamicTest> = caseDirs("walk-discovery").map { dir ->
        DynamicTest.dynamicTest(dir.fileName.toString()) {
            val files = (readJson(dir.resolve("input.json")).jsonObject.getValue("files") as JsonArray).map { it.jsonPrimitive.content }
            val expected = (readJson(dir.resolve("expected.json")) as JsonArray).map { it.jsonPrimitive.content }
            val workspace = Files.createTempDirectory("codewalk-discovery-")
            try {
                files.forEach { file ->
                    val path = workspace.resolve(file)
                    Files.createDirectories(path.parent)
                    Files.writeString(path, "{}")
                }
                assertEquals(expected.map { workspace.resolve(it).toString() }, findCodewalkFiles(workspace.toString()))
            } finally {
                workspace.toFile().deleteRecursively()
            }
        }
    }

    @TestFactory
    fun mcpDiscovery(): List<DynamicTest> = caseDirs("mcp-discovery").map { dir ->
        DynamicTest.dynamicTest(dir.fileName.toString()) {
            val input = readJson(dir.resolve("input.json")).jsonObject
            val root = input.getValue("root").jsonPrimitive.content
            val platform = input.getValue("platform").jsonPrimitive.content
            val actual = buildJsonObject {
                put("normalized", normalizeWorkspaceRoot(root, platform))
                put("fileName", computeDiscoveryFileName(root, platform))
            }
            assertJsonEquals(readJson(dir.resolve("expected.json")), actual, dir.fileName.toString())
        }
    }

    @TestFactory
    fun language(): List<DynamicTest> = (readJson(root.resolve("language/cases.json")) as JsonArray).map { c ->
        val file = c.jsonObject.getValue("file").jsonPrimitive.content
        val language = c.jsonObject.getValue("language").jsonPrimitive.content
        DynamicTest.dynamicTest("'$file' -> $language") { assertEquals(language, detectLanguage(file)) }
    }

    @TestFactory
    fun locale(): List<DynamicTest> = (readJson(root.resolve("locale/cases.json")) as JsonArray).map { c ->
        val input = c.jsonObject.getValue("input").let { if (it is JsonPrimitive && it.isString) it.content else null }
        val expected = c.jsonObject.getValue("locale").jsonPrimitive.content
        DynamicTest.dynamicTest("$input -> $expected") {
            assertEquals(expected, if (resolveLocale(input) == UiLocale.ZH_TW) "zh-tw" else "en")
        }
    }
}
