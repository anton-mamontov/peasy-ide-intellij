package io.github.antonmamontov.peasy.compile

import com.intellij.execution.ExecutionException
import com.intellij.execution.Executor
import com.intellij.execution.actions.ConfigurationContext
import com.intellij.execution.actions.LazyRunConfigurationProducer
import com.intellij.execution.configurations.CommandLineState
import com.intellij.execution.configurations.ConfigurationFactory
import com.intellij.execution.configurations.ConfigurationType
import com.intellij.execution.configurations.ConfigurationTypeBase
import com.intellij.execution.configurations.ConfigurationTypeUtil
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.configurations.RunConfiguration
import com.intellij.execution.configurations.RunConfigurationBase
import com.intellij.execution.configurations.RunConfigurationOptions
import com.intellij.execution.configurations.RunProfileState
import com.intellij.execution.process.ColoredProcessHandler
import com.intellij.execution.process.ProcessEvent
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.process.ProcessListener
import com.intellij.execution.process.ProcessTerminatedListener
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.openapi.components.BaseState
import com.intellij.openapi.components.service
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.SettingsEditor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.openapi.util.Key
import com.intellij.openapi.util.Ref
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFileSystemItem
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import io.github.antonmamontov.peasy.lang.PIcons
import io.github.antonmamontov.peasy.lang.isPFile
import io.github.antonmamontov.peasy.run.PCommands
import io.github.antonmamontov.peasy.run.PExecutable
import io.github.antonmamontov.peasy.run.PProjects
import io.github.antonmamontov.peasy.test.PTestDeclarations
import java.nio.file.Path
import javax.swing.JComponent

class PCompileConfigurationType : ConfigurationTypeBase(ID, "P Compile", "Compile a P project with p compile", PIcons.FILE) {
    init {
        addFactory(PCompileConfigurationFactory(this))
    }

    val factory: ConfigurationFactory
        get() = configurationFactories.single()

    companion object {
        const val ID = "PeasyCompile"

        fun getInstance(): PCompileConfigurationType =
            ConfigurationTypeUtil.findConfigurationType(PCompileConfigurationType::class.java)
    }
}

class PCompileConfigurationFactory(type: ConfigurationType) : ConfigurationFactory(type) {
    override fun getId(): String = PCompileConfigurationType.ID

    override fun createTemplateConfiguration(project: Project): RunConfiguration =
        PCompileRunConfiguration(project, this, "P Compile")

    override fun getOptionsClass(): Class<out BaseState> = PCompileOptions::class.java
}

class PCompileOptions : RunConfigurationOptions() {
    var projectFile by string("")
    var mode by string("")
}

class PCompileRunConfiguration(project: Project, factory: ConfigurationFactory, name: String) :
    RunConfigurationBase<PCompileOptions>(project, factory, name) {

    public override fun getOptions(): PCompileOptions = super.getOptions() as PCompileOptions

    var projectFile: String
        get() = options.projectFile.orEmpty()
        set(value) {
            options.projectFile = value
        }

    var mode: String
        get() = options.mode.orEmpty()
        set(value) {
            options.mode = value
        }

    override fun getConfigurationEditor(): SettingsEditor<out RunConfiguration> = PCompileSettingsEditor(project)

    override fun checkConfiguration() {
        PProjects.checkProjectFile(projectFile)
        PProjects.checkExecutable()
    }

    override fun getState(executor: Executor, environment: ExecutionEnvironment): RunProfileState {
        val executable = PExecutable.find() ?: throw ExecutionException(PExecutable.MISSING)
        val projectPath = Path.of(projectFile)
        return PCompileState(environment, PCommands.compile(executable, projectPath, mode), projectPath)
    }
}

class PCompileState(
    environment: ExecutionEnvironment,
    private val commandLine: GeneralCommandLine,
    private val projectFile: Path,
) : CommandLineState(environment) {
    init {
        addConsoleFilters(PCompilerConsoleFilter(environment.project, PCompilerPaths(projectFile.parent)))
    }

    override fun startProcess(): ProcessHandler {
        val handler = ColoredProcessHandler(commandLine)
        ProcessTerminatedListener.attach(handler)
        handler.addProcessListener(PublishErrorsOnExit(environment.project, projectFile))
        return handler
    }
}

private class PublishErrorsOnExit(private val project: Project, private val projectFile: Path) : ProcessListener {
    private val output = StringBuffer()

    override fun onTextAvailable(event: ProcessEvent, outputType: Key<*>) {
        output.append(event.text)
    }

    override fun processTerminated(event: ProcessEvent) {
        if (!project.isDisposed) project.service<PCompileErrors>().publish(projectFile, output.toString())
    }
}

class PCompileSettingsEditor(project: Project) : SettingsEditor<PCompileRunConfiguration>() {
    private val projectFile = TextFieldWithBrowseButton().apply {
        addBrowseFolderListener(
            project,
            FileChooserDescriptorFactory.createSingleFileDescriptor(PProjects.EXTENSION).withTitle("P Project File"),
        )
    }
    private val mode = ComboBox(arrayOf("", "bugfinding", "pex", "pobserve", "verification")).apply { isEditable = true }

    override fun resetEditorFrom(configuration: PCompileRunConfiguration) {
        projectFile.text = configuration.projectFile
        mode.selectedItem = configuration.mode
    }

    override fun applyEditorTo(configuration: PCompileRunConfiguration) {
        configuration.projectFile = projectFile.text.trim()
        configuration.mode = mode.editor.item?.toString().orEmpty().trim()
    }

    override fun createEditor(): JComponent = panel {
        row("Project file:") {
            cell(projectFile).align(AlignX.FILL)
        }
        row("Mode:") {
            cell(mode).comment(
                "Passed to <code>p compile --mode</code>. Empty uses the compiler's default, bugfinding. " +
                    "P 2.x compiles a Stately diagram with <code>stately</code>.",
            )
        }
    }
}

class PCompileRunConfigurationProducer : LazyRunConfigurationProducer<PCompileRunConfiguration>() {
    override fun getConfigurationFactory(): ConfigurationFactory = PCompileConfigurationType.getInstance().factory

    override fun setupConfigurationFromContext(
        configuration: PCompileRunConfiguration,
        context: ConfigurationContext,
        sourceElement: Ref<PsiElement>,
    ): Boolean {
        val projectFile = projectFileFrom(context) ?: return false
        configuration.projectFile = projectFile.path
        configuration.name = "Compile ${projectFile.nameWithoutExtension}"
        return true
    }

    override fun isConfigurationFromContext(configuration: PCompileRunConfiguration, context: ConfigurationContext): Boolean {
        val projectFile = projectFileFrom(context) ?: return false
        return configuration.projectFile == projectFile.path && configuration.mode.isBlank()
    }

    private fun projectFileFrom(context: ConfigurationContext): VirtualFile? {
        val element = context.psiLocation ?: return null
        val file = (element as? PsiFileSystemItem)?.virtualFile ?: element.containingFile?.virtualFile ?: return null
        if (!file.isDirectory && !file.isPFile() && file.extension != PProjects.EXTENSION) return null
        if (PTestDeclarations.at(element) != null) return null
        return PProjects.projectFileOf(file)
    }
}
