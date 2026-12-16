/**
 * 自檢動作要檢查哪份導讀,移植自 `src/selfCheckTarget.ts`。寫成純函式,優先順序
 * (walk-selfcheck「編輯器內可對導讀執行自檢並看到結果」)才能獨立測試:目前編輯器開著的
 * `.codewalk.json` 優先,其次是面板正在播放的導讀,都沒有才讓讀者選。
 */
package com.properworkstudio.codewalk.selfcheck

/** 自檢對象的決定結果。 */
sealed class SelfCheckTarget {
    data class ActiveEditor(val path: String) : SelfCheckTarget()
    data class PlayingWalk(val path: String) : SelfCheckTarget()
    data object NeedsSelection : SelfCheckTarget()
}

/** 依優先順序決定自檢對象;兩個參數都是絕對路徑,沒有時傳 null。 */
fun determineSelfCheckTarget(activeEditorPath: String?, playingWalkPath: String?): SelfCheckTarget = when {
    activeEditorPath?.endsWith(".codewalk.json") == true -> SelfCheckTarget.ActiveEditor(activeEditorPath)
    playingWalkPath != null -> SelfCheckTarget.PlayingWalk(playingWalkPath)
    else -> SelfCheckTarget.NeedsSelection
}
