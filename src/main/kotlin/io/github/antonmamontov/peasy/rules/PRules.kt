package io.github.antonmamontov.peasy.rules

import io.github.antonmamontov.peasy.navigation.Declaration
import io.github.antonmamontov.peasy.navigation.DeclarationKind
import io.github.antonmamontov.peasy.navigation.FileModel
import io.github.antonmamontov.peasy.navigation.TokenRange

enum class RuleGroup(val label: String) {
    MONITOR("Monitors"),
    MACHINE("Machines"),
    SCENARIO("Scenarios"),
    FUNCTION("Functions"),
}

data class RuleOwner(val kind: DeclarationKind, val name: String) {
    val label: String get() = "${KEYWORDS.getValue(kind)} $name"

    private companion object {
        val KEYWORDS = mapOf(
            DeclarationKind.MACHINE to "machine",
            DeclarationKind.SPEC to "spec",
            DeclarationKind.STATE to "state",
            DeclarationKind.FUNCTION to "fun",
        )
    }
}

data class RulePlace(val container: RuleOwner, val member: RuleOwner?) {
    val label: String get() = listOfNotNull(container, member).joinToString(" › ") { it.label }
}

data class Rule(
    val message: String?,
    val condition: String,
    val group: RuleGroup,
    val place: RulePlace,
    val path: String,
    val offset: Int,
) {
    val text: String get() = message ?: condition
}

fun extractRules(files: List<FileModel>): List<Rule> {
    val scenarios = files.flatMap { it.globals }.mapNotNullTo(HashSet()) { it.test?.main }
    return files.flatMap { RuleExtractor(it, scenarios).rules() }
}

private class RuleExtractor(private val file: FileModel, private val scenarios: Set<String>) {
    private val source = file.source
    private val tokens = source.tokens

    fun rules(): List<Rule> = tokens.indices.filter { tokens[it].text == "assert" }.mapNotNull(::ruleAt)

    private fun ruleAt(index: Int): Rule? {
        val container = file.globals.firstOrNull { it.kind in CONTAINER_KINDS && it.body.holds(index) } ?: return null
        val member = container.members.firstOrNull { it.kind in MEMBER_KINDS && it.body.holds(index) }
        val limit = (member ?: container).body!!.close
        val end = statementEnd(index + 1, limit)
        val comma = lastTopLevelComma(index + 1, end)
        val place = RulePlace(owner(container), member?.let(::owner))
        return Rule(
            message = comma?.let { messageOf(textBetween(it, end)) },
            condition = textBetween(index, comma ?: end),
            group = groupOf(container),
            place = place,
            path = file.path,
            offset = tokens[index].start,
        )
    }

    private fun statementEnd(from: Int, limit: Int): Int {
        var position = from
        while (position < limit && tokens[position].text != ";" && !source.isCloser(position)) {
            position = source.skipGroup(position)
        }
        return minOf(position, limit)
    }

    private fun lastTopLevelComma(from: Int, to: Int): Int? {
        var comma: Int? = null
        var position = from
        while (position < to) {
            if (tokens[position].text == ",") comma = position
            position = source.skipGroup(position)
        }
        return comma
    }

    private fun textBetween(after: Int, before: Int): String =
        withoutComments(source.text.substring(tokens[after].end, tokens[before].start)).trim().replace(WHITESPACE, " ")

    private fun groupOf(container: Declaration): RuleGroup = when (container.kind) {
        DeclarationKind.SPEC -> RuleGroup.MONITOR
        DeclarationKind.MACHINE -> if (container.name in scenarios) RuleGroup.SCENARIO else RuleGroup.MACHINE
        else -> RuleGroup.FUNCTION
    }

    private fun owner(declaration: Declaration): RuleOwner = RuleOwner(declaration.kind, declaration.name)

    private fun TokenRange?.holds(index: Int): Boolean = this != null && open < index && index < close

    private companion object {
        val CONTAINER_KINDS = setOf(DeclarationKind.MACHINE, DeclarationKind.SPEC, DeclarationKind.FUNCTION)
        val MEMBER_KINDS = setOf(DeclarationKind.STATE, DeclarationKind.FUNCTION)
    }
}

private fun messageOf(text: String): String? {
    if (text.isEmpty()) return null
    return unquoted(text)?.trim()?.replace(WHITESPACE, " ") ?: text
}

private fun withoutComments(text: String): String {
    val result = StringBuilder()
    var position = 0
    while (position < text.length) {
        val char = text[position]
        val next = text.getOrNull(position + 1)
        position = when {
            char == '"' -> copyString(text, position, result)
            char == '/' && next == '/' -> skipComment(result, text.indexOf('\n', position).let { if (it < 0) text.length else it })
            char == '/' && next == '*' -> skipComment(result, text.indexOf("*/", position + 2).let { if (it < 0) text.length else it + 2 })
            else -> {
                result.append(char)
                position + 1
            }
        }
    }
    return result.toString()
}

private fun skipComment(result: StringBuilder, end: Int): Int {
    result.append(' ')
    return end
}

private fun copyString(text: String, start: Int, result: StringBuilder): Int {
    var position = start + 1
    while (position < text.length && text[position] != '"' && text[position] != '\n') {
        position += if (text[position] == '\\') 2 else 1
    }
    val end = minOf(position + 1, text.length)
    result.append(text, start, end)
    return end
}

private fun unquoted(text: String): String? {
    if (text.length < 2 || !text.startsWith('"') || !text.endsWith('"')) return null
    val result = StringBuilder()
    var position = 1
    while (position < text.length - 1) {
        val char = text[position]
        if (char == '"') return null
        if (char == '\\' && position + 1 < text.length - 1) {
            result.append(ESCAPES[text[position + 1]] ?: text[position + 1])
            position += 2
            continue
        }
        result.append(char)
        position += 1
    }
    return result.toString()
}

private val ESCAPES = mapOf('n' to '\n', 't' to '\t', 'r' to '\r')
private val WHITESPACE = Regex("\\s+")
