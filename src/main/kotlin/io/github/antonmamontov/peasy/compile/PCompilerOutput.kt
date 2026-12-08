package io.github.antonmamontov.peasy.compile

import com.intellij.execution.filters.Filter
import com.intellij.execution.filters.OpenFileHyperlinkInfo
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import io.github.antonmamontov.peasy.run.PProjects
import java.io.IOException
import java.io.UncheckedIOException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList

data class PCompilerMessage(val path: String, val line: Int, val column: Int, val text: String)

data class PLocatedMessage(val message: PCompilerMessage, val range: IntRange)

object PCompilerOutput {
    private val PARSE_ERROR = Regex("""\[([^\[\]]+?\.p)]\s*parse error:\s*line\s+(\d+):(\d+)\s*(.*)""")
    private val TYPE_ERROR = Regex("""\[([^\[\]]+?\.p):(\d+):(\d+)]\s*(.*)""")
    private val BARE_LOCATION = Regex("""(?<![\w./\\-])([\w./\\-]+\.p):(\d+):(\d+)\s*(.*)""")
    private val INCLUDE = Regex("""includes p file:\s*(.+\.p)\s*$""")

    fun compileErrors(output: String): List<PCompilerMessage> =
        output.lineSequence().mapNotNull { compileError(it)?.message }.toList()

    fun locate(line: String): PLocatedMessage? = compileError(line) ?: BARE_LOCATION.find(line)?.let { match ->
        val (path, row, column, text) = match.destructured
        PLocatedMessage(message(path, row, column.toInt() - 1, text), match.groups[1]!!.range.first..match.groups[3]!!.range.last)
    }

    fun include(line: String): String? = INCLUDE.find(line)?.groupValues?.get(1)

    private fun compileError(line: String): PLocatedMessage? {
        PARSE_ERROR.find(line)?.let { match ->
            val (path, row, column, text) = match.destructured
            return PLocatedMessage(message(path, row, column.toInt(), text), match.groups[1]!!.range)
        }
        return TYPE_ERROR.find(line)?.let { match ->
            val (path, row, column, text) = match.destructured
            PLocatedMessage(message(path, row, column.toInt() - 1, text), match.range.first..match.groups[3]!!.range.last + 1)
        }
    }

    private fun message(path: String, row: String, column: Int, text: String) =
        PCompilerMessage(path, maxOf(row.toInt() - 1, 0), maxOf(column, 0), text.trim())
}

class PCompilerPaths(private val projectDirectory: Path) {
    private val included = CopyOnWriteArrayList<Path>()

    fun record(line: String) {
        PCompilerOutput.include(line)?.let(::parse)?.let(included::add)
    }

    fun resolve(path: String): Path? {
        val candidate = parse(path) ?: return null
        if (candidate.isAbsolute) return candidate.takeIf(Files::isRegularFile)
        projectDirectory.resolve(candidate).normalize().takeIf(Files::isRegularFile)?.let { return it }
        included.firstOrNull { it.endsWith(candidate) }?.let { return it }
        return search(candidate)
    }

    private fun search(relative: Path): Path? {
        if (!Files.isDirectory(projectDirectory)) return null
        return try {
            Files.walk(projectDirectory, MAX_SEARCH_DEPTH).use { paths ->
                paths.filter { Files.isRegularFile(it) && it.endsWith(relative) && !isGenerated(it) }.findFirst().orElse(null)
            }
        } catch (_: IOException) {
            null
        } catch (_: UncheckedIOException) {
            null
        }
    }

    private fun isGenerated(path: Path): Boolean =
        projectDirectory.relativize(path).any { it.toString() in PProjects.GENERATED_DIRECTORIES }

    private fun parse(path: String): Path? =
        try {
            Path.of(path.trim())
        } catch (_: InvalidPathException) {
            null
        }

    private companion object {
        const val MAX_SEARCH_DEPTH = 8
    }
}

class PCompilerConsoleFilter(private val project: Project, private val paths: PCompilerPaths) : Filter, DumbAware {
    override fun applyFilter(line: String, entireLength: Int): Filter.Result? {
        paths.record(line)
        val located = PCompilerOutput.locate(line) ?: return null
        val path = paths.resolve(located.message.path) ?: return null
        val file = LocalFileSystem.getInstance().findFileByNioFile(path) ?: return null
        val lineStart = entireLength - line.length
        val link = OpenFileHyperlinkInfo(project, file, located.message.line, located.message.column)
        return Filter.Result(lineStart + located.range.first, lineStart + located.range.last + 1, link)
    }
}
