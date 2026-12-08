package io.github.antonmamontov.peasy.settings

import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogPanel
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.bindIntText
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.panel

class PSettingsConfigurable(private val project: Project) : BoundConfigurable("P (Peasy)") {
    override fun createPanel(): DialogPanel {
        val projectSettings = PProjectSettings.getInstance(project).state
        val applicationSettings = PApplicationSettings.getInstance().state
        return panel {
            group("P Command Line") {
                row("P executable:") {
                    textFieldWithBrowseButton(
                        FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor().withTitle("P Executable"),
                        project,
                    )
                        .bindText({ applicationSettings.pExecutablePath.orEmpty() }, { applicationSettings.pExecutablePath = it.trim() })
                        .align(AlignX.FILL)
                        .comment("Leave empty to use <code>p</code> from PATH, or from ~/.dotnet/tools where P installs itself.")
                }
            }
            group("Compilation") {
                row {
                    checkBox("Compile the project in the background when a P file is saved")
                        .bindSelected(projectSettings::compileOnSave)
                }
            }
            group("Test Cases") {
                row("Schedules:") {
                    intTextField(1..Int.MAX_VALUE)
                        .bindIntText(projectSettings::schedules)
                        .comment("How many schedules <code>p check</code> explores per test case.")
                }
                row("Extra p check arguments:") {
                    expandableTextField()
                        .bindText({ projectSettings.checkArguments.orEmpty() }, { projectSettings.checkArguments = it.trim() })
                        .align(AlignX.FILL)
                }
            }
        }
    }
}
