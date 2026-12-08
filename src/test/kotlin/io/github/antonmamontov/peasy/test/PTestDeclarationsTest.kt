package io.github.antonmamontov.peasy.test

import org.junit.Assert.assertEquals
import org.junit.Test

class PTestDeclarationsTest {
    @Test
    fun `finds plain and parameterized tests`() {
        val text = """
            test tcOne [main=A]: assert M in (union A, B);
            test param (x in [1, 2]) tcParam [main=A]: assert M in { A };
        """.trimIndent()
        assertEquals(listOf("tcOne", "tcParam"), PTestDeclarations.find(text).map { it.name })
    }

    @Test
    fun `spans a test from its keyword to its semicolon`() {
        val text = "// tests\ntest tcOne [main=A]:\n  assert M in { A };\nmachine A {}"
        val declaration = PTestDeclarations.find(text).single()
        assertEquals(text.indexOf("test tcOne"), declaration.keywordOffset)
        assertEquals("tcOne", declaration.nameRange.substring(text))
        assertEquals("test tcOne [main=A]:\n  assert M in { A };", declaration.range.substring(text))
    }

    @Test
    fun `ends a test without a semicolon before the next declaration`() {
        val text = "test tcOne [main=A]: { A }\nmachine A {}"
        assertEquals("test tcOne [main=A]: { A }", PTestDeclarations.find(text).single().range.substring(text))
    }

    @Test
    fun `ends a test without a semicolon at the end of the file`() {
        val text = "test tcOne [main=A]:\n  assert M in { A }"
        assertEquals(text, PTestDeclarations.find(text).single().range.substring(text))
    }

    @Test
    fun `ignores tests in comments, strings and nested code`() {
        val text = """
            // test tcLine [main=A]: { A };
            /* test tcBlock [main=A]: { A }; */
            machine A { start state S { entry { print "test tcString"; } } }
            test tcReal [main=A]: { A };
        """.trimIndent()
        assertEquals(listOf("tcReal"), PTestDeclarations.find(text).map { it.name })
    }

    @Test
    fun `skips a test keyword that has no name yet`() {
        val text = "test \ntest tcNext [main=A]: { A };"
        assertEquals(listOf("tcNext"), PTestDeclarations.find(text).map { it.name })
    }
}
