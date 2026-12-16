// JetBrains 版 CodeWalk 的 Gradle 專案(design.md 決策 1)。
// webview bundle 不在這裡,由 build.gradle.kts 從 repo 根目錄的 dist/ 取用。

plugins {
    // 讓 Kotlin toolchain 在本機沒有 JDK 21 時自動下載
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "codewalk"
