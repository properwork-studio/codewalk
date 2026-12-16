/** 自檢對象的優先順序,逐筆對應 `src/selfCheckTarget.test.ts`。 */
package com.properworkstudio.codewalk.selfcheck

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SelfCheckTargetTest {
    @Test
    fun `prefers the active editor when it is a codewalk json file`() {
        assertEquals(
            SelfCheckTarget.ActiveEditor("/repo/.codewalk/a.codewalk.json"),
            determineSelfCheckTarget("/repo/.codewalk/a.codewalk.json", "/repo/.codewalk/b.codewalk.json"),
        )
    }

    @Test
    fun `falls back to the playing walk when the active editor is not a walk file`() {
        assertEquals(
            SelfCheckTarget.PlayingWalk("/repo/.codewalk/b.codewalk.json"),
            determineSelfCheckTarget("/repo/src/viewProvider.ts", "/repo/.codewalk/b.codewalk.json"),
        )
    }

    @Test
    fun `falls back to the playing walk when there is no active editor`() {
        assertEquals(
            SelfCheckTarget.PlayingWalk("/repo/.codewalk/b.codewalk.json"),
            determineSelfCheckTarget(null, "/repo/.codewalk/b.codewalk.json"),
        )
    }

    @Test
    fun `asks the reader to pick when neither is available`() {
        assertEquals(SelfCheckTarget.NeedsSelection, determineSelfCheckTarget(null, null))
        assertEquals(SelfCheckTarget.NeedsSelection, determineSelfCheckTarget("/repo/src/viewProvider.ts", null))
    }
}
