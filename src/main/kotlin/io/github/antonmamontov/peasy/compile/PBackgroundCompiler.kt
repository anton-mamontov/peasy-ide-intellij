package io.github.antonmamontov.peasy.compile

import com.intellij.execution.ExecutionException
import com.intellij.notification.NotificationType
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.newvfs.BulkFileListener
import com.intellij.openapi.vfs.newvfs.events.VFileContentChangeEvent
import com.intellij.openapi.vfs.newvfs.events.VFileEvent
import com.intellij.platform.ide.progress.withBackgroundProgress
import io.github.antonmamontov.peasy.lang.isPFile
import io.github.antonmamontov.peasy.run.PCommands
import io.github.antonmamontov.peasy.run.PExecutable
import io.github.antonmamontov.peasy.run.PNotifications
import io.github.antonmamontov.peasy.run.PProcesses
import io.github.antonmamontov.peasy.run.PProjects
import io.github.antonmamontov.peasy.settings.PProjectSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

class PCompileOnSave(private val project: Project) : BulkFileListener {
    override fun after(events: List<VFileEvent>) {
        if (project.isDisposed || !PProjectSettings.getInstance(project).state.compileOnSave) return
        val fileIndex = ProjectFileIndex.getInstance(project)
        events.asSequence()
            .filterIsInstance<VFileContentChangeEvent>()
            .map { it.file }
            .filter { it.isPFile() && fileIndex.isInContent(it) }
            .forEach { project.service<PBackgroundCompiler>().schedule(it) }
    }
}

@Service(Service.Level.PROJECT)
class PBackgroundCompiler(private val project: Project, private val scope: CoroutineScope) {
    private val pending = ConcurrentHashMap<String, Job>()

    @Volatile
    private var warnedAboutMissingP = false

    fun schedule(file: VirtualFile) {
        val projectFile = PProjects.projectFileOf(file) ?: return
        val key = projectFile.path
        pending.remove(key)?.cancel()
        pending[key] = scope.launch {
            delay(DEBOUNCE_MILLIS)
            compile(Path.of(projectFile.path))
        }
    }

    private suspend fun compile(projectFile: Path) {
        val executable = PExecutable.find() ?: return warnAboutMissingP()
        val commandLine = PCommands.compile(executable, projectFile, "")
        val output = try {
            withBackgroundProgress(project, "Compiling ${projectFile.fileName}") { PProcesses.run(commandLine) }
        } catch (e: ExecutionException) {
            PNotifications.notify(project, "Could not run p compile: ${e.message}", NotificationType.ERROR)
            return
        }
        project.service<PCompileErrors>().publish(projectFile, output.stdout + output.stderr)
    }

    private fun warnAboutMissingP() {
        if (warnedAboutMissingP) return
        warnedAboutMissingP = true
        PNotifications.notify(project, PExecutable.MISSING, NotificationType.WARNING)
    }

    private companion object {
        const val DEBOUNCE_MILLIS = 500L
    }
}
