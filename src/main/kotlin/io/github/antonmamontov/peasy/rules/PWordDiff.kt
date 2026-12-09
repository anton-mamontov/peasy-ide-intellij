package io.github.antonmamontov.peasy.rules

enum class WordChange { SAME, REMOVED, ADDED }

data class WordSegment(val change: WordChange, val text: String)

fun wordDiff(before: String, after: String): List<WordSegment> {
    val old = wordTokens(before)
    val new = wordTokens(after)
    val table = lcsTable(old.map { it.trim() }, new.map { it.trim() })
    val segments = mutableListOf<WordSegment>()
    val removed = StringBuilder()
    val added = StringBuilder()
    fun closeHunk() {
        if (removed.isNotEmpty()) segments.add(WordSegment(WordChange.REMOVED, removed.toString()))
        if (added.isNotEmpty()) segments.add(WordSegment(WordChange.ADDED, added.toString()))
        removed.clear()
        added.clear()
    }
    var i = 0
    var j = 0
    while (i < old.size || j < new.size) {
        when {
            i < old.size && j < new.size && old[i].trim() == new[j].trim() -> {
                closeHunk()
                segments.appendSame(new[j])
                i += 1
                j += 1
            }
            j < new.size && (i == old.size || table[i][j + 1] >= table[i + 1][j]) -> {
                added.append(new[j])
                j += 1
            }
            else -> {
                removed.append(old[i])
                i += 1
            }
        }
    }
    closeHunk()
    return segments
}

fun rewordingOf(segments: List<WordSegment>): String {
    val hunks = mutableListOf<String>()
    var removed = ""
    var added = ""
    fun closeHunk() {
        when {
            removed.isNotEmpty() && added.isNotEmpty() -> hunks.add("$removed → $added")
            removed.isNotEmpty() -> hunks.add("− $removed")
            added.isNotEmpty() -> hunks.add("+ $added")
        }
        removed = ""
        added = ""
    }
    for (segment in segments) {
        val words = segment.text.trim().replace(WHITESPACE, " ")
        when (segment.change) {
            WordChange.SAME -> closeHunk()
            WordChange.REMOVED -> removed = listOf(removed, words).filter { it.isNotEmpty() }.joinToString(" ")
            WordChange.ADDED -> added = listOf(added, words).filter { it.isNotEmpty() }.joinToString(" ")
        }
    }
    closeHunk()
    return hunks.joinToString(", ")
}

internal fun sequenceSimilarity(first: List<String>, second: List<String>): Double {
    if (first.isEmpty() && second.isEmpty()) return 1.0
    return 2.0 * lcsTable(first, second)[0][0] / (first.size + second.size)
}

private fun lcsTable(first: List<String>, second: List<String>): Array<IntArray> {
    val table = Array(first.size + 1) { IntArray(second.size + 1) }
    for (i in first.indices.reversed()) {
        for (j in second.indices.reversed()) {
            table[i][j] = if (first[i] == second[j]) table[i + 1][j + 1] + 1 else maxOf(table[i + 1][j], table[i][j + 1])
        }
    }
    return table
}

private fun wordTokens(text: String): List<String> = WORD_TOKEN.findAll(text).map { it.value }.toList()

private fun MutableList<WordSegment>.appendSame(text: String) {
    val last = lastOrNull()
    if (last != null && last.change == WordChange.SAME) set(lastIndex, WordSegment(WordChange.SAME, last.text + text)) else add(WordSegment(WordChange.SAME, text))
}

private val WORD_TOKEN = Regex("""\s*(?:[\p{L}\p{N}_]+|\S)""")
private val WHITESPACE = Regex("\\s+")
