package io.github.antonmamontov.peasy.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PParserTest {
    @Test
    fun `records types, tuple fields, scopes and test bindings`() {
        val text = """
            |type Key = (ownerId: int, tags: seq[string]);
            |machine M {
            |  var byId: map[int, Key];
            |  fun f(a: int, b: (x: int, y: (bool, Key))): int {
            |    var c: Key;
            |    return a;
            |  }
            |}
            |test param (id in [1, -2], other in [3], open in [true, false], mode in [Fast]) T [main = M]: assert S in { M };
            |""".trimMargin()
        val file = parseFile("/project/A.p", text)
        val (key, machine, test) = file.globals
        val (byId, function) = machine.members
        assertEquals("type Key (ownerId: int, tags: seq[string])", "${key.kind.label} ${key.name} ${typeOf(key)}")
        assertEquals("variable byId map[int, Key]", "${byId.kind.label} ${byId.name} ${typeOf(byId)}")
        assertEquals(
            listOf("parameter a int", "parameter b (x: int, y: (bool, Key))"),
            function.members.map { "${it.kind.label} ${it.name} ${typeOf(it)}" },
        )
        assertEquals(
            listOf("parameter a", "parameter b", "local c"),
            file.scopes.single { it.owner === function }.declarations.map { "${it.kind.label} ${it.name}" },
        )
        assertEquals(listOf(listOf("ownerId", "tags"), listOf("x", "y")), file.tuples.map { tuple -> tuple.fields.map { it.name } })
        assertEquals(listOf("ownerId", "tags", "x", "y"), file.fields.map { it.name })
        assertEquals(
            TestInfo(
                "M",
                listOf(
                    TestBinding("id", listOf(TestValue.Number(1.0), TestValue.Number(-2.0))),
                    TestBinding("other", listOf(TestValue.Number(3.0))),
                    TestBinding("open", listOf(TestValue.Bool(true), TestValue.Bool(false))),
                    TestBinding("mode", listOf(TestValue.Name("Fast"))),
                ),
            ),
            test.test,
        )
    }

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

    private fun typeOf(declaration: Declaration): String = typeText(declaration.type)

    private fun typeText(type: TypeNode?): String = when (type) {
        null -> "none"
        is TypeNode.Name -> type.name
        is TypeNode.Tuple -> type.fields.joinToString(", ", "(", ")") { "${it.name}: ${typeOf(it)}" }
        is TypeNode.UnnamedTuple -> type.elements.joinToString(", ", "(", ")", transform = ::typeText)
        is TypeNode.Collection -> type.elements.joinToString(", ", "${type.collection}[", "]", transform = ::typeText)
    }
}
