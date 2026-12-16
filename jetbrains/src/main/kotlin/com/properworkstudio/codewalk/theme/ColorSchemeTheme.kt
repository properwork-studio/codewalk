/**
 * 把編輯器 color scheme 轉成 webview 的 Shiki 吃得下的 TextMate scope 規則
 * (`ResolvedEditorTheme`),沿用既有的 `themeChanged` 訊息,webview 不用改(design.md 決策 5)。
 *
 * 只用 `DefaultLanguageHighlighterColors` 這類跨語言通用的 key:plugin 只依賴 platform,
 * PyCharm 等 IDE 沒有 Java 模組;通用 key 已涵蓋 spec 要求的六個語法類別。
 */
package com.properworkstudio.codewalk.theme

import com.intellij.openapi.editor.DefaultLanguageHighlighterColors
import com.intellij.openapi.editor.colors.EditorColorsManager
import com.intellij.openapi.editor.colors.TextAttributesKey
import com.intellij.openapi.editor.markup.TextAttributes
import com.intellij.ui.ColorUtil
import com.intellij.ui.JBColor
import com.properworkstudio.codewalk.protocol.ResolvedEditorTheme
import com.properworkstudio.codewalk.protocol.ThemeTokenColorRule
import java.awt.Color
import java.awt.Font
import java.util.concurrent.atomic.AtomicInteger

/** IntelliJ 的通用 highlighter key → TextMate scope。 */
internal val SCOPE_MAP: List<Pair<TextAttributesKey, List<String>>> = listOf(
    DefaultLanguageHighlighterColors.KEYWORD to listOf("keyword", "storage", "storage.type", "storage.modifier"),
    DefaultLanguageHighlighterColors.STRING to listOf("string"),
    DefaultLanguageHighlighterColors.LINE_COMMENT to listOf("comment"),
    DefaultLanguageHighlighterColors.BLOCK_COMMENT to listOf("comment.block"),
    DefaultLanguageHighlighterColors.DOC_COMMENT to listOf("comment.block.documentation"),
    DefaultLanguageHighlighterColors.NUMBER to listOf("constant.numeric"),
    DefaultLanguageHighlighterColors.CONSTANT to listOf("constant", "variable.other.constant"),
    DefaultLanguageHighlighterColors.CLASS_NAME to listOf("entity.name.type", "entity.name.class", "support.class"),
    DefaultLanguageHighlighterColors.INTERFACE_NAME to listOf("entity.name.type.interface"),
    DefaultLanguageHighlighterColors.FUNCTION_DECLARATION to listOf("entity.name.function"),
    DefaultLanguageHighlighterColors.FUNCTION_CALL to listOf("support.function", "meta.function-call entity.name.function"),
    DefaultLanguageHighlighterColors.METADATA to listOf("meta.annotation", "storage.type.annotation"),
    DefaultLanguageHighlighterColors.OPERATION_SIGN to listOf("keyword.operator"),
    DefaultLanguageHighlighterColors.INSTANCE_FIELD to listOf("variable.other.property", "variable.other.member"),
    DefaultLanguageHighlighterColors.STATIC_FIELD to listOf("variable.other.static"),
    DefaultLanguageHighlighterColors.LOCAL_VARIABLE to listOf("variable"),
    DefaultLanguageHighlighterColors.PARAMETER to listOf("variable.parameter"),
    DefaultLanguageHighlighterColors.MARKUP_TAG to listOf("entity.name.tag"),
    DefaultLanguageHighlighterColors.MARKUP_ATTRIBUTE to listOf("entity.other.attribute-name"),
)

private fun hex(color: Color): String = "#" + ColorUtil.toHex(color)

private fun fontStyle(fontType: Int): String? = when {
    fontType and Font.BOLD != 0 && fontType and Font.ITALIC != 0 -> "bold italic"
    fontType and Font.BOLD != 0 -> "bold"
    fontType and Font.ITALIC != 0 -> "italic"
    else -> null
}

/**
 * 轉換規則。第一條是 scope `source` 的預設規則,前景色取 scheme 的預設文字色:對不到的
 * token 會落到它,滿足「沒有對應定義的類別使用 color scheme 的預設文字色」。
 *
 * @param attributes 讀某個 key 在 scheme 中的屬性(含繼承後的結果)
 */
fun buildTokenColors(attributes: (TextAttributesKey) -> TextAttributes?, defaultForeground: Color): List<ThemeTokenColorRule> {
    val rules = mutableListOf(ThemeTokenColorRule(listOf("source"), hex(defaultForeground), null))
    for ((key, scopes) in SCOPE_MAP) {
        val attrs = attributes(key) ?: continue
        val foreground = attrs.foregroundColor?.let(::hex)
        val style = fontStyle(attrs.fontType)
        if (foreground == null && style == null) continue
        rules += ThemeTokenColorRule(scopes, foreground, style)
    }
    return rules
}

private val nameCounter = AtomicInteger()

/**
 * 以目前的 color scheme 產生 [ResolvedEditorTheme]。`name` 每次都不同,因為 Shiki 對同名主題重載是 no-op。
 *
 * @return 讀取失敗時回傳 null,webview 依 kind 套用內建主題(既有的降級路徑)
 */
fun currentEditorTheme(): ResolvedEditorTheme? = try {
    val scheme = EditorColorsManager.getInstance().globalScheme
    ResolvedEditorTheme(
        name = "jetbrains-scheme-${nameCounter.incrementAndGet()}",
        kind = currentEditorKind(),
        tokenColors = buildTokenColors({ scheme.getAttributes(it) }, scheme.defaultForeground),
    )
} catch (_: Exception) {
    null
}

/** 編輯器目前是淺色還是深色(依 color scheme,不依 IDE 外觀,兩者可以不同)。 */
fun currentEditorKind(): String =
    editorKind({ EditorColorsManager.getInstance().globalScheme.defaultBackground }, { JBColor.isBright() })

/**
 * 判定深淺色。讀不到 color scheme 時改依 IDE 外觀判斷——[currentEditorTheme] 已退回 null,
 * 這裡若也拋出例外,整則 `themeChanged` 就送不出去,webview 無從套用預設配色
 * (jetbrains-integration「無法讀取 color scheme」)。
 */
internal fun editorKind(schemeBackground: () -> Color, lafIsBright: () -> Boolean): String {
    val dark = try {
        ColorUtil.isDark(schemeBackground())
    } catch (_: Exception) {
        !lafIsBright()
    }
    return if (dark) "dark" else "light"
}
