package io.github.antonmamontov.peasy.navigation

import io.github.antonmamontov.peasy.lang.PKeywords

enum class DeclarationKind(val label: String) {
    MACHINE("machine"),
    SPEC("spec"),
    EVENT("event"),
    TYPE("type"),
    ENUM("enum"),
    ENUM_VALUE("enumValue"),
    FUNCTION("function"),
    PARAM("param"),
    TEST("test"),
    STATE("state"),
    VARIABLE("variable"),
    PARAMETER("parameter"),
    LOCAL("local"),
    FIELD("field"),
    MODULE("module"),
    INTERFACE("interface"),
    EVENTSET("eventset"),
}

sealed interface TypeNode {
    val start: Int
    val end: Int

    class Name(val name: String, override val start: Int, override val end: Int) : TypeNode

    class Tuple(val fields: List<Declaration>, override val start: Int, override val end: Int) : TypeNode

    class UnnamedTuple(val elements: List<TypeNode>, override val start: Int, override val end: Int) : TypeNode

    class Collection(
        val collection: String,
        val elements: List<TypeNode>,
        override val start: Int,
        override val end: Int,
    ) : TypeNode
}

data class TokenRange(val open: Int, val close: Int)

sealed interface TestValue {
    data class Number(val value: Double) : TestValue

    data class Bool(val value: Boolean) : TestValue

    data class Name(val value: String) : TestValue
}

data class TestBinding(val name: String, val values: List<TestValue>)

data class TestInfo(val main: String?, val bindings: List<TestBinding>)

class Declaration(
    val kind: DeclarationKind,
    val name: String,
    val token: Int,
    val file: FileModel,
    val start: Int,
    var end: Int,
    var signatureEnd: Int,
    val container: Declaration?,
    var body: TokenRange?,
    val modifiers: List<String>,
    val test: TestInfo?,
) {
    var type: TypeNode? = null
    val members: MutableList<Declaration> = mutableListOf()
}

class Scope(val range: TokenRange, val owner: Declaration?) {
    val declarations: MutableList<Declaration> = mutableListOf()
}

class TupleType(val fields: List<Declaration>)

class FileModel(val path: String, val source: PSource) {
    val globals: MutableList<Declaration> = mutableListOf()
    val scopes: MutableList<Scope> = mutableListOf()
    val tuples: MutableList<TupleType> = mutableListOf()
    val fields: MutableList<Declaration> = mutableListOf()
    val declarationsByToken: MutableMap<Int, Declaration> = linkedMapOf()
}

val KEYWORDS: Set<String> = PKeywords.PRIMITIVE_TYPES + PKeywords.KEYWORDS

val VALUE_KINDS: Set<DeclarationKind> = setOf(
    DeclarationKind.VARIABLE,
    DeclarationKind.PARAMETER,
    DeclarationKind.LOCAL,
    DeclarationKind.PARAM,
    DeclarationKind.FIELD,
)

fun lowerFirst(name: String): String = if (name.isEmpty()) name else name[0].lowercaseChar() + name.substring(1)
