package io.github.antonmamontov.peasy.run

import com.intellij.execution.configurations.RuntimeConfigurationError
import com.intellij.openapi.vfs.VirtualFile
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path

object PProjects {
    const val EXTENSION = "pproj"
    val GENERATED_DIRECTORIES = setOf("PGenerated", "PCheckerOutput", "node_modules", ".git")

    fun projectFileOf(file: VirtualFile): VirtualFile? {
        if (!file.isDirectory && file.extension == EXTENSION) return file
        var directory: VirtualFile? = if (file.isDirectory) file else file.parent
        while (directory != null) {
            directory.children
                .filter { !it.isDirectory && it.extension == EXTENSION }
                .minByOrNull { it.name }
                ?.let { return it }
            directory = directory.parent
        }
        return null
    }

    fun checkProjectFile(path: String) {
        if (path.isBlank()) throw RuntimeConfigurationError("Choose the project's .pproj file")
        val exists = try {
            Files.isRegularFile(Path.of(path))
        } catch (_: InvalidPathException) {
            false
        }
        if (!exists) throw RuntimeConfigurationError("The project file $path does not exist")
    }

    fun checkExecutable() {
        if (PExecutable.find() == null) throw RuntimeConfigurationError(PExecutable.MISSING)
    }
}
