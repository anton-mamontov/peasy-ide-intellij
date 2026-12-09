package io.github.antonmamontov.peasy.navigation

import io.github.antonmamontov.peasy.navigation.DeclarationKind.ENUM
import io.github.antonmamontov.peasy.navigation.DeclarationKind.ENUM_VALUE
import io.github.antonmamontov.peasy.navigation.DeclarationKind.EVENT
import io.github.antonmamontov.peasy.navigation.DeclarationKind.EVENTSET
import io.github.antonmamontov.peasy.navigation.DeclarationKind.FIELD
import io.github.antonmamontov.peasy.navigation.DeclarationKind.FUNCTION
import io.github.antonmamontov.peasy.navigation.DeclarationKind.INTERFACE
import io.github.antonmamontov.peasy.navigation.DeclarationKind.LOCAL
import io.github.antonmamontov.peasy.navigation.DeclarationKind.MACHINE
import io.github.antonmamontov.peasy.navigation.DeclarationKind.MODULE
import io.github.antonmamontov.peasy.navigation.DeclarationKind.PARAM
import io.github.antonmamontov.peasy.navigation.DeclarationKind.PARAMETER
import io.github.antonmamontov.peasy.navigation.DeclarationKind.SPEC
import io.github.antonmamontov.peasy.navigation.DeclarationKind.STATE
import io.github.antonmamontov.peasy.navigation.DeclarationKind.TEST
import io.github.antonmamontov.peasy.navigation.DeclarationKind.TYPE
import io.github.antonmamontov.peasy.navigation.DeclarationKind.VARIABLE

fun parseFile(path: String, text: String): FileModel = PParser(path, text).parse()

private typealias Boundary = (Int) -> Boolean

private class ParsedType(val type: TypeNode, val next: Int)

private class PParser(path: String, text: String) {
    private val source = PSource(text)
    private val file = FileModel(path, source)
    private val count: Int get() = source.tokens.size
    private val isTopLevelBoundary: Boundary = { index ->
        text(index) in TOP_LEVEL_KEYWORDS && source.positionAt(startOf(index)).character == 0
    }
    private val isMemberBoundary: Boundary = { index -> text(index) in MEMBER_KEYWORDS && startsLine(index) }
    private val isHandlerBoundary: Boundary = { index -> text(index) in HANDLER_STARTS && startsLine(index) }

    fun parse(): FileModel {
        var index = 0
        while (index < count) index = parseTopLevel(index)
        return file
    }

    private fun text(index: Int): String = source.tokens.getOrNull(index)?.text ?: ""

    private fun isName(index: Int): Boolean {
        val token = source.tokens.getOrNull(index) ?: return false
        return token.kind == TokenKind.IDENTIFIER && token.text !in KEYWORDS
    }

    private fun startOf(index: Int): Int = source.tokens.getOrNull(index)?.start ?: source.text.length

    private fun endOf(index: Int): Int = source.tokens.getOrNull(index)?.end ?: source.text.length

    private fun startsLine(index: Int): Boolean {
        val previous = source.tokens.getOrNull(index - 1) ?: return true
        return source.text.lastIndexOf('\n', startOf(index)) >= previous.end
    }

    private fun closeOf(open: Int, limit: Int, boundary: Boundary): Int {
        val close = source.closerOf(open)
        if (close != null && close < limit) return close
        for (position in open + 1 until limit) {
            if (boundary(position)) return position - 1
        }
        return limit - 1
    }

    private fun parseTopLevel(index: Int): Int {
        val text = text(index)
        NAMED_TOP_LEVEL[text]?.let { return parseNamed(index, it) }
        return when (text) {
            "machine", "spec" -> parseContainer(index)
            "event" -> parseEvent(index)
            "type" -> parseTypeDeclaration(index)
            "enum" -> parseEnum(index)
            "fun" -> parseFunction(index, count, isTopLevelBoundary, null)
            "param" -> parseVariables(index, count, isTopLevelBoundary, PARAM, null, file.globals)
            "test" -> parseTest(index)
            else -> source.skipGroup(index)
        }
    }

    private fun declare(
        kind: DeclarationKind,
        token: Int,
        start: Int,
        end: Int,
        signatureEnd: Int = end,
        container: Declaration? = null,
        body: TokenRange? = null,
        modifiers: List<String> = emptyList(),
        test: TestInfo? = null,
    ): Declaration {
        val declaration = Declaration(kind, text(token), token, file, start, end, signatureEnd, container, body, modifiers, test)
        file.declarationsByToken[token] = declaration
        return declaration
    }

    private fun openScope(range: TokenRange, owner: Declaration?): Scope = Scope(range, owner).also { file.scopes.add(it) }

    private fun statementEnd(index: Int, limit: Int, boundary: Boundary): Int {
        var position = index
        while (position < limit && text(position) != ";" && !source.isCloser(position) && !boundary(position)) {
            position = source.skipGroup(position)
        }
        return minOf(position, limit)
    }

    private fun after(end: Int): Int = if (text(end) == ";") end + 1 else end

    private fun findAtDepth(text: String, from: Int, to: Int): Int? {
        var position = from
        while (position < to) {
            if (text(position) == text) return position
            position = source.skipGroup(position)
        }
        return null
    }

    private fun parseNamed(index: Int, kind: DeclarationKind): Int {
        val nameIndex = index + 1
        val end = statementEnd(nameIndex, count, isTopLevelBoundary)
        if (isName(nameIndex)) {
            file.globals.add(declare(kind, nameIndex, startOf(index), endOf(end), signatureEnd = startOf(end)))
        }
        return maxOf(after(end), nameIndex)
    }

    private fun containerOpen(nameIndex: Int): Int? {
        var position = nameIndex + 1
        while (position < count && !isTopLevelBoundary(position)) {
            val token = source.tokens[position]
            if (token.text == "{") return position
            if (token.kind != TokenKind.IDENTIFIER && token.text != "," && token.text != ";") return null
            position += 1
        }
        return null
    }

    private fun parseContainer(index: Int): Int {
        val nameIndex = index + 1
        if (!isName(nameIndex)) return index + 1
        val open = containerOpen(nameIndex) ?: return nameIndex + 1
        val close = closeOf(open, count, isTopLevelBoundary)
        val container = declare(
            if (text(index) == "spec") SPEC else MACHINE,
            nameIndex,
            startOf(index),
            endOf(close),
            signatureEnd = startOf(open),
            body = TokenRange(open, close),
        )
        file.globals.add(container)
        parseMembers(container, open + 1, close)
        return close + 1
    }

    private fun parseMembers(container: Declaration, from: Int, to: Int) {
        var position = from
        while (position < to) {
            val text = text(position)
            position = when {
                text == "var" -> parseVariables(position, to, isMemberBoundary, VARIABLE, container, container.members)
                text == "fun" -> parseFunction(position, to, isMemberBoundary, container)
                text == "state" || text in STATE_MODIFIERS -> parseState(position, to, container)
                else -> source.skipGroup(position)
            }
        }
    }

    private fun parseVariables(
        index: Int,
        limit: Int,
        boundary: Boundary,
        kind: DeclarationKind,
        container: Declaration?,
        target: MutableList<Declaration>,
    ): Int {
        val end = statementEnd(index + 1, limit, boundary)
        val colon = findAtDepth(":", index + 1, end)
        val declarations = mutableListOf<Declaration>()
        var position = index + 1
        while (position < (colon ?: end) && isName(position)) {
            declarations.add(declare(kind, position, startOf(index), endOf(end), signatureEnd = startOf(end), container = container))
            if (text(position + 1) != ",") break
            position += 2
        }
        val type = colon?.let { parseType(it + 1, declarations.firstOrNull() ?: container)?.type }
        declarations.forEach { declaration ->
            declaration.type = type
            target.add(declaration)
        }
        return after(end)
    }

    private fun parseType(index: Int, owner: Declaration?): ParsedType? {
        val text = text(index)
        if (text == "(") return parseTupleType(index, owner)
        if (text in COLLECTIONS && text(index + 1) == "[") {
            val close = source.closerOf(index + 1) ?: return null
            val elements = parseTypeList(index + 2, close, owner)
            return ParsedType(TypeNode.Collection(text, elements, startOf(index), endOf(close)), close + 1)
        }
        if (source.tokens.getOrNull(index)?.kind == TokenKind.IDENTIFIER) {
            return ParsedType(TypeNode.Name(text, startOf(index), endOf(index)), index + 1)
        }
        return null
    }

    private fun parseTypeList(from: Int, to: Int, owner: Declaration?): List<TypeNode> {
        val elements = mutableListOf<TypeNode>()
        var position = from
        while (position < to) {
            val parsed = parseType(position, owner) ?: break
            elements.add(parsed.type)
            position = parsed.next
            if (text(position) != ",") break
            position += 1
        }
        return elements
    }

    private fun parseTupleType(open: Int, owner: Declaration?): ParsedType? {
        val close = source.closerOf(open) ?: return null
        val start = startOf(open)
        val end = endOf(close)
        if (!(isName(open + 1) && text(open + 2) == ":")) {
            return ParsedType(TypeNode.UnnamedTuple(parseTypeList(open + 1, close, owner), start, end), close + 1)
        }
        val fields = mutableListOf<Declaration>()
        var position = open + 1
        while (position < close && isName(position) && text(position + 1) == ":") {
            val field = declare(FIELD, position, startOf(position), endOf(position), container = owner)
            val parsed = parseType(position + 2, owner)
            val next = parsed?.next ?: (position + 2)
            field.type = parsed?.type
            field.end = endOf(next - 1)
            field.signatureEnd = field.end
            fields.add(field)
            file.fields.add(field)
            position = next
            if (text(position) != ",") break
            position += 1
        }
        file.tuples.add(TupleType(fields))
        return ParsedType(TypeNode.Tuple(fields, start, end), close + 1)
    }

    private fun parseFunction(index: Int, limit: Int, boundary: Boundary, container: Declaration?): Int {
        val nameIndex = index + 1
        val paramsOpen = nameIndex + 1
        if (!isName(nameIndex) || text(paramsOpen) != "(") return index + 1
        val paramsClose = closeOf(paramsOpen, limit, boundary)
        val function = declare(FUNCTION, nameIndex, startOf(index), endOf(paramsClose), container = container)
        (container?.members ?: file.globals).add(function)
        var position = paramsClose + 1
        if (text(position) == ":" && position < limit) {
            val parsed = parseType(position + 1, function)
            function.type = parsed?.type
            position = parsed?.next ?: (position + 1)
        }
        val bodyOpen = position.takeIf { text(it) == "{" && it < limit }
        val bodyClose = bodyOpen?.let { closeOf(it, limit, boundary) }
        val last = bodyClose ?: if (text(position) == ";") position else position - 1
        function.end = endOf(last)
        function.signatureEnd = if (bodyOpen == null) endOf(position - 1) else startOf(bodyOpen)
        function.body = if (bodyOpen != null && bodyClose != null) TokenRange(bodyOpen, bodyClose) else null
        val scope = openScope(TokenRange(paramsOpen, bodyClose ?: paramsClose), function)
        val parameters = parseParameters(paramsOpen, paramsClose, function)
        scope.declarations.addAll(parameters)
        function.members.addAll(parameters)
        if (bodyOpen != null && bodyClose != null) parseBody(bodyOpen + 1, bodyClose, scope, function)
        return last + 1
    }

    private fun parseParameters(open: Int, close: Int, owner: Declaration?): List<Declaration> {
        val parameters = mutableListOf<Declaration>()
        var position = open + 1
        while (position < close && isName(position) && text(position + 1) == ":") {
            val parameter = declare(PARAMETER, position, startOf(position), endOf(position), container = owner)
            val parsed = parseType(position + 2, parameter)
            val next = parsed?.next ?: (position + 2)
            parameter.type = parsed?.type
            parameter.end = endOf(next - 1)
            parameter.signatureEnd = parameter.end
            parameters.add(parameter)
            position = next
            if (text(position) != ",") break
            position += 1
        }
        return parameters
    }

    private fun parseBody(from: Int, to: Int, scope: Scope, owner: Declaration?) {
        var position = from
        while (position < to) {
            position = when (text(position)) {
                "var" -> parseVariables(position, to, isHandlerBoundary, LOCAL, owner, scope.declarations)
                "case" -> parseCase(position, to, owner)
                else -> position + 1
            }
        }
    }

    private fun parseCase(index: Int, limit: Int, owner: Declaration?): Int {
        var position = index + 1
        while (position < limit && text(position) != ":" && !source.isOpener(position)) position += 1
        if (text(position) != ":") return index + 1
        return parseHandler(position + 1, limit, owner)
    }

    private fun parseHandler(
        index: Int,
        limit: Int,
        owner: Declaration?,
        parameterTarget: MutableList<Declaration>? = null,
    ): Int {
        var paramsOpen: Int? = null
        var bodyOpen = index
        if (text(index) == "(") {
            val paramsClose = source.closerOf(index)
            if (paramsClose != null && paramsClose < limit && text(paramsClose + 1) == "{") {
                paramsOpen = index
                bodyOpen = paramsClose + 1
            }
        }
        if (text(bodyOpen) != "{" || bodyOpen >= limit) return index
        val bodyClose = closeOf(bodyOpen, limit, isHandlerBoundary)
        val scope = openScope(TokenRange(paramsOpen ?: bodyOpen, bodyClose), owner)
        if (paramsOpen != null) {
            val parameters = parseParameters(paramsOpen, bodyOpen - 1, owner)
            scope.declarations.addAll(parameters)
            parameterTarget?.addAll(parameters)
        }
        parseBody(bodyOpen + 1, bodyClose, scope, owner)
        return bodyClose + 1
    }

    private fun parseState(index: Int, limit: Int, container: Declaration): Int {
        val modifiers = mutableListOf<String>()
        var position = index
        while (text(position) in STATE_MODIFIERS) {
            modifiers.add(text(position))
            position += 1
        }
        val nameIndex = position + 1
        if (text(position) != "state" || !isName(nameIndex)) return position + 1
        val open = nameIndex + 1
        if (text(open) != "{" || open >= limit) return nameIndex + 1
        val close = closeOf(open, limit, isMemberBoundary)
        val state = declare(
            STATE,
            nameIndex,
            startOf(index),
            endOf(close),
            signatureEnd = startOf(open),
            container = container,
            body = TokenRange(open, close),
            modifiers = modifiers,
        )
        container.members.add(state)
        parseStateBody(state, open + 1, close)
        return close + 1
    }

    private fun parseStateBody(state: Declaration, from: Int, to: Int) {
        var position = from
        while (position < to) {
            position = if (text(position) in HANDLER_KEYWORDS) {
                val isEntry = text(position) == "entry"
                parseHandler(position + 1, to, state, if (isEntry) state.members else null)
            } else {
                source.skipGroup(position)
            }
        }
    }

    private fun parseEvent(index: Int): Int {
        val end = statementEnd(index + 1, count, isTopLevelBoundary)
        var position = index + 1
        while (position < end && isName(position)) {
            val event = declare(EVENT, position, startOf(index), endOf(end), signatureEnd = startOf(end))
            file.globals.add(event)
            position += 1
            if ((text(position) == "assume" || text(position) == "assert") && position + 1 < end) position += 2
            if (text(position) == ":" && position < end) {
                val parsed = parseType(position + 1, event)
                event.type = parsed?.type
                position = parsed?.next ?: (position + 1)
            }
            if (text(position) != ",") break
            position += 1
        }
        return after(end)
    }

    private fun parseTypeDeclaration(index: Int): Int {
        val nameIndex = index + 1
        val end = statementEnd(nameIndex, count, isTopLevelBoundary)
        if (!isName(nameIndex)) return maxOf(after(end), nameIndex)
        val declaration = declare(TYPE, nameIndex, startOf(index), endOf(end), signatureEnd = startOf(end))
        file.globals.add(declaration)
        if (text(nameIndex + 1) == "=" && nameIndex + 2 < end) {
            declaration.type = parseType(nameIndex + 2, declaration)?.type
        }
        return maxOf(after(end), nameIndex + 1)
    }

    private fun parseEnum(index: Int): Int {
        val nameIndex = index + 1
        val open = nameIndex + 1
        if (!isName(nameIndex) || text(open) != "{") return index + 1
        val close = closeOf(open, count, isTopLevelBoundary)
        val declaration = declare(ENUM, nameIndex, startOf(index), endOf(close), body = TokenRange(open, close))
        file.globals.add(declaration)
        for (position in open + 1..close) {
            val previous = text(position - 1)
            if (isName(position) && (previous == "{" || previous == ",")) {
                declaration.members.add(
                    declare(ENUM_VALUE, position, startOf(position), endOf(position), container = declaration),
                )
            }
        }
        return close + 1
    }

    private fun parseTest(index: Int): Int {
        val end = statementEnd(index + 1, count, isTopLevelBoundary)
        var position = index + 1
        var bindings = emptyList<TestBinding>()
        if (text(position) == "param" && text(position + 1) == "(") {
            val close = source.closerOf(position + 1)
            if (close == null || close >= end) return maxOf(after(end), index + 1)
            bindings = parseBindings(position + 2, close)
            position = close + 1
        }
        if (position >= end || !isName(position)) return maxOf(after(end), index + 1)
        val nameIndex = position
        var main: String? = null
        var signatureEnd = endOf(nameIndex)
        val optionsClose = if (text(nameIndex + 1) == "[") source.closerOf(nameIndex + 1) else null
        if (optionsClose != null && optionsClose < end) {
            val mainIndex = findAtDepth("main", nameIndex + 2, optionsClose)
            main = if (mainIndex != null && text(mainIndex + 1) == "=") text(mainIndex + 2) else null
            signatureEnd = endOf(optionsClose)
        }
        file.globals.add(
            declare(
                TEST,
                nameIndex,
                startOf(index),
                maxOf(endOf(end), signatureEnd),
                signatureEnd = signatureEnd,
                test = TestInfo(main, bindings),
            ),
        )
        return after(end)
    }

    private fun parseBindings(from: Int, to: Int): List<TestBinding> {
        val bindings = mutableListOf<TestBinding>()
        var position = from
        while (position < to) {
            val close = if (text(position + 2) == "[") source.closerOf(position + 2) else null
            if (isName(position) && text(position + 1) == "in" && close != null && close < to) {
                bindings.add(TestBinding(text(position), values(position + 3, close)))
                position = close + 1
            } else {
                position = source.skipGroup(position)
            }
        }
        return bindings
    }

    private fun values(from: Int, to: Int): List<TestValue> =
        (from until to).mapNotNull { position ->
            val token = source.tokens[position]
            when {
                token.kind == TokenKind.NUMBER -> {
                    val sign = if (text(position - 1) == "-") -1 else 1
                    TestValue.Number(sign * token.text.toDouble())
                }
                token.text == "true" || token.text == "false" -> TestValue.Bool(token.text == "true")
                token.kind == TokenKind.IDENTIFIER -> TestValue.Name(token.text)
                else -> null
            }
        }

    private companion object {
        val STATE_MODIFIERS = setOf("start", "hot", "cold")
        val HANDLER_KEYWORDS = setOf("entry", "exit", "do", "with")
        val COLLECTIONS = setOf("map", "seq", "set")
        val TOP_LEVEL_KEYWORDS = setOf(
            "machine", "spec", "event", "type", "enum", "fun", "param", "test", "module", "interface", "eventset",
            "implementation",
        )
        val MEMBER_KEYWORDS = setOf("var", "fun", "state", "start", "hot", "cold")
        val HANDLER_STARTS = setOf("on", "entry", "exit", "defer", "ignore", "case") + MEMBER_KEYWORDS
        val NAMED_TOP_LEVEL = mapOf("module" to MODULE, "interface" to INTERFACE, "eventset" to EVENTSET)
    }
}
