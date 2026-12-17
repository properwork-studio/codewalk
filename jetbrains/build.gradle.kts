import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType
import org.jetbrains.intellij.platform.gradle.TestFrameworkType
import org.jetbrains.intellij.platform.gradle.models.ProductRelease
import org.jetbrains.kotlin.gradle.dsl.JvmDefaultMode
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

// JetBrains 版 CodeWalk:Kotlin host + 重用 repo 根目錄 ui/ 打包出的 webview(design.md 決策 1)。

plugins {
    id("org.jetbrains.kotlin.jvm") version "2.2.21"
    id("org.jetbrains.intellij.platform") version "2.20.1"
}

group = providers.gradleProperty("pluginGroup").get()
version = providers.gradleProperty("pluginVersion").get()

val repoRoot: File = rootDir.parentFile

kotlin {
    jvmToolchain(21)
    compilerOptions {
        // since-build 242 保證的 Kotlin API 是 1.9,不可呼叫更新版才有的 stdlib API
        apiVersion.set(KotlinVersion.KOTLIN_1_9)
        // 直接使用平台介面的 default method,不產生轉呼叫的相容橋接方法——那些橋接會讓
        // ToolWindowFactory 的 internal/deprecated 方法出現在我們的類別裡,verifyPlugin 判為違規
        jvmDefault.set(JvmDefaultMode.NO_COMPATIBILITY)
    }
}

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    intellijPlatform {
        intellijIdeaCommunity(providers.gradleProperty("platformVersion"))
        // Maven 版的 IDE(runPyCharm)不附執行環境;指定含 JCEF 的 JetBrains Runtime,面板才顯示得出來
        jetbrainsRuntime()
        // 送進終端機用;plugin.xml 以選用依賴宣告,實作只在 codewalk-terminal.xml 註冊
        bundledPlugin("org.jetbrains.plugins.terminal")
        testFramework(TestFrameworkType.Platform)
    }
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    // Platform test framework 在類別載入時需要 JUnit 4
    testRuntimeOnly("junit:junit:4.13.2")
}

intellijPlatform {
    pluginConfiguration {
        ideaVersion {
            sinceBuild = providers.gradleProperty("pluginSinceBuild")
            untilBuild = provider { null }
        }
    }
    // ./gradlew publishPlugin 用;token 只從環境變數讀,不寫進任何檔案。首次上架須在 Marketplace 網頁手動上傳
    publishing {
        token = providers.environmentVariable("PUBLISH_TOKEN")
    }
    // 不設 untilBuild,未來版本的相容性改由這裡把關:最低支援版本 + 最新正式版(design.md 決策 1、Risks)
    pluginVerification {
        ides {
            create(IntelliJPlatformType.IntellijIdeaCommunity, providers.gradleProperty("platformVersion"))
            latest {
                types = listOf(IntelliJPlatformType.IntellijIdea)
                channels = listOf(ProductRelease.Channel.RELEASE)
            }
        }
    }
}

// 在 PyCharm 沙盒裡跑,驗證「非 IDEA 的同平台 IDE」(tasks.md 8.1 的 ★ 項目)。
// 和 runIde 一樣自動下載,不碰本機已安裝的 IDE:./gradlew runPyCharm --args=<專案路徑>
intellijPlatformTesting {
    runIde {
        register("runPyCharm") {
            type = IntelliJPlatformType.PyCharmCommunity
            version = providers.gradleProperty("pyCharmVersion")
            // PyCharm 已合併成單一產品,產品 API 查不到舊版 Community 安裝檔,改取 Maven 上的發行版
            useInstaller = false
        }
        // 在 2025.2 驗證 reworked terminal 的終端機交付(ask-agent-targets Spike S3、8.3、9.3)。
        // ./gradlew runIde2025 --args=<專案路徑>
        register("runIde2025") {
            type = IntelliJPlatformType.IntellijIdeaCommunity
            version = providers.gradleProperty("reworkedTerminalIdeVersion")
        }
    }
}

// 執行 repo 根目錄的 `pnpm build`,產出 dist/webview.js 等檔案。
// 用 -PskipWebviewBuild 可略過(例如 CI 已先跑過 pnpm build)。
val skipWebviewBuild = providers.gradleProperty("skipWebviewBuild").isPresent

val buildWebview by tasks.registering(Exec::class) {
    description = "Builds the shared webview bundle via pnpm build."
    workingDir = repoRoot
    commandLine("pnpm", "build")
    enabled = !skipWebviewBuild
}

tasks.processResources {
    dependsOn(buildWebview)
    from(repoRoot.resolve("dist")) {
        include("webview.js", "webview.css", "codicon.css", "codicon.ttf")
        into("webview")
    }
}

tasks.test {
    useJUnitPlatform()
    // 一致性 fixture 與 theme.css 都在 repo 根目錄,兩版共用(design.md 決策 9)
    systemProperty("codewalk.conformanceDir", repoRoot.resolve("tests/conformance").absolutePath)
    systemProperty("codewalk.themeCss", repoRoot.resolve("ui/theme.css").absolutePath)
    // MCP 工具定義要和 VS Code 版逐字一致,測試直接比對 TS 原始碼的字串(jetbrains-agent-bridge design.md 決策 5)
    systemProperty("codewalk.mcpServerTs", repoRoot.resolve("src/mcpServer.ts").absolutePath)
    inputs.dir(repoRoot.resolve("tests/conformance")).optional()
    inputs.file(repoRoot.resolve("ui/theme.css"))
    inputs.file(repoRoot.resolve("src/mcpServer.ts"))
}
