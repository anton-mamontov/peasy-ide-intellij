package io.github.antonmamontov.peasy.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class PSourceTest {
    @Test
    fun `skips comments and strings when tokenizing`() {
        assertEquals(
            listOf("var", "a", ":", "int", ";", "print", ";", "g"),
            tokenize("var a: int; // b c\n/* d */ print \"e f\"; g").map { it.text },
        )
    }
}
