/**
 * 記錄每個專案視窗最後一次取得焦點的先後,給 URI 路由在「多個專案都有這份導讀」時選最近的
 * (jetbrains-agent-bridge design.md 決策 3)。
 *
 * 不直接用 `IdeFocusManager` 的最後聚焦視窗:它只知道最後一個,而最近聚焦的專案可能剛好沒有
 * 這份導讀,這時需要完整的先後順序。
 */
package com.properworkstudio.codewalk

import com.intellij.openapi.application.ApplicationActivationListener
import com.intellij.openapi.application.EDT
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity
import com.intellij.openapi.wm.IdeFrame
import com.intellij.openapi.wm.WindowManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** 各專案的聚焦序號。用遞增計數而非時鐘,同一毫秒內切換視窗也分得出先後。 */
@Service(Service.Level.APP)
class ProjectFocusHistory {
    private val counter = AtomicLong()
    private val focusedAt = ConcurrentHashMap<String, Long>()

    /** 標記 [project] 剛取得焦點。可在任何執行緒呼叫。 */
    fun touch(project: Project) {
        project.basePath?.let { focusedAt[it] = counter.incrementAndGet() }
    }

    /** 最後一次聚焦的序號;從未記錄過時為 0,排在所有記錄過的專案之後。 */
    fun lastFocusedAt(project: Project): Long = project.basePath?.let { focusedAt[it] } ?: 0

    companion object {
        /** 取得 application 層級的實例。 */
        fun getInstance(): ProjectFocusHistory = service()
    }
}

/** 從其他應用程式切回 IDE 時,記錄被帶到前景的專案視窗。 */
class ProjectFocusActivationListener : ApplicationActivationListener {
    override fun applicationActivated(ideFrame: IdeFrame) {
        ideFrame.project?.let { ProjectFocusHistory.getInstance().touch(it) }
    }
}

/** 專案開啟時記錄一次,並監聽該專案 frame 的焦點,捕捉 IDE 內部在專案視窗之間的切換。 */
class ProjectFocusTracker : ProjectActivity {
    override suspend fun execute(project: Project) {
        val history = ProjectFocusHistory.getInstance()
        history.touch(project)
        withContext(Dispatchers.EDT) {
            // frame 隨專案關閉一起釋放,listener 不需要另外移除
            WindowManager.getInstance().getFrame(project)?.addWindowFocusListener(
                object : WindowAdapter() {
                    override fun windowGainedFocus(e: WindowEvent) = history.touch(project)
                },
            )
        }
    }
}
