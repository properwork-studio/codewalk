/** 不在一致性 fixture 範圍內的 host 純邏輯:讀檔列表、ref 漂移、路徑圍堵、作答紀錄。 */
package com.properworkstudio.codewalk

import com.properworkstudio.codewalk.protocol.AttemptSummary
import com.properworkstudio.codewalk.schema.QuizScore
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

private const val VALID_WALK = """{"title":"導讀 A","ref":"abc","steps":[{"title":"s","file":"a.ts","startLine":1,"endLine":1,"narration":"n"}],
"quiz":[{"question":"q","options":["a","b"],"correctIndex":0}]}"""

class WalkLoaderTest {
    @Test
    fun `lists valid walks by title and invalid ones by file name, sorted by file name`(@TempDir root: Path) {
        val dir = Files.createDirectories(root.resolve(".codewalk"))
        Files.writeString(dir.resolve("b.codewalk.json"), VALID_WALK)
        Files.writeString(dir.resolve("a.codewalk.json"), """{"title":"broken"}""")
        Files.writeString(dir.resolve("notes.json"), VALID_WALK)

        val files = listWalkFiles(root.toString())

        assertEquals(listOf("a.codewalk.json", "導讀 A"), files.map { it.title })
        assertTrue(files[0].path.endsWith("a.codewalk.json"))
    }

    @Test
    fun `attaches the attempt only to walks that validate`(@TempDir root: Path) {
        val dir = Files.createDirectories(root.resolve(".codewalk"))
        Files.writeString(dir.resolve("a.codewalk.json"), VALID_WALK)
        val files = listWalkFiles(root.toString()) { _, ref -> AttemptSummary(1, 1, 1, ref == "abc") }
        assertEquals(true, files.single().lastAttempt?.passed)
    }

    @Test
    fun `returns an empty list when the walk directory is missing`(@TempDir root: Path) {
        assertEquals(emptyList<Any>(), listWalkFiles(root.toString()))
    }

    @Test
    fun `reports JSON syntax errors with the shared prefix`(@TempDir root: Path) {
        val file = root.resolve("x.codewalk.json")
        Files.writeString(file, "{ not json")
        val result = loadCodewalkFile(file.toString())
        val errors = (result as com.properworkstudio.codewalk.schema.ValidationResult.Invalid).errors
        assertTrue(errors.single().startsWith("Failed to parse JSON: "))
    }
}

class RefDriftTest {
    private fun git(dir: Path, vararg args: String) {
        val p = ProcessBuilder("git", *args).directory(dir.toFile()).redirectErrorStream(true).start()
        p.inputStream.readAllBytes()
        p.waitFor(30, TimeUnit.SECONDS)
        check(p.exitValue() == 0) { "git ${args.joinToString(" ")} failed" }
    }

    @Test
    fun `reads HEAD of a git repository`(@TempDir root: Path) {
        git(root, "init", "-q")
        git(root, "-c", "user.email=t@t", "-c", "user.name=t", "commit", "-q", "--allow-empty", "-m", "init")
        val head = getWorkspaceHead(root.toString())
        assertNotNull(head)
        assertEquals(40, head!!.length)
        assertFalse(isRefDrifted(head, "  $head\n"))
        assertTrue(isRefDrifted(head, "0000000"))
    }

    @Test
    fun `returns null outside a git repository`(@TempDir root: Path) {
        assertNull(getWorkspaceHead(root.toString()))
    }
}

class WorkspacePathTest {
    @Test
    fun `resolves paths inside the workspace`() {
        assertEquals("/repo/src/a.ts", resolveInWorkspace("/repo", "src/a.ts"))
        assertEquals("/repo/src/a.ts", resolveInWorkspace("/repo", "./src/../src/a.ts"))
        assertEquals("/repo", resolveInWorkspace("/repo", "."))
    }

    @Test
    fun `rejects escapes and absolute paths outside the workspace`() {
        assertNull(resolveInWorkspace("/repo", "../etc/passwd"))
        assertNull(resolveInWorkspace("/repo", "src/../../etc/passwd"))
        assertNull(resolveInWorkspace("/repo", "/etc/passwd"))
        assertNull(resolveInWorkspace("/repo", "../repo-secrets/key"))
    }

    @Test
    fun `shows workspace-relative paths with forward slashes`() {
        assertEquals(".codewalk/a.codewalk.json", toWorkspaceRelativePath("/repo", "/repo/.codewalk/a.codewalk.json"))
        assertEquals("/other/a.json", toWorkspaceRelativePath("/repo", "/other/a.json"))
        assertEquals("/repo/a.json", toWorkspaceRelativePath(null, "/repo/a.json"))
    }
}

class AttemptStoreTest {
    private val root = "/repo"
    private val walk = "/repo/.codewalk/a.codewalk.json"

    @Test
    fun `records and returns the last attempt for the same ref`() {
        val store = AttemptStore()
        store.record(root, walk, "abc", 100, QuizScore(3, 5, true))
        assertEquals(AttemptSummary(100, 3, 5, true), store.get(root, walk, "abc"))
    }

    @Test
    fun `overwrites the previous attempt`() {
        val store = AttemptStore()
        store.record(root, walk, "abc", 100, QuizScore(3, 5, true))
        store.record(root, walk, "abc", 200, QuizScore(1, 5, false))
        assertEquals(AttemptSummary(200, 1, 5, false), store.get(root, walk, "abc"))
    }

    @Test
    fun `treats an attempt for another ref as missing`() {
        val store = AttemptStore()
        store.record(root, walk, "abc", 100, QuizScore(3, 5, true))
        assertNull(store.get(root, walk, "def"))
    }

    @Test
    fun `clears an attempt and keys by workspace-relative path`() {
        val store = AttemptStore()
        store.record(root, walk, "abc", 100, QuizScore(3, 5, true))
        assertEquals(setOf(".codewalk/a.codewalk.json"), store.state.attempts.keys)
        store.clear(root, walk)
        assertNull(store.get(root, walk, "abc"))
        store.clear(root, walk)
    }

    @Test
    fun `persisted state is a snapshot that later writes do not mutate`() {
        val store = AttemptStore()
        store.record(root, walk, "abc", 100, QuizScore(3, 5, true))
        val snapshot = store.state
        store.clear(root, walk)
        assertEquals(setOf(".codewalk/a.codewalk.json"), snapshot.attempts.keys)
    }

    @Test
    fun `restores persisted state`() {
        val saved = AttemptStore().apply { record(root, walk, "abc", 100, QuizScore(3, 5, true)) }.state
        val restored = AttemptStore().apply { loadState(saved) }
        assertEquals(AttemptSummary(100, 3, 5, true), restored.get(root, walk, "abc"))
    }
}
