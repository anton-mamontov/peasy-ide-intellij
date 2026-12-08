package io.github.antonmamontov.peasy.test

import com.intellij.execution.DefaultExecutionResult
import com.intellij.execution.ExecutionException
import com.intellij.execution.ExecutionResult
import com.intellij.execution.Executor
import com.intellij.execution.actions.ConfigurationContext
import com.intellij.execution.actions.LazyRunConfigurationProducer
import com.intellij.execution.configurations.ConfigurationFactory
import com.intellij.execution.configurations.ConfigurationType
import com.intellij.execution.configurations.ConfigurationTypeBase
import com.intellij.execution.configurations.ConfigurationTypeUtil
import com.intellij.execution.configurations.RunConfiguration
import com.intellij.execution.configurations.RunConfigurationBase
import com.intellij.execution.configurations.RunConfigurationOptions
import com.intellij.execution.configurations.RunProfileState
import com.intellij.execution.configurations.RuntimeConfigurationError
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.execution.runners.ProgramRunner
import com.intellij.execution.testframework.sm.SMTestRunnerConnectionUtil
import com.intellij.execution.testframework.sm.runner.SMRunnerConsolePropertiesProvider
import com.intellij.execution.testframework.sm.runner.SMTRunnerConsoleProperties
import com.intellij.execution.testframework.sm.runner.SMTestLocator
import com.intellij.openapi.components.BaseState
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.SettingsEditor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.openapi.util.Ref
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.ui.components.JBTextField
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import io.github.antonmamontov.peasy.compile.PCompilerConsoleFilter
import io.github.antonmamontov.peasy.compile.PCompilerPaths
import io.github.antonmamontov.peasy.lang.PFile
import io.github.antonmamontov.peasy.lang.PIcons
import io.github.antonmamontov.peasy.run.PCommands
import io.github.antonmamontov.peasy.run.PExecutable
import io.github.antonmamontov.peasy.run.PProjects
import io.github.antonmamontov.peasy.settings.PProjectSettings
import java.nio.file.Path
import javax.swing.JComponent

class PTestConfigurationType : ConfigurationTypeBase(ID, "P Test", "Run P test cases with p check", PIcons.FILE) {
    init {
        addFactory(PTestConfigurationFactory(this))
    }

    val factory: ConfigurationFactory
        get() = configurationFactories.single()

    companion object {
        const val ID = "PeasyTest"

        fun getInstance(): PTestConfigurationType = ConfigurationTypeUtil.findConfigurationType(PTestConfigurationType::class.java)
    }
}

class PTestConfigurationFactory(type: ConfigurationType) : ConfigurationFactory(type) {
    override fun getId(): String = PTestConfigurationType.ID

    override fun createTemplateConfiguration(project: Project): RunConfiguration = PTestRunConfiguration(project, this, "P Test")

    override fun getOptionsClass(): Class<out BaseState> = PTestOptions::class.java
}

class PTestOptions : RunConfigurationOptions() {
    var projectFile by string("")
    var testNames by list<String>()
    var schedules by property(0)
    var checkArguments by string("")
}

class PTestRunConfiguration(project: Project, factory: ConfigurationFactory, name: String) :
    RunConfigurationBase<PTestOptions>(project, factory, name), SMRunnerConsolePropertiesProvider {

    public override fun getOptions(): PTestOptions = super.getOptions() as PTestOptions

    var projectFile: String
        get() = options.projectFile.orEmpty()
        set(value) {
            options.projectFile = value
        }

    var testNames: List<String>
        get() = options.testNames.toList()
        set(value) {
            options.testNames = value.toMutableList()
        }

    var schedules: Int
        get() = options.schedules
        set(value) {
            options.schedules = value
        }

    var checkArguments: String
        get() = options.checkArguments.orEmpty()
        set(value) {
            options.checkArguments = value
        }

    override fun getConfigurationEditor(): SettingsEditor<out RunConfiguration> = PTestSettingsEditor(project)

    override fun checkConfiguration() {
        PProjects.checkProjectFile(projectFile)
        if (testNames.isEmpty()) throw RuntimeConfigurationError("Name at least one test case")
        PProjects.checkExecutable()
    }

    override fun createTestConsoleProperties(executor: Executor): SMTRunnerConsoleProperties = PTestConsoleProperties(this, executor)

    override fun getState(executor: Executor, environment: ExecutionEnvironment): RunProfileState = PTestState(this)
}

class PTestConsoleProperties(configuration: PTestRunConfiguration, executor: Executor) :
    SMTRunnerConsoleProperties(configuration, "P", executor) {
    override fun getTestLocator(): SMTestLocator = PTestLocator
}

class PTestState(private val configuration: PTestRunConfiguration) : RunProfileState {
    override fun execute(executor: Executor, runner: ProgramRunner<*>): ExecutionResult {
        val project = configuration.project
        val executable = PExecutable.find() ?: throw ExecutionException(PExecutable.MISSING)
        val settings = PProjectSettings.getInstance(project).state
        val schedules = configuration.schedules.takeIf { it > 0 } ?: settings.schedules
        val arguments = configuration.checkArguments.ifBlank { settings.checkArguments.orEmpty() }
        val projectFile = Path.of(configuration.projectFile)
        val runs = configuration.testNames.map { name ->
            PCheckRun(name, PCommands.check(executable, projectFile.parent, name, schedules, arguments))
        }
        val handler = PCheckProcessHandler(projectFile.fileName.toString().removeSuffix(".${PProjects.EXTENSION}"), projectFile, runs)
        val console = SMTestRunnerConnectionUtil.createAndAttachConsole("P", handler, configuration.createTestConsoleProperties(executor))
        console.addMessageFilter(PCompilerConsoleFilter(project, PCompilerPaths(projectFile.parent)))
        return DefaultExecutionResult(console, handler)
    }
}

class PTestSettingsEditor(project: Project) : SettingsEditor<PTestRunConfiguration>() {
    private val projectFile = TextFieldWithBrowseButton().apply {
        addBrowseFolderListener(
            project,
            FileChooserDescriptorFactory.createSingleFileDescriptor(PProjects.EXTENSION).withTitle("P Project File"),
        )
    }
    private val testNames = JBTextField()
    private val schedules = JBTextField()
    private val checkArguments = JBTextField()

    override fun resetEditorFrom(configuration: PTestRunConfiguration) {
        projectFile.text = configuration.projectFile
        testNames.text = configuration.testNames.joinToString(", ")
        schedules.text = configuration.schedules.takeIf { it > 0 }?.toString().orEmpty()
        checkArguments.text = configuration.checkArguments
    }

    override fun applyEditorTo(configuration: PTestRunConfiguration) {
        configuration.projectFile = projectFile.text.trim()
        configuration.testNames = testNames.text.split(',').map(String::trim).filter(String::isNotEmpty)
        configuration.schedules = schedules.text.trim().toIntOrNull()?.takeIf { it > 0 } ?: 0
        configuration.checkArguments = checkArguments.text.trim()
    }

    override fun createEditor(): JComponent = panel {
        row("Project file:") {
            cell(projectFile).align(AlignX.FILL)
        }
        row("Test cases:") {
            cell(testNames).align(AlignX.FILL).comment("Comma-separated. Each runs as its own <code>p check -tc</code>.")
        }
        row("Schedules:") {
            cell(schedules).comment("Empty uses the project's setting.")
        }
        row("Extra p check arguments:") {
            cell(checkArguments).align(AlignX.FILL).comment("Empty uses the project's setting.")
        }
    }
}

class PTestRunConfigurationProducer : LazyRunConfigurationProducer<PTestRunConfiguration>() {
    override fun getConfigurationFactory(): ConfigurationFactory = PTestConfigurationType.getInstance().factory

    override fun setupConfigurationFromContext(
        configuration: PTestRunConfiguration,
        context: ConfigurationContext,
        sourceElement: Ref<PsiElement>,
    ): Boolean {
        val target = targetOf(context) ?: return false
        configuration.projectFile = target.projectFile.path
        configuration.testNames = target.testNames
        configuration.name = target.name
        return true
    }

    override fun isConfigurationFromContext(configuration: PTestRunConfiguration, context: ConfigurationContext): Boolean {
        val target = targetOf(context) ?: return false
        return configuration.projectFile == target.projectFile.path && configuration.testNames == target.testNames
    }

    private fun targetOf(context: ConfigurationContext): Target? {
        val element = context.psiLocation ?: return null
        val file = (element as? PsiFile ?: element.containingFile) as? PFile ?: return null
        val virtualFile = file.virtualFile ?: return null
        val projectFile = PProjects.projectFileOf(virtualFile) ?: return null
        if (element is PsiFile) {
            val names = PTestDeclarations.of(file).map { it.name }.distinct()
            return if (names.isEmpty()) null else Target(projectFile, names, "Tests in ${virtualFile.name}")
        }
        val declaration = PTestDeclarations.at(element) ?: return null
        return Target(projectFile, listOf(declaration.name), declaration.name)
    }

    private data class Target(val projectFile: VirtualFile, val testNames: List<String>, val name: String)
}
