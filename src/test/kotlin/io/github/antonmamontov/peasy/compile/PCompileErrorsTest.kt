package io.github.antonmamontov.peasy.compile

import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.components.service
import com.intellij.openapi.util.io.FileUtil
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.nio.file.Files
import java.nio.file.Path

class PCompileErrorsTest : BasePlatformTestCase() {
    private val errors: PCompileErrors
        get() = project.service()

    override fun tearDown() {
        try {
            errors.replace(PROJECT_KEY, emptyMap())
        } catch (e: Throwable) {
            addSuppressedException(e)
        } finally {
            super.tearDown()
        }
    }

    fun testErrorsAreShownOnTheirToken() {
        val text = "machine Client {\n    var x: int;\n    start state Init { entry { x = true; } }\n}\n"
        myFixture.configureByText("Client.p", text)
        val line = text.lines()[2]
        errors.replace(PROJECT_KEY, mapOf(keyOfEditorFile() to listOf(PCompileError(2, line.indexOf("true"), "got type: bool, expected: int"))))

        val highlighted = myFixture.doHighlighting(HighlightSeverity.ERROR).single()
        assertEquals("got type: bool, expected: int", highlighted.description)
        assertEquals("true", highlighted.text)
    }

    fun testErrorsPastTheEndOfALineMarkTheLine() {
        val text = "machine Client {\n    var x: int\n}\n"
        myFixture.configureByText("Client.p", text)
        errors.replace(PROJECT_KEY, mapOf(keyOfEditorFile() to listOf(PCompileError(1, 200, "missing ';'"))))

        assertEquals("    var x: int", myFixture.doHighlighting(HighlightSeverity.ERROR).single().text)
    }

    fun testErrorsOnLinesThatNoLongerExistAreDropped() {
        myFixture.configureByText("Client.p", "machine Client {}\n")
        errors.replace(PROJECT_KEY, mapOf(keyOfEditorFile() to listOf(PCompileError(40, 0, "gone"))))

        assertEmpty(myFixture.doHighlighting(HighlightSeverity.ERROR))
    }

    fun testAnEmptyCompileClearsTheErrors() {
        myFixture.configureByText("Client.p", "machine Client {}\n")
        errors.replace(PROJECT_KEY, mapOf(keyOfEditorFile() to listOf(PCompileError(0, 0, "old"))))
        errors.replace(PROJECT_KEY, emptyMap())

        assertEmpty(myFixture.doHighlighting(HighlightSeverity.ERROR))
    }

    fun testCompilerOutputIsPublishedToItsFiles() {
        val directory = FileUtil.createTempDirectory("peasy", null, true).toPath()
        val projectFile = write(directory.resolve("ClientServer.pproj"), "<Project/>")
        val client = write(directory.resolve("PSrc/Client.p"), "machine Client {}\n")
        val server = write(directory.resolve("PSrc/Server.p"), "machine Server {}\n")
        val output = """
            ....... includes p file: $client
            ....... includes p file: $server
            [Error:] [PSrc/Client.p:2:3] undefined event
            [Parser Error:] [Server.p] parse error: line 1:8 mismatched input
        """.trimIndent()

        errors.publish(projectFile, output)

        assertEquals(listOf(PCompileError(1, 2, "undefined event")), errors.errorsIn(virtualFile(client)))
        assertEquals(listOf(PCompileError(0, 8, "mismatched input")), errors.errorsIn(virtualFile(server)))

        errors.publish(projectFile, "Build succeeded.")

        assertEmpty(errors.errorsIn(virtualFile(client)))
    }

    private fun keyOfEditorFile(): String = PCompileErrors.keyOf(myFixture.file.virtualFile)

    private fun write(path: Path, text: String): Path {
        Files.createDirectories(path.parent)
        return Files.writeString(path, text)
    }

    private fun virtualFile(path: Path) = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(path)!!

    private companion object {
        const val PROJECT_KEY = "ClientServer.pproj"
    }
}
