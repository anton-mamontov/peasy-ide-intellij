package io.github.antonmamontov.peasy.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PNavigationModelTest {
    @Test
    fun `opens a function of the machine the call is in`() {
        val files = mapOf("Contracts.p" to CONTRACTS, "Machines.p" to MACHINES)
        assertEquals("function Left.helper @ Machines.p:20", definitionAt(files, "Machines.p", "      |helper();"))
        assertEquals("function Right.helper @ Machines.p:28", definitionAt(files, "Machines.p", "entry { |helper(); }"))
    }

    @Test
    fun `tells a state after goto from the enum value of the same name`() {
        val files = mapOf("Contracts.p" to CONTRACTS, "Machines.p" to MACHINES)
        assertEquals("enumValue Phase.Waiting @ Contracts.p:1", definitionAt(files, "Machines.p", "phase = |Waiting;"))
        assertEquals("state Left.Done @ Machines.p:15", definitionAt(files, "Machines.p", "goto |Done;"))
    }

    @Test
    fun `follows field access through locals, maps, sequences and function results`() {
        val files = mapOf("Contracts.p" to CONTRACTS, "Machines.p" to MACHINES)
        assertEquals("field input.plan @ Machines.p:5", definitionAt(files, "Machines.p", "input.|plan;"))
        assertEquals("field saved.plan @ Machines.p:16", definitionAt(files, "Machines.p", "saved.|plan.items"))
        assertEquals("field Item.key @ Contracts.p:3", definitionAt(files, "Machines.p", "[0].|key.ownerId"))
        assertEquals("field Key.ownerId @ Contracts.p:2", definitionAt(files, "Machines.p", "key.|ownerId =="))
        assertEquals("field Plan.order @ Contracts.p:4", definitionAt(files, "Machines.p", "latest().|order"))
    }

    @Test
    fun `opens tuple literal fields in the type the literal is used as`() {
        val files = mapOf("Contracts.p" to CONTRACTS, "Machines.p" to MACHINES)
        assertEquals("field Key.ownerId @ Contracts.p:2", definitionAt(files, "Machines.p", "(|ownerId = 1"))
        assertEquals("field Reply.id @ Contracts.p:7", definitionAt(files, "Machines.p", "(|id = 1, item"))
        assertEquals("field Item.key @ Contracts.p:3", definitionAt(files, "Machines.p", "(|key = key"))
        assertEquals("local Waiting.key @ Machines.p:6", definitionAt(files, "Machines.p", "(key = |key"))
    }

    @Test
    fun `opens the scenario a test runs`() {
        val tests = """
            |machine Driver {
            |  start state Run {
            |    entry {
            |      var setup: int;
            |      if (caseId == 1) { setup = 1; }
            |      if (caseId == 1) { firstFlow(); }
            |      if (caseId >= 2 && caseId <= 3) { otherFlows(); }
            |      prepare(caseId);
            |    }
            |  }
            |  fun firstFlow() { }
            |  fun otherFlows() { }
            |  fun fifth() { }
            |}
            |fun prepare(id: int) {
            |  if (id == 4) {
            |    print "four";
            |  }
            |}
            |test param (caseId in [5]) Fifth [main = Driver]: assert Audit in { Driver };
            |test param (caseId in [1]) First [main = Driver]: assert Audit in { Driver };
            |test param (caseId in [3]) Third [main = Driver]: assert Audit in { Driver };
            |test param (caseId in [4]) Fourth [main = Driver]: assert Audit in { Driver };
            |test param (caseId in [9]) Ninth [main = Driver]: assert Audit in { Driver };
            |spec Audit observes Saved { start state Watching { } }
            |""".trimMargin()
        val files = mapOf("Contracts.p" to CONTRACTS, "Tests.p" to tests)
        assertEquals("function Driver.fifth @ Tests.p:13", definitionAt(files, "Tests.p", "|Fifth ["))
        assertEquals("function Driver.firstFlow @ Tests.p:11", definitionAt(files, "Tests.p", "|First ["))
        assertEquals("function Driver.otherFlows @ Tests.p:12", definitionAt(files, "Tests.p", "|Third ["))
        assertEquals("branch @ Tests.p:16", definitionAt(files, "Tests.p", "|Fourth ["))
        assertEquals("machine Driver @ Tests.p:1", definitionAt(files, "Tests.p", "|Ninth ["))
        assertEquals(
            "machine Driver @ Tests.p:1",
            definitionAt(files, "Tests.p", "[main = |Driver]: assert Audit in { Driver };\ntest param (caseId in [1])"),
        )
        assertEquals("event Saved @ Contracts.p:6", definitionAt(files, "Tests.p", "observes |Saved"))
    }

    @Test
    fun `opens the branch a test case's bool, enum and several parameters take`() {
        val tests = """
            |machine Gate {
            |  start state Run {
            |    entry {
            |      if (mode == Slow && !open) { slowClosedFlow(); }
            |      if (!open) { closedFlow(); }
            |      if (mode == Fast) { fastFlow(); }
            |    }
            |  }
            |  fun closedFlow() { }
            |  fun fastFlow() { }
            |  fun slowClosedFlow() { }
            |}
            |test param (open in [false]) Closed [main = Gate]: assert Audit in { Gate };
            |test param (mode in [Fast]) Quick [main = Gate]: assert Audit in { Gate };
            |test param (mode in [Slow]) Slowly [main = Gate]: assert Audit in { Gate };
            |test param (mode in [Slow], open in [false]) SlowlyClosed [main = Gate]: assert Audit in { Gate };
            |spec Audit observes Saved { start state Watching { } }
            |""".trimMargin()
        val files = mapOf("Contracts.p" to CONTRACTS, "Tests.p" to tests)
        assertEquals("function Gate.closedFlow @ Tests.p:9", definitionAt(files, "Tests.p", "|Closed ["))
        assertEquals("function Gate.fastFlow @ Tests.p:10", definitionAt(files, "Tests.p", "|Quick ["))
        assertEquals("machine Gate @ Tests.p:1", definitionAt(files, "Tests.p", "|Slowly ["))
        assertEquals("function Gate.slowClosedFlow @ Tests.p:11", definitionAt(files, "Tests.p", "|SlowlyClosed ["))
    }

    @Test
    fun `finds references of a local only in its own scope and of a global in every file`() {
        val (workspace, resolver) = workspaceOf(mapOf("Contracts.p" to CONTRACTS, "Machines.p" to MACHINES))
        val file = workspace.file("$ROOT/Machines.p")!!
        val local = resolver.references(file, offsetOf(MACHINES, "var |key: Key"), true)
        assertEquals(listOf(6, 9, 10), local.map { it.file.source.positionAt(it.start).line + 1 })
        val contracts = workspace.file("$ROOT/Contracts.p")!!
        val key = resolver.references(contracts, offsetOf(CONTRACTS, "type |Key"), false)
        assertEquals(
            listOf("Contracts.p:3", "Machines.p:6"),
            key.map { "${File(it.file.path).name}:${it.file.source.positionAt(it.start).line + 1}" },
        )
    }

    @Test
    fun `lists declarations for the outline and the workspace`() {
        val (workspace, resolver) = workspaceOf(mapOf("Contracts.p" to CONTRACTS, "Machines.p" to MACHINES))
        val file = workspace.file("$ROOT/Machines.p")!!
        assertEquals(listOf("machine Left", "machine Right"), file.globals.map { "${it.kind.label} ${it.name}" })
        assertEquals(
            listOf("variable phase", "variable plan", "state Waiting", "state Done", "function helper", "function latest"),
            file.globals[0].members.map { "${it.kind.label} ${it.name}" },
        )
        assertEquals(listOf("Left.helper", "Right.helper"), resolver.symbols("hlp").map { "${it.container?.name}.${it.name}" })
    }

    @Test
    fun `describes a declaration for hover`() {
        val (workspace, resolver) = workspaceOf(mapOf("Contracts.p" to CONTRACTS, "Machines.p" to MACHINES))
        val file = workspace.file("$ROOT/Machines.p")!!
        assertEquals(
            Description("input: (plan: Plan, peer: machine)", "parameter of state Waiting"),
            resolver.describe(file, offsetOf(MACHINES, "plan = |input.plan")),
        )
        assertEquals(
            Description("type Key = (ownerId: int, accountId: int)", "type"),
            resolver.describe(file, offsetOf(MACHINES, "var key: |Key")),
        )
    }

    @Test
    fun `does not take a name after a var without a colon as another variable`() {
        val text = "machine A {\n  var y: int;\n  fun f() {\n    var x\n    y = 1;\n  }\n}\n"
        assertEquals("variable A.y @ A.p:2", definitionAt(mapOf("A.p" to text), "A.p", "    |y = 1;"))
    }

    @Test
    fun `follows a numbered tuple element`() {
        val text = "type Pair = (int, (left: int, right: int));\nfun f(p: Pair): int { return p.1.right; }\n"
        assertEquals("field Pair.right @ A.p:1", definitionAt(mapOf("A.p" to text), "A.p", "p.1.|right"))
    }

    @Test
    fun `sees declarations of included projects and finds references from them`() {
        val timer = "$ROOT/Common/Timer"
        val app = "$ROOT/App"
        val timerText = "machine Timer { }\n"
        val appText = "machine Client { var timer: Timer; }\n"
        val workspace = PWorkspace(
            listOf(
                parseFile("$timer/PSrc/Timer.p", timerText),
                parseFile("$app/PSrc/Client.p", appText),
                parseFile("$ROOT/Other/Timer.p", "machine Timer { }\n"),
            ),
            listOf(
                ProjectFile("$timer/Timer.pproj", "<Project><InputFiles><PFile>./PSrc/</PFile></InputFiles></Project>"),
                ProjectFile("$app/App.pproj", "<Project><IncludeProject>../Common/Timer/Timer.pproj</IncludeProject></Project>"),
            ),
        )
        val resolver = PResolver(workspace)
        val client = workspace.file("$app/PSrc/Client.p")!!
        assertEquals(
            listOf("$timer/PSrc/Timer.p"),
            resolver.definitions(client, offsetOf(appText, "var timer: |Timer")).map { it.file.path },
        )
        val timerFile = workspace.file("$timer/PSrc/Timer.p")!!
        assertEquals(
            listOf("$app/PSrc/Client.p"),
            resolver.references(timerFile, offsetOf(timerText, "machine |Timer"), false).map { it.file.path },
        )
    }

    @Test
    fun `resolves against the files the workspace is built from`() {
        val usage = "machine M { start state S { on E do { } } }\n"
        fun definedIn(files: Map<String, String>): List<String> =
            definitionsAt(files + ("B.p" to usage), "B.p", "on |E do").map { File(it.file.path).name }
        assertEquals(listOf("A.p"), definedIn(mapOf("A.p" to "event E;\n")))
        assertEquals(listOf("C.p"), definedIn(mapOf("A.p" to "event F;\n", "C.p" to "event E;\n")))
    }

    @Test
    fun `tells a module from the machine of the same name by where it is used`() {
        val text = "machine Client { }\nmodule Client = { Client };\n" +
            "test T [main = Client]: assert S in (union Client, { Client });\nfun f() { var c: Client; }\n"
        val files = mapOf("A.p" to text)
        assertEquals("machine Client @ A.p:1", definitionAt(files, "A.p", "= { |Client }"))
        assertEquals("machine Client @ A.p:1", definitionAt(files, "A.p", "main = |Client]"))
        assertEquals("module Client @ A.p:2", definitionAt(files, "A.p", "(union |Client"))
        assertEquals("machine Client @ A.p:1", definitionAt(files, "A.p", "var c: |Client"))
    }

    @Test
    fun `resolves every name in the ClientServer example that something declares`() {
        val example = File("src/test/testData/ClientServer")
        val workspace = PWorkspace(
            example.walk().filter { it.extension == "p" }.map { parseFile(it.invariantSeparatorsPath, it.readText()) }.toList(),
            listOf(File(example, "ClientServer.pproj").let { ProjectFile(it.invariantSeparatorsPath, it.readText()) }),
        )
        assertEquals(emptyList<String>(), unresolvedNames(workspace))
    }

    private companion object {
        const val ROOT = "/project"

        val CONTRACTS = """
            |enum Phase { Waiting, Done }
            |type Key = (ownerId: int, accountId: int);
            |type Item = (key: Key, size: int);
            |type Plan = (items: map[int, Item], order: seq[int]);
            |type Other = (ownerId: int, accountId: int, extra: int);
            |event Saved: (id: int, plan: Plan);
            |event Reply: (id: int, item: Item);
            |param caseId: int;
            |""".trimMargin()

        val MACHINES = """
            |machine Left {
            |  var phase: Phase;
            |  var plan: Plan;
            |  start state Waiting {
            |    entry (input: (plan: Plan, peer: machine)) {
            |      var key: Key;
            |      plan = input.plan;
            |      phase = Waiting;
            |      key = (ownerId = 1, accountId = 2);
            |      announce Reply, (id = 1, item = (key = key, size = 3));
            |      helper();
            |      goto Done;
            |    }
            |  }
            |  state Done {
            |    on Saved do (saved: (id: int, plan: Plan)) {
            |      assert saved.plan.items[0].key.ownerId == latest().order[0];
            |    }
            |  }
            |  fun helper() { }
            |  fun latest(): Plan { return plan; }
            |}
            |
            |machine Right {
            |  start state Init {
            |    entry { helper(); }
            |  }
            |  fun helper() { }
            |}
            |""".trimMargin()

        fun workspaceOf(files: Map<String, String>): Pair<PWorkspace, PResolver> {
            val workspace = PWorkspace(
                files.map { (name, text) -> parseFile("$ROOT/$name", text) },
                listOf(ProjectFile("$ROOT/Project.pproj", "")),
            )
            return workspace to PResolver(workspace)
        }

        fun offsetOf(text: String, marker: String): Int {
            val at = text.indexOf(marker.replace("|", ""))
            assertTrue("missing $marker", at >= 0)
            return at + marker.indexOf('|')
        }

        fun definitionsAt(files: Map<String, String>, name: String, marker: String): List<Target> {
            val (workspace, resolver) = workspaceOf(files)
            return resolver.definitions(workspace.file("$ROOT/$name")!!, offsetOf(files.getValue(name), marker))
        }

        fun definitionAt(files: Map<String, String>, name: String, marker: String): String =
            definitionsAt(files, name, marker).joinToString(" | ", transform = ::describeTarget)

        fun describeTarget(target: Target): String {
            val declaration = target.file.source.identifierAt(target.start)?.let { target.file.declarationsByToken[it] }
            val where = "${File(target.file.path).name}:${target.file.source.positionAt(target.start).line + 1}"
            if (declaration == null) return "branch @ $where"
            val owner = declaration.container?.let { "${it.name}." }.orEmpty()
            return "${declaration.kind.label} $owner${declaration.name} @ $where"
        }

        fun unresolvedNames(workspace: PWorkspace): List<String> {
            val resolver = PResolver(workspace)
            val declared = workspace.files().flatMapTo(HashSet()) { file -> file.declarationsByToken.values.map { it.name } }
            return workspace.files().flatMap { file ->
                file.source.tokens.withIndex()
                    .filter { (index, token) ->
                        token.kind == TokenKind.IDENTIFIER && token.text in declared && index !in file.declarationsByToken
                    }
                    .filter { (index) -> resolver.resolve(file, index).isEmpty() }
                    .map { (_, token) -> "${File(file.path).name}:${file.source.positionAt(token.start).line + 1} ${token.text}" }
            }
        }
    }
}
