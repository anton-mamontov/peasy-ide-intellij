package io.github.antonmamontov.peasy.navigation

fun evaluateCondition(tokens: List<Token>, from: Int, to: Int, values: Map<String, TestValue>): Boolean? =
    ConditionEvaluator(tokens, from, to, values).evaluate()

private class Unsupported : RuntimeException() {
    override fun fillInStackTrace(): Throwable = this
}

private enum class Comparison { EQUAL, NOT_EQUAL, LESS, LESS_OR_EQUAL, GREATER, GREATER_OR_EQUAL }

private class ConditionEvaluator(
    private val tokens: List<Token>,
    from: Int,
    private val to: Int,
    private val values: Map<String, TestValue>,
) {
    private var position = from
    private var referenced = false

    fun evaluate(): Boolean? = try {
        val result = disjunction()
        if (position == to && referenced) result else null
    } catch (_: Unsupported) {
        null
    }

    private fun peek(offset: Int = 0): String? {
        val index = position + offset
        return if (index < to) tokens[index].text else null
    }

    private fun acceptPair(first: String, second: String): Boolean {
        if (peek() == first && peek(1) == second) {
            position += 2
            return true
        }
        return false
    }

    private fun disjunction(): Boolean {
        var result = conjunction()
        while (acceptPair("|", "|")) {
            val right = conjunction()
            result = result || right
        }
        return result
    }

    private fun conjunction(): Boolean {
        var result = negation()
        while (acceptPair("&", "&")) {
            val right = negation()
            result = result && right
        }
        return result
    }

    private fun negation(): Boolean {
        if (peek() == "!" && peek(1) != "=") {
            position += 1
            return !negation()
        }
        return primary()
    }

    private fun primary(): Boolean {
        if (peek() == "(") {
            position += 1
            val result = disjunction()
            if (peek() != ")") throw Unsupported()
            position += 1
            return result
        }
        val left = operand()
        val comparison = comparison() ?: return (left as? TestValue.Bool)?.value ?: throw Unsupported()
        val right = operand()
        return compare(left, comparison, right)
    }

    private fun operand(): TestValue {
        val negative = peek() == "-"
        if (negative) position += 1
        val token = if (position < to) tokens[position] else null
        if (token?.kind == TokenKind.NUMBER) {
            position += 1
            return TestValue.Number((if (negative) -1 else 1) * token.text.toDouble())
        }
        if (negative || token?.kind != TokenKind.IDENTIFIER) throw Unsupported()
        position += 1
        values[token.text]?.let {
            referenced = true
            return it
        }
        return when {
            token.text == "true" || token.text == "false" -> TestValue.Bool(token.text == "true")
            token.text.first().isUpperCase() -> TestValue.Name(token.text)
            else -> throw Unsupported()
        }
    }

    private fun comparison(): Comparison? {
        val first = peek()
        val second = peek(1)
        if ((first == "=" || first == "!") && second == "=") {
            position += 2
            return if (first == "=") Comparison.EQUAL else Comparison.NOT_EQUAL
        }
        if (first == "<" || first == ">") {
            val inclusive = second == "="
            position += if (inclusive) 2 else 1
            return when {
                first == "<" && inclusive -> Comparison.LESS_OR_EQUAL
                first == "<" -> Comparison.LESS
                inclusive -> Comparison.GREATER_OR_EQUAL
                else -> Comparison.GREATER
            }
        }
        return null
    }

    private fun compare(left: TestValue, comparison: Comparison, right: TestValue): Boolean = when (comparison) {
        Comparison.EQUAL -> left == right
        Comparison.NOT_EQUAL -> left != right
        Comparison.LESS -> numberOf(left) < numberOf(right)
        Comparison.LESS_OR_EQUAL -> numberOf(left) <= numberOf(right)
        Comparison.GREATER -> numberOf(left) > numberOf(right)
        Comparison.GREATER_OR_EQUAL -> numberOf(left) >= numberOf(right)
    }

    private fun numberOf(value: TestValue): Double = (value as? TestValue.Number)?.value ?: throw Unsupported()
}
