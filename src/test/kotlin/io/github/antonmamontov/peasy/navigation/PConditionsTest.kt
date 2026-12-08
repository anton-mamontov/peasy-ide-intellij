package io.github.antonmamontov.peasy.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PConditionsTest {
    @Test
    fun `evaluates the conditions a test case selects`() {
        fun condition(text: String, value: Double): Boolean? {
            val tokens = tokenize(text)
            return evaluateCondition(tokens, 0, tokens.size, "id", value)
        }
        assertEquals(true, condition("id == 1 || (id >= 10 && id <= 20)", 15.0))
        assertEquals(false, condition("id == 1 || (id >= 10 && id <= 20)", 21.0))
        assertEquals(true, condition("!(id != 3)", 3.0))
        assertNull(condition("other == 3", 3.0))
        assertNull(condition("id + 1 == 3", 2.0))
    }
}
