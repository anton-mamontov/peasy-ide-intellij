package io.github.antonmamontov.peasy.run

import com.intellij.execution.configurations.PathEnvironmentVariableUtil
import com.intellij.openapi.util.SystemInfo
import io.github.antonmamontov.peasy.settings.PApplicationSettings
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path

object PExecutable {
    const val MISSING = "The P command line tool was not found. Install P " +
        "(https://p-org.github.io/P/getstarted/install/) or set its path in Settings | Languages & Frameworks | P (Peasy)."

    fun find(): Path? {
        val configured = PApplicationSettings.getInstance().state.pExecutablePath.orEmpty().trim()
        if (configured.isNotEmpty()) return executable(configured)
        PathEnvironmentVariableUtil.findInPath(executableName)?.let { return it.toPath() }
        return executable(Path.of(System.getProperty("user.home"), ".dotnet", "tools", executableName).toString())
    }

    private val executableName: String
        get() = if (SystemInfo.isWindows) "p.exe" else "p"

    private fun executable(path: String): Path? =
        try {
            Path.of(path).takeIf { Files.isRegularFile(it) && Files.isExecutable(it) }
        } catch (_: InvalidPathException) {
            null
        }
}
