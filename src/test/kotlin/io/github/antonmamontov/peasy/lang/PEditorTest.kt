package io.github.antonmamontov.peasy.lang

import com.intellij.codeInsight.template.TemplateActionContext
import com.intellij.codeInsight.template.impl.TemplateManagerImpl
import com.intellij.codeInsight.template.impl.TemplateSettings
import com.intellij.ide.highlighter.XmlFileType
import com.intellij.openapi.actionSystem.IdeActions
import com.intellij.openapi.editor.colors.TextAttributesKey
import com.intellij.openapi.fileTypes.FileTypeManager
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class PEditorTest : BasePlatformTestCase() {
    fun testPFilesAreP() {
        myFixture.configureByText("Client.p", "")
        assertEquals(PFileType, myFixture.file.fileType)
        assertEquals(PLanguage, myFixture.file.language)
    }

    fun testProjectFilesAreXml() {
        assertEquals(XmlFileType.INSTANCE, FileTypeManager.getInstance().getFileTypeByFileName("ClientServer.pproj"))
    }

    fun testCommentLineToggles() {
        myFixture.configureByText("Client.p", "<caret>var x: int;")
        myFixture.performEditorAction(IdeActions.ACTION_COMMENT_LINE)
        myFixture.checkResult("//var x: int;")
        myFixture.performEditorAction(IdeActions.ACTION_COMMENT_LINE)
        myFixture.checkResult("var x: int;")
    }

    fun testEnterIndentsInsideBraces() {
        myFixture.configureByText("Client.p", "machine Client {<caret>}")
        myFixture.type('\n')
        myFixture.checkResult("machine Client {\n    <caret>\n}")
    }

    fun testEnterKeepsTheIndentOfAStatement() {
        myFixture.configureByText("Client.p", "machine Client {\n    var x: int;<caret>\n}")
        myFixture.type('\n')
        myFixture.checkResult("machine Client {\n    var x: int;\n    <caret>\n}")
    }

    fun testOpeningBracketsClose() {
        myFixture.configureByText("Client.p", "foo<caret>")
        myFixture.type('(')
        myFixture.checkResult("foo(<caret>)")
    }

    fun testQuotesClose() {
        myFixture.configureByText("Client.p", "print <caret>;")
        myFixture.type('"')
        myFixture.checkResult("print \"<caret>\";")
        myFixture.type("hi\"")
        myFixture.checkResult("print \"hi\"<caret>;")
    }

    fun testDeclarationNamesAreHighlighted() {
        myFixture.configureByText(
            "Client.p",
            """
            event eRequest;
            type tRequest = (id: int);
            machine Client {
                start state Init {
                    entry { Send(); goto Done; }
                }
                state Done {}
                fun Send() {}
            }
            """.trimIndent(),
        )
        val keys = myFixture.doHighlighting()
            .filter { it.forcedTextAttributesKey != null }
            .associate { myFixture.file.text.substring(it.startOffset, it.endOffset) + "@" + it.startOffset to it.forcedTextAttributesKey }
        val text = myFixture.file.text
        fun keyAt(word: String, occurrence: Int = 0): TextAttributesKey? {
            var offset = -1
            repeat(occurrence + 1) { offset = text.indexOf(word, offset + 1) }
            return keys["$word@$offset"]
        }
        assertEquals(PColors.EVENT_NAME, keyAt("eRequest"))
        assertEquals(PColors.TYPE_NAME, keyAt("tRequest"))
        assertEquals(PColors.MACHINE_NAME, keyAt("Client"))
        assertEquals(PColors.STATE_NAME, keyAt("Init"))
        assertEquals(PColors.FUNCTION_CALL, keyAt("Send"))
        assertEquals(PColors.STATE_NAME, keyAt("Done"))
        assertEquals(PColors.STATE_NAME, keyAt("Done", 1))
        assertEquals(PColors.FUNCTION_DECLARATION, keyAt("Send", 1))
        assertNull(keyAt("id"))
    }

    fun testLiveTemplatesAreInstalled() {
        val templates = TemplateSettings.getInstance().templates.filter { it.groupName == "P" }
        assertEquals(23, templates.size)
        assertNotNull(TemplateSettings.getInstance().getTemplate("machine", "P"))
    }

    fun testMachineTemplateExpands() {
        TemplateManagerImpl.setTemplateTesting(testRootDisposable)
        myFixture.configureByText("Client.p", "machine<caret>")
        myFixture.performEditorAction(IdeActions.ACTION_EXPAND_LIVE_TEMPLATE_BY_TAB)
        TemplateManagerImpl.getTemplateState(myFixture.editor)!!.gotoEnd(false)
        myFixture.checkResult(
            """
            machine _name_ {
                start state _stateName_ {
                    entry (_entryName_) {
                        _body_;
                    }
                }
            }<caret>
            """.trimIndent(),
        )
    }

    fun testTemplatesStayOutOfCommentsAndStrings() {
        val context = PTemplateContextType()
        myFixture.configureByText("Client.p", "machine M {}\n// note\nprint \"text\";")
        val text = myFixture.file.text
        assertTrue(context.isInContext(TemplateActionContext.expanding(myFixture.file, text.indexOf("M {"))))
        assertFalse(context.isInContext(TemplateActionContext.expanding(myFixture.file, text.indexOf("note") + 2)))
        assertFalse(context.isInContext(TemplateActionContext.expanding(myFixture.file, text.indexOf("text") + 2)))
    }
}
