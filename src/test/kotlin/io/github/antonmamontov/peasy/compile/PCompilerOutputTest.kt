package io.github.antonmamontov.peasy.compile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PCompilerOutputTest {
    @Test
    fun `reads a type error with its one-based column`() {
        assertEquals(
            listOf(PCompilerMessage("PSrc/Client.p", 26, 22, "got type: bool, expected: int")),
            PCompilerOutput.compileErrors("[Error:] [PSrc/Client.p:27:23] got type: bool, expected: int"),
        )
    }

    @Test
    fun `reads a parse error with its zero-based column`() {
        assertEquals(
            listOf(PCompilerMessage("Server.p", 15, 2, "extraneous input 'x' expecting ';'")),
            PCompilerOutput.compileErrors("[Parser Error:] [Server.p] parse error: line 16:2 extraneous input 'x' expecting ';'"),
        )
    }

    @Test
    fun `reads an error whose location starts its own line`() {
        assertEquals(
            listOf(PCompilerMessage("PSrc/Client.p", 26, 22, "undefined event")),
            PCompilerOutput.compileErrors("[Error:]\n[PSrc/Client.p:27:23] undefined event"),
        )
    }

    @Test
    fun `ignores the lines around the errors`() {
        val output = """
            .. Searching for a P project file *.pproj locally in the current folder
            .. Found P project file: /work/ClientServer/ClientServer.pproj
            ----------------------------------------
            ==== Loading project file: /work/ClientServer/ClientServer.pproj
            ....... includes p file: /work/ClientServer/PSrc/Client.p
            ----------------------------------------
            Parsing ...
            ~~ [PTool]: Thanks for using P! ~~
        """.trimIndent()
        assertEquals(emptyList<PCompilerMessage>(), PCompilerOutput.compileErrors(output))
    }

    @Test
    fun `links the bracketed location of a type error`() {
        val line = "[Error:] [PSrc/Client.p:27:23] got type: bool"
        val located = PCompilerOutput.locate(line)!!
        assertEquals("[PSrc/Client.p:27:23]", line.substring(located.range))
    }

    @Test
    fun `links the file of a parse error`() {
        val line = "[Parser Error:] [Server.p] parse error: line 16:2 mismatched input"
        val located = PCompilerOutput.locate(line)!!
        assertEquals("Server.p", line.substring(located.range))
        assertEquals(PCompilerMessage("Server.p", 15, 2, "mismatched input"), located.message)
    }

    @Test
    fun `links a bare location such as a failed assertion`() {
        val line = "<ErrorLog> Assertion Failed: PSrc/Client.p:37:7 boom"
        val located = PCompilerOutput.locate(line)!!
        assertEquals("PSrc/Client.p:37:7", line.substring(located.range))
        assertEquals(PCompilerMessage("PSrc/Client.p", 36, 6, "boom"), located.message)
    }

    @Test
    fun `links nothing in a line without a location`() {
        assertNull(PCompilerOutput.locate(".. Found P project file: /work/ClientServer/ClientServer.pproj"))
        assertNull(PCompilerOutput.locate("Checker found a bug."))
    }

    @Test
    fun `reads included files`() {
        assertEquals(
            "/work/ClientServer/PSrc/Client.p",
            PCompilerOutput.include("....... includes p file: /work/ClientServer/PSrc/Client.p"),
        )
        assertNull(PCompilerOutput.include("Parsing ..."))
    }

    @Test
    fun `never reports a negative position`() {
        val message = PCompilerOutput.compileErrors("[Error:] [Client.p:0:0] odd").single()
        assertTrue(message.line == 0 && message.column == 0)
    }
}
