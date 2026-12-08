package io.github.antonmamontov.peasy.test

import com.intellij.execution.ExecutionException
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.OSProcessHandler
import com.intellij.execution.process.ProcessEvent
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.process.ProcessListener
import com.intellij.execution.process.ProcessOutputTypes
import com.intellij.execution.testframework.sm.ServiceMessageBuilder
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.util.Key
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path

class PCheckRun(val testName: String, val commandLine: GeneralCommandLine)

enum class PCheckOutcome {
    PASSED,
    FAILED,
    ERRORED;

    companion object {
        private val FOUND_BUGS = Regex("""Found (\d+) bugs?""")
        private val TRACE_LOG = Regex("""Writing (\S+\.txt)""")
        private val ERROR_LOG = Regex("""<ErrorLog>\s*(.*)""")

        fun of(output: String, exitCode: Int): PCheckOutcome {
            val bugCounts = FOUND_BUGS.findAll(output).map { it.groupValues[1].toInt() }.toList()
            return when {
                output.contains("found a bug", ignoreCase = true) || bugCounts.any { it > 0 } -> FAILED
                bugCounts.isEmpty() || exitCode != 0 -> ERRORED
                else -> PASSED
            }
        }

        fun failureMessage(output: String, workingDirectory: Path): String =
            TRACE_LOG.findAll(output)
                .map { it.groupValues[1] }
                .filterNot { it.endsWith(".coverage.txt") || it.endsWith("_summary.txt") }
                .firstNotNullOfOrNull { errorLogLine(workingDirectory, it) }
                ?: "p check found a bug"

        private fun errorLogLine(workingDirectory: Path, log: String): String? =
            try {
                val file = workingDirectory.resolve(log)
                if (!Files.isRegularFile(file)) return null
                Files.readAllLines(file).firstNotNullOfOrNull { ERROR_LOG.find(it)?.groupValues?.get(1)?.trim() }
            } catch (_: IOException) {
                null
            } catch (_: InvalidPathException) {
                null
            }
    }
}

class PCheckProcessHandler(
    private val suiteName: String,
    private val projectFile: Path,
    private val runs: List<PCheckRun>,
) : ProcessHandler() {
    @Volatile
    private var current: ProcessHandler? = null

    @Volatile
    private var stopping = false

    private var lineOpen = false

    override fun startNotify() {
        super.startNotify()
        ApplicationManager.getApplication().executeOnPooledThread { runAll() }
    }

    private fun runAll() {
        var allPassed = true
        try {
            emit(ServiceMessageBuilder.testSuiteStarted(suiteName))
            for (run in runs) {
                if (stopping) break
                allPassed = runOne(run) && allPassed
            }
            emit(ServiceMessageBuilder.testSuiteFinished(suiteName))
        } finally {
            notifyProcessTerminated(if (allPassed && !stopping) 0 else 1)
        }
    }

    private fun runOne(run: PCheckRun): Boolean {
        val name = run.testName
        emit(ServiceMessageBuilder.testStarted(name).addAttribute("locationHint", PTestLocator.url(projectFile.toString(), name)))
        val startedAt = System.currentTimeMillis()
        print("${run.commandLine.commandLineString}\n", ProcessOutputTypes.SYSTEM)
        val output = StringBuffer()
        val exitCode = execute(run.commandLine, output)
        val outcome = PCheckOutcome.of(output.toString(), exitCode)
        when (outcome) {
            PCheckOutcome.PASSED -> Unit
            PCheckOutcome.FAILED -> emit(
                ServiceMessageBuilder.testFailed(name)
                    .addAttribute("message", PCheckOutcome.failureMessage(output.toString(), projectFile.parent)),
            )
            PCheckOutcome.ERRORED -> emit(
                ServiceMessageBuilder.testFailed(name)
                    .addAttribute("message", errorMessage(name, exitCode))
                    .addAttribute("error", "true"),
            )
        }
        emit(ServiceMessageBuilder.testFinished(name).addAttribute("duration", (System.currentTimeMillis() - startedAt).toString()))
        return outcome == PCheckOutcome.PASSED
    }

    private fun execute(commandLine: GeneralCommandLine, output: StringBuffer): Int =
        try {
            val process = OSProcessHandler(commandLine)
            current = process
            process.addProcessListener(object : ProcessListener {
                override fun onTextAvailable(event: ProcessEvent, outputType: Key<*>) {
                    if (outputType == ProcessOutputTypes.SYSTEM) return
                    output.append(event.text)
                    print(event.text, outputType)
                }
            })
            process.startNotify()
            if (stopping) process.destroyProcess()
            process.waitFor()
            process.exitCode ?: -1
        } catch (e: ExecutionException) {
            print("${e.message}\n", ProcessOutputTypes.STDERR)
            -1
        } finally {
            current = null
        }

    private fun errorMessage(name: String, exitCode: Int): String =
        if (stopping) {
            "Stopped"
        } else {
            "p check reported no result for $name (exit code $exitCode). Compile the project first, and check that the test case exists."
        }

    @Synchronized
    private fun print(text: String, outputType: Key<*>) {
        notifyTextAvailable(text, outputType)
        lineOpen = !text.endsWith("\n")
    }

    @Synchronized
    private fun emit(message: ServiceMessageBuilder) {
        if (lineOpen) print("\n", ProcessOutputTypes.STDOUT)
        print("$message\n", ProcessOutputTypes.STDOUT)
    }

    override fun destroyProcessImpl() {
        stopping = true
        current?.destroyProcess()
    }

    override fun detachProcessImpl() {
        stopping = true
        current?.destroyProcess()
        notifyProcessDetached()
    }

    override fun detachIsDefault(): Boolean = false

    override fun getProcessInput(): OutputStream? = null
}
