package io.github.antonmamontov.peasy.lang

import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType
import io.github.antonmamontov.peasy.lang.PTokenTypes.BLOCK_COMMENT
import io.github.antonmamontov.peasy.lang.PTokenTypes.DOT
import io.github.antonmamontov.peasy.lang.PTokenTypes.IDENTIFIER
import io.github.antonmamontov.peasy.lang.PTokenTypes.KEYWORD
import io.github.antonmamontov.peasy.lang.PTokenTypes.LBRACE
import io.github.antonmamontov.peasy.lang.PTokenTypes.LINE_COMMENT
import io.github.antonmamontov.peasy.lang.PTokenTypes.NUMBER
import io.github.antonmamontov.peasy.lang.PTokenTypes.OPERATOR
import io.github.antonmamontov.peasy.lang.PTokenTypes.PRIMITIVE_TYPE
import io.github.antonmamontov.peasy.lang.PTokenTypes.RBRACE
import io.github.antonmamontov.peasy.lang.PTokenTypes.SEMICOLON
import io.github.antonmamontov.peasy.lang.PTokenTypes.STRING
import org.junit.Assert.assertEquals
import org.junit.Test

class PLexerTest {
    @Test
    fun `tells keywords, primitive types and names apart`() {
        assertEquals(
            listOf(
                KEYWORD to "machine", IDENTIFIER to "Client", LBRACE to "{",
                KEYWORD to "var", IDENTIFIER to "balance", OPERATOR to ":", PRIMITIVE_TYPE to "int", SEMICOLON to ";",
                RBRACE to "}",
            ),
            tokens("machine Client { var balance: int; }"),
        )
    }

    @Test
    fun `reads line and block comments whole`() {
        assertEquals(
            listOf(LINE_COMMENT to "// a line", BLOCK_COMMENT to "/* a\nblock */", IDENTIFIER to "x"),
            tokens("// a line\n/* a\nblock */x"),
        )
    }

    @Test
    fun `runs an unterminated block comment to the end of the file`() {
        assertEquals(listOf(BLOCK_COMMENT to "/* open\nstill open"), tokens("/* open\nstill open"))
    }

    @Test
    fun `keeps escaped quotes inside a string`() {
        assertEquals(
            listOf(STRING to "\"a \\\"b\\\"\"", OPERATOR to "+", STRING to "\"c\""),
            tokens("\"a \\\"b\\\"\" + \"c\""),
        )
    }

    @Test
    fun `ends an unterminated string at the end of its line`() {
        assertEquals(listOf(STRING to "\"open", IDENTIFIER to "next"), tokens("\"open\nnext"))
    }

    @Test
    fun `reads tuple fields as a dot and a number`() {
        assertEquals(
            listOf(IDENTIFIER to "pair", DOT to ".", NUMBER to "0", OPERATOR to "+", NUMBER to "1.5"),
            tokens("pair.0 + 1.5"),
        )
    }

    @Test
    fun `joins two-character operators`() {
        assertEquals(
            listOf("==", "!=", "<=", ">=", "&&", "||", "+=", "-=", "$$", "::").map { OPERATOR to it },
            tokens("== != <= >= && || += -= $$ ::"),
        )
    }

    @Test
    fun `marks characters P does not use`() {
        assertEquals(listOf(IDENTIFIER to "a", TokenType.BAD_CHARACTER to "#", IDENTIFIER to "b"), tokens("a#b"))
    }

    @Test
    fun `covers the whole text without gaps`() {
        val text = "machine M {\n  start state S { entry { print format(\"{0}\", 1); } }\n} // end"
        val lexer = PLexer()
        lexer.start(text)
        var expectedStart = 0
        while (lexer.tokenType != null) {
            assertEquals(expectedStart, lexer.tokenStart)
            expectedStart = lexer.tokenEnd
            lexer.advance()
        }
        assertEquals(text.length, expectedStart)
    }

    private fun tokens(text: String): List<Pair<IElementType, String>> {
        val lexer = PLexer()
        lexer.start(text)
        val tokens = mutableListOf<Pair<IElementType, String>>()
        while (true) {
            val type = lexer.tokenType ?: break
            if (type != TokenType.WHITE_SPACE) tokens += type to text.substring(lexer.tokenStart, lexer.tokenEnd)
            lexer.advance()
        }
        return tokens
    }
}
