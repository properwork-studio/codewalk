/**
 * schema 驗證碰不到的三層(位置、錨定、ref),移植自 `src/selfCheck/checks.ts`。
 *
 * 錨定層直接呼叫播放器自己用的 [checkAnchorAgainstLines]:自檢和播放器對「失準」的判定
 * 絕不能分歧。讀檔沿用 [readLinesOrNull](和 TS 的 `split('\n')` 相同,保留 `\r`、
 * 檔尾換行會多出一個空行),行數才會和 TS 版一致。
 */
package com.properworkstudio.codewalk.selfcheck

import com.properworkstudio.codewalk.checkAnchorAgainstLines
import com.properworkstudio.codewalk.protocol.AnchorStatus
import com.properworkstudio.codewalk.protocol.StaleReason
import com.properworkstudio.codewalk.readLinesOrNull
import com.properworkstudio.codewalk.runGit
import com.properworkstudio.codewalk.schema.CodewalkFile
import com.properworkstudio.codewalk.schema.CodewalkItem

/**
 * ref 層需要的三個 git 事實,綁定在一個 repo root 上。可注入,讓一致性 fixture 以資料描述
 * git 狀態,不必讀 codewalk 自己一直在動的 HEAD(design.md 決策 4)。實際入口一律用 [gitQueriesFor]。
 */
class GitQueries(
    val isRepo: () -> Boolean,
    val commitExists: (ref: String) -> Boolean,
    /** 讀不到 HEAD(例如還沒有任何 commit)時回傳 null。 */
    val head: () -> String?,
)

/** 真正的 git 查詢:每個問題一個 `git` 子程序,任何失敗都視為「否」。會阻塞,必須在背景執行緒呼叫。 */
fun gitQueriesFor(repoRoot: String): GitQueries = GitQueries(
    isRepo = { runGit(repoRoot, "rev-parse", "--is-inside-work-tree") != null },
    commitExists = { ref -> runGit(repoRoot, "cat-file", "-e", "$ref^{commit}") != null },
    head = { runGit(repoRoot, "rev-parse", "HEAD")?.trim() },
)

private enum class RefKind { STEP, SNIPPET, DIFF }

/** diff 項目依 schema 沒有 `anchor`(以 `diffText` 當快照),錨定層要跳過,否則每個 diff 都會多一個修不掉的警告。 */
private class CodeRef(
    val path: String,
    val file: String,
    val startLine: Int,
    val endLine: Int,
    val anchor: String?,
    val kind: RefKind,
)

/** 每個指名檔案位置的 step 與 snippet/diff 項目,連同它的 JSON 路徑。 */
private fun collectCodeRefs(walk: CodewalkFile): List<CodeRef> = buildList {
    walk.steps.forEachIndexed { stepIndex, step ->
        val stepPath = "steps[$stepIndex]"
        add(CodeRef(stepPath, step.file, step.startLine, step.endLine, step.anchor, RefKind.STEP))
        step.items.forEachIndexed { itemIndex, item ->
            val itemPath = "$stepPath.items[$itemIndex]"
            when (item) {
                is CodewalkItem.Snippet ->
                    add(CodeRef(itemPath, item.file, item.startLine, item.endLine, item.anchor, RefKind.SNIPPET))
                is CodewalkItem.Diff -> add(CodeRef(itemPath, item.file, item.startLine, item.endLine, null, RefKind.DIFF))
                is CodewalkItem.Other -> Unit
            }
        }
    }
}

/** 位置層:被引用的檔案是否存在、行段是否落在檔案內。 */
fun checkFileAndLineRanges(walk: CodewalkFile, repoRoot: String): List<Finding> {
    val lineCountCache = HashMap<String, Int?>()
    fun lineCountFor(file: String): Int? = lineCountCache.getOrPut(file) { readLinesOrNull(repoRoot, file)?.size }

    return collectCodeRefs(walk).mapNotNull { ref ->
        val lineCount = lineCountFor(ref.file)
        when {
            lineCount == null -> Finding(
                Severity.ERROR,
                FindingCode.FILE_MISSING,
                ref.path,
                "Referenced file does not exist: ${ref.file}",
                file = ref.file,
            )
            ref.endLine > lineCount -> Finding(
                Severity.ERROR,
                FindingCode.LINE_OUT_OF_RANGE,
                ref.path,
                "endLine ${ref.endLine} is beyond the file's $lineCount lines",
                file = ref.file,
                startLine = ref.startLine,
                endLine = ref.endLine,
            )
            else -> null
        }
    }
}

private fun findingForAnchorStatus(ref: CodeRef, status: AnchorStatus): Finding? = when (status) {
    AnchorStatus.Matched -> null
    AnchorStatus.Unanchored -> Finding(
        Severity.WARNING,
        FindingCode.ANCHOR_ABSENT,
        ref.path,
        "No anchor set — this step loses stale-drift detection during playback",
        file = ref.file,
    )
    is AnchorStatus.Shifted -> Finding(
        Severity.WARNING,
        FindingCode.ANCHOR_SHIFTED,
        ref.path,
        "Anchor content found at lines ${status.startLine}-${status.endLine} instead of the recorded range",
        file = ref.file,
        startLine = status.startLine,
        endLine = status.endLine,
    )
    is AnchorStatus.Stale -> Finding(
        Severity.ERROR,
        FindingCode.ANCHOR_STALE,
        ref.path,
        if (status.reason == StaleReason.AMBIGUOUS) {
            "Anchor content appears more than once in the file — cannot determine which is correct"
        } else {
            "Anchor content no longer appears in the file"
        },
        file = ref.file,
        startLine = ref.startLine,
        endLine = ref.endLine,
        detail = mapOf("reason" to status.reason.wire),
    )
}

/**
 * 錨定層。檔案不存在的結果在這裡丟掉:位置層已經以 `file-missing` 回報同一件事,
 * 一個缺檔只能算一個錯誤。
 */
fun checkAnchors(walk: CodewalkFile, repoRoot: String): List<Finding> {
    val lineCache = HashMap<String, List<String>?>()
    fun linesFor(file: String): List<String>? = lineCache.getOrPut(file) { readLinesOrNull(repoRoot, file) }

    return collectCodeRefs(walk).mapNotNull { ref ->
        if (ref.kind == RefKind.DIFF) return@mapNotNull null
        val status = checkAnchorAgainstLines(linesFor(ref.file), ref.startLine, ref.endLine, ref.anchor)
        if (status is AnchorStatus.Stale && status.reason == StaleReason.FILE_MISSING) return@mapNotNull null
        findingForAnchorStatus(ref, status)
    }
}

/**
 * ref 層。和播放時相反:播放時 ref ≠ HEAD 是預期中的漂移,產出當下不同則多半是產生器把 ref 寫錯。
 * 兩種問題都是警告,導讀照樣能播。不在 git repo 裡就整層略過。
 */
fun checkRef(walk: CodewalkFile, git: GitQueries): List<Finding> {
    if (!git.isRepo()) return emptyList()
    if (!git.commitExists(walk.ref)) {
        return listOf(
            Finding(Severity.WARNING, FindingCode.REF_UNKNOWN, "ref", "ref \"${walk.ref}\" does not resolve to a commit in this repo"),
        )
    }
    val head = git.head()
    if (head != null && head != walk.ref) {
        return listOf(
            Finding(
                Severity.WARNING,
                FindingCode.REF_NOT_HEAD,
                "ref",
                "ref does not match the current HEAD — expected at generation time unless this walk was made ahead of a commit",
            ),
        )
    }
    return emptyList()
}
