/**
 * 閱讀進度的持久化,移植自 `src/progressStore.ts`:讀者關掉 IDE 後仍能從上次的步驟接續。
 *
 * 存進專案的 workspace 檔(`.idea/workspace.xml`,通常不進版控),以導讀的相對路徑為索引。
 * 與 [AttemptStore] 結構相同但刻意分開:進度在讀者送出 quiz 時清除,作答紀錄則留著
 * (design.md 決策 1)。
 */
package com.properworkstudio.codewalk

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.StoragePathMacros
import com.properworkstudio.codewalk.protocol.WalkProgressSummary

/**
 * 「接續上次」的起始步驟:沒有進度從第一步開始;導讀改短後留存的步驟超出範圍時夾到最後一步。
 * 對應 `viewProvider.ts` `loadWalk` 的夾值。
 */
fun resumeStepIndex(progress: WalkProgressSummary?, stepCount: Int): Int =
    (progress?.stepIndex ?: 0).coerceIn(0, stepCount - 1)

/** 單筆進度。欄位需為可變且有預設值,XML 序列化才讀寫得了。 */
class ProgressRecord {
    var ref: String = ""
    var stepIndex: Int = 0
}

/** 持久化的狀態:相對路徑 → 最後所在的步驟。 */
class ProgressStoreState {
    var progress: MutableMap<String, ProgressRecord> = LinkedHashMap()
}

/** 專案層級的閱讀進度 service;每個專案視窗各自一份。 */
@Service(Service.Level.PROJECT)
@State(name = "CodeWalkReadingProgress", storages = [Storage(StoragePathMacros.WORKSPACE_FILE)])
class ProgressStore : PersistentStateComponent<ProgressStoreState> {
    private var state = ProgressStoreState()

    /** 回傳複本:IDE 在背景執行緒序列化時,不會撞上同時進行的 [record]/[clear]。 */
    @Synchronized
    override fun getState(): ProgressStoreState = ProgressStoreState().also { copy ->
        copy.progress = LinkedHashMap(state.progress)
    }

    @Synchronized
    override fun loadState(state: ProgressStoreState) {
        this.state = state
    }

    /** 記下讀者目前所在的步驟,覆蓋該導讀先前的進度。每次切換步驟都會呼叫。 */
    @Synchronized
    fun record(workspaceRoot: String, absolutePath: String, ref: String, stepIndex: Int) {
        state.progress[relativePath(workspaceRoot, absolutePath)] = ProgressRecord().also {
            it.ref = ref
            it.stepIndex = stepIndex
        }
    }

    /** 沒有進度、或進度的 ref 與現行導讀不符(導讀已重新產生)時回傳 null:舊的步驟編號對新內容可能指到完全不同的地方。 */
    @Synchronized
    fun get(workspaceRoot: String, absolutePath: String, ref: String): WalkProgressSummary? {
        val record = state.progress[relativePath(workspaceRoot, absolutePath)] ?: return null
        if (record.ref != ref) return null
        return WalkProgressSummary(record.stepIndex)
    }

    /** 刪除該導讀的進度。在讀者送出 quiz(視同走完這一輪)時呼叫;沒有進度時不做任何事。 */
    @Synchronized
    fun clear(workspaceRoot: String, absolutePath: String) {
        state.progress.remove(relativePath(workspaceRoot, absolutePath))
    }
}
