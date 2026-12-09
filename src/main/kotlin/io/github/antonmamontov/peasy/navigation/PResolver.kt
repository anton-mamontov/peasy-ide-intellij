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

data class Target(val file: FileModel, val start: Int, val end: Int, val rangeStart: Int, val rangeEnd: Int)

data class Description(val code: String, val note: String)

class PResolver(private val workspace: PWorkspace) {
    fun identifierAt(file: FileModel, offset: Int): Int? {
        val index = file.source.identifierAt(offset) ?: return null
        return index.takeIf { file.source.tokens[it].text !in KEYWORDS }
    }

    fun definitions(file: FileModel, offset: Int): List<Target> {
        val index = identifierAt(file, offset) ?: return emptyList()
        val declared = file.declarationsByToken[index]
        if (declared?.kind == TEST) return testTargets(declared)
        return resolve(file, index).map(::declarationTarget)
    }

    fun references(file: FileModel, offset: Int, includeDeclaration: Boolean): List<Target> {
        val index = identifierAt(file, offset) ?: return emptyList()
        val seen = HashSet<String>()
        return resolve(file, index)
            .flatMap { referencesOf(it, includeDeclaration) }
            .filter { seen.add("${it.file.path}:${it.start}") }
    }

    fun describe(file: FileModel, offset: Int): Description? {
        val index = identifierAt(file, offset) ?: return null
        return resolve(file, index).firstOrNull()?.let(::describeDeclaration)
    }

    fun symbols(query: String): List<Declaration> {
        val wanted = query.lowercase()
        return workspace.files()
            .flatMap { it.declarationsByToken.values }
            .filter { it.kind in SYMBOL_KINDS && matches(it.name, wanted) }
    }

    fun resolve(file: FileModel, index: Int): List<Declaration> {
        val token = file.source.tokens.getOrNull(index)
        if (token?.kind != TokenKind.IDENTIFIER || token.text in KEYWORDS) return emptyList()
        file.declarationsByToken[index]?.let { return listOf(it) }
        return when (file.source.tokens.getOrNull(index - 1)?.text) {
            "goto" -> states(file, index, token.text)
            "." -> fieldAccess(file, index)
            else -> if (isTupleLiteralField(file, index)) tupleLiteralField(file, index) else lookup(file, index, token.text)
        }
    }

    fun referencesOf(declaration: Declaration, includeDeclaration: Boolean): List<Target> {
        val files = if (isFileLocal(declaration)) listOf(declaration.file) else workspace.filesSeeing(declaration.file.path)
        val targets = mutableListOf<Target>()
        for (file in files) {
            file.source.tokens.forEachIndexed { index, token ->
                if (token.kind != TokenKind.IDENTIFIER || token.text != declaration.name) return@forEachIndexed
                val isDeclaration = file.declarationsByToken[index] === declaration
                if (if (isDeclaration) includeDeclaration else declaration in resolve(file, index)) {
                    targets.add(Target(file, token.start, token.end, token.start, token.end))
                }
            }
        }
        return targets
    }

    private fun index(file: FileModel): ProjectIndex = workspace.index(file.path)

    private fun globals(file: FileModel, name: String): List<Declaration> =
        index(file).globals[name].orEmpty().filter { it.kind != TEST }

    private fun scopesAt(file: FileModel, index: Int): List<Scope> =
        file.scopes
            .filter { it.range.open <= index && index <= it.range.close }
            .sortedBy { it.range.close - it.range.open }

    private fun containerAt(file: FileModel, index: Int): Declaration? =
        file.globals.firstOrNull { declaration ->
            val body = declaration.body
            declaration.kind in CONTAINER_KINDS && body != null && body.open < index && index < body.close
        }

    private fun lookup(file: FileModel, index: Int, name: String): List<Declaration> {
        val container = containerAt(file, index)
        val members = container?.members.orEmpty().filter { it.name == name && it.kind != STATE }
        val globals = globals(file, name)
        if (file.source.tokens.getOrNull(index + 1)?.text == "(") {
            (members + globals).firstOrNull { it.kind == FUNCTION }?.let { return listOf(it) }
        }
        for (scope in scopesAt(file, index)) {
            val found = scope.declarations.filter { it.name == name }
            if (found.isNotEmpty()) return found
        }
        if (members.isNotEmpty()) return members
        val modules = globals.filter { it.kind == MODULE }
        if (modules.isEmpty() || modules.size == globals.size) return globals
        return if (isModuleExpression(file, index)) modules else globals.filter { it.kind != MODULE }
    }

    private fun isModuleExpression(file: FileModel, index: Int): Boolean {
        val tokens = file.source.tokens
        val offset = tokens[index].start
        file.globals.firstOrNull {
            (it.kind == TEST || it.kind == MODULE) && it.start <= offset && offset <= it.end
        } ?: return false
        val isMain = tokens.getOrNull(index - 1)?.text == "=" && tokens.getOrNull(index - 2)?.text == "main"
        val opener = file.source.enclosingOpener(index)
        return !isMain && (opener == null || tokens[opener].text != "{")
    }

    private fun states(file: FileModel, index: Int, name: String): List<Declaration> =
        containerAt(file, index)?.members.orEmpty().filter { it.kind == STATE && it.name == name }

    private fun fieldAccess(file: FileModel, index: Int): List<Declaration> {
        val name = file.source.tokens[index].text
        val receiver = typeEndingAt(file, index - 2, 0)
        receiver?.let { fieldOf(file, it, name, 0) }?.let { return listOf(it) }
        return index(file).fields[name].orEmpty()
    }

    private fun typeEndingAt(file: FileModel, end: Int, depth: Int): TypeNode? {
        val tokens = file.source.tokens
        val token = tokens.getOrNull(end) ?: return null
        if (depth > MAX_DEPTH) return null
        val previous = tokens.getOrNull(end - 1)?.text
        if (token.kind == TokenKind.NUMBER && previous == ".") {
            val base = typeEndingAt(file, end - 2, depth + 1) ?: return null
            return token.text.toIntOrNull()?.let { elementAt(file, base, it, depth) }
        }
        if (token.kind == TokenKind.IDENTIFIER) {
            if (previous == ".") {
                val base = typeEndingAt(file, end - 2, depth + 1) ?: return null
                return fieldOf(file, base, token.text, depth)?.type
            }
            return resolve(file, end).firstOrNull { it.kind in VALUE_KINDS }?.type
        }
        val open = file.source.openerOf(end) ?: return null
        return when (token.text) {
            "]" -> typeEndingAt(file, open - 1, depth + 1)?.let { elementType(file, it, depth) }
            ")" -> callType(file, open, end)
            else -> null
        }
    }

    private fun callType(file: FileModel, open: Int, close: Int): TypeNode? {
        val tokens = file.source.tokens
        val callee = tokens.getOrNull(open - 1)
        if (callee?.text == "default" && close == open + 2 && tokens[open + 1].kind == TokenKind.IDENTIFIER) {
            val inner = tokens[open + 1]
            return TypeNode.Name(inner.text, inner.start, inner.end)
        }
        if (callee?.kind != TokenKind.IDENTIFIER || callee.text in KEYWORDS) return null
        return resolve(file, open - 1).firstOrNull { it.kind == FUNCTION }?.type
    }

    private fun expand(file: FileModel, type: TypeNode, depth: Int): TypeNode? {
        var current: TypeNode? = type
        var steps = depth
        while (current is TypeNode.Name && steps <= MAX_DEPTH) {
            val name = current.name
            current = globals(file, name).firstOrNull { it.kind == TYPE }?.type
            steps += 1
        }
        return current.takeIf { it !is TypeNode.Name }
    }

    private fun fieldOf(file: FileModel, type: TypeNode, name: String, depth: Int): Declaration? =
        (expand(file, type, depth) as? TypeNode.Tuple)?.fields?.firstOrNull { it.name == name }

    private fun elementAt(file: FileModel, type: TypeNode, position: Int, depth: Int): TypeNode? =
        when (val expanded = expand(file, type, depth)) {
            is TypeNode.UnnamedTuple -> expanded.elements.getOrNull(position)
            is TypeNode.Tuple -> expanded.fields.getOrNull(position)?.type
            else -> null
        }

    private fun elementType(file: FileModel, type: TypeNode, depth: Int): TypeNode? {
        val expanded = expand(file, type, depth) as? TypeNode.Collection ?: return null
        return if (expanded.collection == "map") expanded.elements.getOrNull(1) else expanded.elements.getOrNull(0)
    }

    private fun isTupleLiteralField(file: FileModel, index: Int): Boolean {
        val tokens = file.source.tokens
        val previous = tokens.getOrNull(index - 1)?.text
        if (previous != "(" && previous != ",") return false
        if (tokens.getOrNull(index + 1)?.text != "=" || tokens.getOrNull(index + 2)?.text == "=") return false
        val opener = file.source.enclosingOpener(index)
        return opener != null && tokens[opener].text == "("
    }

    private fun tupleLiteralField(file: FileModel, index: Int): List<Declaration> {
        val name = file.source.tokens[index].text
        val project = index(file)
        val opener = file.source.enclosingOpener(index)
        val close = opener?.let { file.source.closerOf(it) }
        if (opener == null || close == null) return project.fields[name].orEmpty()
        expectedType(file, opener)?.let { fieldOf(file, it, name, 0) }?.let { return listOf(it) }
        val names = literalFieldNames(file, opener, close)
        val matching = project.tuples
            .filter { tuple -> tuple.fields.size == names.size && tuple.fields.withIndex().all { (at, field) -> field.name == names[at] } }
            .flatMap { tuple -> tuple.fields.filter { it.name == name } }
        val aliased = matching.filter { it.container?.kind == TYPE }
        if (aliased.isNotEmpty()) return aliased
        return matching.ifEmpty { project.fields[name].orEmpty() }
    }

    private fun expectedType(file: FileModel, opener: Int): TypeNode? {
        val tokens = file.source.tokens
        val previous = tokens.getOrNull(opener - 1)?.text
        val beforePrevious = tokens.getOrNull(opener - 2)
        if (previous == "return") {
            return scopesAt(file, opener).firstOrNull { it.owner?.kind == FUNCTION }?.owner?.type
        }
        if (previous == "=") {
            val comparison = beforePrevious?.text == "=" || beforePrevious?.text == "!"
            if (beforePrevious?.text == "<" || beforePrevious?.text == ">") return null
            return typeEndingAt(file, opener - (if (comparison) 3 else 2), 0)
        }
        if (previous == "," && beforePrevious?.kind == TokenKind.IDENTIFIER) {
            val target = resolve(file, opener - 2).firstOrNull { it.kind == EVENT || it.kind == STATE }
            if (target != null) return if (target.kind == EVENT) target.type else target.members.firstOrNull()?.type
        }
        return if (previous == "(" || previous == ",") argumentType(file, opener) else null
    }

    private fun argumentType(file: FileModel, argument: Int): TypeNode? {
        val tokens = file.source.tokens
        val call = file.source.enclosingOpener(argument) ?: return null
        if (tokens[call].text != "(" || tokens.getOrNull(call - 1)?.kind != TokenKind.IDENTIFIER) return null
        val callee = resolve(file, call - 1).firstOrNull()
        if (callee?.kind == MACHINE) {
            val start = callee.members.firstOrNull { it.kind == STATE && "start" in it.modifiers }
            return start?.members?.firstOrNull()?.type
        }
        if (callee?.kind != FUNCTION) return null
        return callee.members.filter { it.kind == PARAMETER }.getOrNull(argumentPosition(file, call, argument))?.type
    }

    private fun literalFieldNames(file: FileModel, opener: Int, close: Int): List<String> {
        val tokens = file.source.tokens
        val names = mutableListOf<String>()
        var position = opener + 1
        while (position < close) {
            val isField = tokens[position].kind == TokenKind.IDENTIFIER &&
                tokens.getOrNull(position + 1)?.text == "=" &&
                tokens.getOrNull(position + 2)?.text != "="
            if (isField) names.add(tokens[position].text)
            while (position < close && tokens[position].text != ",") position = file.source.skipGroup(position)
            position += 1
        }
        return names
    }

    private fun testTargets(test: Declaration): List<Target> {
        val project = index(test.file)
        val main = test.test?.main?.let { mainName -> project.globals[mainName]?.firstOrNull { it.kind == MACHINE } }
        val scenario = lowerFirst(test.name)
        val named = (main?.members.orEmpty() + project.globals[scenario].orEmpty())
            .firstOrNull { it.kind == FUNCTION && it.name == scenario }
        if (named != null) return listOf(declarationTarget(named))
        val bindings = test.test?.bindings.orEmpty()
        val values = bindings.mapNotNull { binding -> binding.values.firstOrNull()?.let { binding.name to it } }.toMap()
        for (name in values.keys) {
            branchFor(project, main, name, values)?.let { return listOf(it) }
        }
        return listOf(declarationTarget(main ?: test))
    }

    private class Search(val file: FileModel, val body: TokenRange, val name: String)

    private class Branch(val target: Target, val calls: Boolean)

    private fun branchFor(project: ProjectIndex, main: Declaration?, name: String, values: Map<String, TestValue>): Target? {
        val searches = mutableListOf<Search>()
        val mainBody = main?.body
        if (main != null && mainBody != null) {
            (listOf(name) + aliases(main.file, mainBody, name)).forEach { searches.add(Search(main.file, mainBody, it)) }
        }
        for (parameter in carriers(project, name)) {
            val function = parameter.container
            val body = function?.body ?: continue
            searches.add(Search(function.file, body, parameter.name))
        }
        var fallback: Target? = null
        for (search in searches) {
            val found = matchingIf(search.file, search.body.open, search.body.close, values + (search.name to values.getValue(name)))
            if (found?.calls == true) return found.target
            fallback = fallback ?: found?.target
        }
        return fallback
    }

    private fun aliases(file: FileModel, body: TokenRange, name: String): List<String> {
        val tokens = file.source.tokens
        val aliases = mutableListOf<String>()
        for (index in body.open + 1 until body.close) {
            val isCopy = tokens[index].kind == TokenKind.IDENTIFIER &&
                tokens.getOrNull(index + 1)?.text == "=" &&
                tokens.getOrNull(index + 2)?.text == name &&
                tokens.getOrNull(index + 3)?.text == ";" &&
                tokens.getOrNull(index - 1)?.text in setOf(";", "{", "}")
            if (isCopy && tokens[index].text !in aliases) aliases.add(tokens[index].text)
        }
        return aliases
    }

    private fun carriers(project: ProjectIndex, name: String): List<Declaration> {
        val carriers = mutableListOf<Declaration>()
        for (file in project.files) {
            val tokens = file.source.tokens
            tokens.forEachIndexed { index, token ->
                val isArgument = token.text == name &&
                    tokens.getOrNull(index - 1)?.text in setOf("(", ",") &&
                    tokens.getOrNull(index + 1)?.text in setOf(")", ",")
                if (!isArgument) return@forEachIndexed
                val opener = file.source.enclosingOpener(index) ?: return@forEachIndexed
                if (tokens[opener].text != "(" || tokens.getOrNull(opener - 1)?.kind != TokenKind.IDENTIFIER) return@forEachIndexed
                val function = resolve(file, opener - 1).firstOrNull { it.kind == FUNCTION }
                val parameter = function?.members?.filter { it.kind == PARAMETER }?.getOrNull(argumentPosition(file, opener, index))
                if (parameter != null && parameter !in carriers) carriers.add(parameter)
            }
        }
        return carriers
    }

    private fun argumentPosition(file: FileModel, opener: Int, index: Int): Int {
        var position = opener + 1
        var commas = 0
        while (position < index) {
            if (file.source.tokens[position].text == ",") commas += 1
            position = file.source.skipGroup(position)
        }
        return commas
    }

    private fun matchingIf(file: FileModel, from: Int, to: Int, values: Map<String, TestValue>): Branch? {
        val tokens = file.source.tokens
        var firstBranch: Target? = null
        for (index in from until to) {
            val close = if (tokens[index].text == "if") file.source.closerOf(index + 1) else null
            if (close == null || tokens[index + 1].text != "(") continue
            if (evaluateCondition(tokens, index + 2, close, values) != true) continue
            calledFunction(file, close + 1)?.let { return Branch(it, calls = true) }
            firstBranch = firstBranch ?: Target(file, tokens[index].start, tokens[close].end, tokens[index].start, tokens[close].end)
        }
        return firstBranch?.let { Branch(it, calls = false) }
    }

    private fun calledFunction(file: FileModel, open: Int): Target? {
        val tokens = file.source.tokens
        val close = file.source.closerOf(open)
        val callOpen = open + 2
        val callClose = file.source.closerOf(callOpen)
        if (tokens.getOrNull(open)?.text != "{" || close == null || callClose == null) return null
        if (tokens[callOpen].text != "(" || tokens.getOrNull(callClose + 1)?.text != ";" || callClose + 2 != close) return null
        return resolve(file, open + 1).firstOrNull { it.kind == FUNCTION }?.let(::declarationTarget)
    }

    private companion object {
        const val MAX_DEPTH = 24
        val SYMBOL_KINDS = setOf(
            MACHINE, SPEC, EVENT, TYPE, ENUM, ENUM_VALUE, FUNCTION, PARAM, TEST, STATE, VARIABLE, MODULE, INTERFACE, EVENTSET,
        )
    }
}

private val CONTAINER_KINDS = setOf(MACHINE, SPEC)
private val FILE_LOCAL_KINDS = setOf(LOCAL, PARAMETER, STATE)

fun isFileLocal(declaration: Declaration): Boolean =
    declaration.kind in FILE_LOCAL_KINDS || declaration.container?.kind in CONTAINER_KINDS

fun declarationTarget(declaration: Declaration): Target {
    val token = declaration.file.source.tokens[declaration.token]
    return Target(declaration.file, token.start, token.end, declaration.start, declaration.end)
}

private const val MAX_SIGNATURE = 400

private fun describeDeclaration(declaration: Declaration): Description {
    val text = declaration.file.source.text
    val typeText = declaration.type?.let { collapse(text.substring(it.start, it.end)) }.orEmpty()
    val typed = if (typeText.isEmpty()) declaration.name else "${declaration.name}: $typeText"
    val code = when (declaration.kind) {
        VARIABLE, LOCAL -> "var $typed"
        PARAM -> "param $typed"
        PARAMETER, FIELD -> typed
        ENUM_VALUE -> (declaration.container ?: declaration).let { collapse(text.substring(it.start, it.signatureEnd)) }
        else -> collapse(text.substring(declaration.start, declaration.signatureEnd))
    }
    return Description(code, note(declaration))
}

private fun note(declaration: Declaration): String {
    val kind = (declaration.modifiers + declaration.kind.label).joinToString(" ")
    val container = declaration.container ?: return kind
    return "$kind of ${container.kind.label} ${container.name}"
}

private fun collapse(text: String): String {
    val single = text.replace(Regex("\\s+"), " ").trim()
    return if (single.length > MAX_SIGNATURE) "${single.substring(0, MAX_SIGNATURE)}…" else single
}

private fun matches(name: String, query: String): Boolean {
    val lower = name.lowercase()
    var position = 0
    for (character in query) {
        position = lower.indexOf(character, position)
        if (position < 0) return false
        position += 1
    }
    return true
}
