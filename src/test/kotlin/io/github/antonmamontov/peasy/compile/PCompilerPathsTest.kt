package io.github.antonmamontov.peasy.compile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path

class PCompilerPathsTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val projectDirectory: Path by lazy { temporary.newFolder("ClientServer").toPath() }

    @Test
    fun `resolves a path relative to the project`() {
        val client = file("PSrc/Client.p")
        assertEquals(client, PCompilerPaths(projectDirectory).resolve("PSrc/Client.p"))
    }

    @Test
    fun `resolves an absolute path that exists`() {
        val client = file("PSrc/Client.p")
        assertEquals(client, PCompilerPaths(projectDirectory).resolve(client.toString()))
        assertNull(PCompilerPaths(projectDirectory).resolve(projectDirectory.resolve("Missing.p").toString()))
    }

    @Test
    fun `resolves a bare file name through the included files`() {
        val shared = temporary.newFolder("Shared").toPath().resolve("Common.p").also { Files.writeString(it, "") }
        val paths = PCompilerPaths(projectDirectory)
        paths.record("....... includes p file: $shared")
        assertEquals(shared, paths.resolve("Common.p"))
    }

    @Test
    fun `resolves a bare file name by searching the project and skipping generated code`() {
        file("PGenerated/Client.p")
        val client = file("PSrc/Client.p")
        assertEquals(client, PCompilerPaths(projectDirectory).resolve("Client.p"))
    }

    @Test
    fun `resolves nothing for a file that is not there`() {
        file("PSrc/Client.p")
        assertNull(PCompilerPaths(projectDirectory).resolve("Server.p"))
    }

    private fun file(relative: String): Path {
        val path = projectDirectory.resolve(relative)
        Files.createDirectories(path.parent)
        Files.writeString(path, "")
        return path
    }
}
