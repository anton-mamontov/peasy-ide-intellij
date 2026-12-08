package io.github.antonmamontov.peasy.visualizer

import com.google.gson.JsonParseException
import com.intellij.notification.NotificationType
import com.intellij.openapi.Disposable
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.application.EDT
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.components.serviceIfCreated
import com.intellij.openapi.fileChooser.FileChooser
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.guessProjectDir
import com.intellij.openapi.ui.SimpleToolWindowPanel
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.ui.SimpleTextAttributes
import com.intellij.ui.components.JBPanelWithEmptyText
import com.intellij.ui.content.ContentFactory
import com.intellij.ui.jcef.JBCefApp
import com.intellij.ui.jcef.JBCefBrowser
import io.github.antonmamontov.peasy.run.PNotifications
import io.github.antonmamontov.peasy.run.PProjects
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.file.Path

@Service(Service.Level.PROJECT)
class PVisualizerService(private val project: Project, private val scope: CoroutineScope) {
    internal var panel: PVisualizerPanel? = null

    fun show(traceFiles: List<Path>) {
        val toolWindow = ToolWindowManager.getInstance(project).getToolWindow(TOOL_WINDOW_ID) ?: return
        toolWindow.activate {
            val theme = ShiVizTheme.current()
            scope.launch {
                val html = try {
                    withContext(Dispatchers.IO) { ShiVizPage.html(PTraces.json(traceFiles), theme) }
                } catch (e: IOException) {
                    PNotifications.notify(project, "Could not read the trace: ${e.message}", NotificationType.ERROR)
                    return@launch
                } catch (e: JsonParseException) {
                    PNotifications.notify(project, "The trace is not valid JSON: ${e.message}", NotificationType.ERROR)
                    return@launch
                }
                withContext(Dispatchers.EDT) { panel?.load(html) }
            }
        }
    }

    companion object {
        const val TOOL_WINDOW_ID = "P Visualizer"
    }
}

class PVisualizerPanel(private val project: Project) : SimpleToolWindowPanel(true, true), Disposable {
    private val browser: JBCefBrowser? = if (JBCefApp.isSupported()) JBCefBrowser() else null

    init {
        browser?.let { Disposer.register(this, it) }
        val actionManager = ActionManager.getInstance()
        val toolbar = actionManager.createActionToolbar(
            "PeasyVisualizer",
            DefaultActionGroup(actionManager.getAction(OpenTraceAction.ID)),
            true,
        )
        toolbar.targetComponent = this
        setToolbar(toolbar.component)
        setContent(placeholder())
    }

    fun load(html: String) {
        val browser = browser ?: return
        setContent(browser.component)
        browser.loadHTML(html)
    }

    private fun placeholder(): JBPanelWithEmptyText {
        if (browser == null) return JBPanelWithEmptyText().withEmptyText("The visualizer needs JCEF, which this IDE's runtime does not support")
        return JBPanelWithEmptyText().withEmptyText("No error trace open").apply {
            emptyText.appendLine("Open a trace from PCheckerOutput…", SimpleTextAttributes.LINK_PLAIN_ATTRIBUTES) {
                PTraceChooser.chooseAndShow(project, null)
            }
        }
    }

    override fun dispose() {
        val service = project.serviceIfCreated<PVisualizerService>() ?: return
        if (service.panel === this) service.panel = null
    }
}

class PVisualizerToolWindowFactory : ToolWindowFactory, DumbAware {
    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val panel = PVisualizerPanel(project)
        val content = ContentFactory.getInstance().createContent(panel, null, false)
        content.setDisposer(panel)
        toolWindow.contentManager.addContent(content)
        project.service<PVisualizerService>().panel = panel
    }
}

object PTraceChooser {
    private const val OUTPUT_DIRECTORY = "PCheckerOutput"

    fun chooseAndShow(project: Project, context: VirtualFile?) {
        val descriptor = FileChooserDescriptorFactory.createMultipleFilesNoJarsDescriptor()
            .withExtensionFilter("json")
            .withTitle("Open P Error Traces")
            .withDescription("Choose the .trace.json files that p check wrote to $OUTPUT_DIRECTORY")
        val files = FileChooser.chooseFiles(descriptor, project, defaultDirectory(project, context))
        if (files.isNotEmpty()) project.service<PVisualizerService>().show(files.map { it.toNioPath() })
    }

    fun isTrace(file: VirtualFile): Boolean =
        !file.isDirectory && file.isInLocalFileSystem && file.extension == "json" &&
            (file.name.endsWith(".trace.json") || generateSequence(file.parent) { it.parent }.take(3).any { it.name == OUTPUT_DIRECTORY })

    private fun defaultDirectory(project: Project, context: VirtualFile?): VirtualFile? {
        val projectDirectory = context?.let(PProjects::projectFileOf)?.parent ?: project.guessProjectDir() ?: return null
        val output = projectDirectory.findChild(OUTPUT_DIRECTORY) ?: return projectDirectory
        return output.findChild("BugFinding") ?: output
    }
}

class OpenTraceAction : DumbAwareAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        PTraceChooser.chooseAndShow(project, e.getData(CommonDataKeys.VIRTUAL_FILE))
    }

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabled = e.project != null
    }

    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    companion object {
        const val ID = "Peasy.OpenTrace"
    }
}

class VisualizeTraceFileAction : DumbAwareAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val files = traceFiles(e)
        if (files.isNotEmpty()) project.service<PVisualizerService>().show(files.map { it.toNioPath() })
    }

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabledAndVisible = e.project != null && traceFiles(e).isNotEmpty()
    }

    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    private fun traceFiles(e: AnActionEvent): List<VirtualFile> {
        val files = e.getData(CommonDataKeys.VIRTUAL_FILE_ARRAY)?.toList().orEmpty()
        return if (files.isNotEmpty() && files.all(PTraceChooser::isTrace)) files else emptyList()
    }
}
