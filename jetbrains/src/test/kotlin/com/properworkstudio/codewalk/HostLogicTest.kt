/** 不在一致性 fixture 範圍內的 host 純邏輯:讀檔列表、ref 漂移、路徑圍堵、作答紀錄。 */
package com.properworkstudio.codewalk

import com.properworkstudio.codewalk.protocol.AttemptSummary
import com.properworkstudio.codewalk.protocol.WalkProgressSummary
import com.properworkstudio.codewalk.schema.QuizScore
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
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
        val files = listWalkFiles(root.toString(), getAttempt = { _, ref -> AttemptSummary(1, 1, 1, ref == "abc") })
        assertEquals(true, files.single().lastAttempt?.passed)
    }

    @Test
    fun `attaches progress only when the store has one for the walk's ref`(@TempDir root: Path) {
        val dir = Files.createDirectories(root.resolve(".codewalk"))
        Files.writeString(dir.resolve("a.codewalk.json"), VALID_WALK)
        Files.writeString(dir.resolve("b.codewalk.json"), """{"title":"broken"}""")
        val store = ProgressStore()
        store.record(root.toString(), dir.resolve("a.codewalk.json").toString(), "abc", 3)
        store.record(root.toString(), dir.resolve("b.codewalk.json").toString(), "abc", 1)
        val files = listWalkFiles(root.toString(), getProgress = { path, ref -> store.get(root.toString(), path, ref) })
        assertEquals(WalkProgressSummary(3), files[0].progress)
        assertNull(files[1].progress)

        store.record(root.toString(), dir.resolve("a.codewalk.json").toString(), "old-ref", 3)
        val stale = listWalkFiles(root.toString(), getProgress = { path, ref -> store.get(root.toString(), path, ref) })
        assertNull(stale[0].progress)
        assertFalse(stale[0].toJson().containsKey("progress"))
    }

    @Test
    fun `resume step falls back to the first step and clamps to the last one`() {
        assertEquals(0, resumeStepIndex(null, 5))
        assertEquals(3, resumeStepIndex(WalkProgressSummary(3), 5))
        assertEquals(4, resumeStepIndex(WalkProgressSummary(12), 5))
        assertEquals(0, resumeStepIndex(WalkProgressSummary(-1), 5))
    }

    @Test
    fun `returns an empty list when the walk directory is missing`(@TempDir root: Path) {
        assertEquals(emptyList<Any>(), listWalkFiles(root.toString()))
    }

    // 納入、排除與排序的規則由 tests/conformance/walk-discovery 鎖住;以下只測依賴作業系統的行為。

    @Test
    fun `does not follow directory symlinks, so a loop back to the root terminates`(@TempDir root: Path) {
        val dir = Files.createDirectories(root.resolve(".codewalk"))
        val docs = Files.createDirectories(root.resolve("docs"))
        Files.writeString(dir.resolve("a.codewalk.json"), VALID_WALK)
        Files.createSymbolicLink(docs.resolve("loop"), root)
        Files.createSymbolicLink(docs.resolve("loop.codewalk.json"), root)
        assertEquals(listOf(dir.resolve("a.codewalk.json").toString()), findCodewalkFiles(root.toString()))
    }

    @Test
    fun `enters the root walk directory even when it is itself a symlink`(@TempDir root: Path, @TempDir elsewhere: Path) {
        val sub = Files.createDirectories(elsewhere.resolve("sub"))
        Files.writeString(sub.resolve("a.codewalk.json"), VALID_WALK)
        Files.createSymbolicLink(root.resolve(".codewalk"), elsewhere)
        assertEquals(listOf(root.resolve(".codewalk/sub/a.codewalk.json").toString()), findCodewalkFiles(root.toString()))
    }

    @Test
    fun `lists symlinks that point to files`(@TempDir root: Path, @TempDir elsewhere: Path) {
        val real = Files.writeString(elsewhere.resolve("real.json"), VALID_WALK)
        Files.createSymbolicLink(root.resolve("linked.codewalk.json"), real)
        assertEquals(listOf(root.resolve("linked.codewalk.json").toString()), findCodewalkFiles(root.toString()))
    }

    @Test
    fun `skips an unreadable directory and lists an unreadable file by name`(@TempDir root: Path) {
        val locked = Files.createDirectories(root.resolve("locked"))
        Files.writeString(locked.resolve("x.codewalk.json"), VALID_WALK)
        Files.writeString(root.resolve("a.codewalk.json"), VALID_WALK)
        val unreadable = Files.writeString(root.resolve("b.codewalk.json"), VALID_WALK)
        // Windows 沒有 POSIX 權限,root 則不受權限限制,兩者都做不出「讀不到」的情境
        assumeTrue(locked.toFile().setReadable(false) && !Files.isReadable(locked))
        assumeTrue(unreadable.toFile().setReadable(false) && !Files.isReadable(unreadable))
        try {
            assertEquals(listOf("導讀 A", "b.codewalk.json"), listWalkFiles(root.toString()).map { it.title })
        } finally {
            locked.toFile().setReadable(true)
        }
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

class ProgressStoreTest {
    private val root = "/repo"
    private val walkA = "/repo/.codewalk/a.codewalk.json"
    private val walkB = "/repo/.codewalk/b.codewalk.json"

    @Test
    fun `records and returns the step for the same ref`() {
        val store = ProgressStore()
        store.record(root, walkA, "abc", 3)
        assertEquals(WalkProgressSummary(3), store.get(root, walkA, "abc"))
        store.record(root, walkA, "abc", 5)
        assertEquals(WalkProgressSummary(5), store.get(root, walkA, "abc"))
    }

    @Test
    fun `treats progress for another ref as missing`() {
        val store = ProgressStore()
        store.record(root, walkA, "abc", 3)
        assertNull(store.get(root, walkA, "def"))
    }

    @Test
    fun `keeps progress of different walks apart`() {
        val store = ProgressStore()
        store.record(root, walkA, "abc", 12)
        store.record(root, walkB, "abc", 3)
        assertEquals(WalkProgressSummary(12), store.get(root, walkA, "abc"))
        assertEquals(WalkProgressSummary(3), store.get(root, walkB, "abc"))
    }

    @Test
    fun `clears progress and keys by workspace-relative path`() {
        val store = ProgressStore()
        store.record(root, walkA, "abc", 3)
        assertEquals(setOf(".codewalk/a.codewalk.json"), store.state.progress.keys)
        store.clear(root, walkA)
        assertNull(store.get(root, walkA, "abc"))
        store.clear(root, walkA)
    }

    @Test
    fun `persisted state is a snapshot that later writes do not mutate`() {
        val store = ProgressStore()
        store.record(root, walkA, "abc", 3)
        val snapshot = store.state
        store.clear(root, walkA)
        assertEquals(setOf(".codewalk/a.codewalk.json"), snapshot.progress.keys)
    }

    @Test
    fun `restores persisted state`() {
        val saved = ProgressStore().apply { record(root, walkA, "abc", 3) }.state
        val restored = ProgressStore().apply { loadState(saved) }
        assertEquals(WalkProgressSummary(3), restored.get(root, walkA, "abc"))
    }
}
