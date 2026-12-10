package io.github.antonmamontov.peasy.rules.ide

import com.intellij.openapi.util.Disposer
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.ui.treeStructure.Tree
import com.intellij.util.ui.UIUtil
import io.github.antonmamontov.peasy.navigation.ide.PNavigation
import io.github.antonmamontov.peasy.rules.extractRules
import javax.swing.tree.DefaultMutableTreeNode

class PRulesProjectTest : BasePlatformTestCase() {
    fun testReadsTheRulesOfEveryPFileButGeneratedOnes() {
        addFiles()

        val rules = extractRules(PNavigation.getInstance(project).fileModels())

        assertEquals(
            listOf("Machines: An order needs an id.", "Scenarios: It runs."),
            rules.map { "${it.group.label}: ${it.text}" }.sorted(),
        )
    }

    fun testTheBaselinePanelShowsTheRules() {
        addFiles()
        val panel = PRulesPanel(project, PRulesMode.BASELINE)
        Disposer.register(testRootDisposable, panel)
        val tree = UIUtil.findComponentOfType(panel, Tree::class.java)!!

        panel.showOnce()
        val deadline = System.currentTimeMillis() + TIMEOUT_MILLIS
        while (tree.rowCount == 0 && System.currentTimeMillis() < deadline) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue()
            Thread.sleep(POLL_MILLIS)
        }

        assertEquals(
            listOf("Machines 1 rule", "machine Packer 1 rule", "Scenarios 1 rule", "machine Run 1 rule"),
            (0 until tree.rowCount).map { row ->
                val node = (tree.getPathForRow(row).lastPathComponent as DefaultMutableTreeNode).userObject as RuleTreeNode
                "${node.texts.joinToString("") { it.text }} ${node.location}"
            },
        )
    }

    fun testTheScenariosPanelShowsEachTestFoldedWithItsStagesReady() {
        addFiles()
        val panel = PRulesPanel(project, PRulesMode.SCENARIOS)
        Disposer.register(testRootDisposable, panel)
        val tree = UIUtil.findComponentOfType(panel, Tree::class.java)!!

        panel.showOnce()
        val deadline = System.currentTimeMillis() + TIMEOUT_MILLIS
        while (tree.rowCount == 0 && System.currentTimeMillis() < deadline) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue()
            Thread.sleep(POLL_MILLIS)
        }
        val folded = rows(tree)
        tree.expandRow(0)

        assertEquals(listOf("T "), folded)
        assertEquals(listOf("T ", "Then ", "It runs. "), rows(tree))
    }

    private fun rows(tree: Tree): List<String> =
        (0 until tree.rowCount).map { row ->
            val node = (tree.getPathForRow(row).lastPathComponent as DefaultMutableTreeNode).userObject as RuleTreeNode
            "${node.texts.joinToString("") { it.text }} ${node.location}"
        }

    private fun addFiles() {
        myFixture.addFileToProject("spec/Orders.p", "machine Packer { fun pack(id: int) { assert id > 0, \"An order needs an id.\"; } }")
        myFixture.addFileToProject("spec/Tests.p", "machine Run { start state S { entry { assert true, \"It runs.\"; } } }\ntest T [main = Run]: { Run };")
        myFixture.addFileToProject("spec/PGenerated/Copy.p", "fun copy() { assert false, \"Generated.\"; }")
    }

    private companion object {
        const val TIMEOUT_MILLIS = 10_000L
        const val POLL_MILLIS = 20L
    }
}
