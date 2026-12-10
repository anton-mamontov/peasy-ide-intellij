package io.github.antonmamontov.peasy.rules.ide

import io.github.antonmamontov.peasy.navigation.parseFile
import io.github.antonmamontov.peasy.rules.Rule
import io.github.antonmamontov.peasy.rules.diffRules
import io.github.antonmamontov.peasy.rules.extractRules
import io.github.antonmamontov.peasy.scenarios.extractScenarios
import org.junit.Assert.assertEquals
import org.junit.Test

class PRulesTreeTest {
    @Test
    fun `groups the baseline by kind and owner`() {
        val rules = rules(
            """
            |spec Parcels observes eShip {
            |  start state Watching { on eShip do (id: int) { assert id > 0, "A parcel needs an id."; } }
            |}
            |machine Packer {
            |  fun pack(id: int) { assert id > 0, "An order needs an id."; assert id < 9, "Orders stay small."; }
            |}
            |fun stamp(id: int) { assert id != 3; }
            """.trimMargin(),
        )

        assertEquals(
            """
            |Monitors [1 rule]
            |  spec Parcels [1 rule]
            |    A parcel needs an id. [state Watching]
            |Machines [2 rules]
            |  machine Packer [2 rules]
            |    An order needs an id. [fun pack]
            |    Orders stay small. [fun pack]
            |Functions [1 rule]
            |  fun stamp [1 rule]
            |    id != 3
            |""".trimMargin(),
            outline(PRulesTree.baseline(rules)),
        )
    }

    @Test
    fun `sorts a diff into reworded, checked, moved, added and removed rules`() {
        val base = rules(
            """
            |machine Packer {
            |  fun stampOrders(id: int) {
            |    assert id in orders, "An order must belong to one Shipment.";
            |    assert id in refunds, "A refund must belong to one Shipment.";
            |    assert id > 0, "Packing must return this order.";
            |    assert id < 9, "Orders stay small.";
            |    assert id != 5, "Five is never an order.";
            |  }
            |  fun close(id: int) { assert id != 0, "A closed order keeps its id."; }
            |}
            """.trimMargin(),
        )
        val current = rules(
            """
            |machine Packer {
            |  fun stampParcels(id: int) {
            |    assert id in orders, "An order must belong to one Parcel.";
            |    assert id in refunds, "A refund must belong to one Parcel.";
            |    assert id > 0, "Packing must return this parcel.";
            |    assert id <= 8, "Orders stay small.";
            |    assert ledger[id] >= total, "Refunds wait for the ledger.";
            |  }
            |}
            |machine Shipper { fun close(id: int) { assert id != 0, "A closed order keeps its id."; } }
            """.trimMargin(),
        )
        val diff = diffRules(base, current)

        assertEquals(
            """
            |Reworded [3 rules]
            |  Shipment → Parcel [2 rules]
            |    An order must belong to one {-Shipment-} {+Parcel+}. [machine Packer › fun stampOrders → machine Packer › fun stampParcels]
            |    A refund must belong to one {-Shipment-} {+Parcel+}. [machine Packer › fun stampOrders → machine Packer › fun stampParcels]
            |  Packing must return this {-order-} {+parcel+}. [machine Packer › fun stampOrders → machine Packer › fun stampParcels]
            |Check changed [1 rule]
            |  Orders stay small. [machine Packer › fun stampOrders → machine Packer › fun stampParcels]
            |Moved [1 rule]
            |  A closed order keeps its id. [machine Packer › fun close → machine Shipper › fun close]
            |Added [1 rule]
            |  {+Refunds wait for the ledger.+} [machine Packer › fun stampParcels]
            |Removed [1 rule]
            |  {-Five is never an order.-} [machine Packer › fun stampOrders]
            |""".trimMargin(),
            outline(PRulesTree.diff(diff)),
        )
        assertEquals("Against origin/main at 0123456: 5 changed, 1 added, 1 removed, 0 unchanged", PRulesTree.summary("origin/main", "0123456789", diff))
    }

    @Test
    fun `shows each scenario as Given, When and Then, and the specs that watch it`() {
        val text = """
            |event ePack: int;
            |fun startPacker(count: int): machine { return new Packer(); }
            |machine Packer { start state Ready { } }
            |param fragile: bool;
            |machine PackScenario {
            |  start state Run {
            |    entry {
            |      var packer: machine;
            |      packer = startPacker(2);
            |      send packer, ePack, 1;
            |      if (fragile) { assert true, "A fragile parcel is wrapped."; }
            |      assert 1 > 0, "The parcel is packed.";
            |    }
            |  }
            |}
            |spec Parcels observes ePack { start state Watching { } }
            |test param (fragile in [true, false]) Pack [main = PackScenario]: assert Parcels in { PackScenario, Packer };
            |""".trimMargin()

        val nodes = PRulesTree.scenarios(extractScenarios(listOf(parseFile("/project/Pack.p", text))))

        assertEquals(
            """
            |Pack
            |  Given
            |    start packer: count 2
            |  When
            |    send Pack to packer: 1
            |  Then
            |    if fragile
            |      A fragile parcel is wrapped.
            |    The parcel is packed.
            |  Specs: Parcels
            |""".trimMargin(),
            outline(nodes),
        )
        assertEquals(SourceTarget("/project/Pack.p", text.indexOf("test param")), nodes.single().target)
    }

    private fun rules(text: String): List<Rule> = extractRules(listOf(parseFile("/project/A.p", text)))

    private fun outline(nodes: List<RuleTreeNode>): String = buildString {
        fun append(node: RuleTreeNode, depth: Int) {
            val text = node.texts.joinToString("") {
                val lead = it.text.takeWhile(Char::isWhitespace)
                when (it.style) {
                    RuleTextStyle.PLAIN -> it.text
                    RuleTextStyle.ADDED -> "$lead{+${it.text.trim()}+}"
                    RuleTextStyle.REMOVED -> "$lead{-${it.text.trim()}-}"
                }
            }
            val location = if (node.location.isEmpty()) "" else " [${node.location}]"
            appendLine("${"  ".repeat(depth)}$text$location")
            node.children.forEach { append(it, depth + 1) }
        }
        nodes.forEach { append(it, 0) }
    }
}
