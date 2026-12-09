package io.github.antonmamontov.peasy.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PConditionsTest {
    @Test
    fun `evaluates the conditions a test case selects`() {
        fun condition(text: String, value: Double): Boolean? {
            val tokens = tokenize(text)
            return evaluateCondition(tokens, 0, tokens.size, mapOf("id" to TestValue.Number(value)))
        }
        assertEquals(true, condition("id == 1 || (id >= 10 && id <= 20)", 15.0))
        assertEquals(false, condition("id == 1 || (id >= 10 && id <= 20)", 21.0))
        assertEquals(true, condition("!(id != 3)", 3.0))
        assertNull(condition("other == 3", 3.0))
        assertNull(condition("id + 1 == 3", 2.0))
    }

    @Test
    fun `evaluates bool and enum parameters, and several at once`() {
        fun condition(text: String, vararg values: Pair<String, TestValue>): Boolean? {
            val tokens = tokenize(text)
            return evaluateCondition(tokens, 0, tokens.size, values.toMap())
        }
        val open = "open" to TestValue.Bool(true)
        val closed = "open" to TestValue.Bool(false)
        val fast = "mode" to TestValue.Name("Fast")
        assertEquals(true, condition("open", open))
        assertEquals(true, condition("!open", closed))
        assertEquals(false, condition("open == false", open))
        assertEquals(true, condition("mode == Fast && open", fast, open))
        assertEquals(false, condition("mode != Fast || !open", fast, open))
        assertNull(condition("open || count > 2", open))
        assertNull(condition("mode > Fast", fast))
        assertNull(condition("true"))
    }
}
