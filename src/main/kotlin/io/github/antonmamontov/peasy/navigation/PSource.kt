package io.github.antonmamontov.peasy.navigation

enum class TokenKind { IDENTIFIER, NUMBER, PUNCTUATION }

data class Token(val kind: TokenKind, val text: String, val start: Int, val end: Int)

data class LineCharacter(val line: Int, val character: Int)

class PSource(val text: String) {
    val tokens: List<Token> = tokenize(text)
    private val closing = HashMap<Int, Int>()
    private val opening = HashMap<Int, Int>()
    private val lineStarts: IntArray by lazy { lineStartsOf(text) }

    init {
        matchBrackets()
    }

    fun closerOf(index: Int): Int? = closing[index]

    fun openerOf(index: Int): Int? = opening[index]

    fun skipGroup(index: Int): Int = closing[index]?.let { it + 1 } ?: (index + 1)

    fun isOpener(index: Int): Boolean = textAt(index) in OPENERS

    fun isCloser(index: Int): Boolean = textAt(index) in CLOSERS

    fun identifierAt(offset: Int): Int? {
        var low = 0
        var high = tokens.size - 1
        while (low <= high) {
            val middle = (low + high) ushr 1
            val token = tokens[middle]
            when {
                token.end < offset -> low = middle + 1
                token.start > offset -> high = middle - 1
                else -> return identifierAround(middle, offset)
            }
        }
        return null
    }

    fun enclosingOpener(index: Int): Int? {
        var position = index - 1
        while (position >= 0) {
            if (isCloser(position)) {
                position = (openerOf(position) ?: return null) - 1
                continue
            }
            if (isOpener(position)) return position
            position -= 1
        }
        return null
    }

    fun positionAt(offset: Int): LineCharacter {
        val starts = lineStarts
        var low = 0
        var high = starts.size - 1
        while (low < high) {
            val middle = (low + high + 1) ushr 1
            if (starts[middle] <= offset) low = middle else high = middle - 1
        }
        return LineCharacter(low, offset - starts[low])
    }

    private fun textAt(index: Int): String = tokens.getOrNull(index)?.text ?: ""

    private fun identifierAround(index: Int, offset: Int): Int? =
        listOf(index, index - 1, index + 1).firstOrNull { candidate ->
            val token = tokens.getOrNull(candidate)
            token != null && token.kind == TokenKind.IDENTIFIER && token.start <= offset && offset <= token.end
        }

    private fun matchBrackets() {
        val stack = ArrayList<Int>()
        tokens.forEachIndexed { index, token ->
            if (token.text in OPENERS) {
                stack.add(index)
                return@forEachIndexed
            }
            if (token.text !in CLOSERS) return@forEachIndexed
            val depth = matchingDepth(stack, token.text) ?: return@forEachIndexed
            val opener = stack[depth]
            while (stack.size > depth) stack.removeAt(stack.lastIndex)
            closing[opener] = index
            opening[index] = opener
        }
    }

    private fun matchingDepth(stack: List<Int>, closer: String): Int? =
        stack.indices.reversed().firstOrNull { CLOSER_FOR[tokens[stack[it]].text] == closer }

    private companion object {
        val CLOSER_FOR = mapOf("(" to ")", "[" to "]", "{" to "}")
        val OPENERS = CLOSER_FOR.keys
        val CLOSERS = CLOSER_FOR.values.toSet()

        fun lineStartsOf(text: String): IntArray {
            val starts = arrayListOf(0)
            text.forEachIndexed { offset, char -> if (char == '\n') starts.add(offset + 1) }
            return starts.toIntArray()
        }
    }
}

fun tokenize(text: String): List<Token> {
    val tokens = ArrayList<Token>()
    var offset = 0
    while (offset < text.length) {
        val char = text[offset]
        val next = text.getOrNull(offset + 1)
        when {
            isWhitespace(char) -> offset += 1
            char == '/' && next == '/' -> offset = skipLineComment(text, offset)
            char == '/' && next == '*' -> offset = skipBlockComment(text, offset)
            char == '"' -> offset = skipString(text, offset)
            isIdentifierStart(char) -> {
                val end = scanWhile(text, offset, ::isIdentifierPart)
                tokens.add(Token(TokenKind.IDENTIFIER, text.substring(offset, end), offset, end))
                offset = end
            }
            isDigit(char) -> {
                val whole = scanWhile(text, offset, ::isDigit)
                val hasFraction = text.getOrNull(whole) == '.' && text.getOrNull(whole + 1)?.let(::isDigit) == true
                val end = if (hasFraction) scanWhile(text, whole + 1, ::isDigit) else whole
                tokens.add(Token(TokenKind.NUMBER, text.substring(offset, end), offset, end))
                offset = end
            }
            else -> {
                tokens.add(Token(TokenKind.PUNCTUATION, char.toString(), offset, offset + 1))
                offset += 1
            }
        }
    }
    return tokens
}

private fun isIdentifierStart(char: Char): Boolean = char in 'A'..'Z' || char in 'a'..'z' || char == '_'

private fun isDigit(char: Char): Boolean = char in '0'..'9'

private fun isIdentifierPart(char: Char): Boolean = isIdentifierStart(char) || isDigit(char)

private fun isWhitespace(char: Char): Boolean =
    char == ' ' || char == '\t' || char == '\n' || char == '\r' || char == '\u000C' || char == '\u000B'

private fun skipLineComment(text: String, offset: Int): Int = text.indexOf('\n', offset).let { if (it < 0) text.length else it }

private fun skipBlockComment(text: String, offset: Int): Int =
    text.indexOf("*/", offset + 2).let { if (it < 0) text.length else it + 2 }

private fun skipString(text: String, offset: Int): Int {
    var position = offset + 1
    while (position < text.length) {
        when (text[position]) {
            '\\' -> position += 2
            '"', '\n' -> return position + 1
            else -> position += 1
        }
    }
    return text.length
}

private fun scanWhile(text: String, offset: Int, accept: (Char) -> Boolean): Int {
    var position = offset
    while (position < text.length && accept(text[position])) position += 1
    return position
}
