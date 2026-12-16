/** 自檢核心在一致性 fixture 之外的部分:真實 git 查詢、工具層級失敗、schema 錯誤路徑的取法。 */
package com.properworkstudio.codewalk.selfcheck

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.TimeUnit

class SelfCheckTest {
    private fun git(dir: Path, vararg args: String) {
        val p = ProcessBuilder("git", *args).directory(dir.toFile()).redirectErrorStream(true).start()
        p.inputStream.readAllBytes()
        p.waitFor(30, TimeUnit.SECONDS)
        check(p.exitValue() == 0) { "git ${args.joinToString(" ")} failed" }
    }

    @Test
    fun `default git queries report not-a-repo outside git`(@TempDir root: Path) {
        val queries = gitQueriesFor(root.toString())
        assertFalse(queries.isRepo())
        assertFalse(queries.commitExists("HEAD"))
        assertNull(queries.head())
    }

    @Test
    fun `default git queries read a real repository`(@TempDir root: Path) {
        git(root, "init", "-q")
        git(root, "-c", "user.email=t@t", "-c", "user.name=t", "commit", "-q", "--allow-empty", "-m", "init")
        val queries = gitQueriesFor(root.toString())
        assertTrue(queries.isRepo())
        val head = queries.head()!!
        assertEquals(40, head.length)
        assertTrue(queries.commitExists(head))
        assertFalse(queries.commitExists("0000000000000000000000000000000000000000"))
    }

    @Test
    fun `a missing walk file is a tool failure, not a finding`(@TempDir root: Path) {
        val error = assertThrows(SelfCheckError::class.java) {
            checkWalk(root.resolve("nope.codewalk.json").toString(), root.toString())
        }
        assertEquals(SelfCheckFailure.FILE_NOT_FOUND, error.reason)
    }

    @Test
    fun `schema error paths are recovered from the message prefix`() {
        assertEquals("steps[0].startLine", extractSchemaErrorPath("steps[0].startLine must be a positive integer"))
        assertEquals("title", extractSchemaErrorPath("title must be a non-empty string"))
        assertEquals("", extractSchemaErrorPath("walk file must be a JSON object"))
    }
}
