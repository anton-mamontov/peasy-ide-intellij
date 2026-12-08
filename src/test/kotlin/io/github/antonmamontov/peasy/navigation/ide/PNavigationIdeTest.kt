package io.github.antonmamontov.peasy.navigation.ide

import com.intellij.codeInsight.navigation.actions.GotoDeclarationOrUsageHandler2
import com.intellij.codeInsight.navigation.actions.GotoDeclarationOrUsageHandler2.GTDUOutcome
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiPolyVariantReference
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.search.LocalSearchScope
import com.intellij.refactoring.rename.PsiElementRenameHandler
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.util.CommonProcessors
import com.intellij.util.indexing.FindSymbolParameters

class PNavigationIdeTest : BasePlatformTestCase() {
    fun testGoesToADeclarationInAnotherFile() {
        myFixture.addFileToProject("Contracts.p", CONTRACTS)
        myFixture.configureByText("Machines.p", MACHINES.replace("var key: Key", "var key: <caret>Key"))
        val target = myFixture.elementAtCaret
        assertInstanceOf(target, PDeclarationLeaf::class.java)
        assertEquals("Contracts.p:2", where(target))
    }

    fun testGoesToTheFunctionOfTheMachineTheCallIsIn() {
        myFixture.configureByText("Machines.p", MACHINES.replace("entry { helper(); }", "entry { <caret>helper(); }"))
        assertEquals("Machines.p:20", where(myFixture.elementAtCaret))
    }

    fun testTellsAStateAfterGotoFromTheEnumValueOfTheSameName() {
        myFixture.addFileToProject("Contracts.p", CONTRACTS)
        myFixture.configureByText("Machines.p", MACHINES.replace("goto Done", "goto <caret>Done"))
        assertEquals("Machines.p:12", where(myFixture.elementAtCaret))
        myFixture.editor.caretModel.moveToOffset(myFixture.file.text.indexOf("= Waiting") + 2)
        assertEquals("Contracts.p:1", where(myFixture.elementAtCaret))
    }

    fun testOpensTheScenarioATestRuns() {
        myFixture.configureByText(
            "Tests.p",
            "machine Driver {\n  start state Run { }\n  fun firstFlow() { }\n}\n" +
                "test <caret>FirstFlow [main = Driver]: assert Audit in { Driver };\n",
        )
        assertEquals("Tests.p:3 firstFlow", "${where(myFixture.elementAtCaret)} ${myFixture.elementAtCaret.text}")
    }

    fun testClickingADeclarationShowsItsUsagesAndAReferenceGoesToIt() {
        myFixture.addFileToProject("Machines.p", MACHINES)
        myFixture.configureByText("Contracts.p", CONTRACTS)
        fun outcome(offset: Int) = GotoDeclarationOrUsageHandler2.testGTDUOutcome(myFixture.editor, myFixture.file, offset)
        assertEquals(GTDUOutcome.SU, outcome(CONTRACTS.indexOf("Key")))
        assertEquals(GTDUOutcome.GTD, outcome(CONTRACTS.lastIndexOf("Key")))
    }

    fun testFindsUsagesOfAGlobalInEveryFile() {
        val contracts = myFixture.addFileToProject("Contracts.p", CONTRACTS)
        myFixture.addFileToProject("Machines.p", MACHINES)
        val key = contracts.findElementAt(CONTRACTS.indexOf("Key"))!!
        assertEquals(
            listOf("Contracts.p:3", "Machines.p:4", "Machines.p:5"),
            myFixture.findUsages(key).map { where(it.element!!) }.sorted(),
        )
    }

    fun testFindsUsagesOfALocalOnlyInItsFunction() {
        myFixture.configureByText("Machines.p", MACHINES)
        val count = myFixture.file.findElementAt(MACHINES.indexOf("count"))!!
        assertInstanceOf(count.useScope, LocalSearchScope::class.java)
        assertEquals(listOf("Machines.p:13"), myFixture.findUsages(count).map { where(it.element!!) })
    }

    fun testGoesToSymbolsOfEveryFile() {
        myFixture.addFileToProject("Contracts.p", CONTRACTS)
        myFixture.addFileToProject("Machines.p", MACHINES)
        val contributor = PGotoSymbolContributor()
        val names = CommonProcessors.CollectProcessor<String>()
        contributor.processNames(names, GlobalSearchScope.projectScope(project), null)
        assertContainsElements(names.results, "Key", "Left", "helper", "Waiting")
        val items = CommonProcessors.CollectProcessor<com.intellij.navigation.NavigationItem>()
        contributor.processElementsWithName("helper", items, FindSymbolParameters.wrap("helper", project, false))
        assertEquals(
            listOf("helper (Left in Machines.p)", "helper (Right in Machines.p)"),
            items.results.map { "${it.presentation!!.presentableText} (${it.presentation!!.locationString})" },
        )
    }

    fun testShowsTheDeclarationAsQuickDocumentation() {
        myFixture.addFileToProject("Contracts.p", CONTRACTS)
        myFixture.configureByText("Machines.p", MACHINES.replace("var key: Key", "var key: <caret>Key"))
        val documentation = PDocumentationProvider().generateDoc(myFixture.elementAtCaret, null)!!
        assertTrue(documentation, "type Key = (ownerId: int, accountId: int)" in documentation)
        assertTrue(documentation, ">type<" in documentation)
    }

    fun testLeavesOutFilesInGeneratedFolders() {
        myFixture.addFileToProject("Contracts.p", CONTRACTS)
        myFixture.addFileToProject("PGenerated/Contracts.p", CONTRACTS)
        myFixture.configureByText("Machines.p", MACHINES.replace("var key: Key", "var key: <caret>Key"))
        val reference = myFixture.file.findReferenceAt(myFixture.caretOffset) as PsiPolyVariantReference
        assertEquals(listOf("/src/Contracts.p"), reference.multiResolve(false).map { it.element!!.containingFile.virtualFile.path })
    }

    fun testSeesTheProjectsAProjectIncludes() {
        myFixture.addFileToProject("Common/Timer/Timer.pproj", "<Project><InputFiles><PFile>./PSrc/</PFile></InputFiles></Project>")
        myFixture.addFileToProject("Common/Timer/PSrc/Timer.p", "machine Timer { }\n")
        myFixture.addFileToProject("App/App.pproj", "<Project><IncludeProject>../Common/Timer/Timer.pproj</IncludeProject></Project>")
        myFixture.addFileToProject("Other/Timer.p", "machine Timer { }\n")
        val text = "machine Client { var timer: Timer; }\n"
        val client = myFixture.addFileToProject("App/PSrc/Client.p", text)
        myFixture.configureFromExistingVirtualFile(client.virtualFile)
        myFixture.editor.caretModel.moveToOffset(text.indexOf(": Timer") + 2)
        assertEquals("/src/Common/Timer/PSrc/Timer.p", myFixture.elementAtCaret.containingFile.virtualFile.path)
    }

    fun testFollowsEditsToAnotherFile() {
        val contracts = myFixture.addFileToProject("Contracts.p", CONTRACTS)
        myFixture.configureByText("Machines.p", MACHINES.replace("var key: Key", "var key: <caret>Key"))
        assertEquals("Contracts.p:2", where(myFixture.elementAtCaret))
        val document = PsiDocumentManager.getInstance(project).getDocument(contracts)!!
        WriteCommandAction.runWriteCommandAction(project) { document.setText("\n$CONTRACTS") }
        PsiDocumentManager.getInstance(project).commitAllDocuments()
        assertEquals("Contracts.p:3", where(myFixture.elementAtCaret))
    }

    fun testNamesDeclarationsButNotTestsAndKeepsThemFromRenaming() {
        myFixture.configureByText(
            "Tests.p",
            "machine Driver { }\ntest First [main = Driver]: assert Audit in { Driver };\n",
        )
        val text = myFixture.file.text
        val machine = myFixture.file.findElementAt(text.indexOf("Driver"))!!
        assertInstanceOf(machine, PDeclarationLeaf::class.java)
        assertInstanceOf(myFixture.file.findElementAt(text.indexOf("First")), PReferenceLeaf::class.java)
        assertInstanceOf(myFixture.file.findElementAt(text.lastIndexOf("Driver")), PReferenceLeaf::class.java)
        assertTrue(PsiElementRenameHandler.isVetoed(machine))
    }
}
