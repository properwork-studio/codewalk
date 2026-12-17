/**
 * JetBrains 版 `open` 請求的兩個進入點與共用的路由流程(jetbrains-agent-bridge design.md 決策 1–4)。
 *
 * - 主要入口:IDE 內建 web server 的 `GET /api/codewalk/open?walk=…&step=…&project=…`。跨平台,
 *   `curl` 一行就能觸發,不必知道 IDE 的 app 名稱。
 * - 次要入口:`jetbrains://<product>/codewalk/open?…`。作業系統層只有 Toolbox 註冊了這個 scheme;
 *   沒裝 Toolbox 的 macOS 可用 `open -a "<IDE app>" "jetbrains://…"` 直接送給 IDE(spike 實測)。
 *
 * 兩者都只把參數交給 [parseOpenRequest] → [dispatchOpenRequest]。路由錯誤在面板開啟前就判定,
 * 以 IDE 通知顯示;導讀檔不存在或格式錯誤則照常在面板裡顯示,與讀者手動開壞檔相同。
 */
package com.properworkstudio.codewalk

import com.intellij.DynamicBundle
import com.intellij.ide.impl.ProjectUtil
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.JBProtocolCommand
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectManager
import io.netty.buffer.Unpooled
import io.netty.channel.ChannelHandlerContext
import io.netty.handler.codec.http.DefaultFullHttpResponse
import io.netty.handler.codec.http.FullHttpRequest
import io.netty.handler.codec.http.HttpHeaderNames
import io.netty.handler.codec.http.HttpResponseStatus
import io.netty.handler.codec.http.HttpVersion
import io.netty.handler.codec.http.QueryStringDecoder
import org.jetbrains.ide.RestService
import java.nio.file.Files
import java.nio.file.Path

/** [dispatchOpenRequest] 的結果;HTTP 入口據此決定狀態碼,讓 agent 在終端機看得到成敗。 */
sealed class OpenOutcome {
    data object Opened : OpenOutcome()

    /** 已經用 IDE 通知告訴讀者;[message] 同時回給呼叫端。 */
    data class Rejected(val message: String) : OpenOutcome()
}

/**
 * 依路由規則把 [request] 交給目標專案的面板。可在任何執行緒呼叫。
 *
 * `walk` 在所有已開啟專案下都會逸出時,先以「無效的導讀路徑」擋下——否則它會被當成「沒有專案有這份導讀」,
 * 錯誤訊息會誤導讀者。
 */
fun dispatchOpenRequest(request: OpenRequest): OpenOutcome {
    val text = HostText(resolveLocale(DynamicBundle.getLocale().toLanguageTag()))
    val projects = ProjectManager.getInstance().openProjects.filter { !it.isDisposed && it.basePath != null }
    if (projects.isEmpty()) return reject(null, text.t("host.noWorkspace"))

    val resolved = projects.associateWith { resolveInWorkspace(it.basePath!!, request.walk) }
    if (resolved.values.all { it == null }) return reject(null, text.t("host.invalidWalkPath", mapOf("path" to request.walk)))

    val history = ProjectFocusHistory.getInstance()
    val candidates = projects.map { p ->
        ProjectCandidate(p.basePath!!, resolved[p]?.let { Files.isRegularFile(Path.of(it)) } == true, history.lastFocusedAt(p))
    }
    return when (val route = selectTargetProject(request.project, candidates, currentNodePlatform())) {
        RouteResult.NotOpen -> reject(null, text.t("uri.projectNotOpen", mapOf("project" to request.project.orEmpty())))
        RouteResult.WalkNotFound -> reject(null, text.t("uri.walkNotFound", mapOf("walk" to request.walk)))
        is RouteResult.Target -> {
            val project = projects.first { it.basePath == route.root }
            val absPath = resolved[project] ?: return reject(project, text.t("host.invalidWalkPath", mapOf("path" to request.walk)))
            // 外部程序觸發的開啟:把目標專案視窗帶到前景,讀者才看得到結果
            ApplicationManager.getApplication().invokeLater { ProjectUtil.focusProjectWindow(project, true) }
            WalkPlayerController.getInstance(project).openFromUri(absPath, request.stepIndex)
            OpenOutcome.Opened
        }
    }
}

private fun reject(project: Project?, message: String): OpenOutcome {
    NotificationGroupManager.getInstance()
        .getNotificationGroup("CodeWalk")
        .createNotification(message, NotificationType.ERROR)
        .notify(project)
    return OpenOutcome.Rejected(message)
}

/** 主要入口:`GET http://127.0.0.1:<內建 server port>/api/codewalk/open?…`。 */
class OpenWalkRestService : RestService() {
    override fun getServiceName(): String = "codewalk"

    override fun execute(urlDecoder: QueryStringDecoder, request: FullHttpRequest, context: ChannelHandlerContext): String? {
        // 自己解析原始 query,和 jetbrains:// 入口與 VS Code 走同一套解碼規則(`+` 視為空白等)
        val uri = request.uri()
        val path = urlDecoder.path().removePrefix("/$PREFIX/${getServiceName()}")
        val query = uri.substringAfter('?', "")
        val (status, body) = when (val parsed = parseOpenRequest(path, parseQuery(query))) {
            null -> HttpResponseStatus.BAD_REQUEST to "Expected /api/codewalk/open?walk=<repo-relative path>[&step=<0-based index>][&project=<absolute path>]"
            else -> when (val outcome = dispatchOpenRequest(parsed)) {
                OpenOutcome.Opened -> HttpResponseStatus.OK to "ok"
                is OpenOutcome.Rejected -> HttpResponseStatus.NOT_FOUND to outcome.message
            }
        }
        val response = DefaultFullHttpResponse(HttpVersion.HTTP_1_1, status, Unpooled.copiedBuffer("$body\n", Charsets.UTF_8))
        response.headers().set(HttpHeaderNames.CONTENT_TYPE, "text/plain; charset=utf-8")
        sendResponse(request, context, response)
        return null
    }
}

/** 次要入口:`jetbrains://<product>/codewalk/open?…`。 */
class OpenWalkProtocolCommand : JBProtocolCommand("codewalk") {
    override suspend fun execute(target: String?, parameters: Map<String, String>, fragment: String?): String? {
        val parsed = parseOpenRequest("/${target.orEmpty()}", parameters) ?: return null
        dispatchOpenRequest(parsed)
        // 錯誤已經用 CodeWalk 的通知顯示;回傳 null,避免平台再跳一則重複的錯誤
        return null
    }
}
