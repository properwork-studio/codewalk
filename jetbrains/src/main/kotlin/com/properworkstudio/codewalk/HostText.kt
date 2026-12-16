/**
 * host 端要顯示給讀者的文案與介面語言判定。對應 `shared/i18n.ts` 中 host 用到的
 * 部分:`host.*` 與 ask-agent prompt 的骨架。webview 的文案仍由 webview 自己的
 * `shared/i18n.ts` 負責,不經這裡。
 *
 * 文案放在 `messages/CodeWalkBundle{,_zh}.properties`,兩種語言是否和 `shared/i18n.ts`
 * 逐字相同由 Vitest 的 `tests/jetbrainsBundle.test.ts` 把關。
 */
package com.properworkstudio.codewalk

import java.util.Locale
import java.util.ResourceBundle

/** 介面語言。和 TS 版一樣只有兩種:中文一律繁中,其餘英文。 */
enum class UiLocale(val htmlLang: String) {
    ZH_TW("zh-Hant"),
    EN("en"),
}

/**
 * 把 IDE 的語言標籤對應到介面語言:`zh` 開頭一律繁中,其餘(含取不到)英文。
 * 對應 `shared/i18n.ts` 的 `resolveLocale`。
 */
fun resolveLocale(language: String?): UiLocale =
    if (language?.lowercase()?.startsWith("zh") == true) UiLocale.ZH_TW else UiLocale.EN

/**
 * 依介面語言取 host 文案並代入 `{name}` 參數。
 *
 * 不用 IntelliJ 的 `DynamicBundle.message`:那條路徑跟著 IDE 語言包走,但這裡要的是
 * [resolveLocale] 的判定結果,而且佔位符語法是和 TS 版相同的 `{name}`,不是 MessageFormat。
 */
class HostText(val locale: UiLocale) {
    private val bundle: ResourceBundle = ResourceBundle.getBundle(
        BUNDLE,
        if (locale == UiLocale.ZH_TW) Locale.CHINESE else Locale.ROOT,
        HostText::class.java.classLoader,
        ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES),
    )

    /** 找不到對應值的佔位符原樣保留,和 TS 版 `t()` 相同。 */
    fun t(key: String, params: Map<String, Any> = emptyMap()): String {
        val template = bundle.getString(key)
        return PLACEHOLDER.replace(template) { m -> params[m.groupValues[1]]?.toString() ?: m.value }
    }

    companion object {
        const val BUNDLE = "messages.CodeWalkBundle"
        private val PLACEHOLDER = Regex("\\{(\\w+)\\}")
    }
}
