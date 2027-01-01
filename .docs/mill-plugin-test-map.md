# Mill plugin test map

Which integration tags to run for a change to the Mill plugin. `CONTRIBUTING.md` § Test tags says what each tag means, and `mill-plugin/CONTRIBUTING.md` § Running one area's tests gives the commands.

## Source files

Run a tag when one of its files changes. Each source file of the plugin is in one row. A row that names a folder covers every file in the folder and its subfolders, except the files and subfolders that other rows name.

Paths are from `mill-plugin/plugin/src/org/scalatest/mill/`, except that a path that starts with `mill-plugin/` is from the repository root. A name marked "in the library" is in `dotty/consolidation/src/main/scala/org/scalatest/consolidation/`.

| Tags | Files |
|---|---|
| `Arguments` | `arguments/`; `modules/ModuleScalaTestArguments` |
| `Modules` | `modules/`; `arguments/HaltOnFailureArgument`, `arguments/ModuleSelectorArgument`; `evaluation/`; `FailureSignallingLogger` in `mill-plugin/plugin/src/mill/scalatest/` |
| `Workers` | `workers/` |
| `Capture` | `output/`; `CapturingLogger` in `mill-plugin/plugin/src/mill/scalatest/` |
| `Json` | `JsonOutput`, `JsonWriter`, `JsonValues` and `AppendableChunkedWriter` in the library |
| `ConsolidatedTest` | `ConsolidatedTest`, `Scalatest` |
| `MillCoexistence` | the `plugin` module's dependencies and publishing settings in `mill-plugin/build.mill`; the plugin header of each fixture build |
| `Arguments`, `Modules` | `ScalatestCommandException` |
| `Arguments`, `Workers` | `workers/WorkPlanner` |
| `Capture`, `HumanReadable` | `arguments/ConsoleOutputArgument`; `CountsLine`, `HumanReadableOutput`, `HumanReadableWriter`, `OutputFormatting`, `Segment` and `SuiteAndTestCounts` in the library; `LivePrompt` and `ProgressLineLogger` in `mill-plugin/plugin/src/mill/scalatest/` |
| `Capture`, `Modules` | `modules/ModuleRunChecker`, `modules/ModuleRunner`, `modules/SelectedModules`; `evaluation/UpstreamTasks` |
| `Capture`, `Workers` | `eventlog/`; `workers/JvmTestModuleInputs`, `workers/ModuleDirectoryTaskCtx`, `workers/ScalaTestWorker`, `workers/TestDiscovery`, `workers/WorkerProvider`, `workers/WorkerTaskCtx`; `TickerDroppingLogger`, `DelegatingLogger` and `DelegatingPrompt` in `mill-plugin/plugin/src/mill/scalatest/` |
| `HumanReadable`, `Json` | `arguments/ReporterKind`, `arguments/ReporterParser`; `output/CountsLines`, `output/MonotonicTickScheduler`, `output/ProgressLine`, `output/ProgressOutput`, `output/ProgressWriter`, `output/RedrawnCounts`, `output/ResultWriters`, `output/TerseProgress`, `output/TickScheduler`; `ConsolidatedWriter`, `NodeTreeFilter`, `OutputFilter` and `TerseResults` in the library |
| `Modules`, `Workers` | `workers/HaltOnFirstFailure` |
| `Arguments`, `Capture`, `Workers` | `workers/JvmTestModuleRunner` |
| `Capture`, `MillCoexistence`, `Modules` | `ConsolidatedScalatestModule`, other than the `test` command's name and parameters |
| `Capture`, `Modules`, `Workers` | `modules/SelectedModule`, `modules/RunnableModule` |
| `ConsolidatedTest`, `HumanReadable`, `Json` | `arguments/ConsolidationArguments`, `arguments/ConsolidationReporterArgument`, `arguments/FileOutputArgument` |
| `HumanReadable`, `Json`, `Modules` | `output/files/` |
| `Arguments`, `Capture`, `HumanReadable`, `Json`, `Modules`, `Workers` | `command/ScalatestCommand` |
| every test, as in [§ Changes that need every test](#changes-that-need-every-test) | `EnglishList`; `package` in `mill-plugin/plugin/src/scalatest/`, which holds the `scalatest` alias |

## Integration tests and fixtures

For a change to an integration spec in `mill-plugin/plugin/integration/src/`, such as `ScalatestTestOutputFilesSpec`, run its own tags.

`ConsolidatedTestSpec` and `ConsolidatedTestModulesThatDoNotCompileSpec` run only as nested suites of `SuitesSharingTheNonCompilingBuildSpec`, which shares one build between their tests of definitions that do not compile. To run either with `plugin.integration.testOnly`, name `SuitesSharingTheNonCompilingBuildSpec`.

For a change to one of these, run the tags of every suite that uses it, directly or through a helper:

- an integration test helper in `mill-plugin/plugin/integration/src/`, other than the shared helpers that § Changes that need every test names;
- the sources that `compatibilityRecorders` in `mill-plugin/build.mill` adds to `plugin.integration`: the compatibility fixture's recorders and `NotationText`;
- `GherkinKeywords` and `BackgroundSteps`, which `sharedScenarioText` in `mill-plugin/build.mill` adds to `plugin.integration`;
- a fixture build under `mill-plugin/plugin/integration/resources/`, except a change to its plugin header.

## Changes that need every test

Run every test (`plugin.test.testForked + plugin.millTest.testForked + plugin.integration.testForked`) when any of these change:

- the constructor parameters, or the signature of a public member, of `ScalatestCommand`, `SelectedModules`, `SelectedModule` or `RunnableModule`, because every evaluation of `scalatest/test` passes through them;
- the name or parameters of the `test` command in `ConsolidatedScalatestModule`, because scenarios of every area except `ConsolidatedTest` run it;
- a file whose row in § Source files says so;
- any library file that the § Source files table does not name, such as `ConsolidatedTestResultStateBuilder` or `RunSuites` in `dotty/consolidation/src/main/scala/org/scalatest/consolidation/testresults/state/`;
- the event-log format: `dotty/core/src/main/scala/org/scalatest/tools/TestEventLogEmitter.scala` and `dotty/core/src/main/scala/org/scalatest/events/TestEventLog*.scala`;
- `jvm/core/src/main/scala/org/scalatest/tools/Framework.scala`, because every test worker enters ScalaTest through it;
- the argument parser in `dotty/core/src/main/scala/org/scalatest/arguments/`, and `dotty/core/src/main/scala/org/scalatest/tools/RunArguments.scala`, which calls it, because every test worker parses its arguments with them, and the plugin parses its test arguments and each module's `testArgsDefault` with the parser;
- in `mill-plugin/`: `.mill-version`, `mill`, `mill.bat`, `mill.sh`, and, in `build.mill`, the `//|` header, the `Versions` and `TestDependencies` objects and the `plugin.test`, `plugin.millTest` and `plugin.integration` modules;
- the shared integration test helpers, which scenarios of every area use: `FixtureBuild`, `FixtureBuilds`, `FixtureName`, `IntegrationEnvironment`, `MillCommandResult`, `SharedFixtureBuilds` and `WorkspaceReset`;
- the tags in `mill-plugin/plugin/integration/src/org/scalatest/mill/tags/`, because a wrong tag drops scenarios from a `-n` run;
- the JSON output's keys or shape, because the scenarios of most areas read the `-fJ` output;
- how the human-readable output is rendered, beyond one kind of line.
