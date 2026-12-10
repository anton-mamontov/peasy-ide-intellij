package io.github.antonmamontov.peasy.scenarios

import io.github.antonmamontov.peasy.navigation.parseFile
import org.junit.Assert.assertEquals
import org.junit.Test

class PScenariosTest {
    @Test
    fun `tells a test as Given, When and Then, with a branch only where its cases differ`() {
        val text = """
            |event eShip: (orderId: int, replyTo: machine);
            |event eShipped: int;
            |event eRefused: int;
            |type Order = (id: int, total: int, express: bool);
            |type Stock = (orders: map[int, Order], shelfIds: set[int], label: string);
            |fun oneOrder(orderTotal: int, shelfCount: int): Stock { var stock: Stock; return stock; }
            |fun expressOrder(orderId: int, orderTotal: int): Order { return (id = orderId, total = orderTotal, express = true); }
            |fun readyCount(stock: Stock): int { return 0; }
            |fun readStock(warehouse: machine, caller: machine): Stock { var stock: Stock; return stock; }
            |fun startWarehouse(stock: Stock): machine { return new Warehouse(); }
            |fun packAll(warehouse: machine, caller: machine, orderId: int) { }
            |fun waitFor(warehouse: machine, step: string, count: int) { }
            |fun readShelf(warehouse: machine, caller: machine): int { return 0; }
            |machine Warehouse { start state Ready { } }
            |machine ShipScenario {
            |  start state Run {
            |    entry {
            |      var stock: Stock;
            |      var warehouse: machine;
            |      var left: int;
            |      var history: seq[int];
            |      history = default(seq[int]);
            |      stock = oneOrder(10, 2);
            |      stock.orders[1].total = 12;
            |      stock.shelfIds += (3);
            |      stock.label = format("shelf {0}", 3);
            |      stock.ready = readyCount(stock) == 2;
            |      if (express) { stock.orders[2] = expressOrder(2, 5); }
            |      warehouse = startWarehouse(stock);
            |      send warehouse, eShip, (orderId = 1, replyTo = this);
            |      if (express) {
            |        receive { case eShipped: (id: int) { assert id == 1; } }
            |        packAll(warehouse, this, 2);
            |        waitFor(warehouse, "packing", 1);
            |      } else {
            |        receive { case eRefused: (id: int) { assert id == 1, "A slow order must be refused."; } }
            |      }
            |      left = readShelf(warehouse, this);
            |      assert left == 0, "The shelf must be empty.";
            |      assert readStock(warehouse, this).orders[1].total == 12;
            |      assert sizeof(readStock(warehouse, this).shelfIds) == 1;
            |      if (left > 0) { assert false; }
            |      announce eShipped, 1;
            |      raise halt;
            |    }
            |  }
            |}
            |spec Shipping observes eShip { start state Watching { } }
            |test param (express in [true, false]) Ship [main = ShipScenario]: assert Shipping in { ShipScenario, Warehouse };
            |""".trimMargin()

        val scenario = extractScenarios(listOf(parseFile("/project/Ship.p", text))).single()

        assertEquals("Ship", scenario.name)
        assertEquals(text.indexOf("test param"), scenario.offset)
        assertEquals(listOf("Shipping"), scenario.specs)
        assertEquals(
            """
            |Given
            |  one order: order total 10, shelf count 2
            |  order 1 total: 12
            |  shelf ids: add 3
            |  label: "shelf 3"
            |  ready: ready count (stock) is 2
            |  if express
            |    order 2: express order (order id 2, order total 5)
            |When
            |  send Ship to warehouse: order id 1
            |if express
            |  Then
            |    expect Shipped
            |      id is 1
            |  When
            |    pack all: order id 2
            |    wait for: step "packing", count 1
            |otherwise
            |  Then
            |    expect Refused
            |      A slow order must be refused.
            |Then
            |  The shelf must be empty.
            |  order 1 total is 12
            |  number of shelf ids is 1
            |  never: left is more than 0
            |""".trimMargin(),
            outline(scenario),
        )
        val send = scenario.stages.first().children.first()
        assertEquals("/project/Ship.p" to text.indexOf("send warehouse"), send.path to send.offset)
    }

    @Test
    fun `leaves out of Given a start of machines from what Given built, and keeps every other start and computation`() {
        val text = """
            |type Setup = (size: int);
            |machine Packer { start state Ready { } }
            |fun oneSetup(size: int): Setup { var setup: Setup; setup.size = size; return setup; }
            |fun startPacker(setup: Setup): machine { return new Packer(setup); }
            |fun packedCount(setup: Setup): int { return setup.size; }
            |fun pack(packer: machine, caller: machine, count: int) { }
            |machine PackScenario {
            |  start state Run {
            |    entry {
            |      var setup: Setup;
            |      var packer: machine;
            |      var spare: machine;
            |      var count: int;
            |      setup = oneSetup(2);
            |      setup.size = 3;
            |      packer = startPacker(setup);
            |      spare = new Packer(setup);
            |      spare = startPacker(oneSetup(1));
            |      count = packedCount(setup);
            |      pack(packer, this, count);
            |      pack(packer, this, 1);
            |      pack(packer, this, 2);
            |      pack(packer, this, 3);
            |      pack(packer, this, 4);
            |      assert count == 3, "The packer must pack 3.";
            |      spare = new Packer(setup);
            |    }
            |  }
            |}
            |test Pack [main = PackScenario]: { PackScenario, Packer };
            |""".trimMargin()

        val scenario = extractScenarios(listOf(parseFile("/project/Pack.p", text))).single()

        assertEquals(
            """
            |Given
            |  one setup: size 2
            |  size: 3
            |  start packer: one setup (size 1)
            |  packed count: setup
            |When
            |  pack: count
            |  pack: count 1
            |  pack: count 2
            |  pack: count 3
            |  pack: count 4
            |Then
            |  The packer must pack 3.
            |When
            |  start Packer: setup
            |""".trimMargin(),
            outline(scenario),
        )
    }

    @Test
    fun `shows a branch the cases all take as plain steps, and words its condition`() {
        val text = """
            |machine Gate { start state Open { } }
            |machine GateScenario {
            |  start state Run {
            |    entry {
            |      var count: int;
            |      if (mode == Fast && open) { count = 1; }
            |      if (mode == Slow) { if (mode != Fast) { count = 6; } if (open) { count = 7; } }
            |      if (open) { count = 2; } else { count = 3; }
            |      if (!open) { count = 4; }
            |      if (mode != Fast || count > 2) { count = 5; }
            |      assert !(count >= 6);
            |    }
            |  }
            |}
            |test param (mode in [Fast, Slow], open in [true]) Gate [main = GateScenario]: { GateScenario, Gate };
            |""".trimMargin()

        val scenario = extractScenarios(listOf(parseFile("/project/Gate.p", text))).single()

        assertEquals(
            """
            |Given
            |  if mode is Fast and open
            |    count: 1
            |  if mode is Slow
            |    count: 6
            |    count: 7
            |  count: 2
            |  if mode is not Fast or count is more than 2
            |    count: 5
            |Then
            |  count is less than 6
            |""".trimMargin(),
            outline(scenario),
        )
    }

    @Test
    fun `reads a test without parameters, and words a check without a message`() {
        val text = """
            |type Books = (balances: map[(owner: int, kind: int), int], entries: seq[int]);
            |machine Ledger { start state Open { } }
            |machine PostScenario {
            |  start state Run {
            |    entry {
            |      var books: Books;
            |      var copy: Books;
            |      books.balances[(owner = 1, kind = 2)] = 5;
            |      books.entries -= (0);
            |      copy = books;
            |      while (sizeof(copy.entries) > 0) { copy.entries -= (0); }
            |      assert books.balances[(owner = 1, kind = 2)] == 5, "The balance must stay.";
            |      assert sizeof(books.entries) == 0;
            |    }
            |  }
            |}
            |test Post [main = PostScenario]: { PostScenario, Ledger };
            |""".trimMargin()

        val scenario = extractScenarios(listOf(parseFile("/project/Post.p", text))).single()

        assertEquals(emptyList<String>(), scenario.specs)
        assertEquals(
            """
            |Given
            |  balance (owner 1, kind 2): 5
            |  entries: remove 0
            |  copy: books
            |  while number of entries is more than 0
            |    entries: remove 0
            |Then
            |  The balance must stay.
            |  number of entries is 0
            |""".trimMargin(),
            outline(scenario),
        )
    }

    @Test
    fun `puts identifiers and events into words and collections into the singular`() {
        assertEquals(
            listOf("shelf hold count", "parcel tracking id", "bin2 id", "SHIPPED", "Express"),
            listOf("shelfHoldCount", "parcelTrackingId", "bin2Id", "SHIPPED", "Express").map(::identifierWords),
        )
        assertEquals(listOf("Ship", "ShipCommand", "each", "e"), listOf("eShip", "ShipCommand", "each", "e").map(::eventWords))
        assertEquals(
            listOf("parcel", "delivery address", "entry", "box", "status", "class", "linked order id"),
            listOf("parcels", "delivery addresses", "entries", "boxes", "statuses", "class", "linked order ids").map(::singular),
        )
    }

    private fun outline(scenario: Scenario): String = buildString {
        fun append(lines: List<ScenarioLine>, depth: Int) {
            lines.forEach { line ->
                appendLine("${"  ".repeat(depth)}${line.text}")
                append(line.children, depth + 1)
            }
        }
        if (scenario.given.isNotEmpty()) appendLine("Given")
        append(scenario.given, 1)
        append(scenario.stages, 0)
    }
}
