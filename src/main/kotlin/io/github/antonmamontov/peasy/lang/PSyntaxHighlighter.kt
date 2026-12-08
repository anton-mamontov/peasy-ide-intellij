package io.github.antonmamontov.peasy.lang

import com.intellij.lexer.Lexer
import com.intellij.openapi.editor.DefaultLanguageHighlighterColors
import com.intellij.openapi.editor.HighlighterColors
import com.intellij.openapi.editor.colors.TextAttributesKey
import com.intellij.openapi.editor.colors.TextAttributesKey.createTextAttributesKey
import com.intellij.openapi.fileTypes.SyntaxHighlighter
import com.intellij.openapi.fileTypes.SyntaxHighlighterBase
import com.intellij.openapi.fileTypes.SyntaxHighlighterFactory
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType

object PColors {
    val KEYWORD = createTextAttributesKey("P_KEYWORD", DefaultLanguageHighlighterColors.KEYWORD)
    val PRIMITIVE_TYPE = createTextAttributesKey("P_PRIMITIVE_TYPE", DefaultLanguageHighlighterColors.KEYWORD)
    val IDENTIFIER = createTextAttributesKey("P_IDENTIFIER", DefaultLanguageHighlighterColors.IDENTIFIER)
    val NUMBER = createTextAttributesKey("P_NUMBER", DefaultLanguageHighlighterColors.NUMBER)
    val STRING = createTextAttributesKey("P_STRING", DefaultLanguageHighlighterColors.STRING)
    val LINE_COMMENT = createTextAttributesKey("P_LINE_COMMENT", DefaultLanguageHighlighterColors.LINE_COMMENT)
    val BLOCK_COMMENT = createTextAttributesKey("P_BLOCK_COMMENT", DefaultLanguageHighlighterColors.BLOCK_COMMENT)
    val BRACES = createTextAttributesKey("P_BRACES", DefaultLanguageHighlighterColors.BRACES)
    val PARENTHESES = createTextAttributesKey("P_PARENTHESES", DefaultLanguageHighlighterColors.PARENTHESES)
    val BRACKETS = createTextAttributesKey("P_BRACKETS", DefaultLanguageHighlighterColors.BRACKETS)
    val SEMICOLON = createTextAttributesKey("P_SEMICOLON", DefaultLanguageHighlighterColors.SEMICOLON)
    val COMMA = createTextAttributesKey("P_COMMA", DefaultLanguageHighlighterColors.COMMA)
    val DOT = createTextAttributesKey("P_DOT", DefaultLanguageHighlighterColors.DOT)
    val OPERATOR = createTextAttributesKey("P_OPERATOR", DefaultLanguageHighlighterColors.OPERATION_SIGN)
    val BAD_CHARACTER = createTextAttributesKey("P_BAD_CHARACTER", HighlighterColors.BAD_CHARACTER)

    val MACHINE_NAME = createTextAttributesKey("P_MACHINE_NAME", DefaultLanguageHighlighterColors.CLASS_NAME)
    val TYPE_NAME = createTextAttributesKey("P_TYPE_NAME", DefaultLanguageHighlighterColors.CLASS_REFERENCE)
    val FUNCTION_DECLARATION =
        createTextAttributesKey("P_FUNCTION_DECLARATION", DefaultLanguageHighlighterColors.FUNCTION_DECLARATION)
    val FUNCTION_CALL = createTextAttributesKey("P_FUNCTION_CALL", DefaultLanguageHighlighterColors.FUNCTION_CALL)
    val STATE_NAME = createTextAttributesKey("P_STATE_NAME", DefaultLanguageHighlighterColors.INSTANCE_FIELD)
    val EVENT_NAME = createTextAttributesKey("P_EVENT_NAME", DefaultLanguageHighlighterColors.CONSTANT)
}

class PSyntaxHighlighter : SyntaxHighlighterBase() {
    override fun getHighlightingLexer(): Lexer = PLexer()

    override fun getTokenHighlights(tokenType: IElementType?): Array<TextAttributesKey> = pack(TOKEN_COLORS[tokenType])

    private companion object {
        val TOKEN_COLORS: Map<IElementType, TextAttributesKey> = mapOf(
            PTokenTypes.KEYWORD to PColors.KEYWORD,
            PTokenTypes.PRIMITIVE_TYPE to PColors.PRIMITIVE_TYPE,
            PTokenTypes.IDENTIFIER to PColors.IDENTIFIER,
            PTokenTypes.NUMBER to PColors.NUMBER,
            PTokenTypes.STRING to PColors.STRING,
            PTokenTypes.LINE_COMMENT to PColors.LINE_COMMENT,
            PTokenTypes.BLOCK_COMMENT to PColors.BLOCK_COMMENT,
            PTokenTypes.LBRACE to PColors.BRACES,
            PTokenTypes.RBRACE to PColors.BRACES,
            PTokenTypes.LPAREN to PColors.PARENTHESES,
            PTokenTypes.RPAREN to PColors.PARENTHESES,
            PTokenTypes.LBRACKET to PColors.BRACKETS,
            PTokenTypes.RBRACKET to PColors.BRACKETS,
            PTokenTypes.SEMICOLON to PColors.SEMICOLON,
            PTokenTypes.COMMA to PColors.COMMA,
            PTokenTypes.DOT to PColors.DOT,
            PTokenTypes.OPERATOR to PColors.OPERATOR,
            TokenType.BAD_CHARACTER to PColors.BAD_CHARACTER,
        )
    }
}

class PSyntaxHighlighterFactory : SyntaxHighlighterFactory() {
    override fun getSyntaxHighlighter(project: Project?, virtualFile: VirtualFile?): SyntaxHighlighter =
        PSyntaxHighlighter()
}
