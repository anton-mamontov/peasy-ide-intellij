package io.github.antonmamontov.peasy.navigation

fun evaluateCondition(tokens: List<Token>, from: Int, to: Int, name: String, value: Double): Boolean? =
    ConditionEvaluator(tokens, from, to, name, value).evaluate()

private class Unsupported : RuntimeException() {
    override fun fillInStackTrace(): Throwable = this
}

private enum class Comparison { EQUAL, NOT_EQUAL, LESS, LESS_OR_EQUAL, GREATER, GREATER_OR_EQUAL }

private class ConditionEvaluator(
    private val tokens: List<Token>,
    from: Int,
    private val to: Int,
    private val name: String,
    private val value: Double,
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
        val comparison = comparison()
        val right = operand()
        return compare(left, comparison, right)
    }

    private fun operand(): Double {
        val negative = peek() == "-"
        if (negative) position += 1
        val token = if (position < to) tokens[position] else null
        if (token?.kind == TokenKind.NUMBER) {
            position += 1
            return (if (negative) -1 else 1) * token.text.toDouble()
        }
        if (!negative && token?.kind == TokenKind.IDENTIFIER && token.text == name) {
            position += 1
            referenced = true
            return value
        }
        throw Unsupported()
    }

    private fun comparison(): Comparison {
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
        throw Unsupported()
    }

    private fun compare(left: Double, comparison: Comparison, right: Double): Boolean = when (comparison) {
        Comparison.EQUAL -> left == right
        Comparison.NOT_EQUAL -> left != right
        Comparison.LESS -> left < right
        Comparison.LESS_OR_EQUAL -> left <= right
        Comparison.GREATER -> left > right
        Comparison.GREATER_OR_EQUAL -> left >= right
    }
}
