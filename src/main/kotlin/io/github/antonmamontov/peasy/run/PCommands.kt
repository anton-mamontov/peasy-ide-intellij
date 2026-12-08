package io.github.antonmamontov.peasy.run

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.util.execution.ParametersListUtil
import java.nio.file.Path

object PCommands {
    fun compile(executable: Path, projectFile: Path, mode: String): GeneralCommandLine =
        commandLine(executable, projectFile.parent)
            .withParameters("compile", "--pproj", projectFile.toString())
            .apply { if (mode.isNotBlank()) addParameters("--mode", mode.trim()) }

    fun check(executable: Path, projectDirectory: Path, testName: String, schedules: Int, extraArguments: String): GeneralCommandLine =
        commandLine(executable, projectDirectory)
            .withParameters("check")
            .withParameters(checkArguments(testName, schedules, extraArguments))

    fun checkArguments(testName: String, schedules: Int, extraArguments: String): List<String> {
        val extra = withoutOption(ParametersListUtil.parse(extraArguments), "-tc", "--testcase")
        val schedulesGiven = extra.any { it == "-s" || it == "--schedules" }
        val scheduleArguments = if (schedulesGiven) emptyList() else listOf("-s", schedules.toString())
        return listOf("-tc", testName) + scheduleArguments + extra
    }

    private fun withoutOption(arguments: List<String>, vararg names: String): List<String> {
        val kept = mutableListOf<String>()
        var index = 0
        while (index < arguments.size) {
            if (arguments[index] in names) {
                index += 2
            } else {
                kept += arguments[index]
                index++
            }
        }
        return kept
    }

    private fun commandLine(executable: Path, workingDirectory: Path): GeneralCommandLine =
        GeneralCommandLine(executable.toString())
            .withWorkingDirectory(workingDirectory)
            .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE)
            .withCharset(Charsets.UTF_8)
}
