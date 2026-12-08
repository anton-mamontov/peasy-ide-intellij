package io.github.antonmamontov.peasy.lang

import com.intellij.extapi.psi.PsiFileBase
import com.intellij.lang.ASTNode
import com.intellij.lang.ParserDefinition
import com.intellij.lang.PsiParser
import com.intellij.lexer.Lexer
import com.intellij.openapi.fileTypes.FileType
import com.intellij.openapi.project.Project
import com.intellij.psi.FileViewProvider
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.tree.IFileElementType
import com.intellij.psi.tree.TokenSet
import io.github.antonmamontov.peasy.navigation.ide.declarationNameOffsets

class PFile(viewProvider: FileViewProvider) : PsiFileBase(viewProvider, PLanguage) {
    override fun getFileType(): FileType = PFileType

    override fun toString(): String = "P File"
}

class PParserDefinition : ParserDefinition {
    override fun createLexer(project: Project?): Lexer = PLexer()

    override fun createParser(project: Project?): PsiParser = PsiParser { root, builder ->
        val declarationNames = declarationNameOffsets(builder.originalText)
        val file = builder.mark()
        while (!builder.eof()) {
            if (builder.tokenType == PTokenTypes.IDENTIFIER && builder.currentOffset in declarationNames) {
                builder.remapCurrentToken(PTokenTypes.DECLARATION_NAME)
            }
            builder.advanceLexer()
        }
        file.done(root)
        builder.treeBuilt
    }

    override fun getFileNodeType(): IFileElementType = PTokenTypes.FILE

    override fun getCommentTokens(): TokenSet = PTokenTypes.COMMENTS

    override fun getStringLiteralElements(): TokenSet = PTokenTypes.STRINGS

    override fun createElement(node: ASTNode): PsiElement =
        throw UnsupportedOperationException("P files have no composite elements: ${node.elementType}")

    override fun createFile(viewProvider: FileViewProvider): PsiFile = PFile(viewProvider)
}
