package io.github.antonmamontov.peasy.lang

import com.intellij.lang.ASTNode
import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.IFileElementType
import com.intellij.psi.tree.ILeafElementType
import com.intellij.psi.tree.TokenSet
import io.github.antonmamontov.peasy.navigation.ide.PDeclarationLeaf
import io.github.antonmamontov.peasy.navigation.ide.PReferenceLeaf

open class PTokenType(debugName: String) : IElementType(debugName, PLanguage)

class PNameTokenType(debugName: String, private val leaf: (IElementType, CharSequence) -> ASTNode) :
    PTokenType(debugName), ILeafElementType {
    override fun createLeafNode(leafText: CharSequence): ASTNode = leaf(this, leafText)
}

object PTokenTypes {
    val IDENTIFIER = PNameTokenType("IDENTIFIER", ::PReferenceLeaf)
    val DECLARATION_NAME = PNameTokenType("DECLARATION_NAME", ::PDeclarationLeaf)
    val KEYWORD = PTokenType("KEYWORD")
    val PRIMITIVE_TYPE = PTokenType("PRIMITIVE_TYPE")
    val NUMBER = PTokenType("NUMBER")
    val STRING = PTokenType("STRING")
    val LINE_COMMENT = PTokenType("LINE_COMMENT")
    val BLOCK_COMMENT = PTokenType("BLOCK_COMMENT")
    val LBRACE = PTokenType("{")
    val RBRACE = PTokenType("}")
    val LPAREN = PTokenType("(")
    val RPAREN = PTokenType(")")
    val LBRACKET = PTokenType("[")
    val RBRACKET = PTokenType("]")
    val SEMICOLON = PTokenType(";")
    val COMMA = PTokenType(",")
    val DOT = PTokenType(".")
    val OPERATOR = PTokenType("OPERATOR")

    val FILE = IFileElementType(PLanguage)

    val COMMENTS: TokenSet = TokenSet.create(LINE_COMMENT, BLOCK_COMMENT)
    val STRINGS: TokenSet = TokenSet.create(STRING)
    val NAMES: TokenSet = TokenSet.create(IDENTIFIER, DECLARATION_NAME)
}

object PKeywords {
    val PRIMITIVE_TYPES: Set<String> = setOf("any", "bool", "data", "float", "int", "map", "seq", "set", "string")

    val KEYWORDS: Set<String> = setOf(
        "announce", "as", "assert", "assume", "axiom", "break", "case", "choose", "cold", "compose",
        "continue", "creates", "default", "defer", "do", "else", "ensures", "entry", "enum", "event",
        "eventset", "except", "exists", "exit", "false", "forall", "foreach", "format", "fun", "goto",
        "halt", "hidee", "hidei", "hot", "if", "ignore", "implementation", "in", "inflight", "interface",
        "invariant", "is", "keys", "machine", "main", "module", "new", "null", "observes", "on",
        "pairwise", "param", "paramtest", "print", "prove", "pure", "raise", "receive", "receives",
        "refines", "rename", "requires", "return", "safe", "scenario", "send", "sends", "sent",
        "sizeof", "spec", "start", "state", "targets", "test", "this", "to", "true", "type", "union",
        "using", "values", "var", "while", "wise", "with",
    )
}
