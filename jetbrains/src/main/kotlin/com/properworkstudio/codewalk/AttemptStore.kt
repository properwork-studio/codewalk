/**
 * Quiz 作答紀錄的持久化,移植自 `src/attemptStore.ts`。
 *
 * 存進專案的 workspace 檔(`.idea/workspace.xml`,通常不進版控),和 VS Code 版的
 * workspaceState 對應。以導讀的相對路徑為索引,每份導讀只保留最後一次作答,
 * 讓專案換目錄後紀錄仍對得上。
 */
package com.properworkstudio.codewalk

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.StoragePathMacros
import com.properworkstudio.codewalk.protocol.AttemptSummary
import com.properworkstudio.codewalk.schema.QuizScore

/** 單筆作答紀錄。欄位需為可變且有預設值,XML 序列化才讀寫得了。 */
class AttemptRecord {
    var ref: String = ""
    var at: Long = 0
    var score: Int = 0
    var total: Int = 0
    var passed: Boolean = false
}

/** 持久化的狀態:相對路徑 → 最後一次作答。 */
class AttemptStoreState {
    var attempts: MutableMap<String, AttemptRecord> = LinkedHashMap()
}

/** 專案層級的作答紀錄 service;每個專案視窗各自一份。 */
@Service(Service.Level.PROJECT)
@State(name = "CodeWalkQuizAttempts", storages = [Storage(StoragePathMacros.WORKSPACE_FILE)])
class AttemptStore : PersistentStateComponent<AttemptStoreState> {
    private var state = AttemptStoreState()

    /** 回傳複本:IDE 在背景執行緒序列化時,不會撞上同時進行的 [record]/[clear]。 */
    @Synchronized
    override fun getState(): AttemptStoreState = AttemptStoreState().also { copy ->
        copy.attempts = LinkedHashMap(state.attempts)
    }

    @Synchronized
    override fun loadState(state: AttemptStoreState) {
        this.state = state
    }

    /**
     * 記下一次作答,覆蓋該導讀先前的紀錄。
     *
     * @param ref 作答當下導讀的 ref;之後 [get] 用它判斷紀錄是否仍適用
     * @param at 作答完成時間(Unix 毫秒)
     */
    @Synchronized
    fun record(workspaceRoot: String, absolutePath: String, ref: String, at: Long, score: QuizScore) {
        state.attempts[relativePath(workspaceRoot, absolutePath)] = AttemptRecord().also {
            it.ref = ref
            it.at = at
            it.score = score.score
            it.total = score.total
            it.passed = score.passed
        }
    }

    /** 沒有紀錄、或紀錄的 ref 和現行導讀不符(導讀已重新產生)時回傳 null:對著新內容顯示舊分數會誤導讀者。 */
    @Synchronized
    fun get(workspaceRoot: String, absolutePath: String, ref: String): AttemptSummary? {
        val record = state.attempts[relativePath(workspaceRoot, absolutePath)] ?: return null
        if (record.ref != ref) return null
        return AttemptSummary(record.at, record.score, record.total, record.passed)
    }

    /** 刪除該導讀的作答紀錄;沒有紀錄時不做任何事。 */
    @Synchronized
    fun clear(workspaceRoot: String, absolutePath: String) {
        state.attempts.remove(relativePath(workspaceRoot, absolutePath))
    }
}
