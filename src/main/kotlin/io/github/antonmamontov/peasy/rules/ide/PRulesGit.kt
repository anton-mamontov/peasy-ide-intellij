package io.github.antonmamontov.peasy.rules.ide

import com.intellij.execution.ExecutionException
import com.intellij.execution.configurations.GeneralCommandLine
import io.github.antonmamontov.peasy.navigation.ProjectFile
import io.github.antonmamontov.peasy.run.PProjects
import java.io.InputStream
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import kotlin.concurrent.thread

class PRulesBase(val ref: String, val revision: String, val files: List<ProjectFile>)

class PRulesGitException(message: String) : Exception(message)

object PRulesGit {
    val BASE_REFS = listOf("origin/main", "main")

    fun base(directory: Path): PRulesBase {
        val root = Path.of(git(directory, "rev-parse", "--show-toplevel").trim()).toRealPath()
        val ref = BASE_REFS.firstOrNull { exists(root, it) }
            ?: throw PRulesGitException("The repository has neither ${BASE_REFS.joinToString(" nor ")}")
        val revision = git(root, "merge-base", "HEAD", ref).trim()
        val scope = root.relativize(directory.toRealPath()).joinToString("/").ifEmpty { "." }
        val paths = git(root, "ls-tree", "-r", "-z", "--name-only", revision, "--", scope)
            .split('\u0000')
            .filter { it.endsWith(".p") && it.split('/').none { part -> part in PProjects.GENERATED_DIRECTORIES } }
        val texts = contents(root, revision, paths)
        return PRulesBase(ref, revision, paths.zip(texts) { path, text -> ProjectFile(root.resolve(path).toString(), text) })
    }

    private fun exists(root: Path, ref: String): Boolean =
        run(root, listOf("rev-parse", "--verify", "--quiet", "$ref^{commit}")).exitCode == 0

    private fun git(directory: Path, vararg arguments: String): String {
        val result = run(directory, arguments.toList())
        if (result.exitCode != 0) throw PRulesGitException(result.errors.trim().ifEmpty { "git ${arguments.first()} failed" })
        return result.output
    }

    private fun run(directory: Path, arguments: List<String>): GitOutput {
        val process = start(directory, arguments)
        process.outputStream.close()
        val errors = drain(process.errorStream)
        val output = process.inputStream.readAllBytes().toString(UTF_8)
        return GitOutput(process.waitFor(), output, errors.get())
    }

    private fun contents(root: Path, revision: String, paths: List<String>): List<String> {
        if (paths.isEmpty()) return emptyList()
        val process = start(root, listOf("cat-file", "--batch"))
        val errors = drain(process.errorStream)
        val writer = thread(isDaemon = true) {
            process.outputStream.bufferedWriter(UTF_8).use { input -> paths.forEach { input.write("$revision:$it\n") } }
        }
        val texts = process.inputStream.buffered().use { output -> paths.map { path -> readObject(output, path) } }
        writer.join()
        if (process.waitFor() != 0) throw PRulesGitException(errors.get().trim().ifEmpty { "git cat-file failed" })
        return texts
    }

    private fun readObject(output: InputStream, path: String): String {
        val header = readLine(output) ?: throw PRulesGitException("git cat-file stopped before $path")
        val size = header.split(' ').getOrNull(2)?.toIntOrNull() ?: throw PRulesGitException("git cat-file could not read $path: $header")
        val text = output.readNBytes(size).toString(UTF_8)
        output.read()
        return text
    }

    private fun readLine(input: InputStream): String? {
        val line = StringBuilder()
        while (true) {
            val byte = input.read()
            if (byte < 0) return line.takeIf { it.isNotEmpty() }?.toString()
            if (byte == '\n'.code) return line.toString()
            line.append(byte.toChar())
        }
    }

    private fun drain(stream: InputStream): CompletableFuture<String> =
        CompletableFuture.supplyAsync { stream.readAllBytes().toString(UTF_8) }

    private fun start(directory: Path, arguments: List<String>): Process =
        try {
            GeneralCommandLine(listOf("git") + arguments)
                .withWorkingDirectory(directory)
                .withCharset(UTF_8)
                .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE)
                .withEnvironment("GIT_OPTIONAL_LOCKS", "0")
                .createProcess()
        } catch (e: ExecutionException) {
            throw PRulesGitException("Could not run git: ${e.message}")
        }

    private class GitOutput(val exitCode: Int, val output: String, val errors: String)
}
