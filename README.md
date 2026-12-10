# Peasy for IntelliJ

IntelliJ support for [P](https://p-org.github.io/P/), the state machine language for modelling and checking
distributed systems. It ports [Peasy](https://github.com/p-org/peasy-ide-vscode), the P extension for VS Code, to
IntelliJ-based IDEs.

## Features

- **Editing `.p` files**: highlighting for keywords, types, machines, states, events and functions, with colors set in
  *Settings | Editor | Color Scheme | P*. Comment toggling, brace and quote pairing, and indentation on Enter.
- **Navigation**: go to declaration (Cmd+click or Ctrl+click), find usages, quick documentation, the structure view
  and *Navigate | Symbol* for machines, states, events, types, functions, variables and the rest. Names resolve by
  P's scoping rules across the files of a `.pproj` project, the inputs it lists and the projects it includes. Going
  to a test case's declaration opens the scenario it runs, down to the branch its number, bool or enum parameters
  take. Renaming isn't supported yet.
- **Live templates** for machines, states, handlers, tests and statements, the same set as Peasy's snippets. Type an
  abbreviation such as `machine`, `ondo` or `test` and press Tab.
- **Compiling**: a *P Compile* run configuration runs `p compile` on a `.pproj` project. Compiler errors are links in
  the console and errors in the editor. Right-click a `.p` file, a `.pproj` file or a folder and choose *Run* to make
  one. Saving a `.p` file compiles its project in the background, which can be turned off in the settings.
- **Testing**: each `test` declaration gets a gutter icon that runs it with `p check`. Results appear in the test
  runner, which links back to the test, and a failed test shows the checker's error. A *P Test* run configuration
  runs one or more test cases; running a whole test file runs every test in it.
- **Trace visualizer**: the *P Visualizer* tool window shows the `.trace.json` error traces that `p check` writes to
  `PCheckerOutput` with ShiViz. Open them from *Tools | Open P Error Trace…*, the tool window's toolbar, or by
  right-clicking the trace files and choosing *Open in P Visualizer*.

- **Rules**: the *P Rules* tool window lists the rules a P model states: the message of each `assert` in a machine,
  spec or function. *Scenarios* tells each `test` as its main machine runs it, in order: the setup under *Given*,
  the messages it sends and the steps it takes under *When*, the messages it expects and its checks under *Then*,
  and last the specs that watch it. A test that acts again after checking gets another *When* and *Then*. Where the
  cases of a `test param` differ, an *if* branch shows each side, with its own *When* and *Then* when it both acts
  and checks; a branch every case takes is shown as plain steps. The words come from the code:
  `config.batches[1].holdAmount = 6` reads as "batch 1 hold amount: 6", a call names its literal arguments after the
  function's parameters, `assert id == 1` reads as "id is 1", and `if (left > 0) { assert false; }` as "never: left
  is more than 0". Lines that only read state, such as `x = readStock(...)`, are left out, and so is a setup line
  that only starts machines from what *Given* already built, such as `scenario = startScenario(config)`.
  *Baseline* shows every rule, grouped as monitors, machines, scenarios and functions. *Diff against
  main* compares them with the merge-base of `HEAD` and `origin/main` (or `main`): rules added, removed, moved, or
  checking something else, and reworded rules with their old and new words marked. A rule whose function, state,
  machine or file was renamed or moved is paired with its old version, and rules reworded the same way, such as
  every `Shipment` that became `Parcel`, are grouped. Double-click a rule to open its `assert`.

Settings live in *Settings | Languages & Frameworks | P (Peasy)*: the path to `p`, compile on save, and the schedules
and extra arguments that `p check` gets.

## Requirements

- An IntelliJ-based IDE, build 262 (2026.2) or later.
- The P command line tool, installed as described in
  [P's installation guide](https://p-org.github.io/P/getstarted/install/). The plugin finds `p` on `PATH` or in
  `~/.dotnet/tools`; set its path in the settings if it is elsewhere.

## Differences from Peasy

- P 3.1 removed the `stately` compile mode, so there is no Stately command. The compile run configuration has a
  *Mode* field that passes `--mode` to `p compile` for the modes the installed P supports.
- Peasy has no navigation. It comes from the
  [`p-code-navigation`](https://github.com/anton-mamontov/peasy-ide-vscode/tree/p-code-navigation) branch of a Peasy
  fork.
- The trace visualizer loads no script from the internet. Peasy's ShiViz page loads crypto-js and a Font Awesome kit
  from CDNs. Nothing uses crypto-js, and Font Awesome drew only the error popup's icon, which is now a plain ⊗.

## Building

The build needs JDK 25; Gradle downloads one when none is installed.

```bash
./gradlew buildPlugin
```

The plugin lands in `build/distributions`. Install it with *Settings | Plugins | Install Plugin from Disk…*.

To build and test against an installed IDE instead of downloading one, point Gradle at it:

```bash
./gradlew check buildPlugin -PplatformLocalPath="$HOME/Applications/IntelliJ IDEA.app"
```

`./gradlew runIde` starts a sandbox IDE with the plugin installed. One integration test drives the real `p` on
the ClientServer example; it skips itself where `p` is not installed.

## Credits

The live templates, the ClientServer test project and the trace visualizer come from
[Peasy](https://github.com/p-org/peasy-ide-vscode), MIT licensed. The visualizer is built on
[ShiViz](https://github.com/DistributedClocks/shiviz) and bundles jQuery and d3, all as Peasy ships them.
