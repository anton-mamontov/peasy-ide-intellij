package io.github.antonmamontov.peasy.rules.ide

import com.intellij.icons.AllIcons
import com.intellij.ide.CommonActionsManager
import com.intellij.ide.DefaultTreeExpander
import com.intellij.openapi.Disposable
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.application.EDT
import com.intellij.openapi.application.smartReadAction
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.guessProjectDir
import com.intellij.openapi.ui.SimpleToolWindowPanel
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.ColoredTreeCellRenderer
import com.intellij.ui.DoubleClickListener
import com.intellij.ui.JBColor
import com.intellij.ui.ScrollPaneFactory
import com.intellij.ui.SimpleTextAttributes
import com.intellij.ui.TreeSpeedSearch
import com.intellij.ui.components.JBLabel
import com.intellij.ui.content.ContentFactory
import com.intellij.ui.content.ContentManagerEvent
import com.intellij.ui.content.ContentManagerListener
import com.intellij.ui.treeStructure.Tree
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.tree.TreeUtil
import io.github.antonmamontov.peasy.navigation.ide.PNavigation
import io.github.antonmamontov.peasy.navigation.parseFile
import io.github.antonmamontov.peasy.rules.Rule
import io.github.antonmamontov.peasy.rules.diffRules
import io.github.antonmamontov.peasy.rules.extractRules
import io.github.antonmamontov.peasy.scenarios.extractScenarios
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.BorderLayout
import java.awt.Color
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import javax.swing.JPanel
import javax.swing.JTree
import javax.swing.event.TreeExpansionEvent
import javax.swing.event.TreeExpansionListener
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.DefaultTreeModel
import javax.swing.tree.TreePath

enum class PRulesMode(val title: String) {
    SCENARIOS("Scenarios"),
    BASELINE("Baseline"),
    DIFF("Diff against main"),
}

class PRulesView(val nodes: List<RuleTreeNode>, val summary: String, val emptyText: String)

@Service(Service.Level.PROJECT)
class PRulesService(private val project: Project, val scope: CoroutineScope) {
    suspend fun view(mode: PRulesMode): PRulesView = when (mode) {
        PRulesMode.SCENARIOS -> scenarios()
        PRulesMode.BASELINE -> baseline()
        PRulesMode.DIFF -> try {
            againstMain()
        } catch (e: PRulesGitException) {
            PRulesView(emptyList(), "", e.message.orEmpty())
        }
    }

    private suspend fun scenarios(): PRulesView {
        val scenarios = smartReadAction(project) { extractScenarios(PNavigation.getInstance(project).fileModels()) }
        return PRulesView(PRulesTree.scenarios(scenarios), "", "No test in the project's .p files names a main machine")
    }

    private suspend fun baseline(): PRulesView {
        val rules = currentRules()
        val files = rules.mapTo(HashSet()) { it.path }.size
        return PRulesView(PRulesTree.baseline(rules), "${rules.size} rules in $files files", "No assert in the project's .p files")
    }

    private suspend fun againstMain(): PRulesView {
        val directory = project.guessProjectDir()?.toNioPath() ?: throw PRulesGitException("The project has no directory")
        val base = withContext(Dispatchers.IO) { PRulesGit.base(directory) }
        val current = currentRules()
        val diff = withContext(Dispatchers.Default) {
            diffRules(extractRules(base.files.map { parseFile(it.path, it.text) }), current)
        }
        return PRulesView(PRulesTree.diff(diff), PRulesTree.summary(base.ref, base.revision, diff), "No rule changed against ${base.ref}")
    }

    private suspend fun currentRules(): List<Rule> =
        smartReadAction(project) { extractRules(PNavigation.getInstance(project).fileModels()) }
}

class PRulesPanel(private val project: Project, private val mode: PRulesMode) : SimpleToolWindowPanel(true, true), Disposable {
    private val tree = Tree(DefaultTreeModel(DefaultMutableTreeNode()))
    private val summary = JBLabel()
    private var job: Job? = null
    private var loaded = false

    init {
        tree.isRootVisible = false
        tree.showsRootHandles = true
        tree.cellRenderer = PRulesRenderer()
        TreeSpeedSearch.installOn(tree)
        object : DoubleClickListener() {
            override fun onDoubleClick(event: MouseEvent): Boolean = openSelected()
        }.installOn(tree)
        tree.addKeyListener(object : KeyAdapter() {
            override fun keyPressed(event: KeyEvent) {
                if (event.keyCode == KeyEvent.VK_ENTER && openSelected()) event.consume()
            }
        })
        if (mode == PRulesMode.SCENARIOS) tree.addTreeExpansionListener(ScenarioOpener(tree))
        summary.border = JBUI.Borders.empty(4, 8)
        summary.foreground = JBColor.GRAY
        val expander = DefaultTreeExpander(tree)
        val actions = CommonActionsManager.getInstance()
        val group = DefaultActionGroup(
            RefreshAction(this),
            actions.createExpandAllAction(expander, tree),
            actions.createCollapseAllAction(expander, tree),
        )
        val toolbar = ActionManager.getInstance().createActionToolbar("PeasyRules", group, true)
        toolbar.targetComponent = this
        setToolbar(toolbar.component)
        setContent(JPanel(BorderLayout()).apply {
            add(summary, BorderLayout.NORTH)
            add(ScrollPaneFactory.createScrollPane(tree, true), BorderLayout.CENTER)
        })
    }

    fun showOnce() {
        if (!loaded) refresh()
    }

    fun refresh() {
        loaded = true
        job?.cancel()
        tree.emptyText.text = "Reading the rules…"
        summary.text = ""
        (tree.model as DefaultTreeModel).setRoot(DefaultMutableTreeNode())
        job = project.service<PRulesService>().scope.launch {
            val view = project.service<PRulesService>().view(mode)
            withContext(Dispatchers.EDT) { show(view) }
        }
    }

    private fun show(view: PRulesView) {
        val root = DefaultMutableTreeNode()
        view.nodes.forEach { root.add(treeNode(it)) }
        (tree.model as DefaultTreeModel).setRoot(root)
        tree.emptyText.text = view.emptyText
        summary.text = view.summary
        when (mode) {
            PRulesMode.SCENARIOS -> Unit
            PRulesMode.BASELINE -> TreeUtil.expand(tree, 2)
            PRulesMode.DIFF -> TreeUtil.expandAll(tree)
        }
    }

    private fun treeNode(node: RuleTreeNode): DefaultMutableTreeNode =
        DefaultMutableTreeNode(node).apply { node.children.forEach { add(treeNode(it)) } }

    private fun openSelected(): Boolean {
        val node = (tree.lastSelectedPathComponent as? DefaultMutableTreeNode)?.userObject as? RuleTreeNode ?: return false
        val target = node.target ?: return false
        val file = LocalFileSystem.getInstance().findFileByPath(target.path) ?: return false
        OpenFileDescriptor(project, file, target.offset).navigate(true)
        return true
    }

    override fun dispose() {
        job?.cancel()
    }

    private class RefreshAction(private val panel: PRulesPanel) :
        DumbAwareAction("Refresh", "Read the rules again", AllIcons.Actions.Refresh) {
        override fun actionPerformed(event: AnActionEvent) = panel.refresh()

        override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.EDT
    }
}

private class ScenarioOpener(private val tree: JTree) : TreeExpansionListener {
    override fun treeExpanded(event: TreeExpansionEvent) {
        if (event.path.pathCount != 2) return
        val scenario = event.path.lastPathComponent as? DefaultMutableTreeNode ?: return
        scenario.depthFirstEnumeration().asSequence()
            .filterIsInstance<DefaultMutableTreeNode>()
            .filter { it !== scenario && !it.isLeaf }
            .forEach { tree.expandPath(TreePath(it.path)) }
    }

    override fun treeCollapsed(event: TreeExpansionEvent) = Unit
}

private class PRulesRenderer : ColoredTreeCellRenderer() {
    override fun customizeCellRenderer(
        tree: JTree,
        value: Any?,
        selected: Boolean,
        expanded: Boolean,
        leaf: Boolean,
        row: Int,
        hasFocus: Boolean,
    ) {
        val node = (value as? DefaultMutableTreeNode)?.userObject as? RuleTreeNode ?: return
        val heading = node.children.isNotEmpty()
        node.texts.forEach { append(it.text, attributesOf(it.style, heading)) }
        if (node.location.isNotEmpty()) append("  ${node.location}", SimpleTextAttributes.GRAYED_ATTRIBUTES)
    }

    private fun attributesOf(style: RuleTextStyle, heading: Boolean): SimpleTextAttributes = when (style) {
        RuleTextStyle.PLAIN -> if (heading) SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES else SimpleTextAttributes.REGULAR_ATTRIBUTES
        RuleTextStyle.ADDED -> SimpleTextAttributes(SimpleTextAttributes.STYLE_PLAIN, ADDED)
        RuleTextStyle.REMOVED -> SimpleTextAttributes(SimpleTextAttributes.STYLE_STRIKEOUT, REMOVED)
    }

    private companion object {
        val ADDED = JBColor(Color(0x067D17), Color(0x6AAB73))
        val REMOVED = JBColor(Color(0xC7222D), Color(0xF75464))
    }
}

class PRulesToolWindowFactory : ToolWindowFactory, DumbAware {
    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val contents = toolWindow.contentManager
        PRulesMode.entries.forEach { mode ->
            val panel = PRulesPanel(project, mode)
            val content = ContentFactory.getInstance().createContent(panel, mode.title, false)
            content.setDisposer(panel)
            contents.addContent(content)
        }
        contents.addContentManagerListener(object : ContentManagerListener {
            override fun selectionChanged(event: ContentManagerEvent) {
                if (event.operation == ContentManagerEvent.ContentOperation.add) (event.content.component as? PRulesPanel)?.showOnce()
            }
        })
        (contents.selectedContent?.component as? PRulesPanel)?.showOnce()
    }
}
