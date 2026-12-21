/**
 * IDE 介面文案(動作名稱、JCEF 說明面板)的 bundle,跟著 IDE 語言包切換。
 * host 要送進 webview 的文案改走 [HostText],語言規則和 webview 一致。
 */
package com.properworkstudio.codewalk

import com.intellij.DynamicBundle
import org.jetbrains.annotations.PropertyKey

/** `messages/CodeWalkBundle.properties` 的存取點。 */
object CodeWalkBundle : DynamicBundle(CodeWalkBundle::class.java, HostText.BUNDLE) {
    /** 取文案;沒有參數時不經 MessageFormat,單引號原樣保留。 */
    fun message(@PropertyKey(resourceBundle = HostText.BUNDLE) key: String, vararg params: Any): String =
        getMessage(key, *params)
}
