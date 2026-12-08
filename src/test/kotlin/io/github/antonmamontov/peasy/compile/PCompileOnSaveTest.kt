package io.github.antonmamontov.peasy.compile

import com.intellij.openapi.application.runWriteAction
import com.intellij.openapi.components.service
import com.intellij.openapi.util.io.FileUtil
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.PsiTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import io.github.antonmamontov.peasy.settings.PApplicationSettings
import io.github.antonmamontov.peasy.settings.PProjectSettings
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions

class PCompileOnSaveTest : BasePlatformTestCase() {
    private lateinit var directory: Path
    private lateinit var root: VirtualFile

    override fun setUp() {
        super.setUp()
        directory = FileUtil.createTempDirectory("peasy", null, true).toPath()
        write("ClientServer.pproj", "<Project/>")
        write("PSrc/Client.p", "machine Client {}\n")
        write("notes.txt", "")
        val p = write("p", "#!/bin/sh\necho run >> \"${directory.resolve("runs")}\"\necho '[Error:] [PSrc/Client.p:1:9] undefined machine'\n")
        Files.setPosixFilePermissions(p, PosixFilePermissions.fromString("rwxr-xr-x"))
        root = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(directory)!!
        root.refresh(false, true)
        PsiTestUtil.addContentRoot(module, root)
        PApplicationSettings.getInstance().state.pExecutablePath = p.toString()
    }

    override fun tearDown() {
        try {
            PsiTestUtil.removeContentEntry(module, root)
            PApplicationSettings.getInstance().state.pExecutablePath = ""
            PProjectSettings.getInstance(project).state.compileOnSave = true
            project.service<PCompileErrors>().replace(PCompileErrors.keyOf(directory.resolve("ClientServer.pproj")), emptyMap())
        } catch (e: Throwable) {
            addSuppressedException(e)
        } finally {
            super.tearDown()
        }
    }

    fun testSavingAPFileCompilesItsProject() {
        val client = file("PSrc/Client.p")

        save(client, "machine Client { var server: Server; }\n")

        waitUntil { errorsIn(client).isNotEmpty() }
        assertEquals(listOf(PCompileError(0, 8, "undefined machine")), errorsIn(client))
    }

    fun testSavesInQuickSuccessionCompileOnce() {
        val client = file("PSrc/Client.p")

        save(client, "machine Client { }\n")
        save(client, "machine Client {  }\n")
        save(client, "machine Client {   }\n")

        waitUntil { errorsIn(client).isNotEmpty() }
        pumpEventsFor(1_000)
        assertEquals(1, runs())
    }

    fun testNothingCompilesWithTheSettingOff() {
        PProjectSettings.getInstance(project).state.compileOnSave = false

        save(file("PSrc/Client.p"), "machine Client { }\n")

        pumpEventsFor(1_500)
        assertEquals(0, runs())
    }

    fun testOnlyPFilesInTheProjectCompile() {
        val outside = FileUtil.createTempDirectory("outside", null, true).toPath()
        Files.writeString(outside.resolve("Elsewhere.pproj"), "<Project/>")
        Files.writeString(outside.resolve("Elsewhere.p"), "")

        save(file("notes.txt"), "a note")
        save(LocalFileSystem.getInstance().refreshAndFindFileByNioFile(outside.resolve("Elsewhere.p"))!!, "machine Elsewhere {}\n")

        pumpEventsFor(1_500)
        assertEquals(0, runs())
    }

    private fun write(relative: String, text: String): Path {
        val path = directory.resolve(relative)
        Files.createDirectories(path.parent)
        return Files.writeString(path, text)
    }

    private fun file(relative: String): VirtualFile = root.findFileByRelativePath(relative)!!

    private fun save(file: VirtualFile, text: String) {
        runWriteAction { VfsUtil.saveText(file, text) }
    }

    private fun errorsIn(file: VirtualFile): List<PCompileError> = project.service<PCompileErrors>().errorsIn(file)

    private fun runs(): Int = directory.resolve("runs").takeIf(Files::exists)?.let(Files::readAllLines)?.size ?: 0

    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition()) {
            assertTrue("Timed out waiting for the background compile", System.currentTimeMillis() < deadline)
            pumpEventsFor(20)
        }
    }

    private fun pumpEventsFor(millis: Long) {
        val until = System.currentTimeMillis() + millis
        while (System.currentTimeMillis() < until) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue()
            Thread.sleep(10)
        }
    }
}
