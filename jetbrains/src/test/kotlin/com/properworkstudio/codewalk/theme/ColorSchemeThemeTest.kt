/** color scheme → TextMate scope 規則的轉換:六個語法類別的顏色與 fontStyle,以及預設前景色規則。 */
package com.properworkstudio.codewalk.theme

import com.intellij.openapi.editor.DefaultLanguageHighlighterColors
import com.intellij.openapi.editor.colors.TextAttributesKey
import com.intellij.openapi.editor.markup.TextAttributes
import com.properworkstudio.codewalk.protocol.ThemeTokenColorRule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.awt.Color
import java.awt.Font

class ColorSchemeThemeTest {
    private fun attrs(color: Color?, fontType: Int = Font.PLAIN) = TextAttributes(color, null, null, null, fontType)

    private val scheme: Map<TextAttributesKey, TextAttributes> = mapOf(
        DefaultLanguageHighlighterColors.KEYWORD to attrs(Color(0xCC, 0x78, 0x32), Font.BOLD),
        DefaultLanguageHighlighterColors.STRING to attrs(Color(0x6A, 0x87, 0x59)),
        DefaultLanguageHighlighterColors.LINE_COMMENT to attrs(Color(0x80, 0x80, 0x80), Font.ITALIC),
        DefaultLanguageHighlighterColors.NUMBER to attrs(Color(0x68, 0x97, 0xBB)),
        DefaultLanguageHighlighterColors.CLASS_NAME to attrs(Color(0xA9, 0xB7, 0xC6), Font.BOLD or Font.ITALIC),
        DefaultLanguageHighlighterColors.FUNCTION_DECLARATION to attrs(Color(0xFF, 0xC6, 0x6D)),
        DefaultLanguageHighlighterColors.METADATA to attrs(null),
    )

    private val rules = buildTokenColors({ scheme[it] }, Color(0xBB, 0xBB, 0xBB))

    private fun ruleFor(scope: String): ThemeTokenColorRule = rules.single { scope in it.scope }

    @Test
    fun `default foreground applies to the whole source scope`() {
        assertEquals(ThemeTokenColorRule(listOf("source"), "#bbbbbb", null), rules.first())
    }

    @Test
    fun `maps the six syntax categories with colour and font style`() {
        assertEquals("#cc7832", ruleFor("keyword").foreground)
        assertEquals("bold", ruleFor("keyword").fontStyle)
        assertEquals("#6a8759", ruleFor("string").foreground)
        assertEquals("italic", ruleFor("comment").fontStyle)
        assertEquals("#6897bb", ruleFor("constant.numeric").foreground)
        assertEquals("bold italic", ruleFor("entity.name.type").fontStyle)
        assertEquals("#ffc66d", ruleFor("entity.name.function").foreground)
        assertNull(ruleFor("string").fontStyle)
    }

    @Test
    fun `skips keys the scheme does not define, leaving them to the default rule`() {
        assertEquals(emptyList<ThemeTokenColorRule>(), rules.filter { "meta.annotation" in it.scope || "variable" in it.scope })
    }

    @Test
    fun `falls back to the IDE appearance when the color scheme cannot be read`() {
        assertEquals("dark", editorKind({ error("scheme unavailable") }, { false }))
        assertEquals("light", editorKind({ error("scheme unavailable") }, { true }))
    }

    @Test
    fun `follows the color scheme background when it can be read`() {
        assertEquals("dark", editorKind({ Color(0x1E, 0x1F, 0x22) }, { true }))
        assertEquals("light", editorKind({ Color.WHITE }, { false }))
    }
}
