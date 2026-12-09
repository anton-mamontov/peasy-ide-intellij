package io.github.antonmamontov.peasy.rules.ide

import com.intellij.testFramework.ApplicationRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path

class PRulesGitTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `reads the project's P files at the merge-base with main`() {
        val repository = repository()
        write(repository, "spec/Orders.p", "fun f() { assert true, \"On main.\"; }")
        write(repository, "spec/PGenerated/Orders.p", "generated")
        write(repository, "spec/notes.txt", "not P")
        write(repository, "other/Elsewhere.p", "outside the project")
        git(repository, "add", ".")
        git(repository, "commit", "-q", "-m", "main")
        val mainRevision = git(repository, "rev-parse", "HEAD").trim()
        git(repository, "switch", "-q", "-c", "feature")
        write(repository, "spec/Orders.p", "fun f() { assert true, \"On the branch.\"; }")
        git(repository, "commit", "-q", "-am", "feature")
        git(repository, "switch", "-q", "main")
        write(repository, "spec/Later.p", "fun g() { }")
        git(repository, "add", ".")
        git(repository, "commit", "-q", "-m", "later on main")
        git(repository, "switch", "-q", "feature")

        val base = PRulesGit.base(repository.resolve("spec"))

        assertEquals("main", base.ref)
        assertEquals(mainRevision, base.revision)
        assertEquals(
            listOf("${repository.toRealPath().resolve("spec/Orders.p")}: fun f() { assert true, \"On main.\"; }"),
            base.files.map { "${it.path}: ${it.text}" },
        )
    }

    @Test
    fun `says when there is no repository or no main`() {
        assumeGit()
        val outside = temporary.newFolder("outside").toPath()
        assertThrows(PRulesGitException::class.java) { PRulesGit.base(outside) }

        val repository = repository("trunk")
        write(repository, "A.p", "fun f() { }")
        git(repository, "add", ".")
        git(repository, "commit", "-q", "-m", "trunk")
        val error = assertThrows(PRulesGitException::class.java) { PRulesGit.base(repository) }
        assertTrue(error.message, error.message!!.contains("origin/main nor main"))
    }

    private fun repository(branch: String = "main"): Path {
        assumeGit()
        val directory = temporary.newFolder("repository-$branch").toPath()
        git(directory, "init", "-q", "-b", branch)
        git(directory, "config", "user.name", "Test")
        git(directory, "config", "user.email", "test@example.com")
        git(directory, "config", "commit.gpgsign", "false")
        return directory
    }

    private fun write(repository: Path, path: String, text: String) {
        val file = repository.resolve(path)
        Files.createDirectories(file.parent)
        Files.writeString(file, text)
    }

    private fun git(directory: Path, vararg arguments: String): String {
        val process = ProcessBuilder(listOf("git") + arguments).directory(directory.toFile()).redirectErrorStream(true).start()
        val output = process.inputStream.readAllBytes().toString(Charsets.UTF_8)
        assertEquals(output, 0, process.waitFor())
        return output
    }

    private fun assumeGit() {
        val available = runCatching { ProcessBuilder("git", "--version").start().waitFor() == 0 }.getOrDefault(false)
        assumeTrue("git is not installed", available)
    }

    companion object {
        @JvmField
        @ClassRule
        val application = ApplicationRule()
    }
}
