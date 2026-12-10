package io.github.antonmamontov.peasy.scenarios

import io.github.antonmamontov.peasy.navigation.Declaration
import io.github.antonmamontov.peasy.navigation.DeclarationKind
import io.github.antonmamontov.peasy.navigation.FileModel
import io.github.antonmamontov.peasy.navigation.TestBinding
import io.github.antonmamontov.peasy.navigation.TestValue
import io.github.antonmamontov.peasy.navigation.TokenKind
import io.github.antonmamontov.peasy.navigation.evaluateCondition
import io.github.antonmamontov.peasy.rules.Rule
import io.github.antonmamontov.peasy.rules.extractRules

enum class ScenarioLineKind { SETUP, SEND, EXPECT, STEP, CHECK, BRANCH, CODE, WHEN, THEN }

data class ScenarioLine(
    val kind: ScenarioLineKind,
    val text: String,
    val path: String,
    val offset: Int,
    val children: List<ScenarioLine> = emptyList(),
)

data class Scenario(
    val name: String,
    val path: String,
    val offset: Int,
    val given: List<ScenarioLine>,
    val stages: List<ScenarioLine>,
    val specs: List<String>,
)

fun extractScenarios(files: List<FileModel>): List<Scenario> {
    val globals = files.flatMap { it.globals }
    val machines = globals.filter { it.kind == DeclarationKind.MACHINE }.associateBy { it.name }
    val functions = globals.filter { it.kind == DeclarationKind.FUNCTION }.associateBy { it.name }
    val rules = extractRules(files).associateBy { it.path to it.offset }
    return globals.filter { it.kind == DeclarationKind.TEST && it.test?.main != null }
        .mapNotNull { test -> machines[test.test?.main]?.let { ScenarioReader(test, it, functions, rules).read() } }
        .sortedBy { it.name }
}

private fun isSetup(line: ScenarioLine): Boolean =
    line.kind == ScenarioLineKind.SETUP ||
        (line.kind == ScenarioLineKind.BRANCH && line.children.isNotEmpty() && line.children.all(::isSetup))

private fun stageOf(line: ScenarioLine): ScenarioLineKind? = when (line.kind) {
    ScenarioLineKind.CHECK, ScenarioLineKind.EXPECT -> ScenarioLineKind.THEN
    ScenarioLineKind.BRANCH -> line.children.map(::stageOf).distinct().singleOrNull()
    else -> ScenarioLineKind.WHEN
}

private fun stages(lines: List<ScenarioLine>): List<ScenarioLine> {
    val stages = mutableListOf<ScenarioLine>()
    paired(lines).forEach { group ->
        val stage = group.map(::stageOf).distinct().singleOrNull()
        val last = stages.lastOrNull()
        val first = group.first()
        when {
            stage == null -> group.forEach { stages.add(it.copy(children = stages(it.children))) }
            last?.kind == stage -> stages[stages.lastIndex] = last.copy(children = last.children + group)
            else -> stages.add(ScenarioLine(stage, STAGE_WORDS.getValue(stage), first.path, first.offset, group))
        }
    }
    return stages
}

private fun paired(lines: List<ScenarioLine>): List<List<ScenarioLine>> {
    val groups = mutableListOf<List<ScenarioLine>>()
    lines.forEach { line ->
        val isOtherwise = line.kind == ScenarioLineKind.BRANCH && line.text == OTHERWISE
        if (isOtherwise && groups.isNotEmpty()) groups[groups.lastIndex] = groups.last() + line
        else groups.add(listOf(line))
    }
    return groups
}

private const val OTHERWISE = "otherwise"

private val STAGE_WORDS = mapOf(ScenarioLineKind.WHEN to "When", ScenarioLineKind.THEN to "Then")

private class ScenarioReader(
    private val test: Declaration,
    private val machine: Declaration,
    private val functions: Map<String, Declaration>,
    private val rules: Map<Pair<String, Int>, Rule>,
) {
    private val tokens = ScenarioTokens(machine.file.path, machine.file.source)

    fun read(): Scenario {
        val body = entryBody()
        val groups = paired(body?.let { walker(it).walk(it.first, it.last + 1) }.orEmpty())
        val given = groups.takeWhile { group -> group.all(::isSetup) }
        val stages = stages(groups.drop(given.size).flatten())
        return Scenario(test.name, test.file.path, test.start, given.flatten(), stages, specs())
    }

    private fun walker(body: IntRange): ScenarioWalker =
        ScenarioWalker(tokens, rules, expressions(body), casesOf(test.test?.bindings.orEmpty()), ::startsMachines)

    private fun startsMachines(name: String): Boolean {
        val declaration = function(name) ?: return false
        val body = declaration.body ?: return false
        return (body.open + 1 until body.close).any { declaration.file.source.tokens[it].text == "new" }
    }

    private fun entryBody(): IntRange? {
        val state = machine.members.firstOrNull { it.kind == DeclarationKind.STATE && "start" in it.modifiers }
        val body = state?.body ?: return null
        var position = body.open + 1
        while (position < body.close) {
            if (tokens.text(position) == "entry") return handlerBody(position + 1)
            position = tokens.skipGroup(position)
        }
        return null
    }

    private fun handlerBody(position: Int): IntRange? {
        val start = if (tokens.text(position) == "(") tokens.skipGroup(position) else position
        if (tokens.text(start) == "{") return tokens.closerOf(start)?.let { start + 1 until it }
        val body = function(tokens.text(start))?.takeIf { it.file === machine.file }?.body ?: return null
        return body.open + 1 until body.close
    }

    private fun function(name: String): Declaration? =
        machine.members.firstOrNull { it.kind == DeclarationKind.FUNCTION && it.name == name } ?: functions[name]

    private fun parameters(name: String): List<String>? =
        function(name)?.members?.filter { it.kind == DeclarationKind.PARAMETER }?.map { it.name }

    private fun expressions(body: IntRange): ScenarioExpressions =
        ScenarioExpressions(tokens, setOfNotNull("this", contextOf(body)), ::parameters)

    private fun contextOf(body: IntRange): String? {
        val firsts = body.filter { isCall(it) }.mapNotNull { call ->
            val argument = call + 2
            argument.takeIf { tokens.kind(it) == TokenKind.IDENTIFIER && tokens.text(it + 1) in setOf(",", ")") }
                ?.let(tokens::text)
        }
        val (name, count) = firsts.groupingBy { it }.eachCount().maxByOrNull { it.value } ?: return null
        return name.takeIf { count >= 2 && count * 2 >= firsts.size }
    }

    private fun isCall(index: Int): Boolean =
        tokens.kind(index) == TokenKind.IDENTIFIER && tokens.text(index + 1) == "(" && tokens.text(index) !in CONTROL_WORDS

    private fun specs(): List<String> {
        val file = test.file
        val tokens = file.source.tokens
        var position = test.token
        while (position < tokens.size && tokens[position].start < test.end && tokens[position].text != "assert") {
            position = file.source.skipGroup(position)
        }
        val names = mutableListOf<String>()
        position += 1
        while (position < tokens.size && tokens[position].start < test.end && tokens[position].text != "in") {
            if (tokens[position].kind == TokenKind.IDENTIFIER) names.add(tokens[position].text)
            position += 1
        }
        return names
    }

    private fun casesOf(bindings: List<TestBinding>): List<Map<String, TestValue>> {
        val cases = bindings.fold(listOf(emptyMap<String, TestValue>())) { cases, binding ->
            cases.flatMap { case -> binding.values.map { case + (binding.name to it) } }
        }
        return cases.filter { it.isNotEmpty() }.takeIf { it.size <= MAX_CASES }.orEmpty()
    }

    private companion object {
        const val MAX_CASES = 64
        val CONTROL_WORDS = setOf("if", "while", "foreach", "assert", "print", "format", "sizeof", "keys", "values", "default")
    }
}

private class ScenarioWalker(
    private val tokens: ScenarioTokens,
    private val rules: Map<Pair<String, Int>, Rule>,
    private val expressions: ScenarioExpressions,
    private var cases: List<Map<String, TestValue>>,
    private val startsMachines: (String) -> Boolean,
) {
    private var stepped = false
    private val built = mutableSetOf<String>()

    private fun walkFor(reaching: List<Map<String, TestValue>>, from: Int, to: Int): List<ScenarioLine> {
        val outer = cases
        cases = reaching
        return walk(from, to).also { cases = outer }
    }

    fun walk(from: Int, to: Int): List<ScenarioLine> {
        val lines = mutableListOf<ScenarioLine>()
        var position = from
        while (position < to) {
            val end = endOf(position, to)
            read(position, end, lines)
            position = maxOf(end, position + 1)
        }
        return lines
    }

    private fun endOf(position: Int, to: Int): Int = when (tokens.text(position)) {
        "{" -> (tokens.closerOf(position) ?: to) + 1
        "if" -> {
            val then = endOf(afterHeader(position, to), to)
            if (tokens.text(then) == "else") endOf(then + 1, to) else then
        }
        "while", "foreach" -> endOf(afterHeader(position, to), to)
        "receive" -> if (tokens.text(position + 1) == "{") (tokens.closerOf(position + 1) ?: to) + 1 else simpleEnd(position, to)
        else -> simpleEnd(position, to)
    }.coerceAtMost(to)

    private fun afterHeader(position: Int, to: Int): Int =
        tokens.closerOf(position + 1)?.takeIf { tokens.text(position + 1) == "(" }?.plus(1) ?: to

    private fun simpleEnd(position: Int, to: Int): Int = tokens.statementEnd(position, to) + 1

    private fun read(position: Int, end: Int, lines: MutableList<ScenarioLine>) {
        when (tokens.text(position)) {
            "{" -> lines.addAll(walk(position + 1, end - 1))
            "if" -> conditional(position, end, lines)
            "while" -> lines.add(branch("while ${condition(position)}", position, walk(afterHeader(position, end), end)))
            "foreach" -> lines.add(branch("for each ${header(position)}", position, walk(afterHeader(position, end), end)))
            "receive" -> if (tokens.text(position + 1) == "{") receive(position, end, lines) else simple(position, end, lines)
            else -> simple(position, end, lines)
        }
    }

    private fun header(position: Int): String {
        val close = tokens.closerOf(position + 1) ?: return ""
        return tokens.raw(position + 2, close)
    }

    private fun condition(position: Int): String {
        val close = tokens.closerOf(position + 1) ?: return ""
        return expressions.condition(position + 2, close)
    }

    private fun conditional(position: Int, end: Int, lines: MutableList<ScenarioLine>) {
        val thenStart = afterHeader(position, end)
        val thenEnd = endOf(thenStart, end)
        val elseStart = if (tokens.text(thenEnd) == "else") thenEnd + 1 else null
        val close = thenStart - 1
        val outcome = cases.associateWith { evaluateCondition(tokens.tokens, position + 2, close, it) }
        val outcomes = outcome.values.toSet()
        val condition = condition(position)
        val failure = if (elseStart == null) loneFailure(thenStart, thenEnd) else null
        when {
            outcomes == setOf(true) -> lines.addAll(walk(thenStart, thenEnd))
            outcomes == setOf(false) -> elseStart?.let { lines.addAll(walk(it, end)) }
            outcomes.isNotEmpty() && null !in outcomes -> {
                val taking = cases.filter { outcome[it] == true }
                lines.add(branch("if $condition", position, walkFor(taking, thenStart, thenEnd)))
                elseStart?.let { lines.add(branch(OTHERWISE, thenEnd, walkFor(cases - taking.toSet(), it, end))) }
            }
            failure != null -> lines.add(never(failure, condition))
            else -> {
                lines.add(branch("if $condition", position, walk(thenStart, thenEnd)))
                elseStart?.let { lines.add(branch(OTHERWISE, thenEnd, walk(it, end))) }
            }
        }
    }

    private fun loneFailure(from: Int, to: Int): Int? {
        val (start, stop) = if (tokens.text(from) == "{") from + 1 to to - 1 else from to to
        val fails = tokens.text(start) == "assert" && tokens.text(start + 1) == "false" && tokens.text(start + 2) in setOf(";", ",")
        return start.takeIf { fails && tokens.statementEnd(start, stop) + 1 == stop }
    }

    private fun never(assert: Int, condition: String): ScenarioLine {
        stepped = true
        val message = rules[tokens.path to tokens.offset(assert)]?.message
        return line(ScenarioLineKind.CHECK, message ?: "never: $condition", assert)
    }

    private fun receive(position: Int, end: Int, lines: MutableList<ScenarioLine>) {
        stepped = true
        val close = end - 1
        val cases = mutableListOf<ScenarioLine>()
        var case = position + 2
        while (case < close) {
            val colon = (case until close).firstOrNull { tokens.text(it) == ":" }
            if (tokens.text(case) != "case" || colon == null) {
                lines.add(code(position, end))
                return
            }
            val events = (case + 1 until colon).map(tokens::text).filter { it != "," }.map(::eventWords)
            val body = if (tokens.text(colon + 1) == "(") tokens.skipGroup(colon + 1) else colon + 1
            val block = tokens.text(body) == "{"
            val bodyEnd = if (block) tokens.skipGroup(body) else tokens.statementEnd(body, close) + 1
            val children = if (block) walk(body + 1, bodyEnd - 1) else emptyList()
            val text = "expect ${events.joinToString(" or ")}"
            cases.add(ScenarioLine(ScenarioLineKind.EXPECT, text, tokens.path, tokens.offset(case), children))
            case = bodyEnd
        }
        lines.addAll(cases)
    }

    private fun simple(position: Int, end: Int, lines: MutableList<ScenarioLine>) {
        val semicolon = tokens.statementEnd(position, end)
        val word = tokens.text(position)
        when {
            position >= semicolon || word in SILENT || (word == "raise" && tokens.text(position + 1) == "halt") -> Unit
            word == "assert" -> lines.add(check(position, semicolon))
            word == "send" -> lines.add(send(position, semicolon))
            else -> assignmentOrCall(position, semicolon)?.let(lines::add)
        }
    }

    private fun check(position: Int, semicolon: Int): ScenarioLine {
        stepped = true
        val message = rules[tokens.path to tokens.offset(position)]?.message
        val condition = tokens.parts(position + 1, semicolon).firstOrNull()
        val text = message ?: condition?.let { expressions.condition(it.first, it.last + 1) } ?: tokens.raw(position + 1, semicolon)
        return line(ScenarioLineKind.CHECK, text, position)
    }

    private fun send(position: Int, semicolon: Int): ScenarioLine {
        stepped = true
        val parts = tokens.parts(position + 1, semicolon)
        if (parts.size < 2) return code(position, semicolon)
        val target = expressions.render(parts[0].first, parts[0].last + 1)
        val event = eventWords(tokens.raw(parts[1].first, parts[1].last + 1))
        val payload = parts.getOrNull(2)?.takeUnless(expressions::isHidden)
            ?.let { expressions.render(it.first, it.last + 1) }?.takeIf { it.isNotEmpty() }
        val text = if (payload == null) "send $event to $target" else "send $event to $target: $payload"
        return line(ScenarioLineKind.SEND, text, position)
    }

    private fun assignmentOrCall(position: Int, semicolon: Int): ScenarioLine? {
        val equals = assignmentAt(position, semicolon)
        if (equals == null) {
            if (expressions.calledName(position, semicolon) == null) return code(position, semicolon)
            stepped = true
            return line(ScenarioLineKind.STEP, expressions.render(position, semicolon), position)
        }
        val operator = tokens.text(equals - 1).takeIf { it == "+" || it == "-" }
        val target = if (operator == null) equals else equals - 1
        val called = expressions.calledName(equals + 1, semicolon)
        val replaces = target == position + 1 && operator == null
        if (!stepped && replaces && startsFromGiven(position, equals + 1, semicolon)) return null
        if (!stepped) built.add(tokens.text(position))
        if (expressions.isDefault(equals + 1, semicolon) || called?.let(::isRead) == true) return null
        if (called != null && replaces) {
            val kind = if (stepped) ScenarioLineKind.STEP else ScenarioLineKind.SETUP
            return line(kind, expressions.render(equals + 1, semicolon), position)
        }
        val value = if (called != null) expressions.renderInline(equals + 1, semicolon) else expressions.condition(equals + 1, semicolon)
        val change = when (operator) {
            "+" -> "add $value"
            "-" -> "remove $value"
            else -> value
        }
        return line(ScenarioLineKind.SETUP, "${expressions.render(position, target)}: $change", position)
    }

    private fun startsFromGiven(variable: Int, call: Int, semicolon: Int): Boolean {
        val name = expressions.calledName(call, semicolon) ?: return false
        val isNew = tokens.text(call) == "new"
        if (!isNew && !startsMachines(name)) return false
        val open = if (isNew) call + 2 else call + 1
        val arguments = tokens.parts(open + 1, semicolon - 1)
            .filterNot { it.first == it.last && tokens.text(it.first) == "this" }
        return arguments.isNotEmpty() && arguments.all { argument ->
            val word = tokens.text(argument.first)
            argument.first == argument.last && word in built && word != tokens.text(variable)
        }
    }

    private fun isRead(name: String): Boolean = name == "read" || (name.startsWith("read") && name[4].isUpperCase())

    private fun assignmentAt(position: Int, semicolon: Int): Int? {
        var index = position
        while (index < semicolon) {
            val isAssignment = tokens.text(index) == "=" && tokens.text(index + 1) != "=" &&
                tokens.text(index - 1) !in COMPARISON_STARTS
            if (isAssignment) return index
            index = tokens.skipGroup(index)
        }
        return null
    }

    private fun branch(text: String, position: Int, children: List<ScenarioLine>): ScenarioLine =
        ScenarioLine(ScenarioLineKind.BRANCH, text, tokens.path, tokens.offset(position), children)

    private fun code(position: Int, end: Int): ScenarioLine = line(ScenarioLineKind.CODE, tokens.raw(position, end), position)

    private fun line(kind: ScenarioLineKind, text: String, position: Int): ScenarioLine =
        ScenarioLine(kind, text, tokens.path, tokens.offset(position))

    private companion object {
        val SILENT = setOf("var", "announce", "print")
        val COMPARISON_STARTS = setOf("=", "!", "<", ">")
    }
}
