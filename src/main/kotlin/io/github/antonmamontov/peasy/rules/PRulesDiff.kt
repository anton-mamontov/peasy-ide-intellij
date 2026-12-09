package io.github.antonmamontov.peasy.rules

import io.github.antonmamontov.peasy.navigation.tokenize

enum class RuleChangeKind { REWORDED, RECHECKED, MOVED }

data class ChangedRule(val before: Rule, val after: Rule) {
    val kinds: Set<RuleChangeKind> = buildSet {
        if (before.message != after.message) add(RuleChangeKind.REWORDED)
        if (before.condition != after.condition) add(RuleChangeKind.RECHECKED)
        if (before.place != after.place) add(RuleChangeKind.MOVED)
    }

    val wording: List<WordSegment> by lazy {
        if (before.message != null && after.message != null) wordDiff(before.text, after.text)
        else listOf(WordSegment(WordChange.SAME, after.text))
    }

    val rewording: String? get() = when {
        RuleChangeKind.REWORDED !in kinds -> null
        before.message == null -> MESSAGE_ADDED
        after.message == null -> MESSAGE_REMOVED
        else -> rewordingOf(wording).ifEmpty { null }
    }

    companion object {
        const val MESSAGE_ADDED = "message added"
        const val MESSAGE_REMOVED = "message removed"
    }
}

data class RewordingGroup(val rewording: String, val rules: List<ChangedRule>)

class RulesDiff(
    val added: List<Rule>,
    val removed: List<Rule>,
    val changed: List<ChangedRule>,
    val unchanged: List<Rule>,
) {
    val rewordings: List<RewordingGroup> by lazy {
        changed.mapNotNull { change -> change.rewording?.let { it to change } }
            .groupBy { (rewording, _) -> rewording.lowercase() }
            .values
            .map { entries -> RewordingGroup(entries.first().first, entries.map { it.second }) }
            .sortedWith(compareByDescending<RewordingGroup> { it.rules.size }.thenBy { it.rewording })
    }
}

fun diffRules(base: List<Rule>, current: List<Rule>): RulesDiff {
    val pairing = RulePairing(base, current)
    pairing.pairEqual()
    pairing.pairBest(0.0) { before, after -> before.text == after.text && before.condition == after.condition }
    pairing.pairBest(0.0) { before, after -> before.text == after.text }
    pairing.pairBest(PAIRING_THRESHOLD) { _, _ -> true }
    return pairing.result()
}

private const val MESSAGE_WEIGHT = 0.55
private const val CONDITION_WEIGHT = 0.35
private const val PLACE_WEIGHT = 0.10
private const val PAIRING_THRESHOLD = 0.5

private class RulePairing(private val base: List<Rule>, private val current: List<Rule>) {
    private val baseFree = base.indices.toCollection(LinkedHashSet())
    private val currentFree = current.indices.toCollection(LinkedHashSet())
    private val baseFeatures by lazy { base.map(::RuleFeatures) }
    private val currentFeatures by lazy { current.map(::RuleFeatures) }
    private val unchanged = mutableListOf<Rule>()
    private val changed = mutableListOf<ChangedRule>()

    fun pairEqual() {
        val waiting = currentFree.groupByTo(HashMap()) { keyOf(current[it]) }.mapValues { ArrayDeque(it.value) }
        for (before in baseFree.toList()) {
            val after = waiting[keyOf(base[before])]?.removeFirstOrNull() ?: continue
            pair(before, after)
        }
    }

    fun pairBest(minimum: Double, eligible: (Rule, Rule) -> Boolean) {
        val candidates = mutableListOf<Candidate>()
        for (before in baseFree) {
            for (after in currentFree) {
                if (!eligible(base[before], current[after])) continue
                val score = similarity(baseFeatures[before], currentFeatures[after])
                if (score >= minimum) candidates.add(Candidate(score, before, after))
            }
        }
        candidates.sortWith(compareByDescending<Candidate> { it.score }.thenBy { it.before }.thenBy { it.after })
        for (candidate in candidates) {
            if (candidate.before in baseFree && candidate.after in currentFree) pair(candidate.before, candidate.after)
        }
    }

    fun result(): RulesDiff = RulesDiff(
        added = currentFree.map { current[it] },
        removed = baseFree.map { base[it] },
        changed = changed.sortedWith(compareBy<ChangedRule> { it.after.path }.thenBy { it.after.offset }),
        unchanged = unchanged.toList(),
    )

    private fun pair(before: Int, after: Int) {
        baseFree.remove(before)
        currentFree.remove(after)
        if (keyOf(base[before]) == keyOf(current[after])) unchanged.add(current[after])
        else changed.add(ChangedRule(base[before], current[after]))
    }

    private fun keyOf(rule: Rule): Triple<String, String, RulePlace> = Triple(rule.text, rule.condition, rule.place)

    private class Candidate(val score: Double, val before: Int, val after: Int)
}

private class RuleFeatures(rule: Rule) {
    val words: List<String> = WORD.findAll(rule.text.lowercase()).map { it.value }.toList()
    val condition: List<String> = tokenize(rule.condition).map { it.text }
    val place: RulePlace = rule.place
}

private fun similarity(first: RuleFeatures, second: RuleFeatures): Double =
    MESSAGE_WEIGHT * sequenceSimilarity(first.words, second.words) +
        CONDITION_WEIGHT * sequenceSimilarity(first.condition, second.condition) +
        PLACE_WEIGHT * placeSimilarity(first.place, second.place)

private fun placeSimilarity(first: RulePlace, second: RulePlace): Double = when {
    first == second -> 1.0
    first.container == second.container -> 0.5
    else -> 0.0
}

private val WORD = Regex("""[\p{L}\p{N}_]+""")
