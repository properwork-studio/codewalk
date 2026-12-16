/** Quiz 計分,移植自 `shared/schema.ts` 的 `resolvePassThreshold` 與 `scoreQuiz`。 */
package com.properworkstudio.codewalk.schema

import kotlin.math.ceil

/** 一次作答的計分結果。 */
data class QuizScore(val score: Int, val total: Int, val passed: Boolean)

/** 及格所需的答對題數:導讀自訂的 `passThreshold`,否則為簡單多數 `ceil(n/2)`。 */
fun resolvePassThreshold(walk: CodewalkFile): Int = walk.passThreshold ?: ceil(walk.quiz.size / 2.0).toInt()

/**
 * 依導讀的 quiz 計分。
 *
 * @param answers 每題選的選項索引,和 `walk.quiz` 依索引對齊;未作答以 -1 表示。
 * 任何不合法的索引都等同未作答,因為它不可能等於 `correctIndex`。
 */
fun scoreQuiz(walk: CodewalkFile, answers: List<Double>): QuizScore {
    val total = walk.quiz.size
    val score = walk.quiz.withIndex().count { (i, q) -> answers.getOrNull(i) == q.correctIndex.toDouble() }
    return QuizScore(score, total, score >= resolvePassThreshold(walk))
}
