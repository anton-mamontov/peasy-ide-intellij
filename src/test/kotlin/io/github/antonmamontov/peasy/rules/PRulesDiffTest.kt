package io.github.antonmamontov.peasy.rules

import io.github.antonmamontov.peasy.navigation.parseFile
import io.github.antonmamontov.peasy.rules.RuleChangeKind.MOVED
import io.github.antonmamontov.peasy.rules.RuleChangeKind.RECHECKED
import io.github.antonmamontov.peasy.rules.RuleChangeKind.REWORDED
import org.junit.Assert.assertEquals
import org.junit.Test

class PRulesDiffTest {
    @Test
    fun `keeps a rule unchanged when only its file moved`() {
        val base = rules("/base/Orders.p", "fun stamp(id: int) { assert id > 0, \"An order needs an id.\"; }")
        val current = rules("/current/moved/Orders.p", "\n\nfun stamp(id: int) { assert id   >   0, \"An order needs an id.\"; }")

        val diff = diffRules(base, current)

        assertEquals(listOf("An order needs an id."), diff.unchanged.map { it.text })
        assertEquals(emptyList<Any>(), diff.added + diff.removed + diff.changed)
    }

    @Test
    fun `pairs a reworded rule in a renamed function with its old wording`() {
        val base = rules("/Orders.p", "fun stampOrders(id: int) { assert id in owners, \"An order must belong to one Shipment.\"; }")
        val current = rules("/Parcels.p", "fun stampParcels(id: int) { assert id in owners, \"An order must belong to one Parcel.\"; }")

        val diff = diffRules(base, current)

        assertEquals(emptyList<Rule>(), diff.added + diff.removed)
        val change = diff.changed.single()
        assertEquals(setOf(REWORDED, MOVED), change.kinds)
        assertEquals("fun stampOrders", change.before.place.label)
        assertEquals("fun stampParcels", change.after.place.label)
        assertEquals("Shipment → Parcel", change.rewording)
    }

    @Test
    fun `pairs each reworded rule of a family with its own old version and groups the rewording`() {
        val base = rules(
            "/Orders.p",
            """
            |fun collect(orders: set[int], refunds: set[int], fees: set[int], closed: bool) {
            |  assert orders in shipped, "A pending order must belong to one Shipment.";
            |  assert refunds in shipped, "A pending refund must belong to one Shipment.";
            |  assert fees in shipped, "A pending fee must belong to one Shipment.";
            |  assert !closed, "A shipment must close once.";
            |}
            """.trimMargin(),
        )
        val current = rules(
            "/Orders.p",
            """
            |fun collect(orders: set[int], refunds: set[int], fees: set[int], total: int) {
            |  assert total > 0, "A pending fee must be positive.";
            |  assert fees in parcels, "A pending fee must belong to one Parcel.";
            |  assert refunds in parcels, "A pending refund must belong to one Parcel.";
            |  assert orders in parcels, "A pending order must belong to one Parcel.";
            |}
            """.trimMargin(),
        )

        val diff = diffRules(base, current)

        assertEquals(
            setOf(
                "A pending order must belong to one Shipment. => A pending order must belong to one Parcel.",
                "A pending refund must belong to one Shipment. => A pending refund must belong to one Parcel.",
                "A pending fee must belong to one Shipment. => A pending fee must belong to one Parcel.",
            ),
            diff.changed.mapTo(HashSet()) { "${it.before.text} => ${it.after.text}" },
        )
        assertEquals(listOf("A pending fee must be positive."), diff.added.map { it.text })
        assertEquals(listOf("A shipment must close once."), diff.removed.map { it.text })
        assertEquals(listOf("Shipment → Parcel" to 3), diff.rewordings.map { it.rewording to it.rules.size })
    }

    @Test
    fun `tells a rule that checks something else from one that moved`() {
        val base = rules("/A.p", "machine Packer { fun pack(id: int) { assert id > 0, \"An order needs an id.\"; } }")
        val rechecked = rules("/A.p", "machine Packer { fun pack(id: int) { assert id >= 1, \"An order needs an id.\"; } }")
        val moved = rules("/A.p", "machine Shipper { fun pack(id: int) { assert id > 0, \"An order needs an id.\"; } }")

        assertEquals(setOf(RECHECKED), diffRules(base, rechecked).changed.single().kinds)
        assertEquals(setOf(MOVED), diffRules(base, moved).changed.single().kinds)
        assertEquals(null, diffRules(base, moved).changed.single().rewording)
    }

    @Test
    fun `calls a message given to a bare assert an added message`() {
        val base = rules("/A.p", "fun f(id: int) { assert id > 0; }")
        val current = rules("/A.p", "fun f(id: int) { assert id > 0, \"An order needs an id.\"; }")

        val change = diffRules(base, current).changed.single()

        assertEquals(setOf(REWORDED), change.kinds)
        assertEquals(ChangedRule.MESSAGE_ADDED, change.rewording)
        assertEquals(listOf(WordSegment(WordChange.SAME, "An order needs an id.")), change.wording)
    }

    @Test
    fun `ignores a change of whitespace inside a message`() {
        val base = rules("/A.p", "fun f(id: int) { assert id > 0, \"An order  needs an id.\"; }")
        val current = rules("/A.p", "fun f(id: int) { assert id > 0, \"An order needs\\nan id.\"; }")

        val diff = diffRules(base, current)

        assertEquals(1, diff.unchanged.size)
        assertEquals(emptyList<ChangedRule>(), diff.changed)
    }

    @Test
    fun `pairs a short rewording by its condition and place`() {
        val base = rules("/A.p", "machine Packer { fun pack(id: int, orderId: int) { assert id == orderId, \"Packing must return this order.\"; } }")
        val current = rules(
            "/A.p",
            "machine Packer { fun packed(id: int, orderId: int) { assert id == orderId, \"The packing response must return this order ID.\"; } }",
        )

        val change = diffRules(base, current).changed.single()

        assertEquals(setOf(REWORDED, MOVED), change.kinds)
    }

    @Test
    fun `keeps unrelated rules apart as removed and added`() {
        val base = rules("/A.p", "spec Parcels observes eShip { start state S { on eShip do (id: int) { assert !(id in seen), \"A parcel must ship once.\"; } } }")
        val current = rules("/A.p", "machine Ledger { fun post(amount: int) { assert amount <= balance, \"Refunds wait for the ledger.\"; } }")

        val diff = diffRules(base, current)

        assertEquals(listOf("A parcel must ship once."), diff.removed.map { it.text })
        assertEquals(listOf("Refunds wait for the ledger."), diff.added.map { it.text })
        assertEquals(emptyList<ChangedRule>(), diff.changed)
    }

    @Test
    fun `prefers the rule with the same wording over a closer reworded one`() {
        val base = rules("/A.p", "fun f(a: int) { assert a > 0, \"An order must ship.\"; }")
        val current = rules(
            "/A.p",
            "fun f(a: int) {\n  assert a > 0, \"An order must still ship.\";\n  assert a > 1, \"An order must ship.\";\n}",
        )

        val diff = diffRules(base, current)

        assertEquals("An order must ship.", diff.changed.single().after.text)
        assertEquals(setOf(RECHECKED), diff.changed.single().kinds)
        assertEquals(listOf("An order must still ship."), diff.added.map { it.text })
    }

    @Test
    fun `groups rewordings that differ only in case`() {
        val base = rules(
            "/A.p",
            "fun f(a: int) {\n  assert a > 0, \"Packing must attach all orders.\";\n  assert a > 1, \"Save the order before packing.\";\n}",
        )
        val current = rules(
            "/A.p",
            "fun f(a: int) {\n  assert a > 0, \"Parcel creation must attach all orders.\";\n" +
                "  assert a > 1, \"Save the order before Parcel creation.\";\n}",
        )

        val groups = diffRules(base, current).rewordings

        assertEquals(listOf(2), groups.map { it.rules.size })
        assertEquals("packing → parcel creation", groups.single().rewording.lowercase())
    }

    private fun rules(path: String, text: String): List<Rule> = extractRules(listOf(parseFile(path, text)))
}
