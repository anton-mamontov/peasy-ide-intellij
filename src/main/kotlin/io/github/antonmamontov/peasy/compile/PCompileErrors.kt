package io.github.antonmamontov.peasy.compile

import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer
import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.ExternalAnnotator
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.editor.Document
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.TextRange
import com.intellij.openapi.util.io.FileUtil
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiWhiteSpace
import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

data class PCompileError(val line: Int, val column: Int, val text: String)

@Service(Service.Level.PROJECT)
class PCompileErrors(private val project: Project) {
    private val byProjectFile = ConcurrentHashMap<String, Map<String, List<PCompileError>>>()

    fun errorsIn(file: VirtualFile): List<PCompileError> {
        val key = keyOf(file)
        return byProjectFile.values.flatMap { it[key].orEmpty() }
    }

    fun publish(projectFile: Path, output: String) {
        val paths = PCompilerPaths(projectFile.parent)
        output.lineSequence().forEach(paths::record)
        val errors = PCompilerOutput.compileErrors(output)
            .mapNotNull { message ->
                paths.resolve(message.path)?.let { keyOf(it) to PCompileError(message.line, message.column, message.text) }
            }
            .groupBy({ it.first }, { it.second })
        replace(keyOf(projectFile), errors)
    }

    fun replace(projectKey: String, errors: Map<String, List<PCompileError>>) {
        val previous = if (errors.isEmpty()) byProjectFile.remove(projectKey) else byProjectFile.put(projectKey, errors)
        if (previous.isNullOrEmpty() && errors.isEmpty()) return
        ApplicationManager.getApplication().invokeLater(
            { DaemonCodeAnalyzer.getInstance(project).restart(this) },
            project.disposed,
        )
    }

    companion object {
        fun keyOf(file: VirtualFile): String =
            try {
                keyOf(file.toNioPath())
            } catch (_: UnsupportedOperationException) {
                file.path
            }

        fun keyOf(path: Path): String {
            val canonical = try {
                path.toRealPath()
            } catch (_: IOException) {
                path.toAbsolutePath().normalize()
            }
            return FileUtil.toSystemIndependentName(canonical.toString())
        }
    }
}

class PCompileErrorAnnotator : ExternalAnnotator<List<PCompileError>, List<PCompileError>>(), DumbAware {
    override fun collectInformation(file: PsiFile): List<PCompileError>? {
        val virtualFile = file.virtualFile ?: return null
        return file.project.service<PCompileErrors>().errorsIn(virtualFile).ifEmpty { null }
    }

    override fun doAnnotate(collectedInfo: List<PCompileError>?): List<PCompileError>? = collectedInfo

    override fun apply(file: PsiFile, annotationResult: List<PCompileError>?, holder: AnnotationHolder) {
        val document = file.viewProvider.document ?: return
        for (error in annotationResult.orEmpty()) {
            if (error.line !in 0 until document.lineCount) continue
            val range = rangeOf(file, document, error)
            val annotation = holder.newAnnotation(HighlightSeverity.ERROR, error.text).range(range)
            if (range.isEmpty) annotation.afterEndOfLine().create() else annotation.create()
        }
    }

    private fun rangeOf(file: PsiFile, document: Document, error: PCompileError): TextRange {
        val line = TextRange(document.getLineStartOffset(error.line), document.getLineEndOffset(error.line))
        val offset = (line.startOffset + error.column).coerceIn(line.startOffset, line.endOffset)
        val token = file.findElementAt(offset)?.takeUnless { it is PsiWhiteSpace }?.textRange?.intersection(line)
        return token?.takeUnless { it.isEmpty } ?: line
    }
}
