/**
 * 「CodeWalk Self-Check」工具視窗的內容:一行摘要,加上依錯誤、警告分組的問題樹
 * (design.md 決策 6)。純 Swing,不用 JCEF——只是一份清單,不需要共用 webview。
 */
package com.properworkstudio.codewalk.selfcheck

import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.treeStructure.Tree
import com.intellij.util.EditSourceOnDoubleClickHandler
import com.intellij.util.EditSourceOnEnterKeyHandler
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.tree.TreeUtil
import com.properworkstudio.codewalk.HostText
import java.awt.BorderLayout
import java.nio.file.Paths
import javax.swing.JPanel
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.DefaultTreeModel

/** 樹上的一個問題項目;顯示文字由 [toString] 提供給預設的 cell renderer。 */
private class FindingNode(val finding: Finding) {
    override fun toString(): String {
        val path = if (finding.path.isEmpty()) "" else " ${finding.path}"
        val location = finding.file?.let { file ->
            val lines = if (finding.startLine != null) ":${finding.startLine}-${finding.endLine}" else ""
            " ($file$lines)"
        } ?: ""
        return "[${finding.code.wire}]$path — ${finding.message}$location"
    }
}

/** 結果清單。只在 EDT 上操作。 */
class SelfCheckResultPanel(private val project: Project, private val text: HostText) : JPanel(BorderLayout()) {
    private val summary = JBLabel().apply { border = JBUI.Borders.empty(4, 8) }
    private val root = DefaultMutableTreeNode()
    private val tree = Tree(DefaultTreeModel(root)).apply { isRootVisible = false }

    /** 目前顯示的是哪份導讀;選取任何問題項目都開啟它。 */
    private var walkPath: String? = null

    init {
        add(summary, BorderLayout.NORTH)
        add(JBScrollPane(tree), BorderLayout.CENTER)
        // 問題指的是導讀檔裡的欄位,所以一律開導讀檔,不開被引用的程式碼(檔案可能根本不存在)
        EditSourceOnDoubleClickHandler.install(tree) { openWalkFile() }
        EditSourceOnEnterKeyHandler.install(tree) { openWalkFile() }
    }

    /** 以本次結果整份替換清單,不殘留前一次的項目。 */
    fun show(result: WalkCheckResult) {
        walkPath = result.walk
        val walk = Paths.get(result.walk).fileName.toString()
        summary.text = if (result.ok) {
            text.t("selfCheck.summaryPassed", mapOf("walk" to walk, "warnings" to result.summary.warnings))
        } else {
            text.t(
                "selfCheck.summaryFailed",
                mapOf("walk" to walk, "errors" to result.summary.errors, "warnings" to result.summary.warnings),
            )
        }

        root.removeAllChildren()
        addGroup("selfCheckList.errors", result.findings.filter { it.severity == Severity.ERROR })
        addGroup("selfCheckList.warnings", result.findings.filter { it.severity == Severity.WARNING })
        (tree.model as DefaultTreeModel).reload()
        TreeUtil.expandAll(tree)
    }

    private fun addGroup(key: String, findings: List<Finding>) {
        if (findings.isEmpty()) return
        val group = DefaultMutableTreeNode(text.t(key, mapOf("count" to findings.size)))
        findings.forEach { group.add(DefaultMutableTreeNode(FindingNode(it))) }
        root.add(group)
    }

    private fun openWalkFile() {
        val node = tree.lastSelectedPathComponent as? DefaultMutableTreeNode ?: return
        if (node.userObject !is FindingNode) return
        val path = walkPath ?: return
        val file = LocalFileSystem.getInstance().refreshAndFindFileByPath(path) ?: return
        OpenFileDescriptor(project, file, 0, 0).navigate(true)
    }
}
