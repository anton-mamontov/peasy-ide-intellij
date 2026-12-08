package io.github.antonmamontov.peasy.navigation.ide

import com.intellij.ide.structureView.StructureViewTreeElement
import com.intellij.psi.PsiElement
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class PStructureViewTest : BasePlatformTestCase() {
    fun testOutlinesTheFileAndFollowsTheCaret() {
        myFixture.configureByText("Machines.p", MACHINES.replace("count = 1", "count = <caret>1"))
        val model = PStructureViewModel(myFixture.file, myFixture.editor)
        assertEquals(
            """
            |Left machine
            |  phase variable
            |  Waiting start state
            |  Done state
            |  helper function
            |Right machine
            |  Init start state
            |  helper function
            |""".trimMargin(),
            outline(model.root),
        )
        assertEquals("Machines.p:13 helper", (model.currentEditorElement as PsiElement).let { "${where(it)} ${it.text}" })
    }

    fun testOutlinesEnumValuesAndTupleFields() {
        myFixture.configureByText("Contracts.p", CONTRACTS)
        assertEquals(
            """
            |Phase enum
            |  Waiting enum value
            |  Done enum value
            |Key type
            |  ownerId field
            |  accountId field
            |Saved event
            |""".trimMargin(),
            outline(PStructureViewModel(myFixture.file, null).root),
        )
    }

    private fun outline(root: StructureViewTreeElement): String = buildString {
        fun append(element: StructureViewTreeElement, depth: Int) {
            val presentation = element.presentation
            appendLine("${"  ".repeat(depth)}${presentation.presentableText} ${presentation.locationString}")
            element.children.forEach { append(it as StructureViewTreeElement, depth + 1) }
        }
        root.children.forEach { append(it as StructureViewTreeElement, 0) }
    }
}
