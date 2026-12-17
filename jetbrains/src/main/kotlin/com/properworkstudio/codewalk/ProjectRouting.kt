/**
 * URI 開啟請求要交給哪個已開啟的專案(jetbrains-agent-bridge design.md 決策 3)。JetBrains 版專屬:
 * VS Code 一個視窗只有一個 workspace,URI 天生只會送到那個視窗,沒有路由問題。
 *
 * 純函式;專案清單、檔案是否存在、聚焦時間由呼叫端從 IDE 取得。
 */
package com.properworkstudio.codewalk

/** 一個已開啟專案在路由時需要的資訊。 */
data class ProjectCandidate(
    /** `project.basePath`。 */
    val root: String,
    /** 這個專案底下是否存在 `walk` 參數所指的檔案。 */
    val walkExists: Boolean,
    /** 最後一次取得焦點的時間;只用來比大小,單位不重要。 */
    val lastFocusedAt: Long,
)

/** 路由結果。 */
sealed class RouteResult {
    /** 交給根目錄為 [root] 的專案開啟。 */
    data class Target(val root: String) : RouteResult()

    /** `project` 參數指向的專案沒有開啟;只提示,不替讀者開專案。 */
    data object NotOpen : RouteResult()

    /** 沒帶 `project`,且沒有任何已開啟專案有這份導讀。 */
    data object WalkNotFound : RouteResult()
}

/**
 * 有 [projectParam] 時只看根目錄是否相符(以探索檔同一套規則正規化後比對);相符的專案裡沒有這份導讀時
 * 照樣交給它,讓讀者在該專案看到與手動開壞檔相同的「找不到檔案」錯誤。沒帶時在有這份導讀的專案中選:
 * 恰有一個就用它,多個就取最近聚焦的。
 *
 * @param platform Node 的 `process.platform` 值,決定路徑正規化規則(見 [normalizeWorkspaceRoot])
 */
fun selectTargetProject(projectParam: String?, candidates: List<ProjectCandidate>, platform: String): RouteResult {
    if (projectParam != null) {
        val wanted = normalizeWorkspaceRoot(projectParam, platform)
        val match = candidates.firstOrNull { normalizeWorkspaceRoot(it.root, platform) == wanted }
        return if (match != null) RouteResult.Target(match.root) else RouteResult.NotOpen
    }
    val best = candidates.filter { it.walkExists }.maxByOrNull { it.lastFocusedAt } ?: return RouteResult.WalkNotFound
    return RouteResult.Target(best.root)
}
