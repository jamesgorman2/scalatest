# Mill plugin test map

Which integration tags to run for a change to the Mill plugin. `mill-plugin/CONTRIBUTING.md` § Test tags says what each tag means, and § Running one area's tests gives the commands.

## Source files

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

## Integration tests and fixtures

For a change to an integration spec in `mill-plugin/plugin/integration/src/org/scalatest/mill/`, such as `TestCommandOutputFilesSpec`, run its own tags.

`TestCommandShortcutSpec` and `TestCommandShortcutsThatDoNotCompileSpec` run only as nested suites of `SuitesSharingTheRefusalBuildSpec`, which shares one build between their refusal tests. To run either with `plugin.integration.testOnly`, name `SuitesSharingTheRefusalBuildSpec`.

For a change to one of these, run the tags of every suite that uses it, directly or through a helper:

- an integration test helper in `mill-plugin/plugin/integration/src/org/scalatest/mill/`, other than the shared helpers that § Changes that need every test names;
- the sources that `compatibilityRecorders` in `mill-plugin/build.mill` adds to `plugin.integration`: the compatibility fixture's recorders and `NotationText`;
- `GherkinKeywords.scala` in `mill-plugin/plugin/testSteps/src/org/scalatest/mill/`, which `sharedGherkinKeywords` in `mill-plugin/build.mill` adds to `plugin.integration`;
- a fixture build under `mill-plugin/plugin/integration/resources/`, except a change to its plugin header.

## Changes that need every test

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
