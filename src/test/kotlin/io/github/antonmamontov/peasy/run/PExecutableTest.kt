package io.github.antonmamontov.peasy.run

import com.intellij.openapi.util.io.FileUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import io.github.antonmamontov.peasy.settings.PApplicationSettings
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions

class PExecutableTest : BasePlatformTestCase() {
    private val settings: PApplicationSettings.Settings
        get() = PApplicationSettings.getInstance().state

    override fun tearDown() {
        try {
            settings.pExecutablePath = ""
        } catch (e: Throwable) {
            addSuppressedException(e)
        } finally {
            super.tearDown()
        }
    }

    fun testTheConfiguredExecutableWins() {
        val p = FileUtil.createTempDirectory("peasy", null, true).toPath().resolve("p")
        Files.writeString(p, "#!/bin/sh\n")
        Files.setPosixFilePermissions(p, PosixFilePermissions.fromString("rwxr-xr-x"))
        settings.pExecutablePath = p.toString()

        assertEquals(p, PExecutable.find())
    }

    fun testAConfiguredPathThatIsNotAnExecutableFindsNothing() {
        val notExecutable = FileUtil.createTempDirectory("peasy", null, true).toPath().resolve("p")
        Files.writeString(notExecutable, "")
        settings.pExecutablePath = notExecutable.toString()

        assertNull(PExecutable.find())
    }
}
