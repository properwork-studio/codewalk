/** `selectTargetProject`:jetbrains-integration「URI 開啟請求路由到正確的專案」的五個 scenario,加上路徑正規化。 */
package com.properworkstudio.codewalk

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ProjectRoutingTest {
    private val a = ProjectCandidate(root = "/work/a", walkExists = true, lastFocusedAt = 10)
    private val b = ProjectCandidate(root = "/work/b", walkExists = true, lastFocusedAt = 20)

    @Test
    fun `project parameter picks the matching open project even when another was focused later`() {
        assertEquals(RouteResult.Target("/work/a"), selectTargetProject("/work/a", listOf(a, b), "darwin"))
    }

    @Test
    fun `project parameter pointing at a project that is not open is NotOpen`() {
        assertEquals(RouteResult.NotOpen, selectTargetProject("/work/c", listOf(a, b), "darwin"))
    }

    @Test
    fun `project parameter wins even if that project lacks the walk, so the usual not-found error shows there`() {
        val aWithout = a.copy(walkExists = false)
        assertEquals(RouteResult.Target("/work/a"), selectTargetProject("/work/a", listOf(aWithout, b), "darwin"))
    }

    @Test
    fun `without project, the only project that has the walk is chosen even if another is focused`() {
        val aWithout = a.copy(walkExists = false, lastFocusedAt = 99)
        assertEquals(RouteResult.Target("/work/b"), selectTargetProject(null, listOf(aWithout, b), "darwin"))
    }

    @Test
    fun `without project, several matches pick the most recently focused`() {
        assertEquals(RouteResult.Target("/work/b"), selectTargetProject(null, listOf(a, b), "darwin"))
        assertEquals(RouteResult.Target("/work/a"), selectTargetProject(null, listOf(a.copy(lastFocusedAt = 30), b), "darwin"))
    }

    @Test
    fun `without project, no project having the walk is WalkNotFound`() {
        val none = listOf(a.copy(walkExists = false), b.copy(walkExists = false))
        assertEquals(RouteResult.WalkNotFound, selectTargetProject(null, none, "darwin"))
        assertEquals(RouteResult.WalkNotFound, selectTargetProject(null, emptyList(), "darwin"))
    }

    @Test
    fun `project parameter matches regardless of trailing separator`() {
        assertEquals(RouteResult.Target("/work/a"), selectTargetProject("/work/a/", listOf(a, b), "darwin"))
    }

    @Test
    fun `project parameter matches Windows paths across separator and drive-letter styles`() {
        val win = ProjectCandidate(root = "C:/work/repo", walkExists = true, lastFocusedAt = 1)
        assertEquals(RouteResult.Target("C:/work/repo"), selectTargetProject("c:\\work\\repo\\", listOf(win), "win32"))
    }
}
