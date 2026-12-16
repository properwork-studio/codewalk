/**
 * 工具層級的失敗(自檢本身跑不起來),移植自 `src/selfCheck/errors.ts`。
 *
 * 和 [Finding](導讀裡的問題)必須分開:混在一起的話,指錯路徑時讀者會以為導讀壞了,
 * 跑去「修」一份根本沒被檢查過的檔案。JetBrains 版只有 IDE 入口,repo root 一律取
 * 專案根目錄,所以沒有 TS 版的 `repo-root-not-found`。
 */
package com.properworkstudio.codewalk.selfcheck

/** 自檢無法執行的原因。 */
enum class SelfCheckFailure { FILE_NOT_FOUND }

/** 自檢無法執行;導讀內容的問題一律以 [Finding] 回報,不走這裡。 */
class SelfCheckError(val reason: SelfCheckFailure, message: String) : Exception(message)
