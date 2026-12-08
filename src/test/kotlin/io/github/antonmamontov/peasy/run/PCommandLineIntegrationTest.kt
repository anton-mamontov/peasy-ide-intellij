package io.github.antonmamontov.peasy.run

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.ProcessOutput
import com.intellij.openapi.util.io.FileUtil
import com.intellij.testFramework.ApplicationRule
import io.github.antonmamontov.peasy.compile.PCompilerMessage
import io.github.antonmamontov.peasy.compile.PCompilerOutput
import io.github.antonmamontov.peasy.compile.PCompilerPaths
import io.github.antonmamontov.peasy.test.PCheckOutcome
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

class PCommandLineIntegrationTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `compiles and checks the client server example with the real p`() {
        val executable = PExecutable.find()
        assumeTrue("The P command line tool is not installed", executable != null)
        val directory = temporary.newFolder("ClientServer").toPath()
        FileUtil.copyDir(File("src/test/testData/ClientServer"), directory.toFile())
        val projectFile = directory.resolve("ClientServer.pproj")
        val client = directory.resolve("PSrc/Client.p")
        val source = Files.readString(client)

        val compiled = run(PCommands.compile(executable!!, projectFile, ""))
        assertEquals(compiled.text, 0, compiled.exitCode)
        assertEquals(emptyList<PCompilerMessage>(), PCompilerOutput.compileErrors(compiled.text))

        val passed = run(PCommands.check(executable, directory, "tcSingleClient", 10, ""))
        assertEquals(passed.text, PCheckOutcome.PASSED, PCheckOutcome.of(passed.text, passed.exitCode))

        val missing = run(PCommands.check(executable, directory, "tcNoSuchTest", 10, ""))
        assertEquals(missing.text, PCheckOutcome.ERRORED, PCheckOutcome.of(missing.text, missing.exitCode))

        Files.writeString(client, source.replace("currentBalance =  input.balance;", "currentBalance =  true;"))
        assertErrorOnLine(projectFile, client, 37)

        Files.writeString(client, source.replace("currentBalance =  input.balance;", "currentBalance =  ;"))
        assertErrorOnLine(projectFile, client, 37)

        Files.writeString(client, source.replace("currentBalance =  input.balance;", "currentBalance =  input.balance; assert false, \"boom\";"))
        val buggy = run(PCommands.compile(executable, projectFile, ""))
        assertEquals(buggy.text, 0, buggy.exitCode)
        val failed = run(PCommands.check(executable, directory, "tcSingleClient", 10, ""))
        assertEquals(failed.text, PCheckOutcome.FAILED, PCheckOutcome.of(failed.text, failed.exitCode))
        val message = PCheckOutcome.failureMessage(failed.text, directory)
        assertTrue(message, message.contains("boom"))
        assertTrue(message, message.contains("PSrc/Client.p:38"))
    }

    private fun assertErrorOnLine(projectFile: Path, file: Path, line: Int) {
        val output = run(PCommands.compile(PExecutable.find()!!, projectFile, ""))
        val paths = PCompilerPaths(projectFile.parent)
        output.text.lineSequence().forEach(paths::record)
        val error = PCompilerOutput.compileErrors(output.text).single()
        assertEquals(output.text, line, error.line)
        assertEquals(output.text, file.toRealPath(), paths.resolve(error.path)?.toRealPath())
    }

    private fun run(commandLine: GeneralCommandLine): ProcessOutput =
        runBlocking { PProcesses.run(commandLine) }

    private val ProcessOutput.text: String
        get() = stdout + stderr

    companion object {
        @JvmField
        @ClassRule
        val application = ApplicationRule()
    }
}
