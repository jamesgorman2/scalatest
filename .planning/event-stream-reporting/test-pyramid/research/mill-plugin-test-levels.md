# Mill plugin: test levels, and how far down new code is tested

This note starts from the Mill plugin's production code and its lower-level tests. It classifies every plugin testcase by level, finds the lowest level that exercises each production unit, and names what stops a unit test reaching the units that only integration tests reach. It builds on `.planning/event-stream-reporting/research/integration-test-redundancy.md` (below, "the first analysis") and does not repeat its per-scenario verdicts. No test was run.

## Short answer

**The pyramid is inverted by time and flat by count.** Every plugin file is new on the branch, so the branch and the area as a whole are the same thing.

| Level | Testcases | Share | Recorded s | Share |
|---|---|---|---|---|
| Unit | 238 | 43% | 2.4 | 0.01% |
| Module | 21 | 4% | 0.9 | 0.00% |
| Integration | 288 | 52% | 21,113.1 | 99.98% |
| Contract | 2 | 0.4% | 0.3 | 0.00% |
| **Total** | **549** | | **21,116.7** | |

The ratio is 0.9 testcases below integration for each integration testcase, and about 1 s below integration for each 5,850 s of integration. 67 of the 288 integration testcases are in the unit test module: they write temp files.

Flagged production units:

| Kind | Units |
|---|---|
| No test below testkit integration | 16. Seven of them hold the plugin's own decisions: `TestCommand`, the `JvmTestModuleRun` class body, `JvmTestModuleInputs`, `EvaluatedTasks`, `ModuleSelection`, `ResolvedModuleSelector` and `ProcessExit`. The other nine are Mill shims, wiring or entry points. Together they are 788 of the plugin's 2,336 source lines. |
| Lowest level is real file IO in the unit test module | 5: `ConsolidatedOutputFile`, `ConsolidatedOutputFiles`, `EventLogFile`, `EventLogReader`, `WorkerRun` (450 lines) |
| Lowest level is module (real `Consolidation`) | 1: the `JvmTestModuleRun` companion. This is not a defect (§ 2.3). |
| Unit-tested, with a significant branch only a higher level reaches | 2: `OutputCapture`, `TestCommandArguments` |
| A branch that no test at any level reaches | 4 branches, in `FailFastOffEvaluator`, `ProcessExit` (2) and `ConsolidatedOutputFile` |

The findings that matter most for fixing the pyramid:

1. **41 of the unit module's 67 file-IO testcases need no production change.** `EventLogReaderSpec` and `WorkerRunSpec` create a temp file only so that they can pass `EventLogFile.at(file)`. `EventLogFile` is already a trait (`S/EventLogFile.scala:9-23`). An in-memory `EventLogFile` in test code moves those testcases to module level. One contract test of `EventLogFile.at` would then cover the file (§ 2.2).
2. **The plugin's orchestration has no test below Mill.** `TestCommand` and the `JvmTestModuleRun` class body already inject `now`, `systemProperty`, `eventLogFileAt`, `processHasExited`, `eventLogPollInterval` and `filesystemIgnoresCase`. No unit test can reach those seams, because the same constructors also take `Evaluator`, `TaskCtx`, `os.Path`, `Logger` and `JvmTestModuleInputs`, which are absent from the unit test classpath. R1–R6 of the first analysis give these units seams. Three branches in `JvmTestModuleRun`'s launchers (`:189`, `:204`, `:226`) stay in the Mill adapter even after R5 (§ 3).
3. **`ConsolidatedOutputFiles` needs a new seam.** It builds each `ConsolidatedOutputFile` itself (`S/ConsolidatedOutputFiles.scala:50-51`), so its own decisions are tested only through real files: which letter a file gets, skipping `-fP`, stopping a delete at the first failure, and the order of write failures. No refactor in R1–R10 covers it (§ 3).
4. **`ProcessExit` needs no refactor, only a test.** A unit test can call `hasExited` on `ProcessHandle.current()`. Its PID-reuse branch, and the branch for a platform that gives no start time, run in no test at any level (§ 2.4).

## Sources and path prefixes

- `S/` is `mill-plugin/plugin/src/org/scalatest/mill/`.
- `U/` is `mill-plugin/plugin/test/src/org/scalatest/mill/`.
- `IT/` is `mill-plugin/plugin/integration/src/org/scalatest/mill/`.
- `FX/` is `mill-plugin/plugin/integration/resources/`.
- **Unit report:** `mill-plugin/out/plugin/test/testForked.dest/test-report.xml`, written 2026-11-30 12:46, after `12817f89f`. It holds 327 testcases, 8.844 s and no failures.
- **Integration report, full run:** the first analysis § 1 gives 222 testcases and 21,107.9 s. That report has since been overwritten.
- **Integration report, now on disk:** `mill-plugin/out/plugin/integration/testForked.dest/test-report.xml`, written 2026-11-30 13:08. It holds 175 testcases, 16,752.7 s and 1 failure. It is a partial run: `MillBspServerSpec`, `MillOwnTestTasksSpec`, `ModulesOwnScalaTestArgumentsSpec` and `ClassGlobsAndFrameworkArgumentsAcrossModulesSpec` ran but recorded no testcase, and other specs recorded fewer testcases than the full run. Where this note needs a per-testcase integration time, it takes it from this report and says so.
- `main` has no `mill-plugin/`. `git diff --name-status main...HEAD -- mill-plugin` lists 255 files, all added: 53 production, 23 unit test, 68 integration source and 103 fixture files, plus build and documentation files.
- The build configures no coverage tool (`mill-plugin/build.mill`). Coverage below was found by reading the tests against the code, with codegraph and grep for references.

## 1. Shape

### 1.1 By level and suite style

A test is classed as module level where it wires plugin code to a real `org.scalatest.consolidation.Consolidation` and asserts through it, mostly through `U/ConsolidationUnderTest.scala:12-20`. A test that writes or reads a temp folder (`U/TemporaryFolder.scala:10-17`, `U/EventLogs.scala:19-20`) is integration, per the brief.

| Level | Where | Testcases | Recorded s | Style |
|---|---|---|---|---|
| Unit | unit module, 14 spec classes (§ 1.2) | 237 | 2.429 | programmer (`AnyWordSpec`) |
| Unit | `IT/EveryScenarioHasAnAreaTagSpec.scala:55` | 1 | 0.006 (on-disk report) | BDD |
| Module | `U/JvmTestModuleRunSpec.scala`, all but the two filesystem tests | 21 | 0.860 | programmer |
| Integration | unit module: `ConsolidatedOutputFileSpec`, `ConsolidatedOutputFilesSpec`, `EventLogReaderSpec`, `WorkerRunSpec` | 67 | 5.240 | programmer |
| Integration | integration module, all but `IT/EveryScenarioHasAnAreaTagSpec.scala:55` | 221 | 21,107.9 (full run) | 215 BDD, 6 programmer (`IT/HeaderPluginSpec.scala`, `AnyFreeSpec`) |
| Contract | `U/JvmTestModuleRunSpec.scala:294-317`, the real `filesystemIgnoresCase` that `JvmTestModuleRun` takes as a parameter | 2 | 0.315 | programmer |

- **Suite style.** All 19 unit spec classes are `AnyWordSpec`, and 32 of the 33 integration spec classes are `AnyFeatureSpec` with `GivenWhenThen`. So the BDD specs are all integration tests, apart from one in-memory scenario. `edc-bestpractice/scala/scalatest.md` § Integration tests use FreeSpec is met only by `IT/HeaderPluginSpec.scala`.
- **No integration test in the plugin is a contract test today.** No stub of a Mill seam exists for one to check. The first analysis § 5.1 names 12 tests to keep as each seam's contract test once the stubs exist.
- **`IT/EveryScenarioHasAnAreaTagSpec.scala:40` is integration** by the brief's rule, because it walks the class files on disk (`:28-36`). It records 1.048 s.
- **Lazily shared runs record near 0 s and are still integration.** For example, `IT/JsonOutputRootSpec.scala:78` records 0.021 s on the on-disk report because it shares `:23`'s run.

### 1.2 The unit module, by spec

| Spec (`U/`) | Testcases | s | Level | Why |
|---|---|---|---|---|
| `TestCommandArgumentsSpec` | 57 | 0.32 | Unit | |
| `ClassGlobSpec` | 55 | 0.47 | Unit | |
| `WorkerLayoutSpec` | 41 | 0.48 | Unit | |
| `TestCommandFailureSpec` | 19 | 0.21 | Unit | |
| `StreamLinesSpec` | 14 | 0.16 | Unit | |
| `OutputCaptureSpec` | 9 | 0.08 | Unit | |
| `EnglishListSpec` | 8 | 0.11 | Unit | |
| `RunArgumentsSpec` | 8 | 0.01 | Unit | |
| `ModuleCheckSpec` | 5 | 0.09 | Unit | |
| `ModuleScalaTestArgumentsSpec` | 5 | 0.14 | Unit | |
| `ThrownExceptionSpec` | 5 | 0.06 | Unit | builds Mill's `Result.SerializedException` through `mill-core-api-daemon`, which `mill-plugin/build.mill:58-64` adds to the unit test module |
| `ModuleFolderSpec` | 4 | 0.15 | Unit | |
| `EventLogLinesSpec` | 4 | 0.07 | Unit | |
| `FailedTaskSpec` | 3 | 0.07 | Unit | |
| `JvmTestModuleRunSpec` | 21 | 0.86 | Module | asserts through a real `Consolidation` and `HumanReadableWriter` |
| `JvmTestModuleRunSpec` | 2 | 0.32 | Contract | real temp folder (`:297`, `:309`) |
| `WorkerRunSpec` | 29 | 2.16 | Integration | every test takes a temp event log through `withWorkerRun`, `withEventLogFile` or `withTwoWorkerRuns` (`:105-112`), and runs a real reader thread over a real `Consolidation` |
| `EventLogReaderSpec` | 12 | 1.66 | Integration | every test is inside `withEventLogFile` (`:58` to `:186`) |
| `ConsolidatedOutputFileSpec` | 15 | 0.30 | Integration | real files and permissions. This is the file adapter's own test, and it is in the right place. |
| `ConsolidatedOutputFilesSpec` | 11 | 1.11 | Integration | every test is inside `withFolder` (`:22`) |

In each spec, the first testcase pays for class loading: for example, the first `ConsolidatedOutputFilesSpec` testcase records 0.696 s of the spec's 1.11 s. Moving the 67 testcases off the file system therefore saves little time. What it gains is the level, and the removal of the temp folders.

### 1.3 Fixture builds

`FX/` holds 20 fixture builds, 103 files and 1,291 lines, all added on the branch. There is one `build.mill` per fixture, and 80 of the files are Scala sources. Their only users are the integration specs, which name them through `IT/FixtureName.scala:7-26`. The first analysis § 8 covers what they cost.

## 2. Coverage of new code by level

### 2.1 No test below testkit integration

Every integration scenario runs `scalatest/test` through `TestCommandModule.test` and `TestCommand.run`, so each unit below is exercised by the integration specs. The "Integration seam" column gives the first analysis's contract seam, where one covers the unit's Mill half.

| Unit | Lines | Plugin decisions that only integration reaches | Integration seam |
|---|---|---|---|
| `TestCommand` (class and companion) | `S/TestCommand.scala:17-159` | the step order of `run` (`:123-132`); the jvm and non-jvm split, and failed checks versus cannot-run reasons (`:28-39`); each failed run task attaches its failure to its own module (`:61-63`); which failure wins after `consolidation.end` (`:64-71`); clearing the module folder (`:106-111`) | K:command-result, K:build-ctx, K:module-run-task, K:stdout-writer |
| `JvmTestModuleRun`, class body | `S/JvmTestModuleRun.scala:29-232` | batch or queue (`:57`); `startModule` before the workers and `endModule` after them (`:67`, `:73`); the event-log path and the runner argument (`:123`, `:139`); a queue worker in its group's folder runs on this thread (`:189`); an empty batch group gets an empty queue (`:204-208`); batch workers fork only where there is more than one group (`:226`); `Result` to `WorkerProcess` (`:112-116`) | K:worker-launch, K:discovery, K:worker-process-result |
| `JvmTestModuleRun.BatchSelector` | `S/JvmTestModuleRun.scala:239-248` | `toMill`. It is pure, but `EmptyQueue` holds `os.Path`. | K:worker-launch |
| `JvmTestModuleInputs` | `S/JvmTestModuleInputs.scala:11-97` | the log-level clamp (`:54`); `None` for `testReportXml` (`:50`); the reflective read of `aheadOfTimeDiscoveredTestClassesIfNeeded` (`:91-96`) | K:module-inputs |
| `EvaluatedTasks` | `S/EvaluatedTasks.scala:9-52` | the upstream walk (`:18-22`, `:30-35`); named tasks only (`:37-42`); `Failure` or `Exception`, then `strip` (`:44-51`) | K:evaluated-task-results |
| `ModuleSelection` | `S/ModuleSelection.scala:10-32` | no selector (`:21`); any failure fails the whole selection (`:24-28`); de-duplicating and sorting by name (`:12`, `:15`, `:31`) | K:module-resolve |
| `ResolvedModuleSelector` | `S/ModuleSelection.scala:34-49` | only test modules kept, so none means `NoTestModule` (`:41-44`); `Unresolved` with Mill's error (`:46-47`) | K:module-resolve |
| `ProcessExit` | `S/ProcessExit.scala:6-13` | an absent handle means the process has exited; PID reuse (`:9-11`) | none (§ 2.4) |
| `FailFastOffEvaluator` | `S/FailFastOffEvaluator.scala:14-50` | unwrapping proxies (`:42-47`); the missing-field check (`:22-24`); choosing a constructor (`:35-39`) | K:evaluator-execute |
| `ModuleCheckTask` | `S/ModuleCheckTask.scala:9-27` | resolving the runtime configuration without fetching artifacts (`:14-21`); mapping `retainedVersions` (`:23-26`) | K:module-check |
| `SelectedTestModule` | `S/SelectedTestModule.scala:9-14` | `name`; `isJvm` excludes Scala.js and Scala Native | K:module-resolve |
| `WorkerTaskCtx` | `S/WorkerTaskCtx.scala:7-39` | `workerStarting()` before the capture binds (`:21-24`); each forked body is captured (`:33-37`); the worker's own logger (`:12`) | K:worker-launch |
| `ModuleFolderTaskCtx` | `S/ModuleFolderTaskCtx.scala:5-8` | `dest` is the module folder | K:discovery |
| `DelegatingTaskCtx` | `S/DelegatingTaskCtx.scala:8-24` | none: it only forwards | none |
| `TestCommandModule` | `S/TestCommandModule.scala:11-38` | none: it injects `Instant.now` and `sys.props.get` (`:34`) | K:module-run-task |
| `scalatest` package alias | `mill-plugin/plugin/src/scalatest/package.scala:4` | none | K:plugin-header |

`TestCommand` and the `JvmTestModuleRun` class body hold most of the plugin's orchestration. The first analysis § 10 lists the same five pieces of logic from the integration side.

### 2.2 Lowest level is real file IO

| Unit | Lines | Tests | What needs the real file system |
|---|---|---|---|
| `EventLogReader` | `S/EventLogReader.scala:13-140` | `U/EventLogReaderSpec.scala`, 12 testcases | Nothing in the reader. It reads only through `EventLogFile` and `EventLogInput`. The sharing-violation retry is simulated anyway, by `U/EventLogs.scala:30-45`, which throws a synthetic `FileNotFoundException`. |
| `WorkerRun` | `S/WorkerRun.scala:12-156` | `U/WorkerRunSpec.scala`, 29 testcases | Nothing. It takes a concrete `EventLogReader` (`:16`), and the tests build that over `EventLogFile.at(file)`. |
| `EventLogFile`, `EventLogInput`, `StreamInput` | `S/EventLogFile.scala:9-44` | the two specs above, through `EventLogFile.at` | Yes. The reader relies on `readAvailable` giving an empty array at EOF (`:40`), and on a `FileInputStream` giving bytes appended after EOF. Only `U/EventLogReaderSpec.scala:122-134` shows the second, and only in passing. |
| `ConsolidatedOutputFiles` | `S/ConsolidatedOutputFiles.scala:11-59` | `U/ConsolidatedOutputFilesSpec.scala`, 11 testcases | No. Its own logic is the letter choice (`:53-57`), skipping `-fP`, the first-failure delete (`:19-20`), `aroundEachWrite` (`:33-36`) and the order of failures (`:38-41`). The files are `ConsolidatedOutputFile`'s concern. |
| `ConsolidatedOutputFile` | `S/ConsolidatedOutputFile.scala:12-45` | `U/ConsolidatedOutputFileSpec.scala`, 15 testcases | Yes. It is the file adapter: folder or file at the path, a parent that is a regular file, read-only and POSIX permissions, `CREATE_NEW` against a planted link, and UTF-8. |

`WorkerProcess` (`S/WorkerProcess.scala`) is tested only through the reader and `WorkerRun` specs. It is a four-case enum.

### 2.3 Lowest level is module

The `JvmTestModuleRun` companion (`S/JvmTestModuleRun.scala:234-326`) is tested in `U/JvmTestModuleRunSpec.scala` against a real `Consolidation`, apart from `filesystemIgnoresCase`.

- **This is acceptable.** `Consolidation` is in-memory, deterministic (`now = () => Instant.EPOCH`, `U/ConsolidationUnderTest.scala:12`) and the library's public API, not external infrastructure (`edc-bestpractice/bdd/cucumber-step-definitions.md` § Stubs for External Systems).
- **This companion is the plugin's best example of the learning at `.docs/learnings/mill-build-tooling.md:58-62`.** The decisions were moved out of the Mill-typed class into functions over plain values and the consolidation: `launcherOrReportFailure`, `reportNoTestResultForClassGlobs`, `layOutForkGroups` and `attachingDiscoveryOutput`.

### 2.4 Branches that only a higher level, or no level, exercises

**Only a higher level:**

- **`OutputCapture`'s per-stream order under concurrent writers** (`S/OutputCapture.scala:18-20`, `:59-64`). Only `IT/CapturedOutputSpec.scala:65` (2,000 lines per stream) exercises it. The first analysis § 1.3 gives the in-memory replacement. `stdoutPrintStream` and `AppendingStream` (`:22-26`, `:75-80`) are reached only at module level, through `attachingDiscoveryOutput`.
- **`TestCommandArguments.parse` with module selectors on both sides of an `-f` argument** (`S/TestCommandArguments.scala:43-54`). Only `IT/SeveralModuleSelectorsSpec.scala:71` exercises it (first analysis § 1.3).

**No test at any level:**

- **`FailFastOffEvaluator`'s missing-field check** (`S/FailFastOffEvaluator.scala:22-24`). It throws only on a Mill release whose `Execution` has no `failFast` field.
- **`ProcessExit`'s PID-reuse branch** (`S/ProcessExit.scala:11`). Integration runs never see a reused PID.
- **`ProcessExit` where `ProcessHandle.Info.startInstant` is empty** (also `:11`). Here `!contains` is true, so a live process counts as exited, and `EventLogReader` stops after one more read (`S/EventLogReader.scala:100-106`). No test shows what the reader does on such a platform.
- **`ConsolidatedOutputFile.deletePartlyWrittenFile` failing** (`S/ConsolidatedOutputFile.scala:43-44`). Only the message for that case is tested, at `U/TestCommandFailureSpec.scala:195`.

### 2.5 Units with unit tests and no flag

- **Tested by their own spec:** `AllowedFlag`, `ClassGlob`, `EnglishList`, `EventLogLines`, `FailedTask`, `ModuleCheck`, `ModuleFolder`, `ModuleScalaTestArguments`, `OutputCapture` (apart from § 2.4), `RunArguments`, `StreamLines`, `TestCommandArguments` (apart from § 2.4), `TestCommandFailure`, `ThrownException`, `WorkerLayout`, with `PlannedForkGroup`, `PlannedWorker`, `WorkerLayoutFailure` and `SharedProcessFolder`.
- **Tested through another unit's spec:**
  - `FrameworkArguments` and `OutputArgumentKind`: `U/TestCommandArgumentsSpec.scala:230`, `:324-411`.
  - `LineSplitter`: `U/StreamLinesSpec.scala`, `U/EventLogLinesSpec.scala`.
  - `PaddedIndex` and `ForkGroupLabel`: `U/WorkerLayoutSpec.scala`.
  - `OutputCharacters`, `OutputFile` and `OutputLetter`: `U/TestCommandArgumentsSpec.scala`, `U/ConsolidatedOutputFilesSpec.scala`.
  - `CannotRunReason`, `ModuleSelectorFailure`, `ModuleSelectorArgument` and `FailedModuleCheck`: `U/TestCommandFailureSpec.scala:78-140`.
  - `ResolvedDependency`, `Organization`, `ArtifactName` and `LibraryVersion`: `U/ModuleCheckSpec.scala`.
  - `TaskName`: `U/FailedTaskSpec.scala`.
  - `PathUnderModule`: `U/WorkerLayoutSpec.scala`.

## 3. Testability

The common blocker is that the plugin's unit test classpath has no Mill, os-lib or Coursier classes (`.docs/learnings/mill-build-tooling.md:58-62`; `mill-plugin/build.mill:44`). The first analysis § 1.8 explains why that blocks building Mill values, but not stubbing a seam over plain types.

| Unit | What stops a unit test | Injection point |
|---|---|---|
| `TestCommand` | The constructor is private and takes `Evaluator` and `TaskCtx` (`S/TestCommand.scala:17-25`). It also has statics and real file IO: `BuildCtx.workspaceRoot` (`:124`), `BuildCtx.withFilesystemCheckerDisabled` (`:44`, `:100`, `:126-127`), `BuildInfo.millVersion` (`:50`), `System.lineSeparator()` (`:126`), `ctx.log.streams.out` (`:45`), `Task.Anon` and `Task.ctx()` (`:83-90`), and `os.remove.all` and `os.makeDir.all` (`:108-109`). | **R1**, with **R2** for `clearedModuleFolder`. R1 injects `now`, the stdout line sink and the Mill version. Add the line separator to the values it injects. |
| `JvmTestModuleRun`, class body | The constructor takes `JvmTestModuleInputs`, `os.Path`, `TaskCtx` and `Logger` (`S/JvmTestModuleRun.scala:31-36`), so its injected functions (`:37-41`) are unreachable. It also uses `TestModuleUtil` (`:166`, `:177`, `:223`), `ZincOp.GetTestTasks` and the static `SystemStreams.current` (`:90-102`), `os.write.over` and `os.makeDir.all` (`:201`, `:207`), and `ctx.fork.blocking` and `Await.ready(…, Duration.Inf)` (`:72`). | **R5**. The launcher branches (`:189`, `:204`, `:226`) stay in the Mill adapter under R5. To give them a seam, extract each choice as a function over `PlannedForkGroup`, `PlannedWorker` and the number of fork groups, which are already Mill-free: "runs on this thread", "forks" and "needs an empty queue". `processEndedWith` (`:112-116`) maps a Mill `Result`, and K:worker-process-result covers it. |
| `JvmTestModuleRun.BatchSelector` | `EmptyQueue` holds `os.Path` (`:241`). | Hold `java.nio.file.Path`, and convert in `toMill`. This fits R5's "no `os.Path`". |
| `JvmTestModuleInputs` | It is a case class of Mill types: `PathRef`, `os.Path`, `TestReporter.LogLevel` and `InternalJvmWorkerApi` (`S/JvmTestModuleInputs.scala:11-31`). `task` reads a `TestModule`. | **R6** for the clamp. The rest is K:module-inputs. |
| `EvaluatedTasks` | It takes a Mill `Evaluator.Result` and keys a map by `Task` (`S/EvaluatedTasks.scala:9`, `:27`). `Task.inputs`, `Task.Named` and `ExecResult` all come from Mill. | **R3** |
| `ModuleSelection`, `ResolvedModuleSelector` | `evaluator.resolveModulesOrTasks` (`S/ModuleSelection.scala:39`), and `SelectedTestModule` wraps `TestModule & JavaModule`. | **R4**, with the first analysis's qualification 1 to R1 (modules as `ModuleName` or a type parameter) |
| `SelectedTestModule` | It wraps `TestModule`, and `isJvm` is an `isInstanceOf` test against Scala.js and Scala Native classes (`S/SelectedTestModule.scala:13`). | **R4**'s `ResolvedModule(name, isTestModule, isJvm)` |
| `ProcessExit` | Nothing stops a test. It calls the static `ProcessHandle.of`, which is JDK-only. | None needed. A unit test can use `ProcessHandle.current()`: its own PID and start time give "not exited", and its PID with another start time gives "exited". For the absent-handle and absent-start-time branches, inject `Long => Option[ProcessHandle]` or `Long => Option[(Boolean, Option[Instant])]`. |
| `FailFastOffEvaluator` | Reflection over Mill's `EvaluatorImpl` and `Execution` (`S/FailFastOffEvaluator.scala:16-40`). `Evaluator` is absent from the unit test classpath. | Extract a Mill-free `copyWithFailFastOff(execution: Product): AnyRef` (`:20-35`). A unit test can then run it over a test case class with a `failFast` field, and over one without that field, which reaches `:22-24`. Unwrapping proxies and constructing `EvaluatorImpl` stay under K:evaluator-execute. This is not in R1–R10. |
| `ModuleCheckTask` | It uses Coursier's `Resolution` and `BoundDep`, and `TestModule`'s tasks (`S/ModuleCheckTask.scala:14-26`). | K:module-check. The mapping at `:23-26` is too shallow to need a seam. |
| `WorkerTaskCtx` | `TaskCtx`, `Logger`, `os.Inherit` and `os.ProcessOutput` (`S/WorkerTaskCtx.scala:14-19`). | K:worker-launch. The learning says to test this wiring under testkit. |
| `ModuleFolderTaskCtx`, `DelegatingTaskCtx`, `TestCommandModule`, the package alias | Mill types only. They hold no logic beyond forwarding. | Their contract seams in § 2.1. No unit seam is worth adding. |
| `EventLogReader` | Nothing in production code. The tests choose a temp file. The reader starts its own daemon thread (`S/EventLogReader.scala:23-24`) and sleeps `pollInterval` (`:68`, `:89`, `:103`). `pollInterval` is injected, and the tests pass 1 ms. | None needed. Use an in-memory `EventLogFile` whose `exists` and bytes the test controls, and whose `open` can throw. This replaces `U/EventLogs.scala:19-45` for these specs. Keep one contract test of `EventLogFile.at` for EOF and for bytes appended after EOF. |
| `WorkerRun` | It takes the concrete, final `EventLogReader` (`S/WorkerRun.scala:16`). Its tests build that reader over a real file. | None needed: the in-memory `EventLogFile` above. Extracting a reader trait (`start`, `workerHasEnded`, `workerEndIsUnknown`, `awaitStreamEnd`) would let a test drive the reader's end state directly. It is optional. |
| `ConsolidatedOutputFiles` | It builds `ConsolidatedOutputFile(path, letter)` itself (`S/ConsolidatedOutputFiles.scala:50-51`), and `ConsolidatedOutputFile` does `java.nio.file.Files` IO. | Inject `(Path, OutputLetter) => target`, where the target has `delete(): Either[TestCommandFailure, Unit]` and `write(...): Either[OutputFileNotWritten, Unit]`. `U/ConsolidatedOutputFilesSpec.scala`'s 11 testcases then use a recording double, and `U/ConsolidatedOutputFileSpec.scala` stays as the file contract test. This is not in R1–R10. |

## Caveats

- **The integration figures mix two reports.** The full-run totals (222 testcases, 21,107.9 s) come from the first analysis, and that report is gone. The report on disk is a partial run of 175 testcases (16,752.7 s), with one failure at `IT/DiscoveryOutputAcrossModulesSpec.scala:67`: `beta.test.compile server launch failed (timeout was 1000`. That is a contention failure, not a test of plugin code.
- **Recorded integration times are wall times under contention.** The first analysis § 9 covers this. Unit-module times are dominated by class loading in each spec's first testcase.
- **The level of a testcase is judged from its spec's fixtures, not by running it.** `WorkerRunSpec` and `EventLogReaderSpec` are integration because every test makes a temp folder, even where the test never writes the file.
- **Calling the consolidation-backed tests module level is a judgement.** If `Consolidation` is counted as a plain collaborator, the 21 module testcases become unit tests, and the shape barely changes.
- **Line counts are raw file lines,** including imports and comments. They indicate weight, not coverage.
- **Coverage was read, not measured.** No coverage tool is configured. A branch marked as reached only by integration (§ 2.1, § 2.4) was checked by searching `U/` for a test that reaches it. A test that reaches a branch indirectly could have been missed.
- **Line numbers are at `7ac247174`.** `S/TestCommand.scala` and `S/JvmTestModuleRun.scala` changed after `77f62ad9e`, so some first-analysis line numbers in those files are off by one or two.
