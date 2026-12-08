package io.github.antonmamontov.peasy.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PParserTest {
    @Test
    fun `keeps later declarations when a body or statement is left unfinished`() {
        fun outline(text: String): List<String> =
            parseFile("/project/Broken.p", text).globals.map { declaration ->
                (listOf(declaration.name) + declaration.members.map { it.name }).joinToString(" ")
            }
        assertEquals(listOf("A f", "B g"), outline("machine A {\n  fun f() {\n    if (true) {\n  }\n}\nmachine B { fun g() { } }\n"))
        assertEquals(listOf("Phase Waiting Done", "B"), outline("enum Phase { Waiting, Done\nmachine B { }\n"))
        assertEquals(
            listOf("A count f g S"),
            outline("machine A {\n  var count: int\n  fun f() { g(); }\n  fun g() { }\n  start state S { entry { f(); } }\n}\n"),
        )
        assertEquals(listOf("A Ready"), outline("machine A {\n  state Wait\n  state Ready { }\n}\n"))
        assertEquals(listOf("A foo bar", "B"), outline("machine A {\n  fun foo(\n  fun bar() { }\n}\nmachine B { }\n"))
        assertEquals(listOf("M x"), outline("machine M receives E; sends F; { var x: int; }\n"))
    }

    @Test
    fun `keeps every declaration name inside its range`() {
        val text = "machine M { }\ntest param (x in [1]; Foo [main = M]: assert S in { M };\ntest param (x in [2]) Bar [main = M]"
        val file = parseFile("/project/Broken.p", text)
        file.declarationsByToken.values.forEach { declaration ->
            val token = file.source.tokens[declaration.token]
            assertTrue(declaration.name, declaration.start <= token.start && token.end <= declaration.end)
        }
    }
}
