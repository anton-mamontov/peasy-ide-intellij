package io.github.antonmamontov.peasy.lang

import com.intellij.lexer.LexerBase
import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType

class PLexer : LexerBase() {
    private var buffer: CharSequence = ""
    private var bufferEnd = 0
    private var tokenStart = 0
    private var tokenEnd = 0
    private var tokenType: IElementType? = null

    override fun start(buffer: CharSequence, startOffset: Int, endOffset: Int, initialState: Int) {
        this.buffer = buffer
        bufferEnd = endOffset
        tokenEnd = startOffset
        advance()
    }

    override fun getState(): Int = 0

    override fun getTokenType(): IElementType? = tokenType

    override fun getTokenStart(): Int = tokenStart

    override fun getTokenEnd(): Int = tokenEnd

    override fun getBufferSequence(): CharSequence = buffer

    override fun getBufferEnd(): Int = bufferEnd

    override fun advance() {
        tokenStart = tokenEnd
        if (tokenStart >= bufferEnd) {
            tokenType = null
            return
        }
        val c = buffer[tokenStart]
        tokenType = when {
            c.isWhitespace() -> whitespace()
            c == '/' && charAt(tokenStart + 1) == '/' -> lineComment()
            c == '/' && charAt(tokenStart + 1) == '*' -> blockComment()
            c == '"' -> string()
            c.isDigit() -> number()
            c.isLetter() || c == '_' -> word()
            else -> punctuation(c)
        }
    }

    private fun charAt(offset: Int): Char = if (offset < bufferEnd) buffer[offset] else Char.MIN_VALUE

    private fun skipWhile(from: Int, predicate: (Char) -> Boolean): Int {
        var offset = from
        while (offset < bufferEnd && predicate(buffer[offset])) offset++
        return offset
    }

    private fun whitespace(): IElementType {
        tokenEnd = skipWhile(tokenStart) { it.isWhitespace() }
        return TokenType.WHITE_SPACE
    }

    private fun lineComment(): IElementType {
        tokenEnd = skipWhile(tokenStart) { it != '\n' }
        return PTokenTypes.LINE_COMMENT
    }

    private fun blockComment(): IElementType {
        var offset = tokenStart + 2
        while (offset < bufferEnd && !(buffer[offset] == '*' && charAt(offset + 1) == '/')) offset++
        tokenEnd = minOf(offset + 2, bufferEnd)
        return PTokenTypes.BLOCK_COMMENT
    }

    private fun string(): IElementType {
        var offset = tokenStart + 1
        while (offset < bufferEnd) {
            when (buffer[offset]) {
                '"' -> {
                    tokenEnd = offset + 1
                    return PTokenTypes.STRING
                }
                '\n' -> break
                '\\' -> offset += if (charAt(offset + 1) == '\n') 1 else 2
                else -> offset++
            }
        }
        tokenEnd = minOf(offset, bufferEnd)
        return PTokenTypes.STRING
    }

    private fun number(): IElementType {
        tokenEnd = skipWhile(tokenStart) { it.isDigit() }
        if (charAt(tokenEnd) == '.' && charAt(tokenEnd + 1).isDigit()) {
            tokenEnd = skipWhile(tokenEnd + 1) { it.isDigit() }
        }
        return PTokenTypes.NUMBER
    }

    private fun word(): IElementType {
        tokenEnd = skipWhile(tokenStart) { it.isLetterOrDigit() || it == '_' }
        val text = buffer.subSequence(tokenStart, tokenEnd).toString()
        return when (text) {
            in PKeywords.KEYWORDS -> PTokenTypes.KEYWORD
            in PKeywords.PRIMITIVE_TYPES -> PTokenTypes.PRIMITIVE_TYPE
            else -> PTokenTypes.IDENTIFIER
        }
    }

    private fun punctuation(c: Char): IElementType {
        tokenEnd = tokenStart + 1
        SINGLE[c]?.let { return it }
        if (c !in OPERATOR_CHARS) return TokenType.BAD_CHARACTER
        if ("$c${charAt(tokenStart + 1)}" in TWO_CHAR_OPERATORS) tokenEnd++
        return PTokenTypes.OPERATOR
    }

    private companion object {
        val SINGLE: Map<Char, IElementType> = mapOf(
            '{' to PTokenTypes.LBRACE,
            '}' to PTokenTypes.RBRACE,
            '(' to PTokenTypes.LPAREN,
            ')' to PTokenTypes.RPAREN,
            '[' to PTokenTypes.LBRACKET,
            ']' to PTokenTypes.RBRACKET,
            ';' to PTokenTypes.SEMICOLON,
            ',' to PTokenTypes.COMMA,
            '.' to PTokenTypes.DOT,
        )
        const val OPERATOR_CHARS = "+-*/%!<>=:$&|?"
        val TWO_CHAR_OPERATORS = setOf("==", "!=", "<=", ">=", "&&", "||", "+=", "-=", "->", "$$", "::")
    }
}
