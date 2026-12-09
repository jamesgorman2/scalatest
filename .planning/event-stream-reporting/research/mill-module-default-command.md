# A build's module whose default task is the test command, at Mill 1.3.1

This note covers, at Mill `1.3.1`:

- whether a trait shipped in a plugin jar, mixed into a build's `object integrationTests`, can declare an exclusive command taking the `Evaluator`, and whether the build root's `Discover` finds it;
- whether that command can be the module's default task, so that `mill integrationTests` runs it with a working `Evaluator`;
- where that route fails, what other route makes `mill <module>` alone run the test command.

Question: [Can a build's module make mill <module> alone run the test command?](https://github.com/jamesgorman2/scalatest/issues/433). Facts only; no design is chosen.

`.planning/event-stream-reporting/research/mill-command-lifetime.md`, cited as `MCL`, holds the facts on exclusive commands and the `Evaluator` (§ 1, § 2.1) that this note builds on and does not repeat. Its source is Mill `1.1.10`; this note reads `1.3.1`.

## Short answer

- **Yes: a plugin trait can declare the command, and the build root's `Discover` finds it** (§ 2, § 3.1). The probe's trait, in a jar the build loaded through its `//| mvnDeps` header, declared `def runTestCommand(evaluator: Evaluator): Task.Command[Unit] = Task.Command(exclusive = true) { … }`. `mill resolve integrationTests._` listed `integrationTests.runTestCommand`, and `mill integrationTests.runTestCommand` ran it.
- **Yes: the command can be the module's default task, and it gets a working `Evaluator`** (§ 3.1). The trait extends `mill.api.DefaultTaskModule` and returns `"runTestCommand"` from `defaultTask()`. `mill integrationTests` ran the plugin's real test command over the module selectors `core.it` and `util.it`, which the module sets:
  - The consolidated output showed `core.it` and `util.it`, and their two tests succeeded. It did not show `core.test`, which was never compiled.
  - The command ran on the command's own thread, `main` under `--no-daemon` and `MillServerActionRunner` under the daemon, as exclusive commands do.
  - The test command's own nested evaluation and its module resolution both worked. Both use the `Evaluator`.
  - A second module of the same trait, nested as `suites.integration`, ran under `mill suites.integration` and wrote its `-fJ` file.
- **The route needs both `exclusive = true` and `DefaultTaskModule`** (§ 3.2). Without `exclusive = true`, the command ran but the test command failed at its first use of the `Evaluator`: `No evaluator available here; Evaluator is only available in exclusive commands`. Without `DefaultTaskModule`, `mill noDefault` failed: `Cannot find default task to evaluate for module noDefault`.
- **No other route was needed, and none was run** (§ 4). For a selector that resolves to a module, `Resolve` returns a task only through `DefaultTaskModule` (`RS` lines 140–185). *Inferred:* the only other way to make `mill integrationTests` run something is a command, not a module, named `integrationTests`.
- **For the feature [A module that sets a test command's arguments](https://github.com/jamesgorman2/scalatest/issues/431)**, and R-126 of `.planning/event-stream-reporting/SPECIFICATION.md`: the probe met that feature's scenario in which `mill integrationTests` shows the modules `core.it` and `util.it` and not `core.test`, with the module selectors fixed in the module's definition (§ 3.1). The probe did not type the arguments as one value; it passed a `Seq[String]`.

## Sources

| Tag | Source | Version |
|---|---|---|
| `[mill]` | <https://github.com/com-lihaoyi/mill> | tag `1.3.1` (`e5e91a4fac1edbfa1c8c96a3cf1c5f474579132f`) |
| `[plugin]` | this repository, `mill-plugin/plugin/src/org/scalatest/mill/` | `2f09165b2` |
| `MCL` | `.planning/event-stream-reporting/research/mill-command-lifetime.md` | as committed |

Permalink base: `https://github.com/com-lihaoyi/mill/blob/e5e91a4fac1edbfa1c8c96a3cf1c5f474579132f/`. Paths are relative to the `[mill]` root. Abbreviations:

- `DTM` is `core/api/src/mill/api/DefaultTaskModule.scala`.
- `RS` is `core/resolve/src/mill/resolve/Resolve.scala`.
- `DI` is `core/api/src/mill/api/Discover.scala`.
- `CG` is `runner/meta/src/mill/meta/CodeGen.scala`.
- `GE` is `core/exec/src/mill/exec/GroupExecution.scala`.
- `TASK` is `core/api/src/mill/api/Task.scala`.
- `TR` is `libs/util/src/mill/util/TokenReaders.scala`.

Statements marked *inferred* follow from the cited source and were not observed. § 5 lists what was not run.

## 1. What was run

Two throwaway Mill `1.3.1` builds, outside the repository and not committed, run with `mill-plugin/mill.bat` and `.mill-version` `1.3.1`.

- **The plugin build.** One module, `probeplugin`, Scala `3.9.0`, published with `publishM2Local` to a Maven repository in the scratch folder as `probe433::probe433-plugin::0.1` (artifact `probe433-plugin_mill1_3`).
  - It depends compile-only on `com.lihaoyi::mill-libs:1.3.1` and on the plugin, `com.edc:scalatest-mill_mill1_3:3.2.20`.
  - Its traits sit in package `org.scalatest.mill`, so they can call the plugin's `private[mill]` `TestCommand.run`, as `TestCommandModule.test` does (`[plugin]` `TestCommandModule.scala` lines 32–35).
  - Each trait has an abstract `def testCommandArguments: Seq[String]`, and a public command `runTestCommand(evaluator: Evaluator)` whose body prints its thread, the `Evaluator`'s class and its `Task.dest` to stderr, then calls `TestCommand.run(evaluator, testCommandArguments, Task.ctx(), () => Instant.now(), sys.props.get)`.
  - The three traits:

    | Trait | Extends | `runTestCommand` |
    |---|---|---|
    | `ProbeTestCommandModule` | `DefaultTaskModule`, `defaultTask() = "runTestCommand"` | `Task.Command(exclusive = true)` |
    | `ProbeNonExclusiveModule` | `DefaultTaskModule`, `defaultTask() = "runTestCommand"` | `Task.Command` |
    | `ProbeNoDefaultModule` | `Module` | `Task.Command(exclusive = true)` |

- **The plugin itself.** `plugin.publishLocal` in `mill-plugin/` published the plugin from commit `2f09165b2` to `~/.ivy2/local` first (`mill-plugin/README.md` § Publishing, step 2). The copy already there did not match the consolidation library beside it, and failed with `java.lang.NoSuchMethodError` on `Consolidation$.start`.
- **The consumer build.** Its header is:

  ```
  //| repositories: ["file:///<scratch>/m2repo"]
  //| mvnDeps:
  //| - "com.edc::scalatest-mill::3.2.20"
  //| - "probe433::probe433-plugin::0.1"
  ```

  - Test modules `core.test`, `core.it` and `util.it`: `ScalaTests` with `TestModule.ScalaTest`, `com.edc::scalatest::3.2.20`, Scala `3.3.8`, one `AnyFunSuite` with one passing test each. No test module names the plugin.
  - `object integrationTests extends ProbeTestCommandModule`, arguments `core.it util.it`.
  - `object nonExclusive extends ProbeNonExclusiveModule` and `object noDefault extends ProbeNoDefaultModule`, arguments `core.it util.it`.
  - `object suites extends Module { object integration extends ProbeTestCommandModule }`, arguments `core.it -fJ out-probe/nested.json`.
- **Runs.** Each `mill` command's stdout and stderr went to files. All used `--ticker false`, and all but one used `--no-daemon`. Each was run once:
  1. `resolve integrationTests._`
  2. `integrationTests`, after deleting `out/`
  3. `nonExclusive`
  4. `noDefault`
  5. `suites.integration`
  6. `integrationTests.runTestCommand`
  7. `resolve _`
  8. `integrationTests` under the daemon
  9. `resolve __.test`

Versions: Mill `1.3.1` on Windows 11 (`10.0.22631`), x86-64.

## 2. What the source shows

### 2.1 A bare module selector

- `DefaultTaskModule` is a `Module` with one abstract method, `def defaultTask(): String`, "the name of the default command, which will be automatically executed if the module name is provided at the Mill command line" (`DTM` lines 3–13).
- When a selector resolves to a module, `Resolve.Tasks.handleTask` instantiates it. If it is a `DefaultTaskModule`, `Resolve` looks up the direct child named by `defaultTask()`. A command child goes through `instantiateCommand`, as a command named on the command line does (`RS` lines 140–180).
  - A name with no such child fails: `Cannot resolve default task '<name>' of module '<module>'` (`RS` lines 160–168).
  - A module that is not a `DefaultTaskModule` yields nothing (`RS` line 184), and a selector that yields nothing fails: `Cannot find default task to evaluate for module <selector>` (`RS` lines 212–214).
- Mill's own `DefaultTaskModule`s include `TestModule`, whose default is `testForked` (`MCL` § 1), and `ExternalModule`s such as `PublishModule`, whose default is `publishAll` (`libs/javalib/src/mill/javalib/PublishModule.scala` lines 645–646).

### 2.2 `Discover` and a command from a plugin trait

- The build's root module gets `override lazy val millDiscover: Discover = Discover[this.type]`, generated into the compiled `build.mill` (`CG` lines 647–663).
- The `Discover` macro walks the root module's type at the build's compile time. For each type, it visits the types of its fields and methods and its base classes, and recurses into every one that is a `Module` (`DI` lines 81–109). A trait mixed into `object integrationTests` is a base class of that object's type, so the walk reaches it whether its source is in the build or in a jar.
- For each type visited, `Discover` makes an entry point of each declared method whose return type is a `Task.Command` and which has one parameter list (`DI` lines 148–196).
  - Methods that are private, protected, or qualified private, such as `private[mill]`, are left out (`DI` lines 116–125).
  - *Inferred:* the trait's command must be public to be found, even when the trait sits in package `org.scalatest.mill`.
- `instantiateCommand` takes the entry point from the root's `Discover` by the module's class and the command's name, matching every class the module's class is assignable to (`RS` line 337; `DI` lines 31–49).

### 2.3 The `Evaluator` parameter

- An `Evaluator` parameter is read by `EvaluatorTokenReader`, a constant reader that consumes no command-line token. It returns a proxy over `Evaluator.currentEvaluator` (`TR` lines 6–10, 25–26). The probe's traits import `mill.util.TokenReaders.millEvaluatorTokenReader`, as `TestCommandModule` does.
- `GroupExecution` sets `currentEvaluator` to the real evaluator only for an exclusive command. Any other task gets a proxy that throws `No evaluator available here; Evaluator is only available in exclusive commands` (`GE` lines 985–994).
- At `1.3.x`, `exclusive = true` runs the command serially at the end of the evaluation, without taking the daemon-wide workspace lock. `globalExclusive = true` also takes that lock (`TASK` lines 271–285).
- *Inferred:* nothing on the default-task path changes whether a command is exclusive. `Resolve` returns the same `Task.Command` instance whether the selector names the module or the command (§ 2.1).

## 3. What the probe saw

### 3.1 `ProbeTestCommandModule`

- **Discovery.** `mill resolve integrationTests._` printed `integrationTests.runTestCommand` (run 1). `mill resolve _` listed `integrationTests`, `nonExclusive`, `noDefault` and `suites` beside `core` and `util` (run 7).
- **`mill integrationTests` (run 2), from an empty `out/`.**
  - Exit status 0.
  - Stderr held the meta-build's compile lines and the probe's line: `PROBE runTestCommand: thread=main evaluator=mill.api.EvaluatorProxy dest=<consumer>\out\integrationTests\runTestCommand.dest`.
  - Stdout held the human-readable output: the module lines `[core.it]` and `[util.it]`, each with its suite and its passing test and the `[stderr]` lines of its compile, then `Suites: 2 of 2 completed, 0 aborted. Tests: 2 of 2 run: succeeded 2, failed 0, …`.
  - `out/core/` had no `test` folder, so `core.test` was never compiled. `out/integrationTests/` held `runTestCommand.dest`, `runTestCommand.json`, `runTestCommand.log`, and the test command's module folders `modules/core.it` and `modules/util.it`. The module folder sits beside the command's `Task.dest` (`[plugin]` `TestCommand.scala` line 36).
- **`mill integrationTests.runTestCommand` (run 6)** gave the same output and exit status.
- **Under the daemon (run 8)** the result was the same, and the probe's line read `thread=MillServerActionRunner(/127.0.0.1:65035)`.
- **`mill suites.integration` (run 5).** Exit status 0. The human-readable output showed `core.it` only, with `Suites: 1 of 1 completed`. `out-probe/nested.json` held the JSON output, whose root's `moduleSelectors` was `[{"selector":"core.it","modules":["core.it"]}]`. The command's `Task.dest` was `out\suites\integration\runTestCommand.dest`.
- **What shows the `Evaluator` worked.** The test command resolves its module selectors through the `Evaluator`, and runs each module's inputs in a nested `execute` on it (`MCL` § 2.2). Both happened in runs 2, 5, 6 and 8.
- **`mill resolve __.test` (run 9)** printed only `core.test`.

### 3.2 The two variants

- **`mill nonExclusive` (run 3).** Exit status 1. The command's body ran, and its `Evaluator` was a `mill.api.EvaluatorProxy`. The test command then failed with `java.lang.RuntimeException: No evaluator available here; Evaluator is only available in exclusive commands`, from `mill.exec.GroupExecution` line 990 under the plugin's `MillModuleSelection.modulesResolvedBy`. Nothing reached stdout.
- **`mill noDefault` (run 4).** Exit status 1. Stderr held only `[error] Cannot find default task to evaluate for module noDefault`.

## 4. Other routes

The default-task route did not fail, so no other route was run. From the source:

- For a selector that resolves to a module, the only path that yields a task is `DefaultTaskModule` (§ 2.1).
- *Inferred:* `mill integrationTests` can also resolve to a command named `integrationTests` on the root module. That is a command, not a module, and its arguments are set in its own body. Not run.
- `.planning/event-stream-reporting/research/mill-plugin-conventions.md` § 3 covers a `def` alias in `build.mill` returning an `ExternalModule`. An `ExternalModule` is a top-level object, so *inferred*: one alias would serve one fixed set of arguments that the plugin, not the build, defines. Not run.

## 5. What was not run or not determined

- Linux and macOS; a terminal, and so Mill's live prompt.
- Arguments given on the `mill` command after the module's name. `Resolve` passes them to the default command (`RS` lines 172–180), but the feature's scope leaves them out.
- A trait whose command is not public (§ 2.2).
- `globalExclusive = true` in place of `exclusive = true`.
- A failing test, a module that does not compile, and `--keep-going`, under a test command shortcut.
- Two test command shortcuts on one command line, or a test command shortcut beside other goals.
- Arguments given to the trait as one typed value, as the feature [A module that sets a test command's arguments](https://github.com/jamesgorman2/scalatest/issues/431) requires; the probe used `Seq[String]`.
- Scala.js and Native modules.
