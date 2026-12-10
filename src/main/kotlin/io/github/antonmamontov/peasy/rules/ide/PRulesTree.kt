package io.github.antonmamontov.peasy.rules.ide

import io.github.antonmamontov.peasy.rules.ChangedRule
import io.github.antonmamontov.peasy.rules.Rule
import io.github.antonmamontov.peasy.rules.RuleChangeKind
import io.github.antonmamontov.peasy.rules.RuleGroup
import io.github.antonmamontov.peasy.rules.RulesDiff
import io.github.antonmamontov.peasy.rules.WordChange
import io.github.antonmamontov.peasy.scenarios.Scenario
import io.github.antonmamontov.peasy.scenarios.ScenarioLine

enum class RuleTextStyle { PLAIN, ADDED, REMOVED }

data class RuleText(val text: String, val style: RuleTextStyle)

data class SourceTarget(val path: String, val offset: Int)

class RuleTreeNode(
    val texts: List<RuleText>,
    val location: String,
    val target: SourceTarget?,
    val children: List<RuleTreeNode> = emptyList(),
)

object PRulesTree {
    fun baseline(rules: List<Rule>): List<RuleTreeNode> =
        RuleGroup.entries.mapNotNull { group ->
            val grouped = rules.filter { it.group == group }
            if (grouped.isEmpty()) return@mapNotNull null
            val containers = grouped.groupBy { it.place.container }.entries.sortedBy { it.key.name }
            heading(group.label, grouped.size, containers.map { (container, owned) -> heading(container.label, owned.size, owned.map(::ruleNode)) })
        }

    fun diff(diff: RulesDiff): List<RuleTreeNode> {
        val reworded = diff.changed.filter { it.rewording != null }
        val others = diff.changed.filter { it.rewording == null }
        return listOfNotNull(
            section("Reworded", reworded.size, rewordingNodes(diff)),
            section("Check changed", others.count(::isRechecked), others.filter(::isRechecked).map(::changedNode)),
            section("Moved", others.count { !isRechecked(it) }, others.filterNot(::isRechecked).map(::changedNode)),
            section("Added", diff.added.size, diff.added.map { node(it, RuleTextStyle.ADDED, it) }),
            section("Removed", diff.removed.size, diff.removed.map { node(it, RuleTextStyle.REMOVED, null) }),
        )
    }

    fun scenarios(scenarios: List<Scenario>): List<RuleTreeNode> = scenarios.map(::scenarioNode)

    fun summary(ref: String, revision: String, diff: RulesDiff): String =
        "Against $ref at ${revision.take(SHORT_REVISION)}: ${diff.changed.size} changed, ${diff.added.size} added, " +
            "${diff.removed.size} removed, ${diff.unchanged.size} unchanged"

    private fun rewordingNodes(diff: RulesDiff): List<RuleTreeNode> =
        diff.rewordings.map { group ->
            if (group.rules.size == 1) changedNode(group.rules.single())
            else heading(group.rewording, group.rules.size, group.rules.map(::changedNode))
        }

    private fun changedNode(change: ChangedRule): RuleTreeNode {
        val texts = change.wording.map { RuleText(it.text, STYLES.getValue(it.change)) }
        val place = if (RuleChangeKind.MOVED in change.kinds) "${change.before.place.label} → ${change.after.place.label}"
        else change.after.place.label
        val checked = if (RuleChangeKind.RECHECKED in change.kinds && change.rewording != null) " · check changed" else ""
        return RuleTreeNode(texts, place + checked, change.after.source())
    }

    private fun isRechecked(change: ChangedRule): Boolean = RuleChangeKind.RECHECKED in change.kinds

    private fun ruleNode(rule: Rule): RuleTreeNode =
        RuleTreeNode(listOf(RuleText(rule.text, RuleTextStyle.PLAIN)), rule.place.member?.label.orEmpty(), rule.source())

    private fun node(rule: Rule, style: RuleTextStyle, target: Rule?): RuleTreeNode =
        RuleTreeNode(listOf(RuleText(rule.text, style)), rule.place.label, target?.source())

    private fun Rule.source(): SourceTarget = SourceTarget(path, offset)

    private fun scenarioNode(scenario: Scenario): RuleTreeNode {
        val children = buildList {
            if (scenario.given.isNotEmpty()) add(plain("Given", null, scenario.given.map(::lineNode)))
            addAll(scenario.stages.map(::lineNode))
            if (scenario.specs.isNotEmpty()) add(plain("Specs: ${scenario.specs.joinToString(", ")}", null))
        }
        return plain(scenario.name, SourceTarget(scenario.path, scenario.offset), children)
    }

    private fun lineNode(line: ScenarioLine): RuleTreeNode =
        plain(line.text, SourceTarget(line.path, line.offset), line.children.map(::lineNode))

    private fun plain(text: String, target: SourceTarget?, children: List<RuleTreeNode> = emptyList()): RuleTreeNode =
        RuleTreeNode(listOf(RuleText(text, RuleTextStyle.PLAIN)), "", target, children)

    private fun section(title: String, count: Int, children: List<RuleTreeNode>): RuleTreeNode? =
        if (children.isEmpty()) null else heading(title, count, children)

    private fun heading(title: String, count: Int, children: List<RuleTreeNode>): RuleTreeNode =
        RuleTreeNode(listOf(RuleText(title, RuleTextStyle.PLAIN)), if (count == 1) "1 rule" else "$count rules", null, children)

    private val STYLES = mapOf(
        WordChange.SAME to RuleTextStyle.PLAIN,
        WordChange.ADDED to RuleTextStyle.ADDED,
        WordChange.REMOVED to RuleTextStyle.REMOVED,
    )

    private const val SHORT_REVISION = 7
}
