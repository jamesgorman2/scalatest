# ScalaTest's Mill plugin

The plugin `com.edc:scalatest-mill_mill1_3` adds the test command `mill scalatest/test`. It runs the tests of one or more JVM test modules and writes their consolidated human-readable output to stdout and, on request, their consolidated human-readable and JSON output to files. A build can also define a test command shortcut, a module that runs the test command with arguments the build sets (§ Test command shortcuts).

Each plugin release is a release of this fork. The plugin, the fork's ScalaTest artifacts and the consolidation library share one version, `3.2.20`.

## What it supports

- Mill 1.3.1 only.
- One or more JVM test modules per command, each testing with this fork at the plugin's release.
- Each module's tests run in the workers that Mill's `testForked` starts for each fork group that holds a test class to run, or that `testOnly` starts for each such group where class globs are given (§ Running the test command).
  - A module that does not set `testBatchFrameworkTasks` runs through Mill's test queue.
    - With `testParallelism` on (the default), Mill starts a fork group's first worker. It starts each further worker only where a test class remains in the group's queue, up to the lesser of Mill's `--jobs` and the number of the group's test classes to run. The group's workers run in parallel.
    - With `testParallelism` off, each fork group gets one worker, and the workers run one after another.
  - A module that sets `testBatchFrameworkTasks` is given no queue of its classes. Each fork group gets one worker, whatever the module's `testParallelism`. The worker is given the group's class list as `testForkGrouping` gives it, or, where class globs are given, the classes in that list that a class glob matches. Where more than one fork group holds a class to run, the workers run in parallel.
  - A module that does not set `testForkGrouping` has one fork group. Where no class glob is given, a module with no test class still runs one worker.
- Test modules on Scala 3.3 or later. The fork is built with Scala 3.3.8, so a test module on Scala 2, 3.1 or 3.2 cannot use it.
- Human-readable output on stdout and to files, and JSON output to files in the format [JSON.md](JSON.md) gives. The test command accepts `P` on an output argument, but writes no progress output and nothing to an `-fP` file.

## Publishing

Every artifact is published only to the local Ivy repository, `~/.ivy2/local`. Publish in this order.

1. At the repository root, publish the fork and the consolidation library with sbt:

   ```
   sbt scalatestCompatible/publishLocal scalacticDotty/publishLocal scalatestDotty/publishLocal
   ```

   On Windows, run `sbt.bat`. `scalatestDotty` publishes core, the style artifacts and the consolidation library. The sbt build publishes no Scala 2 artifacts.

2. In `mill-plugin/`, publish the plugin with its Mill build:

   ```
   ./mill --no-daemon plugin.publishLocal
   ```

   On Windows, replace `./mill` with `./mill.bat` in GitBash, `.\mill.bat` in PowerShell, or `mill.bat` in cmd. This applies to every `./mill` command below.

   The bootstrap scripts run Mill 1.3.1, as pinned in `mill-plugin/.mill-version`.

## Testing the plugin

Publish the fork and the library first (§ Publishing, step 1). Then, in `mill-plugin/`:

```
./mill --no-daemon plugin.test.testForked + plugin.millTest.testForked + plugin.integration.testForked
```

- `plugin.test` holds the in-process tests and the contract tests that write real files. The in-process tests include scenarios that run the test command over test doubles of Mill. Its classpaths differ:
  - It compiles against `mill-libs`, the Mill and os-lib classes that the plugin compiles against, so that a test can call the `String` form of a method whose inline overloads take a Mill or os-lib type.
  - It runs with no os-lib classes, and its only Mill classes are `mill-core-api-daemon` and that library's dependencies, `mill-core-constants` and `mill-moduledefs`. A test of a class that uses any other Mill type, or any os-lib type, compiles but fails when it runs.
- `plugin.millTest` holds the in-process tests of:
  - the classes in `mill.scalatest`;
  - `TestCommand`'s binding of the test command's own streams;
  - the argument value's methods that take an os-lib path or a Mill test module.

  Its classpath has the Mill and os-lib classes that the plugin compiles against, and Mill's `mill-core-internal`, which holds the `PrefixLogger` that Mill puts over a nested evaluation's logger. It cannot use `plugin.test`'s test helpers.
- `plugin/testSteps/src/` holds the step definitions, one file per domain concept, and the driver traits and test helpers that both `plugin.test` and `plugin.millTest` use. Each step calls a driver or function that the module supplies. `plugin.test` runs it without most Mill classes, so it names no Mill type. `plugin.integration` also compiles one of its files, `GherkinKeywords.scala`, which defines `Rule` and `But`.
- `plugin.integration` runs Mill 1.3.1 on each fixture build under `plugin/integration/resources/`. It publishes the plugin to its own test repository, so it needs no `plugin.publishLocal`.

The contract tests that write real files are in `org.scalatest.mill.filesystem` and carry its `FilesystemTest` tag. `-l` leaves them out, and `-n` runs only them:

```
./mill --no-daemon plugin.test.testForked -l org.scalatest.mill.filesystem.FilesystemTest
./mill --no-daemon plugin.test.testForked -n org.scalatest.mill.filesystem.FilesystemTest
```

### Running one area's integration tests

Every integration scenario carries the tag of each plugin area it tests. The tags are in `org.scalatest.mill.tags`. A Java annotation tags a whole suite; `AreaTag` or `CoreTag` tags one scenario.

The core set holds every test tagged `Core`:

- three scenarios that run the test command end to end:
  - `JsonOutputRootSpec`: one run of one suite, as the JSON output gives it;
  - `EveryWorkerSpec`: the workers of five modules with different fork groups and test parallelism;
  - `EverySelectedModuleRunsSpec`: one module's test fails and another module does not compile;
- the tests of `EveryScenarioHasAnAreaTagSpec`, which fail when a scenario carries no area tag.

`test-all.sh`, `test-all.ps1` and CI run every scenario.

For a change to one area, run `plugin.test`, `plugin.millTest`, the core set and that area's tag. Each `-n` adds a tag's scenarios to the run:

```
./mill --no-daemon plugin.test.testForked + plugin.millTest.testForked + plugin.integration.testForked -n org.scalatest.mill.tags.Core -n org.scalatest.mill.tags.Workers
```

The core set alone:

```
./mill --no-daemon plugin.integration.testForked -n org.scalatest.mill.tags.Core
```

A change to any source the fork or the library is built from also needs these steps, at the repository root:

- For a change under `dotty/consolidation/` or to the compatibility fixture's suites (`dotty/compatibility-test/src/fixture/`), run the library's tests: `sbt scalatestConsolidation/test`.
- Before any plugin test, republish the fork and the library (§ Publishing, step 1). The plugin and the fixture builds take them from `~/.ivy2/local`, so without this step they test the old versions.

These sources are `build.sbt` and everything under:

- `dotty/`;
- `jvm/`, from which `dotty/` copies its sources;
- `project/`, whose generators write further sources for `dotty/` and copy `scalatest-doc/src/main/html` into its resources, and which, with `build.sbt`, defines what sbt publishes;
- `scalatest-doc/`.

Run a tag when one of its files changes. Paths are from the repository root. A name without a path is in `mill-plugin/plugin/src/org/scalatest/mill/`, or, where marked "in the library", in `dotty/consolidation/src/main/scala/org/scalatest/consolidation/`.

| Tags | Files |
|---|---|
| `Arguments` | `TestCommandArguments`, `OutputArgumentKind`, `OutputCharacters`, `OutputLetter`, `OutputFile`, `AllowedFlag`, `FrameworkArguments`, `ClassGlob`, `RunArguments`, `ModuleScalaTestArguments`, `ModuleSelectorArgument`; `ScalaTestArgument` in the library |
| `Modules` | `ModuleSelection`, `MillModuleSelection`, `ModuleCheck`, `ModuleCheckTask`, `CannotRunReason`, `ResolvedDependency`, `Organization`, `ArtifactName`, `LibraryVersion`, `FailFastOffEvaluator`, `MillExecution`, `EvaluatedTasks`, `MillEvaluatedTasks`, `FailedTask`, `FailedModuleCheck`, `ModuleSelectorFailure`, `TaskName` |
| `Workers` | `WorkerLauncher`, `WorkerLayout`, `ForkGroupLabel`, `PaddedIndex`, `PathUnderModule`, `WorkerRun`, `WorkerProcess`, `ProcessExit`, `DelegatingTaskCtx`, `ModuleFolder`, `Folder`, `ModuleFolderTaskCtx` |
| `Capture` | `OutputCapture`, `LineSplitter`, `StreamLines`, `EventLogReader`, `EventLogFile`, `EventLogLines`, `WorkerTaskCtx`, `WorkerLogLevel`, `TaskOutputCapture`, `TaskOutputConsole`, `TaskWrite`, `OutputNode`, `PromptKey`, `TaskNodes`, `TaskLabel`, `TaskLineText`, `NestedTaskLines`, `TestCommandStream`; `MillTaskOutputConsole` and `CapturingLogger` in `mill-plugin/plugin/src/mill/scalatest/` |
| `Workers`, `Capture` | `JvmTestModuleInputs`, `MillWorkerLauncher`; `TickerDroppingLogger`, `DelegatingLogger` and `DelegatingPrompt` in `mill-plugin/plugin/src/mill/scalatest/` |
| `Capture`, `Modules` | `ThrownException`, `UpstreamTasks` |
| `HumanReadable` | `HumanReadableOutput`, `HumanReadableWriter`, `FormattingCharacter` and `ConsolidationState` in the library |
| `Json` | `JsonOutput`, `JsonWriter`, `JsonValues` and `AppendableChunkedWriter` in the library |
| `Json`, `HumanReadable` | `ConsolidatedOutputFile`, `ConsolidatedOutputFiles`, `ConsolidatedOutputTarget`; `ConsolidatedWriter`, `FilteringCharacter` and `NodeTreeFilter` in the library |
| `MillCoexistence` | `TestCommandModule`, other than the `test` command's name and parameters; the `plugin` module's dependencies and publishing settings in `mill-plugin/build.mill`; the plugin header of each fixture build |
| `Shortcuts` | `TestCommandShortcut`, other than its `runTestCommand` command's name; `Scalatest` |
| `MillCoexistence`, `Shortcuts` | the name of `TestCommandShortcut`'s `runTestCommand` command |
| `Arguments`, `Capture`, `Modules`, `Workers` | `TestCommandFailure` |
| `Capture`, `HumanReadable`, `Json`, `Modules`, `Workers` | `MillTestCommandBuild` |

No integration scenario reads `mill-plugin/consolidated.schema.json`, `mill-plugin/JSON.md` or this README. For a change to one of them, run the library's tests, which check them: `sbt scalatestConsolidation/test`.

`TestCommand.scala`, `TestCommandRun.scala` and `JvmTestModuleRun.scala` change in most tasks, so they are mapped by member:

| File | Member | Tags |
|---|---|---|
| `TestCommand.scala` | `TestCommand.run` | `Arguments`, `Capture`, `Modules`, `Json`, `HumanReadable`, `Workers` |
| | `withOwnStreamsCaptured` | `Capture` |
| `TestCommandRun.scala` | `execute` | `Arguments`, `Capture`, `Modules`, `Json` |
| | `checkAndRunTests`, `CheckedModule`, `ModuleWithRunArguments` | `Modules` |
| | `CapturedConsolidation`, `ConsolidationPhase` | `Arguments`, `Capture`, `Modules` |
| | `runTests`, `SelectedModulesRun`, `failureOf`, `ModuleFailureRead`, `testsDidNotRunFailure`, `stillRunningFailure`, `RootFailureAttached` | `Capture`, `Modules`, `Json`, `HumanReadable`, `Workers` |
| `JvmTestModuleRun.scala` | `execute`, `layOutWorkers`, `runWorkers`, `WorkerSettings`, `filesystemIgnoresCase`, `forkGroupLauncherOrReportFailure`, `layOutForkGroups` | `Workers` |
| | `discoveredTestClasses`, `attachingDiscoveryOutput`, `startWorker`, `eventLogFileName` | `Capture` |
| | `reportNoTestResultForClassGlobs` | `Arguments` |

For a change to an integration spec in `mill-plugin/plugin/integration/src/org/scalatest/mill/`, such as `TestCommandOutputFilesSpec`, run its own tags.

`TestCommandShortcutSpec` and `TestCommandShortcutsThatDoNotCompileSpec` run only as nested suites of `SuitesSharingTheRefusalBuildSpec`, which makes the one build that their refusal tests compile. To run them with `plugin.integration.testOnly`, name `SuitesSharingTheRefusalBuildSpec`.

For a change to one of these, run the tags of every suite that uses it, directly or through a helper:

- an integration test helper in `mill-plugin/plugin/integration/src/org/scalatest/mill/`, other than the shared helpers the list below names;
- the sources that `compatibilityRecorders` in `mill-plugin/build.mill` adds to `plugin.integration`: the compatibility fixture's recorders and `NotationText`;
- `GherkinKeywords.scala` in `mill-plugin/plugin/testSteps/src/org/scalatest/mill/`, which `sharedGherkinKeywords` in `mill-plugin/build.mill` adds to `plugin.integration`;
- a fixture build under `mill-plugin/plugin/integration/resources/`, except a change to its plugin header.

| Helper | Tags |
|---|---|
| `BspClientSession`, `BuildComparison`, `Durations`, `MillConsole` | `MillCoexistence` |
| `CapturedOutputBuilds`, `CapturedOutputFixture` | `Capture` |
| `GherkinKeywords` | `Capture`, `Shortcuts` |
| `CoreTestCommandStep`, `StackSuiteFixture` | `Json`, `HumanReadable` |
| `HumanReadableOutputFile` | `Json`, `HumanReadable`, `Shortcuts` |
| `EveryWorkerFixture`, `JUnitXmlReports`, `SingleModuleFixture`, `StepTable`, `WorkerLaunchRun` | `Workers` |
| `ResultFixture` | `Workers`, `HumanReadable` |
| `SeveralModulesFixture` | `Arguments`, `Modules`, `Capture` |
| `ChildName`, `RefusedShortcutBuilds`, `SuitesSharingTheRefusalBuildSpec`, `TestCommandShortcutBuilds` | `Shortcuts` |
| `SampleTests` | `Arguments`, `Modules`, `Workers`, `Capture` |
| `JsonOutputFixture` | `Arguments`, `Modules`, `Capture`, `Json` |
| `JsonNode` | `Arguments`, `Modules`, `Workers`, `Capture`, `Json`, `Shortcuts` |
| the sources `compatibilityRecorders` adds | `HumanReadable` |

| Fixture build | Tags |
|---|---|
| `arguments` | `Json`, `HumanReadable` |
| `captured-output` | `Capture` |
| `json-output` | `Json` |
| `library-without-mill` | `HumanReadable` |
| `mill-own-tasks`, `scala-3.3`, `without-plugin-scala-3.9` | `MillCoexistence` |
| `modules-the-test-command-cannot-run` | `Arguments`, `Modules` |
| `one-marking-suite`, `worker-launch` | `Workers` |
| `result` | `Workers`, `HumanReadable` |
| `several-modules` | `Arguments`, `Modules`, `Capture` |
| `test-command-shortcut` | `Shortcuts`, `MillCoexistence` |

Run every test (`plugin.test.testForked + plugin.millTest.testForked + plugin.integration.testForked`) when any of these change:

- in `TestCommand.scala` or `TestCommandRun.scala`, anything that cuts across members, such as a class's constructor parameters or a member's signature that other members, `TestCommandModule` or `TestCommandShortcut` call;
- `TestCommandBuild.scala`, `ModuleRun.scala` and `ModuleRunGate.scala`: the `TestCommandBuild` trait and the types passed through it (`SelectedModules`, `SelectedModule`, `RunnableModule`, `ModuleRun`, and the `ModuleRunGate` that each `ModuleRun` holds);
- the name or parameters of the `test` command in `TestCommandModule`, because every scenario other than the `Shortcuts` scenarios runs it;
- `EnglishList`, or the alias in `mill-plugin/plugin/src/scalatest/package.scala`;
- any library file the tables do not name, such as `Consolidation` or `TreeAssembler`;
- the event-log format: `dotty/core/src/main/scala/org/scalatest/tools/TestEventLogEmitter.scala` and `dotty/core/src/main/scala/org/scalatest/events/TestEventLog*.scala`;
- `jvm/core/src/main/scala/org/scalatest/tools/Framework.scala`, because every test worker enters ScalaTest through it and, while the event-log emitter is on, it gives a run's suites one shared `Stopper`, so a stop request stops the whole run;
- in `mill-plugin/`: `.mill-version`, `mill`, `mill.bat`, and, in `build.mill`, the `Versions` and `TestDependencies` objects and the `plugin.test`, `plugin.millTest` and `plugin.integration` modules;
- the shared integration test helpers, which scenarios of every area use: `FixtureBuild`, `FixtureBuilds`, `FixtureName`, `IntegrationEnvironment`, `MillCommandResult`, `SharedFixtureBuilds` and `WorkspaceReset`;
- the tags in `mill-plugin/plugin/integration/src/org/scalatest/mill/tags/`, because a wrong tag drops scenarios from a `-n` run;
- the JSON output's keys or shape, because the scenarios of most areas read the `-fJ` output;
- how the human-readable output is rendered, beyond one kind of line.

## Adding the plugin to a build

The build runs Mill 1.3.1. Add the plugin to the header of its `build.mill`:

```
//| mvnDeps: ["com.edc::scalatest-mill::3.2.20"]
```

If the header already has `mvnDeps`, add `"com.edc::scalatest-mill::3.2.20"` to it.

A test module run by the test command must be built with Scala 3.3 or later and depend on this fork's `scalatest` at the plugin's release, directly or through a module or library it depends on:

```scala
//| mvnDeps: ["com.edc::scalatest-mill::3.2.20"]
package build

import mill.*
import mill.scalalib.*

object core extends ScalaModule {
  def scalaVersion = "3.3.8"

  object test extends ScalaTests, TestModule.ScalaTest {
    def mvnDeps = Seq(mvn"com.edc::scalatest::3.2.20")
  }
}
```

A build names the plugin only in its `build.mill` header and in the build's code for its test command shortcuts, such as a shortcut's definition or an argument value that a shortcut starts from (§ Test command shortcuts). No test module's definition needs to name the plugin. Mill's own test tasks, such as `mill core.test`, behave as they do without it.

## Running the test command

```
mill scalatest/test <module selectors> [-o<letters><characters>] [-f<letters><characters> <path>]... [-- [<class globs>] [-- <framework arguments>]]
```

For example, `mill scalatest/test core.test util.test`.

- **Module selectors**: one or more, each a separate argument before the first `--`, in any order among the output arguments. `+` cannot join them, as Mill takes `+` to start its next goal.
  - Each resolves to the modules it names, such as `__.test`, and keeps only the test modules among them, so `__` selects every test module. Each test module it keeps must be a JVM test module.
  - A test module that several module selectors resolve to runs its tests once.
  - The same class globs and framework arguments apply to every selected module.
  - Every selected module's tests run, whatever happens to the other modules' tests and whether or not Mill's `--keep-going` is given. After a root failure (below), no selected module's tests start.
  - A module's tests start once every selected module's dependencies have resolved and that module has compiled. They do not wait for another selected module to compile.
- **Output arguments**: at most one `-o`, which names stdout, and any number of `-f`, each followed by the path of the file it names. Each holds output letters, and may also hold formatting and filtering characters.
  - The output letters are `H` for human-readable output, `J` for JSON output and `P` for progress output. An `-o` holds no output letter, `H`, `P`, or `H` with `P`. An `-f` holds `J`, `H`, `P`, or `H` with `P`. The test command accepts `P`, but writes no progress output.
  - The formatting characters are `w` and `d`, and the filtering characters `c`, `x`, `e`, `o`, `m` and `r`.
  - The letters and characters of one argument form a set, so their order and repeats do not matter: `-oPH` is `-oHP`, and `-fcwH <path>` is `-fHwc <path>`.
  - The characters of one argument apply only to the output it names. Under `-oHc -fH tests.txt`, stdout omits succeeded tests and `tests.txt` keeps them.
  - Two `-f` name one file where their paths, each resolved against the workspace root, are the same once their `.` and `..` segments are removed.
- **An `-o` with `H`, such as `-oH` or `-oHP`, or no `-o`**: stdout holds the human-readable output, in colour unless the `-o` holds `w`, with durations where it holds `d`, and without the nodes and messages its filtering characters omit. Stdout is written after every `-f` file.
- **An `-o` without `H`**, such as a bare `-o`, `-oP` or `-ow`: stdout holds no consolidated output. The tests still run and decide the result.
- **`-fJ <path>`**: once every run has ended, the file at `<path>` holds the JSON output ([JSON.md](JSON.md)), whatever the tests' outcomes. Its filtering characters, such as `c` in `-fJwc <path>`, omit what the **Filtering characters** item (below) states. Its formatting characters, such as `w`, leave its JSON output unchanged. Each file named by an `-fJ` with the same filtering characters holds the same JSON output.
- **An `-f` with `H`, such as `-fH <path>` or `-fHP <path>`**: once every run has ended, the file at `<path>` holds the human-readable output as an `-o` with the same characters writes it to stdout, without Mill's prefix, such as `1] `. Colour is written as ANSI escape codes. Each line ends with the platform's line separator.
- **`w`** on an `-o` or `-f` with `H`: the human-readable output has no colour of its own. Escape codes that the tests write, such as in a test's stdout or in a message, are still written as they are.
  - Without `w`, each failed node's own lines are red. A node's own lines are:
    - its line: `Consolidated tests:` for the root, `[core.test]` for a module, `Run 1:` for a run, or the line that shows a suite's, scope's or test's label or name;
    - the lines of its closing event's throwable;
    - the lines that show its outcome, its outcome message and any failure attached to it.
  - Red replaces the colour a line takes from its node's outcome or kind, such as the yellow of a cancelled test or the cyan of a module. A failed node's messages, such as an info, the output captured against it, and the summary line keep their colours.
  - Failing does not make the output show the root's line or a run's line where it would not otherwise show it.
  - With `w`, a failed node's lines are printed as they are for a node that has not failed.
- **`d`** on an `-o` or `-f` with `H`: the line of each node that has a duration ends with a space and the duration in parentheses, as ScalaTest's `-oD` prints a test's duration, such as `- pushes (12 milliseconds)`. A line that is omitted without `d` is also omitted with it. These nodes have a duration:
  - the root, from when the test command starts consolidating the selected modules' results to when every run has ended. After a root failure, it ends once every selected module whose tests started has ended its tests. The root's line, `Consolidated tests:`, is shown only where a failure is attached to the root ([JSON.md](JSON.md) § Root) or output is captured against the root (below);
  - a module whose tests started, from when the test command starts its tests to when the last of its test workers ends;
  - a run whose `RunCompleted`, `RunStopped` or `RunAborted` carries a duration, such as `Run 1: (850 milliseconds)`;
  - a suite or test whose closing event carries a duration;
  - a scope that has both an opening event and a closing event ([JSON.md](JSON.md) § Test node).
- **Filtering characters** on an `-o` or `-f` with `H`, or on an `-fJ`: each omits one kind of node or message from the output it names:
  - `c` omits succeeded tests. Where a test was executed more than once, it omits each execution that succeeded.
  - `x` omits ignored tests.
  - `e` omits pending tests.
  - `o` omits info messages.
  - `m` omits markup messages.
  - `r` omits pending scopes.
  - A node that a character names is kept as a header where a node beneath it is kept, such as a pending scope holding a failed test under `r`, or a succeeded test that runs a suite under `c`.
  - A scope that has failed is kept where the characters omit all its children, such as, under `c`, a scope whose tests all succeeded and that was open when its run aborted. A scope that has not failed is omitted, at any depth, where all its child scopes and tests are omitted. A scope with no child scope or test is kept unless a character names it.
  - Modules, runs and suites are never omitted.
  - The messages of an omitted node, or of a node kept as a header, are omitted. No character names a note or an alert, so these are omitted only where their node is omitted or kept as a header.
  - The human-readable output's summary line still counts every suite and test.
- **An `-fH` or `-fJ` file**: a relative path resolves against the workspace root, the folder holding `build.mill`. Missing parent folders are created. Once the arguments are accepted, any file already at `<path>` is deleted. An `-fP` file is neither deleted nor written.
- **`--`**: the arguments after it are read as `mill <module>.testOnly` reads its arguments: class globs, then framework arguments after a second `--`. For example, `mill scalatest/test core.test -- -- -n samples.Fast`. The test command accepts a framework argument only in one of these forms:
  - `-D` with a config map entry joined to it, such as `-Dcolour=blue`;
  - `-P` with a thread count of 1 or more joined to it, such as `-P4`;
  - `-n`, `-l`, `-m`, `-w`, `-F`, `-T`, `-t`, `-z`, `-S` or `-W`, followed by the values ScalaTest's runner takes with it;
  - one of the values that follow such a flag, such as `samples.Fast` after `-n`.

  Each selected module runs as one of Mill's own test tasks runs it, except for the arguments each run receives (below):

  - with class globs, as `mill <module>.testOnly <class globs> -- <framework arguments>`;
  - with none, as `mill <module>.testForked <framework arguments>`.

  Where class globs are given, only the test classes whose fully qualified name matches at least one of them run. A class glob without `*` matches only the name equal to it, and each `*` matches any run of characters, including none. For example, `mill scalatest/test core.test -- 'samples.Alpha*'`.

  Every run, with or without class globs, receives the module's own ScalaTest arguments that reach the run (below), then the framework arguments in the order given. For example, `mill scalatest/test core.test -- 'samples.Alpha*' -- -z slow` runs only the tests whose names contain `slow` in the classes matching `samples.Alpha*`. A framework argument therefore takes effect over a module argument wherever ScalaTest takes the later of two arguments, as for two `-D` entries with one key. ScalaTest's runner takes the setting of `-P`, `-F`, `-T`, `-S` and `-W` from one argument only, so a framework argument with one of these flags replaces each module argument with that flag, whereas Mill's `testOnly` and `testForked` pass both on.

The module's own ScalaTest arguments (`testArgsDefault`) reach the run only if they are one of these flags, with their values: `-D`, `-n`, `-l`, `-P`, `-m`, `-w`, `-F`, `-T`, `-t`, `-z`, `-S` and `-W`.
Every other flag, including every reporter flag, is withheld.

Each worker receives the environment that a worker of Mill's own `testOnly` or `testForked` receives when that task starts from the test command's `mill` command line:

- where the module's `propagateEnv` is on, the environment `mill` started in, overlaid by the module's `allForkEnv`, which by default holds its `forkEnv` and the variables Mill adds, such as `MILL_WORKSPACE_ROOT`;
- where it is off, the module's `allForkEnv` alone.

Where `propagateEnv` is on, each worker receives the variables that the `mill` launcher set for the test command's own `mill` command line, not those of the command that started a running Mill daemon. For example, on Windows `mill.bat` sets `MILL_PARAMS` to that command line's arguments, omitting a leading launcher option such as `--no-daemon`.

The test command captures the output that the tasks it runs write outside any run, such as a compile's warnings, and withholds it from Mill's console. It does not capture the consolidated output itself. A task's output is captured against:

- the selected test module whose tests depend on the task, where exactly one does, such as that module's own compile or the compile of a module that only its tests depend on. What Mill's test runner writes for a module outside any run, such as Mill's test discovery output, is also captured against that module.
- the root, for:
  - a task that the tests of two or more selected test modules depend on, or that no selected test module's tests depend on;
  - the test command's own task;
  - what Mill writes directly to stdout or stderr, rather than through its logger, on the test command's thread or in work that thread hands to Mill's task pool.

The human-readable output shows a module's captured output as the module's own output (§ Runs in the human-readable output), and the root's output after its modules, with the same prefixes and colour.

Output is captured from when the test command starts consolidating the selected modules' results until every run has ended. Output that the tasks it runs write earlier, such as a compile's while the test command checks that it can run each selected test module, is held and captured once consolidating starts. If the test command stops before then, that output goes to Mill's console. All other output goes to Mill's console, including the test command's own task's earlier output, what Mill writes directly to stdout or stderr earlier, and the output of other tasks named on the same `mill` command line.

The test command's own output is the output of its own task and what Mill writes directly to stdout or stderr on its thread or in work that thread hands to Mill's task pool. In it, each `\n` ends a line, whichever writes the line spans. Where a line of it is unfinished when consolidating starts, the part written before then goes to Mill's console, and the rest is captured as a line of its own. Where a line of it is unfinished when every run has ended, the part written before then is captured with no line ending, and the rest goes to Mill's console.

Each captured line is the text the task wrote, without Mill's prefix. Except in what Mill's test discovery writes to stdout or stderr, colour codes are removed, and a line is captured only where Mill's console would have shown it at Mill's log level. A line written to stdout is captured as stdout. A line written to stderr, or logged through Mill's logger at any level, is captured as stderr. Mill's line `[error] <task> task failed`, for a task the test command runs, is neither captured nor shown on Mill's console.

The test command fails before any test starts, and writes no consolidated output, in the cases below. It leaves the file at each `-fH` and `-fJ` path as it was when:

- it is given an output argument it does not take, such as `-oJ`, `-oD`, `-fJH <path>`, `-fw <path>` or a second `-o`;
- it is given an `-f` with no path, such as an `-fH` as its last argument;
- it is given an `-f` whose path is not valid, such as one holding a character the platform does not allow. The failure names the argument, the path and the reason;
- it is given two `-f` that name one file, which the failure names;
- a framework argument has none of the forms the test command accepts, such as `-oD`, `-s`, `foo`, a third `--`, `-n` with no value after it, `-W` followed by anything but two integers, `-D` with no config map entry, or a bare `-P`;
- it is given one of `-D`, `-n`, `-l`, `-P`, `-m`, `-w`, `-F`, `-T`, `-t`, `-z`, `-S` or `-W`, alone or with its value joined to it, before the first `--`, or anywhere if no `--` is given.

It deletes the `-fH` and `-fJ` files in the order of the arguments. Where a folder is at one of their paths, or the file there cannot be deleted, it fails, naming that path. The files before that one are deleted, and those after it are left as they were.

It leaves nothing at any `-fH` or `-fJ` path when:

- it is given no module selector;
- a module selector resolves to no module, or to no test module. The failure names the module selector;
- a selected test module is a Scala.js or Native test module;
- the dependencies Mill resolves for a selected test module hold no `com.edc:scalatest-core_3` at the plugin's release, as for a module testing with MUnit, uTest, upstream `org.scalatest:scalatest` or another release of this fork;
- a selected module's own ScalaTest arguments hold an argument ScalaTest's runner does not recognise.

The failure names each selected test module the test command cannot run, and each unrecognised argument. A selected module whose dependencies fail to resolve does not cause this failure: only its own tests do not start (below). Where another module causes this failure, the failure also lists, under `The tests of these selected test modules cannot start:`, each other selected test module whose tests are already known not to start, such as one whose dependencies fail to resolve. Each comes with the failure its module node would hold.

Where a goal before the test command on the same `mill` command line fails and Mill's `--keep-going` is not given, the test command does not run: it writes no consolidated output and leaves the file at each `-fH` and `-fJ` path as it was.

The test command also fails when:

- a node of the consolidated output has failed ([JSON.md](JSON.md)). The nodes are the root, the modules, the runs, and the suites, scopes and tests. A node has failed where:
  - it has a failing outcome: any outcome other than succeeded, ignored or pending, such as that of a failed or cancelled test, an aborted suite, or an aborted or stopped run;
  - a failure is attached to it. Failures are attached only to the root and to modules, as in the cases below; or
  - one of its child nodes has failed.

  A test worker that dies leaves a failed node. Where a run existed in the worker, that node is the run, which is aborted unless it had already aborted or stopped ([JSON.md](JSON.md) § Run node). Otherwise it is the worker's module (below);
- an `-fH` or `-fJ` file cannot be written. Every other output, on stdout and in the other files, is still written. A partly written file is deleted. The failure names each file that cannot be written, one to a line, in the order of the arguments. Where a file or symbolic link is put at the path after the arguments are accepted, such as by a test, the write also fails and that file or link is left as it was;
- a root failure occurs. A root failure is either:
  - an exception that cannot be attributed to a module, a run or a test, thrown from when the test command starts consolidating the selected modules' results until it has attached the modules' failures after their tests have ended. An example is the exception that Mill's evaluation of the selected modules' tests throws; or
  - Mill's evaluation of the selected modules' tests returning while a module's tests are still running.

  Once one occurs:
  - the test command attaches a failure to the root, and the root is aborted ([JSON.md](JSON.md) § Root). For an exception, the failure holds the exception's error, as a module's failure holds the error of a task that threw. For a module whose tests are still running, the failure is `the tests of <module> were still running when Mill's evaluation of the selected modules' tests returned`;
  - no selected module's tests start;
  - the test command waits until the tests of each selected module whose tests started have ended, then writes the consolidated output.

  Until the test command has attached the modules' failures, these exceptions are not attached. They escape the test command, which writes no consolidated output:
  - an exception that Scala's `NonFatal` does not match, such as an `OutOfMemoryError`;
  - an exception thrown as the test command attaches a failure to the root.

  After the test command has attached the modules' failures, a non-fatal exception from writing an `-fH` or `-fJ` file fails the test command as a file that cannot be written (above). Any other exception thrown then, such as one from writing stdout, is not a root failure: it escapes the test command.

It also fails when one of the cases below happens to a selected module. The consolidated output is still written, and the module's node is aborted with a failure ([JSON.md](JSON.md) § Module). The other modules' tests still run, unless a root failure occurs.

- the module's dependencies fail to resolve, or a task that its tests depend on fails, such as its compile. The module's tests do not start. The failure holds the resolution's error, or names each failed task as Mill writes its name, with that task's error;
- Mill's test discovery for the module throws. The failure holds the error;
- class globs are given and none of them matches a test class of the module. No test of the module runs. The failure is the one Mill's `testOnly` gives: `Test selector does not match any test: <class globs>`, then `Run discoveredTestClasses to see available tests` on the next line;
- class globs are given, and once every test worker of the module has ended, no run of the module has reported a test as succeeded, failed, ignored, pending or cancelled, or a suite as aborted. This happens, for example, where `-- samples.Alpha1 -- -z nothing-matches` leaves no test of `samples.Alpha1` to run. The module's node holds its runs and the same failure. The following do not count as such a report:
  - a test shown as ignored only because its suite's structure marks it ignored;
  - a suite or test shown as aborted only because it has no closing event, such as one with reason *not run*.

  The failure is left out where:
  - laying out a fork group's files, or starting or running a test worker of the module, failed; or
  - a test worker's JVM ended without writing its result, and either:
    - the module already holds a failure, as where a test worker of the module started a process that ended before any run existed in it; or
    - a run of the module is aborted or stopped, including one aborted with reason *process failed* after it reported that it completed ([JSON.md](JSON.md) § Run node);
- laying out a fork group's files fails, or starting or running a test worker fails;
- a test worker of the module started a process that ended before any run existed in it, and starting or running the worker did not fail (above). The failure is `A process ended before any run existed in it`;
- the test command fails to capture a test worker's output, which goes to Mill's console instead;
- a test worker's test event log cannot be read, or holds a line that cannot be decoded;
- two of the module's fork groups would share a `processFolder`, as where each runs only the same test class or, on a case-insensitive filesystem, only classes whose names differ only in case. No test of the module runs;
- two or more of the module's fork groups hold a test class to run, and the test command cannot tell whether the filesystem is case-insensitive. No test of the module runs;
- a root failure occurred, the module's tests never started, and the test command read no failure of the module's own. The failure is `the tests did not run, because of a failure attached to the root`. A root failure does not count where it occurs while the test command attaches the modules' failures after their tests have ended. The test command always reads a failure to resolve the module's dependencies. Where Mill's evaluation of the selected modules' tests throws, it reads no failure of any other task that the module's tests depend on, such as its compile.

Unless an `-fH` or `-fJ` file cannot be written, a test command that fails once it has written the consolidated output names what failed:

- the root, where a failure is attached to it: `The root failed`;
- each selected module that failed: `The tests of alpha.test and broken.test failed`;
- both: `The root and the tests of alpha.test and broken.test failed`.

Under the test command, ScalaTest prints no end-of-run summary of its own. Instead, the human-readable output ends with one summary line that counts the suites and tests of every run. Mill's own test tasks still print ScalaTest's summary.

## Test command shortcuts

A test command shortcut is a module that sets the test command's arguments. A build defines one by mixing in the plugin's trait `org.scalatest.mill.TestCommandShortcut` and defining the trait's one abstract member, `arguments`, to return the shortcut's argument value. For example, where `core` (§ Adding the plugin to a build) also defines a test module `it` the way it defines `test`:

```scala
object integrationTests extends org.scalatest.mill.TestCommandShortcut {
  import org.scalatest.mill.Scalatest.Consolidation

  def arguments: Consolidation.Arguments =
    Consolidation.select(core.it).n("samples.Slow").f(Consolidation.J, "reports/integration.json")
}
```

A `mill` command naming only the shortcut, `mill integrationTests`, runs the test command with the shortcut's arguments. Here they are `core.it -fJ reports/integration.json -- -- -n samples.Slow`. `mill integrationTests.runTestCommand` does the same.

- The test command treats these arguments as it treats the arguments of `mill scalatest/test`, and refuses those it refuses there (§ Running the test command), such as:
  - a thread count below 1;
  - a `-D` entry with an empty key;
  - two `-f` that name one file, as `.f(J).f(J.c)` do;
  - a module selector that resolves to no test module.
- A `mill` command naming a test command shortcut takes no further argument. `mill integrationTests core.test` fails, and no test runs.
- The test command keeps its module folders under the shortcut's own folder in Mill's output folder (§ The module folder).
- A build fails to compile where a test module mixes in `TestCommandShortcut`.
- A build fails to compile where a test command shortcut has one of these named `modules` or `consolidated`:
  - a child module;
  - a task that is not a command;
  - a command without parameters.

  A command named `consolidated` that takes parameters compiles. Mill writes its result to `consolidated.json`, the file that `.f(J)` writes (§ The argument value).

A cross module becomes a test command shortcut when the trait that each of its modules extends mixes in `TestCommandShortcut`. A `mill` command naming one of its modules, such as `mill moduleTests[util]`, runs the test command with the arguments that module sets:

```scala
object moduleTests extends Cross[ModuleTests]("core", "util")

trait ModuleTests extends Cross.Module[String], org.scalatest.mill.TestCommandShortcut {
  import org.scalatest.mill.Scalatest.Consolidation

  def arguments: Consolidation.Arguments = Consolidation.select(s"$crossValue.it")
}
```

### The argument value

The argument value is a chain of calls that starts at `Scalatest.Consolidation.select`. Each call returns a new argument value and leaves the one it is called on unchanged. A shortcut can therefore start from an argument value that the build defines elsewhere, such as `shared.o()`, without changing `shared`.

Each call names the argument it sets, and takes the argument's values as typed values, not as strings in the test command's syntax. `Scalatest.Consolidation` holds the output letters `H`, `P` and `J`.

| Argument         | Method     | Alias                 | Takes                                                                               | A later call                                                             |
|------------------|------------|-----------------------|-------------------------------------------------------------------------------------|--------------------------------------------------------------------------|
| module selectors | `select`   |                       | one or more test modules, or `String`s                                              | adds                                                                     |
| `-o`             | `.o`       | `.stdoutReporter`     | output letters and characters, or nothing                                           | replaces the earlier call                                                |
| `-f`             | `.f`       | `.fileReporter`       | output letters and characters and a path, or `J`, `H`, or `H` with `P`, and no path | adds                                                                     |
| class globs      | `.classes` |                       | one or more `String`s                                                               | adds                                                                     |
| `-D`             | `.D`       | `.config`             | one or more pairs of `String`s, key and value                                       | adds each new key, and replaces the earlier value of a key already given |
| `-n`             | `.n`       | `.includeTags`        | a `String`                                                                          | adds                                                                     |
| `-l`             | `.l`       | `.excludeTags`        | a `String`                                                                          | adds                                                                     |
| `-P`             | `.P`       | `.parallel`           | an `Int`, the thread count                                                          | replaces the earlier call                                                |
| `-m`             | `.m`       | `.membersOnly`        | a `String`                                                                          | adds                                                                     |
| `-w`             | `.w`       | `.wildcard`           | a `String`                                                                          | adds                                                                     |
| `-t`             | `.t`       | `.testName`           | a `String`                                                                          | adds                                                                     |
| `-z`             | `.z`       | `.testNameSubstring`  | a `String`                                                                          | adds                                                                     |
| `-F`             | `.F`       | `.spanScaleFactor`    | a `Double`                                                                          | replaces the earlier call                                                |
| `-T`             | `.T`       | `.testSortingTimeout` | a `Double`                                                                          | replaces the earlier call                                                |
| `-S`             | `.S`       | `.seed`               | a `Long`                                                                            | replaces the earlier call                                                |
| `-W`             | `.W`       | `.slowpokeDetection`  | two `Int`s                                                                          | replaces the earlier call                                                |

- A method and its alias are one method: a call to `.parallel` replaces an earlier call to `.P`.
- The `-D` keys keep the order in which each was first given.
- `select` takes test modules as references in the build's code, such as:
  - `core.it`;
  - `foo("3.3.8").test` for the cross module `foo` at `3.3.8`;
  - in `build.mill`, `build.util.it` for the module `it` in the folder `util`.

  It also takes module selectors as strings, such as `select("__.it")`.
- `.o` sets the `-o`, and `.f` adds an `-f`. Each takes one value that starts with its output letters: `H`, `P`, `J`, or `H.P` or `P.H` for `H` with `P`. Formatting and filtering characters follow the letters, each after a `.`, in any order, such as `H.P.w` or `J.c`.
  - `w` follows any output letters except `J`.
  - `d` follows only output letters that include `H`.
  - A filtering character follows any output letters except `P` alone.
- `.o` takes `H`, `P`, or `H` with `P`. `.o()` sets an `-o` with no output letter. A chain without `.o` sets no `-o`.
- `.f` takes `J`, `H`, `P`, or `H` with `P`, then a path, such as `.f(J.c, "reports/integration.json")`. A path is a `String`, an `os.Path` or an `os.SubPath`. A relative path resolves against the workspace root.
- `.f` without a path takes `J`, `H`, or `H` with `P`. It names the file `consolidated.json` for `J`, or `consolidated.txt` otherwise, in the shortcut's own folder in Mill's output folder, such as `out/integrationTests/consolidated.json` for the shortcut `integrationTests`.
- `.fileReporter` takes the same values as `.f`, with the path first where it takes one, such as `.fileReporter("reports/integration.json", J.c)` or `.fileReporter(J)`.

A chain fails to compile, with the compiler's own error, where it gives:

- output letters that the method does not take, such as `.o(J)`, or that cannot be combined, such as `J.H`;
- a character that its output letters do not take, such as `J.w`;
- a module that is not a test module, such as `select(core)`.

## The module folder

The test command writes each selected module's files in its module folder in Mill's output folder (`out/` by default):

- `out/org.scalatest.mill.TestCommandModule/modules/<module>` when `mill scalatest/test` runs it;
- `modules/<module>` in the shortcut's own folder when a test command shortcut runs it, such as `out/integrationTests/modules/core.it` for the shortcut `integrationTests` (§ Test command shortcuts).

`<module>` is the module's name as Mill writes it in a task name, such as `core.test`, or `core.3_3_8.test` for the `test` module of the cross module `core` at `3.3.8`.

- Each file and folder that Mill's `testOnly` or `testForked` would write in its task folder, such as each worker's working directory `sandbox`, is at the same relative path in the module folder. The exception is Mill's JUnit XML report: the test command writes none, whatever the module's `testReportXml`.
- Once it has resolved its module selectors and checked that it can run every selected test module, the test command deletes everything an earlier test command left in each selected module's folder. It does so before any test starts, including for a module whose tests do not start, as where its compile fails or no class glob matches.
- A test command that fails on its arguments (such as a framework argument it does not accept), on a module selector, or on a selected test module it cannot run leaves every module folder as it was.
- It leaves Mill's own `testForked` and `testOnly` task folders as they were.

## Runs in the human-readable output

A run's number is its `number` in [JSON.md](JSON.md) § Run node. The human-readable output shows a run's line, `Run <n>:`, only where the run:

- aborted or stopped;
- has output of its own: its worker's stdout or stderr, or a message sent outside any suite.

The output is laid out as:

- The suites of every run whose line is not shown form one list directly under the module's line, ordered by name. A suite that ran in several runs appears once for each, in order of the runs' numbers.
- Each run whose line is shown follows that list, in order of number, so `Run 10:` follows `Run 2:`. It holds its own suites, then its output, then `*** RUN ABORTED ***` or `*** RUN STOPPED ***` where the run aborted or stopped.
- The module's own output follows its runs, at the same indent as their lines: each line captured against the module (§ Running the test command), such as Mill's test discovery output or the warnings of a compile that only this module's tests depend on. Each line is prefixed with `[stdout] `, or with `[stderr] ` and the whole line in yellow.
- Where the module has failures, `*** MODULE ABORTED ***` comes last, in red, at the same indent. Each line of each failure follows it, in red, indented one level more.

For example, fork group 0 runs `Zeta`, whose test writes `hello` to stdout, and fork group 1 runs `Alpha`. Run 1 has output of its own, so its line is shown. Run 2's line is not. The output, without its summary line, is:

```
[core.test]
  Alpha:
    - t
  Run 1:
    Zeta:
      - t
    [stdout] hello
```

For example, in `mill scalatest/test alpha.test beta.test -- 'samples.Alpha*'`, the class glob matches no test class of `beta.test`. That module's part of the output is:

```
[beta.test]
  *** MODULE ABORTED ***
    Test selector does not match any test: samples.Alpha*
    Run discoveredTestClasses to see available tests
```

Under the test command, a stop request that a test makes through ScalaTest's `Stopper` stops its whole run. The run's worker starts no further suite, and the run ends stopped, so its `Run <n>:` line is shown with `*** RUN STOPPED ***` and the test command fails. Other runs are not stopped. Under Mill's own test tasks, sbt and IDEs, a stop request behaves as in ScalaTest 3.2.20: it stops only the suite that made it, and the run's later suites still run.
