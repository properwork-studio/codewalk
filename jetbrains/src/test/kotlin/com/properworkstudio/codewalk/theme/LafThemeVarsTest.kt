/** `LafThemeVars` 的對應表必須涵蓋 `ui/theme.css` 用到的每一個 `--vscode-*` 變數,且全部都有退回值。 */
package com.properworkstudio.codewalk.theme

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Paths

class LafThemeVarsTest {
    private val cssVars: Set<String> = run {
        val css = Files.readString(Paths.get(System.getProperty("codewalk.themeCss") ?: error("codewalk.themeCss is not set")))
        Regex("--vscode-[A-Za-z0-9-]+").findAll(css).map { it.value }.toSet()
    }

    @Test
    fun `maps exactly the variables theme css uses`() {
        assertEquals(cssVars.sorted(), THEME_VARS.map { it.name }.sorted())
        assertEquals(THEME_VARS.size, THEME_VARS.map { it.name }.toSet().size, "duplicate entries")
    }

    @Test
    fun `every variable has a value when no IDE source is available`() {
        for (dark in listOf(true, false)) {
            val vars = resolveThemeVars(dark, sources = null)
            assertEquals(cssVars, vars.keys)
            vars.forEach { (name, value) -> assertTrue(value.isNotBlank(), "$name is blank (dark=$dark)") }
        }
    }

    @Test
    fun `light and dark fallbacks differ where the surface colour matters`() {
        val light = resolveThemeVars(false, null)
        val dark = resolveThemeVars(true, null)
        listOf("--vscode-editor-background", "--vscode-foreground").forEach { assertTrue(light[it] != dark[it], it) }
    }
}
