package io.github.antonmamontov.peasy.test

import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import io.github.antonmamontov.peasy.lang.PFile
import io.github.antonmamontov.peasy.lang.PLexer
import io.github.antonmamontov.peasy.lang.PTokenTypes

data class PTestDeclaration(val name: String, val keywordOffset: Int, val nameRange: TextRange, val range: TextRange)

object PTestDeclarations {
    fun of(file: PsiFile): List<PTestDeclaration> =
        CachedValuesManager.getCachedValue(file) { CachedValueProvider.Result.create(find(file.viewProvider.contents), file) }

    fun at(element: PsiElement): PTestDeclaration? {
        if (element is PsiFile) return null
        val file = element.containingFile as? PFile ?: return null
        val offset = element.textRange.startOffset
        return of(file).firstOrNull { it.range.containsOffset(offset) && offset < it.range.endOffset }
    }

    fun find(text: CharSequence): List<PTestDeclaration> {
        val tokens = significantTokens(text)
        val declarations = mutableListOf<PTestDeclaration>()
        var depth = 0
        for ((index, token) in tokens.withIndex()) {
            when {
                token.type == PTokenTypes.LBRACE -> depth++
                token.type == PTokenTypes.RBRACE -> depth = maxOf(depth - 1, 0)
                depth == 0 && token.isKeyword("test") -> declaration(tokens, index)?.let(declarations::add)
            }
        }
        return declarations
    }

    private fun declaration(tokens: List<Token>, keyword: Int): PTestDeclaration? {
        var position = keyword + 1
        if (tokens.getOrNull(position)?.isKeyword("param") == true && tokens.getOrNull(position + 1)?.type == PTokenTypes.LPAREN) {
            position = closingParenthesis(tokens, position + 1) + 1
        }
        val name = tokens.getOrNull(position)?.takeIf { it.type == PTokenTypes.IDENTIFIER } ?: return null
        val last = tokens[statementEnd(tokens, position)]
        return PTestDeclaration(name.text, tokens[keyword].start, TextRange(name.start, name.end), TextRange(tokens[keyword].start, last.end))
    }

    private fun closingParenthesis(tokens: List<Token>, opening: Int): Int {
        var depth = 0
        for (index in opening until tokens.size) {
            when (tokens[index].type) {
                PTokenTypes.LPAREN -> depth++
                PTokenTypes.RPAREN -> if (--depth == 0) return index
            }
        }
        return tokens.size - 1
    }

    private fun statementEnd(tokens: List<Token>, from: Int): Int {
        var depth = 0
        for (index in from until tokens.size) {
            val token = tokens[index]
            when (token.type) {
                PTokenTypes.LPAREN, PTokenTypes.LBRACKET, PTokenTypes.LBRACE -> depth++
                PTokenTypes.RPAREN, PTokenTypes.RBRACKET, PTokenTypes.RBRACE -> depth--
                PTokenTypes.SEMICOLON -> if (depth <= 0) return index
                PTokenTypes.KEYWORD -> if (depth <= 0 && index > from && token.text in DECLARATION_KEYWORDS) return index - 1
            }
        }
        return tokens.size - 1
    }

    private fun significantTokens(text: CharSequence): List<Token> {
        val lexer = PLexer()
        lexer.start(text)
        val tokens = mutableListOf<Token>()
        while (true) {
            val type = lexer.tokenType ?: break
            if (type != TokenType.WHITE_SPACE && type !in PTokenTypes.COMMENTS) {
                tokens += Token(type, text.subSequence(lexer.tokenStart, lexer.tokenEnd).toString(), lexer.tokenStart, lexer.tokenEnd)
            }
            lexer.advance()
        }
        return tokens
    }

    private data class Token(val type: IElementType, val text: String, val start: Int, val end: Int) {
        fun isKeyword(word: String): Boolean = type == PTokenTypes.KEYWORD && text == word
    }

    private val DECLARATION_KEYWORDS = setOf(
        "machine", "spec", "event", "type", "enum", "fun", "param", "test", "module", "interface", "eventset", "implementation",
    )
}
