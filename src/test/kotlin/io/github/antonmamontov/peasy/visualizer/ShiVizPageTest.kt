package io.github.antonmamontov.peasy.visualizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class ShiVizPageTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val page by lazy {
        ShiVizPage.html("""[{"traceName":"t","trace":[{"log":"<b>&</b>"}]}]""", mapOf("--vscode-editor-background" to "#123456"))
    }

    @Test
    fun `inlines every script and stylesheet`() {
        assertFalse(page.contains("src=\"js/"))
        assertFalse(page.contains("href=\"css/"))
        assertTrue(page.contains("function Shiviz("))
    }

    @Test
    fun `loads no script from the internet`() {
        assertFalse(Regex("""<script[^>]*\ssrc="(https?:)?//""").containsMatchIn(page))
    }

    @Test
    fun `puts the traces in the page escaped`() {
        assertFalse(page.contains(ShiVizPage.TRACES_PLACEHOLDER))
        assertTrue(page.contains("&lt;b&gt;&amp;&lt;/b&gt;"))
        assertFalse(page.contains("<b>&</b>"))
    }

    @Test
    fun `themes the page with the IDE colors`() {
        val head = page.substringBefore("</head>")
        assertTrue(head.endsWith(":root {\n  --vscode-editor-background: #123456;\n}\n</style>\n"))
    }

    @Test
    fun `names each trace after its file and keeps its events`() {
        val trace = temporary.newFile("ClientServer_0_0.trace.json").toPath()
        Files.writeString(trace, """[{"type":"SendEvent","details":{"payload":null,"clock":{"Client(2)":3}}}]""")

        assertEquals(
            """[{"traceName":"ClientServer_0_0","trace":[{"type":"SendEvent","details":{"payload":"null","clock":{"Client(2)":3}}}]}]""",
            PTraces.json(listOf(trace)),
        )
    }
}
