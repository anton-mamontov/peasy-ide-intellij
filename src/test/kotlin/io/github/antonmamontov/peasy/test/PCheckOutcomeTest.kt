package io.github.antonmamontov.peasy.test

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class PCheckOutcomeTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `passes when p check finds no bugs`() {
        assertEquals(PCheckOutcome.PASSED, PCheckOutcome.of(PASSED_OUTPUT, 0))
    }

    @Test
    fun `fails when p check finds a bug`() {
        assertEquals(PCheckOutcome.FAILED, PCheckOutcome.of(FAILED_OUTPUT, 1))
    }

    @Test
    fun `errors when p check runs no test case`() {
        assertEquals(PCheckOutcome.ERRORED, PCheckOutcome.of(MISSING_TEST_OUTPUT, 0))
    }

    @Test
    fun `errors when p check exits badly without finding a bug`() {
        assertEquals(PCheckOutcome.ERRORED, PCheckOutcome.of("..... Found 0 bugs.", 134))
    }

    @Test
    fun `explains a failure with the error log of its trace`() {
        val directory = temporary.root.toPath()
        val log = directory.resolve("PCheckerOutput/BugFinding/ClientServer_0_0.txt")
        Files.createDirectories(log.parent)
        Files.writeString(log, "<TestLog> Running test 'tcSingleClient'.\n<ErrorLog> Assertion Failed: PSrc/Client.p:37:7 boom\n")
        val coverage = directory.resolve("PCheckerOutput/BugFinding/ClientServer.coverage.txt")
        Files.writeString(coverage, "<ErrorLog> not this one\n")

        assertEquals("Assertion Failed: PSrc/Client.p:37:7 boom", PCheckOutcome.failureMessage(FAILED_OUTPUT, directory))
    }

    @Test
    fun `explains a failure plainly when its trace is gone`() {
        assertEquals("p check found a bug", PCheckOutcome.failureMessage(FAILED_OUTPUT, temporary.root.toPath()))
    }

    private companion object {
        val PASSED_OUTPUT = """
            .. Running test cases with prefix 'tcSingleClient':
            tcSingleClient
            .. Test case :: tcSingleClient
            ..... Schedule #1
            ... Emitting coverage report:
            ..... Writing PCheckerOutput/BugFinding/ClientServer.coverage.txt
            ... Checking statistics:
            ..... Found 0 bugs.
            ..... Writing PCheckerOutput/BugFinding/ClientServer_pchecker_summary.txt
            . Done
        """.trimIndent()

        val FAILED_OUTPUT = """
            .. Running test cases with prefix 'tcSingleClient':
            tcSingleClient
            .. Test case :: tcSingleClient
            ..... Schedule #1
            Checker found a bug.
            ... Emitting traces:
            ..... Writing PCheckerOutput/BugFinding/ClientServer.coverage.txt
            ..... Writing PCheckerOutput/BugFinding/ClientServer_0_0.txt
            ..... Writing PCheckerOutput/BugFinding/ClientServer_0_0.trace.json
            ... Checking statistics:
            ..... Found 1 bug.
            ..... Writing PCheckerOutput/BugFinding/ClientServer_pchecker_summary.txt
            . Done
        """.trimIndent()

        val MISSING_TEST_OUTPUT = """
            .. Running test cases with prefix 'noSuchTest':
            . Done
        """.trimIndent()
    }
}
