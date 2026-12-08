package io.github.antonmamontov.peasy.lang

import com.intellij.codeInsight.editorActions.SimpleTokenSetQuoteHandler
import com.intellij.codeInsight.template.TemplateActionContext
import com.intellij.codeInsight.template.TemplateContextType
import com.intellij.lang.BracePair
import com.intellij.lang.Commenter
import com.intellij.lang.Language
import com.intellij.lang.PairedBraceMatcher
import com.intellij.psi.PsiFile
import com.intellij.psi.TokenType
import com.intellij.psi.impl.source.codeStyle.lineIndent.JavaLikeLangLineIndentProvider
import com.intellij.psi.impl.source.codeStyle.lineIndent.JavaLikeLangLineIndentProvider.JavaLikeElement
import com.intellij.psi.impl.source.codeStyle.SemanticEditorPosition
import com.intellij.psi.tree.IElementType
import com.intellij.psi.util.elementType

class PCommenter : Commenter {
    override fun getLineCommentPrefix(): String = "//"

    override fun getBlockCommentPrefix(): String = "/*"

    override fun getBlockCommentSuffix(): String = "*/"

    override fun getCommentedBlockCommentPrefix(): String? = null

    override fun getCommentedBlockCommentSuffix(): String? = null
}

class PBraceMatcher : PairedBraceMatcher {
    override fun getPairs(): Array<BracePair> = PAIRS

    override fun isPairedBracesAllowedBeforeType(lbraceType: IElementType, contextType: IElementType?): Boolean = true

    override fun getCodeConstructStart(file: PsiFile, openingBraceOffset: Int): Int = openingBraceOffset

    private companion object {
        val PAIRS = arrayOf(
            BracePair(PTokenTypes.LBRACE, PTokenTypes.RBRACE, true),
            BracePair(PTokenTypes.LPAREN, PTokenTypes.RPAREN, false),
            BracePair(PTokenTypes.LBRACKET, PTokenTypes.RBRACKET, false),
        )
    }
}

class PQuoteHandler : SimpleTokenSetQuoteHandler(PTokenTypes.STRING)

class PLineIndentProvider : JavaLikeLangLineIndentProvider() {
    override fun isSuitableForLanguage(language: Language): Boolean = language.isKindOf(PLanguage)

    override fun mapType(tokenType: IElementType): SemanticEditorPosition.SyntaxElement? = SYNTAX[tokenType]

    private companion object {
        val SYNTAX: Map<IElementType, SemanticEditorPosition.SyntaxElement> = mapOf(
            TokenType.WHITE_SPACE to JavaLikeElement.Whitespace,
            PTokenTypes.SEMICOLON to JavaLikeElement.Semicolon,
            PTokenTypes.LBRACE to JavaLikeElement.BlockOpeningBrace,
            PTokenTypes.RBRACE to JavaLikeElement.BlockClosingBrace,
            PTokenTypes.LBRACKET to JavaLikeElement.ArrayOpeningBracket,
            PTokenTypes.RBRACKET to JavaLikeElement.ArrayClosingBracket,
            PTokenTypes.LPAREN to JavaLikeElement.LeftParenthesis,
            PTokenTypes.RPAREN to JavaLikeElement.RightParenthesis,
            PTokenTypes.COMMA to JavaLikeElement.Comma,
            PTokenTypes.BLOCK_COMMENT to JavaLikeElement.BlockComment,
            PTokenTypes.LINE_COMMENT to JavaLikeElement.LineComment,
        )
    }
}

class PTemplateContextType : TemplateContextType("P") {
    override fun isInContext(templateActionContext: TemplateActionContext): Boolean {
        val file = templateActionContext.file
        if (!file.language.isKindOf(PLanguage)) return false
        val offset = templateActionContext.startOffset
        if (offset == 0) return true
        val type = file.findElementAt(offset - 1).elementType
        return type !in PTokenTypes.COMMENTS && type != PTokenTypes.STRING
    }
}
