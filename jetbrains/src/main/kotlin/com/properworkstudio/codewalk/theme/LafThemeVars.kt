/**
 * 把 IDE 外觀主題(Look and Feel)與編輯器 color scheme 轉成 `ui/theme.css` 用到的
 * `--vscode-*` CSS 變數(design.md 決策 4)。`theme.css` 一行都不改,由這裡供值。
 *
 * 表中每一列都寫好淺色與深色退回值:第三方主題缺少某個顏色定義,或來源讀取失敗時,
 * 依 IDE 目前深淺選用,面板不會出現空白或不可讀的區塊(jetbrains-integration
 * 「第三方主題缺少部分顏色定義」)。表的變數集合是否和 `theme.css` 完全相等由
 * `LafThemeVarsTest` 直接讀 css 檔比對——`theme.css` 新增變數而這裡沒補,測試會紅。
 */
package com.properworkstudio.codewalk.theme

import com.intellij.openapi.diff.DiffColors
import com.intellij.openapi.editor.colors.CodeInsightColors
import com.intellij.openapi.editor.colors.EditorColorsManager
import com.intellij.openapi.editor.colors.EditorColorsScheme
import com.intellij.openapi.vcs.FileStatus
import com.intellij.ui.ColorUtil
import com.intellij.ui.JBColor
import com.intellij.ui.scale.JBUIScale
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.NamedColorUtil
import com.intellij.util.ui.UIUtil
import java.awt.Color
import javax.swing.UIManager

/** 取值時可用的來源;測試時不建立,所有變數走退回值。 */
class ThemeSources(val scheme: EditorColorsScheme)

/**
 * 一個 CSS 變數的對應。
 *
 * @param source 從 IDE 取值;回傳 null 或拋例外時改用退回值
 */
class ThemeVar(
    val name: String,
    val lightFallback: String,
    val darkFallback: String,
    val source: (ThemeSources) -> String?,
)

private fun css(color: Color?): String? = color?.let {
    if (it.alpha == 255) "#" + ColorUtil.toHex(it) else "rgba(${it.red}, ${it.green}, ${it.blue}, ${"%.3f".format(java.util.Locale.ROOT, it.alpha / 255.0)})"
}

private fun uiColor(key: String): String? = css(UIManager.getColor(key))

/** 按下/滑過時的顏色:淺色主題略暗、深色主題略亮。 */
private fun hover(color: Color?): String? = color?.let { css(if (JBColor.isBright()) ColorUtil.darker(it, 1) else ColorUtil.brighter(it, 1)) }

private fun quote(family: String): String = "\"" + family.replace("\"", "") + "\""

/** 41 個變數,依名稱排序。來源與退回值的取捨見 design.md 決策 4。 */
val THEME_VARS: List<ThemeVar> = listOf(
    ThemeVar("--vscode-button-background", "#3574F0", "#3574F0") { css(JBUI.CurrentTheme.Button.defaultButtonColorStart()) },
    ThemeVar("--vscode-button-foreground", "#FFFFFF", "#FFFFFF") { uiColor("Button.default.foreground") },
    ThemeVar("--vscode-button-hoverBackground", "#3369D6", "#366ACE") { hover(JBUI.CurrentTheme.Button.defaultButtonColorStart()) },
    ThemeVar("--vscode-button-secondaryBackground", "#FFFFFF", "#2B2D30") { css(JBUI.CurrentTheme.Button.buttonColorStart()) },
    ThemeVar("--vscode-button-secondaryForeground", "#000000", "#DFE1E5") { uiColor("Button.foreground") },
    ThemeVar("--vscode-button-secondaryHoverBackground", "#F7F8FA", "#393B40") { hover(JBUI.CurrentTheme.Button.buttonColorStart()) },
    ThemeVar("--vscode-charts-purple", "#834DF0", "#A571E6") { null },
    ThemeVar("--vscode-descriptionForeground", "#6C707E", "#868A91") { css(UIUtil.getContextHelpForeground()) },
    ThemeVar("--vscode-diffEditor-insertedLineBackground", "#DAF3DA", "#294436") {
        css(it.scheme.getAttributes(DiffColors.DIFF_INSERTED)?.backgroundColor)
    },
    ThemeVar("--vscode-diffEditor-removedLineBackground", "#F8DFDF", "#484A4A") {
        css(it.scheme.getAttributes(DiffColors.DIFF_DELETED)?.backgroundColor)
    },
    ThemeVar("--vscode-editor-background", "#FFFFFF", "#1E1F22") { css(it.scheme.defaultBackground) },
    ThemeVar("--vscode-editor-font-family", "\"JetBrains Mono\", monospace", "\"JetBrains Mono\", monospace") {
        quote(it.scheme.editorFontName) + ", monospace"
    },
    ThemeVar("--vscode-editor-foreground", "#080808", "#BCBEC4") { css(it.scheme.defaultForeground) },
    // 不接 IDE 的 tooltip 顏色:新版 UI 的 Light 主題 tooltip 是深底,展開的術語卡會變成深底深字。
    // VS Code 的 hover widget 在淺色主題是淺底,對應到 IntelliJ 的 popup 才對
    ThemeVar("--vscode-editorHoverWidget-background", "#F7F8FA", "#2B2D30") { css(JBUI.CurrentTheme.Popup.BACKGROUND) },
    ThemeVar("--vscode-editorHoverWidget-border", "#DFE1E5", "#43454A") { css(JBUI.CurrentTheme.Popup.borderColor(true)) },
    ThemeVar("--vscode-editorHoverWidget-foreground", "#000000", "#DFE1E5") { css(UIUtil.getLabelForeground()) },
    ThemeVar("--vscode-editorWarning-foreground", "#C29E4A", "#E0A800") {
        css(it.scheme.getAttributes(CodeInsightColors.WARNINGS_ATTRIBUTES)?.effectColor)
    },
    ThemeVar("--vscode-editorWidget-background", "#FFFFFF", "#2B2D30") { css(JBUI.CurrentTheme.Popup.BACKGROUND) },
    ThemeVar("--vscode-editorWidget-border", "#EBECF0", "#1E1F22") { css(JBColor.border()) },
    ThemeVar("--vscode-errorForeground", "#E55765", "#DB5C5C") { css(NamedColorUtil.getErrorForeground()) },
    ThemeVar("--vscode-focusBorder", "#3574F0", "#3574F0") { css(JBUI.CurrentTheme.Focus.focusColor()) },
    ThemeVar("--vscode-font-family", "system-ui, sans-serif", "system-ui, sans-serif") {
        quote(UIUtil.getLabelFont().family) + ", system-ui, sans-serif"
    },
    ThemeVar("--vscode-font-size", "13px", "13px") {
        // 字型大小已含 IDE 縮放,JCEF 自己也會依螢幕縮放,所以要換回未縮放的值
        "${Math.round(UIUtil.getLabelFont().size2D / JBUIScale.scale(1f))}px"
    },
    ThemeVar("--vscode-foreground", "#000000", "#DFE1E5") { css(UIUtil.getLabelForeground()) },
    ThemeVar("--vscode-gitDecoration-addedResourceForeground", "#067D17", "#73BD79") { css(FileStatus.ADDED.color) },
    ThemeVar("--vscode-gitDecoration-deletedResourceForeground", "#C42C2C", "#F75464") { css(FileStatus.DELETED.color) },
    ThemeVar("--vscode-icon-foreground", "#6C707E", "#CED0D6") { uiColor("Label.foreground") },
    ThemeVar("--vscode-inputValidation-errorBackground", "#FFF7F7", "#3B2C2D") {
        css(JBUI.CurrentTheme.Validator.errorBackgroundColor())
    },
    ThemeVar("--vscode-inputValidation-errorForeground", "#000000", "#DFE1E5") { css(UIUtil.getLabelForeground()) },
    ThemeVar("--vscode-list-activeSelectionBackground", "#D5E1FF", "#2E436E") { css(UIUtil.getListSelectionBackground(true)) },
    ThemeVar("--vscode-list-activeSelectionForeground", "#000000", "#DFE1E5") { css(UIUtil.getListSelectionForeground(true)) },
    ThemeVar("--vscode-list-hoverBackground", "#EDF3FF", "#25324D") { css(JBUI.CurrentTheme.List.Hover.background(true)) },
    ThemeVar("--vscode-menu-background", "#FFFFFF", "#2B2D30") { css(JBUI.CurrentTheme.Popup.BACKGROUND) },
    ThemeVar("--vscode-menu-foreground", "#000000", "#DFE1E5") { uiColor("PopupMenu.foreground") },
    ThemeVar("--vscode-panel-border", "#EBECF0", "#1E1F22") { css(JBColor.border()) },
    ThemeVar("--vscode-testing-iconFailed", "#E55765", "#DB5C5C") { null },
    ThemeVar("--vscode-testing-iconPassed", "#208A3C", "#5FB865") { null },
    ThemeVar("--vscode-textCodeBlock-background", "rgba(0, 0, 0, 0.06)", "rgba(255, 255, 255, 0.08)") { null },
    ThemeVar("--vscode-textLink-activeForeground", "#2E55A3", "#6D9FFF") { css(JBUI.CurrentTheme.Link.Foreground.HOVERED) },
    ThemeVar("--vscode-textLink-foreground", "#2E55A3", "#548AF7") { css(JBUI.CurrentTheme.Link.Foreground.ENABLED) },
    ThemeVar("--vscode-textPreformat-foreground", "#080808", "#BCBEC4") { css(it.scheme.defaultForeground) },
)

/**
 * 算出全部變數的值。
 *
 * @param sources null 時(例如單元測試)一律使用退回值
 */
fun resolveThemeVars(dark: Boolean, sources: ThemeSources?): Map<String, String> = THEME_VARS.associate { v ->
    val fallback = if (dark) v.darkFallback else v.lightFallback
    val value = sources?.let {
        try {
            v.source(it)
        } catch (_: Exception) {
            null
        }
    }
    v.name to (value?.takeIf { s -> s.isNotBlank() } ?: fallback)
}

/** 以 IDE 目前的外觀與 color scheme 算出全部變數。必須在 EDT 或可讀取 UI 狀態的執行緒呼叫。 */
fun currentThemeVars(): Map<String, String> =
    resolveThemeVars(!JBColor.isBright(), ThemeSources(EditorColorsManager.getInstance().globalScheme))
