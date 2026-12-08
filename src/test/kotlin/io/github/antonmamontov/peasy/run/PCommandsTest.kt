package io.github.antonmamontov.peasy.run

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Path

class PCommandsTest {
    private val executable = Path.of("/usr/local/bin/p")

    @Test
    fun `compiles the project in its own directory`() {
        val commandLine = PCommands.compile(executable, Path.of("/work/ClientServer/ClientServer.pproj"), "")

        assertEquals(listOf("compile", "--pproj", "/work/ClientServer/ClientServer.pproj"), commandLine.parametersList.list)
        assertEquals(Path.of("/work/ClientServer"), commandLine.workingDirectory)
    }

    @Test
    fun `passes a compile mode on`() {
        val commandLine = PCommands.compile(executable, Path.of("/work/ClientServer/ClientServer.pproj"), " pex ")

        assertEquals(listOf("compile", "--pproj", "/work/ClientServer/ClientServer.pproj", "--mode", "pex"), commandLine.parametersList.list)
    }

    @Test
    fun `checks one test case with the default schedules`() {
        val commandLine = PCommands.check(executable, Path.of("/work/ClientServer"), "tcSingleClient", 1000, "")

        assertEquals(listOf("check", "-tc", "tcSingleClient", "-s", "1000"), commandLine.parametersList.list)
        assertEquals(Path.of("/work/ClientServer"), commandLine.workingDirectory)
    }

    @Test
    fun `keeps extra arguments but never a second test case`() {
        assertEquals(
            listOf("-tc", "tcSingleClient", "-s", "1000", "--seed", "5", "--outdir", "my traces"),
            PCommands.checkArguments("tcSingleClient", 1000, "--seed 5 -tc other --testcase another --outdir \"my traces\""),
        )
    }

    @Test
    fun `lets extra arguments set the schedules`() {
        assertEquals(listOf("-tc", "tcSingleClient", "--schedules", "10"), PCommands.checkArguments("tcSingleClient", 1000, "--schedules 10"))
        assertEquals(listOf("-tc", "tcSingleClient", "-s", "10", "-v"), PCommands.checkArguments("tcSingleClient", 1000, "-s 10 -v"))
    }
}
