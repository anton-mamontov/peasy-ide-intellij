package io.github.antonmamontov.peasy.run

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.CapturingProcessAdapter
import com.intellij.execution.process.OSProcessHandler
import com.intellij.execution.process.ProcessOutput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

object PProcesses {
    suspend fun run(commandLine: GeneralCommandLine): ProcessOutput = withContext(Dispatchers.IO) {
        val handler = OSProcessHandler(commandLine)
        val output = ProcessOutput()
        handler.addProcessListener(CapturingProcessAdapter(output))
        handler.startNotify()
        try {
            while (!handler.waitFor(POLL_MILLIS)) ensureActive()
        } catch (e: CancellationException) {
            handler.destroyProcess()
            throw e
        }
        output
    }

    private const val POLL_MILLIS = 100L
}
