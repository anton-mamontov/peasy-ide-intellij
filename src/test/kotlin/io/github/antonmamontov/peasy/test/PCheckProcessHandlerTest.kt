package io.github.antonmamontov.peasy.test

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.ProcessEvent
import com.intellij.execution.process.ProcessListener
import com.intellij.openapi.util.Key
import com.intellij.testFramework.ApplicationRule
import jetbrains.buildServer.messages.serviceMessages.ServiceMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path

class PCheckProcessHandlerTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val projectFile: Path by lazy { temporary.root.toPath().resolve("ClientServer.pproj") }

    @Test
    fun `reports each test case to the test runner`() {
        val log = temporary.root.toPath().resolve("PCheckerOutput/BugFinding/ClientServer_0_0.txt")
        Files.createDirectories(log.parent)
        Files.writeString(log, "<ErrorLog> Assertion Failed: PSrc/Client.p:37:7 boom\n")
        val handler = PCheckProcessHandler(
            "ClientServer",
            projectFile,
            listOf(
                PCheckRun("tcPass", shell("printf '..... Found 0 bugs.'")),
                PCheckRun("tcFail", shell("echo 'Checker found a bug.'; echo '..... Writing PCheckerOutput/BugFinding/ClientServer_0_0.txt'; echo 'Found 1 bug.'; exit 1")),
                PCheckRun("tcMissing", shell("echo '. Done'")),
            ),
        )

        val output = run(handler)

        assertEquals(1, handler.exitCode)
        assertEquals(
            listOf(
                "testSuiteStarted ClientServer",
                "testStarted tcPass", "testFinished tcPass",
                "testStarted tcFail", "testFailed tcFail", "testFinished tcFail",
                "testStarted tcMissing", "testFailed tcMissing", "testFinished tcMissing",
                "testSuiteFinished ClientServer",
            ),
            messages(output).map { "${it.messageName} ${it.attributes["name"]}" },
        )
        val failures = messages(output).filter { it.messageName == "testFailed" }.associateBy { it.attributes["name"] }
        assertEquals("Assertion Failed: PSrc/Client.p:37:7 boom", failures.getValue("tcFail").attributes["message"])
        assertEquals(null, failures.getValue("tcFail").attributes["error"])
        assertEquals("true", failures.getValue("tcMissing").attributes["error"])
        assertEquals(
            PTestLocator.url(projectFile.toString(), "tcPass"),
            messages(output).first { it.messageName == "testStarted" }.attributes["locationHint"],
        )
        assertTrue(output.contains("Found 0 bugs."))
    }

    @Test
    fun `passes when every test case passes`() {
        val handler = PCheckProcessHandler("ClientServer", projectFile, listOf(PCheckRun("tcPass", shell("echo 'Found 0 bugs.'"))))

        run(handler)

        assertEquals(0, handler.exitCode)
    }

    @Test
    fun `stops the running test case and skips the rest`() {
        val handler = PCheckProcessHandler(
            "ClientServer",
            projectFile,
            listOf(PCheckRun("tcSlow", shell("sleep 30")), PCheckRun("tcNext", shell("echo 'Found 0 bugs.'"))),
        )
        val output = StringBuffer()
        handler.addProcessListener(collector(output))
        handler.startNotify()
        val deadline = System.currentTimeMillis() + 10_000
        while ("sleep 30" !in output && System.currentTimeMillis() < deadline) Thread.sleep(20)

        handler.destroyProcess()

        assertTrue(handler.waitFor(10_000))
        val started = messages(output.toString()).filter { it.messageName == "testStarted" }.map { it.attributes["name"] }
        assertEquals(listOf("tcSlow"), started)
        assertEquals("Stopped", messages(output.toString()).single { it.messageName == "testFailed" }.attributes["message"])
        assertFalse(handler.exitCode == 0)
    }

    private fun run(handler: PCheckProcessHandler): String {
        val output = StringBuffer()
        handler.addProcessListener(collector(output))
        handler.startNotify()
        assertTrue(handler.waitFor(30_000))
        return output.toString()
    }

    private fun collector(output: StringBuffer) = object : ProcessListener {
        override fun onTextAvailable(event: ProcessEvent, outputType: Key<*>) {
            output.append(event.text)
        }
    }

    private fun messages(output: String): List<ServiceMessage> =
        output.lines().filter { it.startsWith(ServiceMessage.SERVICE_MESSAGE_START) }.map { ServiceMessage.parse(it)!! }

    private fun shell(script: String) = GeneralCommandLine("/bin/sh", "-c", script).withWorkDirectory(temporary.root)

    companion object {
        @JvmField
        @ClassRule
        val application = ApplicationRule()
    }
}
