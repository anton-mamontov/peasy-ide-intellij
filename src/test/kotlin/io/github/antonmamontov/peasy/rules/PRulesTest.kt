package io.github.antonmamontov.peasy.rules

import io.github.antonmamontov.peasy.navigation.parseFile
import org.junit.Assert.assertEquals
import org.junit.Test

class PRulesTest {
    @Test
    fun `lists the asserts of specs, machines, scenarios and functions with their places`() {
        val text = """
            |event eShip: int;
            |event eLimit assert 2: int;
            |type Order = (id: int, total: int);
            |spec ParcelOwnership observes eShip {
            |  var seen: set[int];
            |  start state Watching {
            |    on eShip do (id: int) {
            |      assert !(id in seen), "A parcel must ship once.";
            |      seen += (id);
            |    }
            |  }
            |}
            |machine Warehouse {
            |  start state Ready {
            |    entry { assert true; }
            |  }
            |  fun pack(order: Order) {
            |    assert order.total > 0, format("Order {0} must have a positive total.", order.id);
            |    assert order.id != 0,
            |        "An order needs an id, \"zero\" is not one.";
            |  }
            |}
            |machine PackScenario {
            |  start state Run { entry { assert ready(), "The warehouse, once set up, must be ready."; } }
            |}
            |fun ready(): bool {
            |  assert sizeof(default(seq[int])) == 0, "A new sequence is empty."; // a comment; with "quotes"
            |  return true;
            |}
            |test PackTest [main = PackScenario]: assert ParcelOwnership in { PackScenario, Warehouse };
            |""".trimMargin()

        val rules = extractRules(listOf(parseFile("/project/Warehouse.p", text)))

        assertEquals(
            listOf(
                "Monitors | spec ParcelOwnership › state Watching | !(id in seen) | A parcel must ship once.",
                "Machines | machine Warehouse › state Ready | true | null",
                "Machines | machine Warehouse › fun pack | order.total > 0 | " +
                    "format(\"Order {0} must have a positive total.\", order.id)",
                "Machines | machine Warehouse › fun pack | order.id != 0 | An order needs an id, \"zero\" is not one.",
                "Scenarios | machine PackScenario › state Run | ready() | The warehouse, once set up, must be ready.",
                "Functions | fun ready | sizeof(default(seq[int])) == 0 | A new sequence is empty.",
            ),
            rules.map { "${it.group.label} | ${it.place.label} | ${it.condition} | ${it.message}" },
        )
        assertEquals(text.indexOf("assert !(id in seen)"), rules.first().offset)
        assertEquals("/project/Warehouse.p", rules.first().path)
        assertEquals("true", rules[1].text)
    }

    @Test
    fun `leaves comments and extra whitespace out of a rule`() {
        val text = """
            |fun ship(total: int) {
            |  assert total > 0 /* never zero */, // why it holds
            |      "An  order   must ship // once.";
            |}
            """.trimMargin()

        val rule = extractRules(listOf(parseFile("/project/Ship.p", text))).single()

        assertEquals("total > 0", rule.condition)
        assertEquals("An order must ship // once.", rule.message)
    }

    @Test
    fun `finds scenarios that another file's test runs`() {
        val scenario = parseFile("/project/Scenario.p", "machine Run { start state S { entry { assert 1 == 1, \"One is one.\"; } } }")
        val tests = parseFile("/project/Tests.p", "test Check [main = Run]: { Run };")

        assertEquals(listOf(RuleGroup.SCENARIO), extractRules(listOf(scenario, tests)).map { it.group })
        assertEquals(listOf(RuleGroup.MACHINE), extractRules(listOf(scenario)).map { it.group })
    }
}
