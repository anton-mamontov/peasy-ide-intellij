package io.github.antonmamontov.peasy.test

import com.intellij.execution.actions.ConfigurationContext
import com.intellij.execution.actions.RunConfigurationProducer
import com.intellij.openapi.util.io.FileUtil
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiElement
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import io.github.antonmamontov.peasy.compile.PCompileRunConfiguration
import io.github.antonmamontov.peasy.compile.PCompileRunConfigurationProducer
import java.io.File

class PRunConfigurationProducerTest : BasePlatformTestCase() {
    override fun getTestDataPath(): String = "src/test/testData"

    private lateinit var projectFile: VirtualFile

    override fun setUp() {
        super.setUp()
        projectFile = myFixture.copyDirectoryToProject("ClientServer", "ClientServer").findChild("ClientServer.pproj")!!
    }

    fun testATestNameRunsThatTest() {
        myFixture.configureFromTempProjectFile("ClientServer/PTst/Testscript.p")

        val configuration = testConfigurationAt(elementAt("tcMultipleClients"))!!

        assertEquals(projectFile.path, configuration.projectFile)
        assertEquals(listOf("tcMultipleClients"), configuration.testNames)
        assertEquals("tcMultipleClients", configuration.name)
    }

    fun testAnywhereInATestRunsThatTest() {
        myFixture.configureFromTempProjectFile("ClientServer/PTst/Testscript.p")

        val configuration = testConfigurationAt(elementAt("AbstractBank"))!!

        assertEquals(listOf("tcAbstractServer"), configuration.testNames)
    }

    fun testATestFileRunsAllItsTests() {
        myFixture.configureFromTempProjectFile("ClientServer/PTst/Testscript.p")

        val configuration = testConfigurationAt(myFixture.file)!!

        assertEquals(listOf("tcSingleClient", "tcMultipleClients", "tcAbstractServer"), configuration.testNames)
        assertEquals("Tests in Testscript.p", configuration.name)
    }

    fun testAFileWithoutTestsRunsNoTests() {
        myFixture.configureFromTempProjectFile("ClientServer/PSrc/Client.p")

        assertNull(testConfigurationAt(myFixture.file))
        assertNull(testConfigurationAt(elementAt("Client")))
    }

    fun testOtherCodeCompilesItsProject() {
        myFixture.configureFromTempProjectFile("ClientServer/PSrc/Client.p")

        val configuration = compileConfigurationAt(elementAt("Client"))!!

        assertEquals(projectFile.path, configuration.projectFile)
        assertEquals("Compile ClientServer", configuration.name)
    }

    fun testATestDoesNotCompile() {
        myFixture.configureFromTempProjectFile("ClientServer/PTst/Testscript.p")

        assertNull(compileConfigurationAt(elementAt("tcSingleClient")))
        assertNotNull(compileConfigurationAt(elementAt("This file contains")))
    }

    fun testAnExistingConfigurationIsFoundAgain() {
        myFixture.configureFromTempProjectFile("ClientServer/PTst/Testscript.p")
        val element = elementAt("tcSingleClient")
        val producer = RunConfigurationProducer.getInstance(PTestRunConfigurationProducer::class.java)
        val configuration = testConfigurationAt(element)!!

        assertTrue(producer.isConfigurationFromContext(configuration, ConfigurationContext(element)))
        assertFalse(producer.isConfigurationFromContext(configuration, ConfigurationContext(elementAt("tcMultipleClients"))))
    }

    fun testEveryTestHasARunIcon() {
        myFixture.configureFromTempProjectFile("ClientServer/PTst/Testscript.p")
        val contributor = PTestRunLineMarkerContributor()
        val text = myFixture.file.text

        val marked = Regex("""\btest\b""").findAll(text)
            .map { myFixture.file.findElementAt(it.range.first)!! }
            .filter { contributor.getInfo(it) != null }
            .map { PTestDeclarations.at(it)!!.name }
            .toList()

        assertEquals(listOf("tcSingleClient", "tcMultipleClients", "tcAbstractServer"), marked)
        assertNull(contributor.getInfo(elementAt("tcSingleClient")))
    }

    fun testTheTestRunnerFindsATestByItsLocation() {
        val directory = FileUtil.createTempDirectory("peasy", null, true)
        FileUtil.copyDir(File(testDataPath, "ClientServer"), directory)
        val localProjectFile = LocalFileSystem.getInstance().refreshAndFindFileByIoFile(File(directory, "ClientServer.pproj"))!!
        localProjectFile.parent.refresh(false, true)

        val locations = PTestLocator.getLocation(
            PTestLocator.PROTOCOL,
            PTestLocator.url(localProjectFile.path, "tcAbstractServer").substringAfter("://"),
            project,
            GlobalSearchScope.allScope(project),
        )

        val element = locations.single().psiElement
        assertEquals("tcAbstractServer", element.text)
        assertEquals("Testscript.p", element.containingFile.name)
        assertEmpty(PTestLocator.getLocation(PTestLocator.PROTOCOL, "${localProjectFile.path}::tcNothing", project, GlobalSearchScope.allScope(project)))
    }

    private fun elementAt(text: String): PsiElement {
        val offset = myFixture.file.text.indexOf(text)
        assertTrue("$text is not in ${myFixture.file.name}", offset >= 0)
        return myFixture.file.findElementAt(offset)!!
    }

    private fun testConfigurationAt(element: PsiElement): PTestRunConfiguration? =
        RunConfigurationProducer.getInstance(PTestRunConfigurationProducer::class.java)
            .createConfigurationFromContext(ConfigurationContext(element))
            ?.configuration as PTestRunConfiguration?

    private fun compileConfigurationAt(element: PsiElement): PCompileRunConfiguration? =
        RunConfigurationProducer.getInstance(PCompileRunConfigurationProducer::class.java)
            .createConfigurationFromContext(ConfigurationContext(element))
            ?.configuration as PCompileRunConfiguration?
}
