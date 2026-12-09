package io.github.antonmamontov.peasy.scenarios

import io.github.antonmamontov.peasy.navigation.PSource
import io.github.antonmamontov.peasy.navigation.Token
import io.github.antonmamontov.peasy.navigation.TokenKind

fun identifierWords(identifier: String): String =
    if (identifier.firstOrNull()?.isUpperCase() != false) identifier
    else identifier.split(WORD_BOUNDARY).filter { it.isNotEmpty() }.joinToString(" ") { it.lowercase() }

fun eventWords(event: String): String =
    if (event.length > 1 && event[0] == 'e' && event[1].isUpperCase()) event.drop(1) else event

fun singular(phrase: String): String {
    val head = phrase.substringBeforeLast(' ', "")
    val last = phrase.substringAfterLast(' ')
    val one = when {
        last.length > 3 && last.endsWith("ies") -> last.dropLast(3) + "y"
        PLURAL_ES.any { last.endsWith(it) } -> last.dropLast(2)
        last.length > 1 && last.endsWith("s") && !last.endsWith("ss") -> last.dropLast(1)
        else -> last
    }
    return if (head.isEmpty()) one else "$head $one"
}

internal class ScenarioTokens(val path: String, private val source: PSource) {
    val tokens: List<Token> get() = source.tokens

    fun text(index: Int): String = source.tokens.getOrNull(index)?.text.orEmpty()

    fun kind(index: Int): TokenKind? = source.tokens.getOrNull(index)?.kind

    fun offset(index: Int): Int = source.tokens[index].start

    fun closerOf(index: Int): Int? = source.closerOf(index)

    fun skipGroup(index: Int): Int = source.skipGroup(index)

    fun statementEnd(from: Int, to: Int): Int {
        var position = from
        while (position < to && text(position) != ";") position = skipGroup(position)
        return position
    }

    fun parts(from: Int, to: Int): List<IntRange> {
        val parts = mutableListOf<IntRange>()
        var start = from
        var position = from
        while (position < to) {
            if (text(position) == ",") {
                parts.add(start until position)
                start = position + 1
            }
            position = skipGroup(position)
        }
        if (start < to || literal(start - 1) != null) parts.add(start until to)
        return parts
    }

    fun raw(from: Int, to: Int): String = slice(from, to).trim().replace(WHITESPACE, " ")

    fun literal(before: Int): String? {
        val after = source.tokens.getOrNull(before + 1) ?: return null
        val gap = source.tokens.getOrNull(before)?.let { source.text.substring(it.end, after.start).trim() } ?: return null
        return gap.takeIf { it.length >= 2 && it.first() == '"' && it.last() == '"' }
    }

    fun hasLooseString(from: Int, to: Int): Boolean =
        (from until minOf(to, source.tokens.size - 1)).any { index ->
            val gap = source.text.substring(source.tokens[index].end, source.tokens[index + 1].start)
            '"' in gap && !(text(index) in LITERAL_BEFORE && text(index + 1) in LITERAL_AFTER && literal(index) != null)
        }

    private fun slice(from: Int, to: Int): String {
        if (from >= to) return ""
        val end = source.tokens.getOrNull(to)?.start ?: source.text.length
        return source.text.substring(source.tokens[from].start, end)
    }
}

internal class ScenarioExpressions(
    private val tokens: ScenarioTokens,
    private val hidden: Set<String>,
    private val parameters: (String) -> List<String>?,
) {
    fun render(from: Int, to: Int): String = render(from until to, nested = false)

    fun renderInline(from: Int, to: Int): String = render(from until to, nested = true)

    fun condition(from: Int, to: Int): String = condition(from, to, negated = false)

    private fun condition(from: Int, to: Int, negated: Boolean): String {
        val ors = split(from, to, "|")
        if (ors.size > 1) return ors.joinToString(if (negated) " and " else " or ") { condition(it.first, it.last + 1, negated) }
        val ands = split(from, to, "&")
        if (ands.size > 1) return ands.joinToString(if (negated) " or " else " and ") { condition(it.first, it.last + 1, negated) }
        val grouped = tokens.text(from) == "(" && tokens.closerOf(from) == to - 1 && tokens.parts(from + 1, to - 1).size == 1
        if (grouped) return condition(from + 1, to - 1, negated)
        if (tokens.text(from) == "!" && tokens.text(from + 1) != "=") return condition(from + 1, to, !negated)
        val comparison = comparisonAt(from, to) ?: return (if (negated) "not " else "") + render(from, to)
        val symbol = tokens.text(comparison) + tokens.text(comparison + 1).takeIf { it == "=" }.orEmpty()
        val words = COMPARISONS.getValue(if (negated) OPPOSITES.getValue(symbol) else symbol)
        return "${renderInline(from, comparison)} $words ${renderInline(comparison + symbol.length, to)}"
    }

    fun calledName(from: Int, to: Int): String? {
        val name = if (tokens.text(from) == "new") from + 1 else from
        if (tokens.kind(name) != TokenKind.IDENTIFIER || tokens.text(name + 1) != "(") return null
        return if (tokens.closerOf(name + 1) == to - 1) tokens.text(name) else null
    }

    fun isDefault(from: Int, to: Int): Boolean =
        tokens.text(from) == "default" && tokens.text(from + 1) == "(" && tokens.closerOf(from + 1) == to - 1

    fun isHidden(range: IntRange): Boolean = range.first == range.last && tokens.text(range.first) in hidden

    private fun render(range: IntRange, nested: Boolean): String {
        if (range.isEmpty()) return tokens.literal(range.first - 1).orEmpty()
        return try {
            if (tokens.hasLooseString(range.first, range.last + 1)) throw Unreadable()
            Reader(range.first, range.last + 1, nested).whole()
        } catch (_: Unreadable) {
            tokens.raw(range.first, range.last + 1)
        }
    }

    private fun split(from: Int, to: Int, symbol: String): List<IntRange> {
        val ranges = mutableListOf<IntRange>()
        var start = from
        var position = from
        while (position < to) {
            if (tokens.text(position) == symbol && tokens.text(position + 1) == symbol) {
                ranges.add(start until position)
                start = position + 2
                position = start
                continue
            }
            position = tokens.skipGroup(position)
        }
        ranges.add(start until to)
        return ranges
    }

    private fun comparisonAt(from: Int, to: Int): Int? {
        var position = from + 1
        while (position < to) {
            val word = tokens.text(position)
            val pair = word + tokens.text(position + 1)
            val isComparison = pair == "==" || pair == "!=" || word == "<" || word == ">"
            if (isComparison && tokens.text(position - 1) !in COMPARISON_SYMBOLS) return position
            position = tokens.skipGroup(position)
        }
        return null
    }

    private fun isLiteral(range: IntRange): Boolean {
        if (range.isEmpty()) return tokens.literal(range.first - 1) != null
        val first = tokens.text(range.first)
        return when (range.last - range.first) {
            0 -> tokens.kind(range.first) == TokenKind.NUMBER || first == "true" || first == "false" ||
                first.firstOrNull()?.isUpperCase() == true
            1 -> first == "-" && tokens.kind(range.last) == TokenKind.NUMBER
            else -> false
        }
    }

    private inner class Reader(private var position: Int, private val to: Int, private val nested: Boolean) {
        fun whole(): String {
            val text = expression()
            if (position != to) throw Unreadable()
            return text
        }

        private fun expression(): String {
            val word = tokens.text(position)
            return when {
                word == "(" -> tuple()
                word == "-" && tokens.kind(position + 1) == TokenKind.NUMBER -> {
                    position += 2
                    "-" + tokens.text(position - 1)
                }
                tokens.kind(position) == TokenKind.NUMBER -> tokens.text(position++)
                word == "new" && tokens.text(position + 2) == "(" -> {
                    position += 1
                    "start " + call()
                }
                word == "format" && tokens.text(position + 1) == "(" -> formatted()
                word == "sizeof" && tokens.text(position + 1) == "(" -> "number of " + inside()
                tokens.kind(position) != TokenKind.IDENTIFIER || word in RAW_WORDS -> throw Unreadable()
                tokens.text(position + 1) == "(" && tokens.text(closer(position + 1) + 1) == "." -> {
                    position = closer(position + 1) + 1
                    members(mutableListOf())
                }
                tokens.text(position + 1) == "(" -> call()
                else -> path()
            }
        }

        private fun call(): String {
            val name = tokens.text(position)
            val close = tokens.closerOf(position + 1)?.takeIf { it < to } ?: throw Unreadable()
            val labels = parameters(name)
            val shown = tokens.parts(position + 2, close).withIndex().filterNot { isHidden(it.value) }
            val arguments = shown.map { (index, range) ->
                argument(range, labels?.getOrNull(index), shown.size > 1 || tokens.text(range.first) != "(")
            }
            position = close + 1
            val words = identifierWords(name)
            val list = arguments.joinToString(", ")
            return when {
                arguments.isEmpty() -> words
                nested -> "$words ($list)"
                else -> "$words: $list"
            }
        }

        private fun closer(open: Int): Int = tokens.closerOf(open)?.takeIf { it < to } ?: throw Unreadable()

        private fun inside(): String {
            val close = closer(position + 1)
            val text = render(position + 2 until close, nested = true)
            position = close + 1
            return text
        }

        private fun formatted(): String {
            val close = tokens.closerOf(position + 1)?.takeIf { it < to } ?: throw Unreadable()
            val parts = tokens.parts(position + 2, close)
            val template = parts.firstOrNull()?.takeIf { it.isEmpty() }?.let { tokens.literal(it.first - 1) } ?: throw Unreadable()
            val values = parts.drop(1).map { render(it, nested = true) }
            position = close + 1
            return values.foldIndexed(template) { index, text, value -> text.replace("{$index}", value) }
        }

        private fun argument(range: IntRange, label: String?, nested: Boolean): String {
            val text = render(range, nested)
            return if (label != null && isLiteral(range)) "${identifierWords(label)} $text" else text
        }

        private fun tuple(): String {
            val close = tokens.closerOf(position)?.takeIf { it < to } ?: throw Unreadable()
            val items = tokens.parts(position + 1, close)
            val named = items.isNotEmpty() && items.all { isField(it) }
            val texts = if (named) items.mapNotNull(::field) else items.map { render(it, nested = true) }
            position = close + 1
            val text = texts.joinToString(", ")
            return if (nested && texts.size > 1) "($text)" else text
        }

        private fun isField(range: IntRange): Boolean =
            range.last - range.first >= 2 && tokens.kind(range.first) == TokenKind.IDENTIFIER &&
                tokens.text(range.first + 1) == "=" && tokens.text(range.first + 2) != "="

        private fun field(range: IntRange): String? {
            val value = range.first + 2..range.last
            val name = identifierWords(tokens.text(range.first))
            val text = render(value, nested = true)
            return when {
                isHidden(value) -> null
                value.first == value.last && tokens.text(value.first) == "true" -> name
                text == name -> name
                else -> "$name $text"
            }
        }

        private fun path(): String {
            val root = tokens.text(position++)
            val parts = mutableListOf<String>()
            if (root == "this" || root.first().isUpperCase() || tokens.text(position) != ".") parts.add(identifierWords(root))
            return members(parts)
        }

        private fun members(parts: MutableList<String>): String {
            while (position < to) {
                when (tokens.text(position)) {
                    "." -> member(parts)
                    "[" -> parts.add(indexed(parts.removeLastOrNull() ?: throw Unreadable()))
                    else -> break
                }
            }
            return parts.joinToString(" ")
        }

        private fun member(parts: MutableList<String>) {
            if (tokens.kind(position + 1) != TokenKind.IDENTIFIER) throw Unreadable()
            val words = identifierWords(tokens.text(position + 1))
            position += 2
            parts.add(if (tokens.text(position) == "[") indexed(words) else words)
        }

        private fun indexed(collection: String): String {
            val close = tokens.closerOf(position)?.takeIf { it < to } ?: throw Unreadable()
            val index = render(position + 1 until close, nested = true)
            position = close + 1
            return "${singular(collection)} $index"
        }
    }

    private class Unreadable : RuntimeException() {
        override fun fillInStackTrace(): Throwable = this
    }

    private companion object {
        val RAW_WORDS = setOf("default", "format", "keys", "values", "choose", "new")
        val COMPARISON_SYMBOLS = setOf("=", "!", "<", ">")
        val COMPARISONS = mapOf(
            "==" to "is",
            "!=" to "is not",
            "<" to "is less than",
            "<=" to "is at most",
            ">" to "is more than",
            ">=" to "is at least",
        )
        val OPPOSITES = mapOf("==" to "!=", "!=" to "==", "<" to ">=", ">=" to "<", ">" to "<=", "<=" to ">")
    }
}

private val WORD_BOUNDARY = Regex("(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])|_")
private val PLURAL_ES = listOf("ches", "shes", "sses", "xes", "zes", "uses")
private val WHITESPACE = Regex("\\s+")
private val LITERAL_BEFORE = setOf("(", ",", "=")
private val LITERAL_AFTER = setOf(",", ")", ";")
