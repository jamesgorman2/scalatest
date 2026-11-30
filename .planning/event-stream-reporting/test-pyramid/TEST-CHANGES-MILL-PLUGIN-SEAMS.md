# Mill plugin: seams and in-process tests

Entries MP-001 to MP-026 of [TEST-CHANGES-MILL-PLUGIN.md](TEST-CHANGES-MILL-PLUGIN.md), whose § Conventions defines the path prefixes and the two analyses cited here. They give the plugin's own decisions a seam that an in-process test can reach, add those tests, and move the unit module's file-system tests in memory.

## Consolidated output files

### MP-001 Give `ConsolidatedOutputFiles` a seam over its files

- **Subject** `S/ConsolidatedOutputFiles.scala`, `ConsolidatedOutputFiles` and `ConsolidatedOutputFiles.FileAndCharacters.from`.
- **Problem** No seam. The class builds each `ConsolidatedOutputFile` itself, so its own decisions are reachable only through real files: the letter each file gets, skipping `-fP`, stopping a delete at the first failure, `aroundEachWrite`, and the order of write failures.
- **End state** Refactor. The constructor takes `(Path, OutputLetter) => target`, where the target has `delete(): Either[TestCommandFailure, Unit]` and `write(...): Either[OutputFileNotWritten, Unit]`. `ConsolidatedOutputFile` is the production target. No refactor in R1-R10 covers this.
- **Source** Levels analysis, Short answer finding 3 and § 3 (`ConsolidatedOutputFiles` row).

### MP-002 Move `ConsolidatedOutputFilesSpec` in memory

- **Subject** `U/ConsolidatedOutputFilesSpec.scala`, all 11 testcases.
- **Problem** Out of place. Every testcase writes in a temp folder through `withFolder`, though the file IO is `ConsolidatedOutputFile`'s concern.
- **End state** Move. Each testcase drives `ConsolidatedOutputFiles` over a recording test double of the MP-001 target, with its name unchanged. The spec no longer uses `withFolder` or `TemporaryFolder`. MP-047 and MP-048 then delete or reduce the testcases that their moved scenarios repeat.
- **Depends on** MP-001.
- **Source** Levels analysis § 1.2, § 2.2.

### MP-003 Show that a filtering character on `-fJ` leaves the JSON output whole

- **Subject** `U/ConsolidatedOutputFilesSpec.scala`, a new testcase.
- **Problem** Missing. No test shows that `-fJc` writes every node. "write the same JSON output to each -fJ file" gives its second file only formatting characters, and its consolidation holds no succeeded test. `IT/TestCommandOutputFilesSpec.scala` "An -fJ with the character c writes the JSON output" checks only that the root holds the module `core.test`. The first analysis § 1.2 calls that scenario a duplicate of the unit test; on the code, it is not, and neither test asserts this rule.
- **End state** Add (solitary): over a consolidation holding a succeeded test, an `-fJc` file and an `-fJ` file hold the same JSON output. It is a testcase of its own, because MP-048 deletes "write the same JSON output to each -fJ file".
- **Depends on** MP-002.
- **Source** First analysis § 1.2, Other specs, row `…OutputFilesSpec.scala:193 (×3), :203`.

### MP-004 Keep `ConsolidatedOutputFileSpec` as the file adapter's contract test

- **Subject** `U/ConsolidatedOutputFileSpec.scala`, all 15 testcases.
- **Problem** None. The spec writes real files, so it is out of process, and the first analysis's kept set does not list it. Its subject is the file system's behaviour under `ConsolidatedOutputFile`: a folder or file at the path, a parent that is a regular file, permissions, `CREATE_NEW` against a planted link, and UTF-8. No test double can stand in for that behaviour, so this entry keeps the spec in the target set under the rule for an out-of-process test that an entry keeps ([SPECIFICATION.md](SPECIFICATION.md) § Test placement rules).
- **End state** Keep out-of-process, as the contract test of `ConsolidatedOutputFile`. The external surface is the file system through `java.nio.file.Files`. All 15 testcases stay. "fail on a file it has no permission to delete, and keep the file" is the file-system half of the Windows scenario that MP-048 moves: once moved, that scenario's target is a stub whose delete fails, so the scenario asserts only the test command's handling of the failure.
- **Source** Levels analysis § 1.2, § 2.2 (`ConsolidatedOutputFile` row).

### MP-005 Test a failed delete of a partly written output file

- **Subject** `S/ConsolidatedOutputFile.scala`, `ConsolidatedOutputFile.deletePartlyWrittenFile`.
- **Problem** Missing. No test at any level makes this delete fail. Only its message is tested, by `U/TestCommandFailureSpec.scala` "also name the failed delete of the partly written file".
- **End state** Add, to `U/ConsolidatedOutputFileSpec.scala`: an output that fails part way after the test removes write permission from the file's folder gives an `OutputFileNotWritten` whose `partlyWrittenFileDeleteFailure` holds the cause. The test assumes POSIX permissions, as the spec's folder-permission test does. The external surface is the file system's refusal to delete.
- **Depends on** MP-004.
- **Source** Levels analysis § 2.4.

## Event log file and reader

### MP-006 Move `EventLogReaderSpec` in memory

- **Subject** `U/EventLogReaderSpec.scala`, all 12 testcases; `U/EventLogs.scala`, `withEventLogFile`, `append`, `appendCompletedRun`, `openingAfterFailures` and `neverOpening`.
- **Problem** Out of place. Every testcase runs inside `withEventLogFile`, which makes a temp folder only so that the test can pass `EventLogFile.at(file)`. `EventLogFile` is already a trait.
- **End state** Move. Add an in-memory `EventLogFile` test double whose `exists`, appended bytes and `open` failures the test controls, and drive `EventLogReader` over it. The double replaces the temp-file helpers of `U/EventLogs.scala`.
- **Source** Levels analysis, Short answer finding 1, § 2.2, and § 3 (`EventLogReader` row).

### MP-007 Move `WorkerRunSpec` in memory

- **Subject** `U/WorkerRunSpec.scala`, all 29 testcases, through `withWorkerRun`, `withTwoEventLogFiles` and `withTwoWorkerRuns`.
- **Problem** Out of place. Every testcase builds its `EventLogReader` over `EventLogFile.at` on a temp file, though `WorkerRun` needs nothing from the file system.
- **End state** Move. Each `WorkerRunFixture` builds its reader over the MP-006 double. Extracting a reader trait from `EventLogReader` (levels analysis § 3, `WorkerRun` row) is optional and is not needed for this move.
- **Depends on** MP-006.
- **Source** Levels analysis § 2.2, § 3 (`WorkerRun` row).

### MP-008 Add a contract test of `EventLogFile.at`

- **Subject** `S/EventLogFile.scala`, `EventLogFile.at` and `EventLogFile.StreamInput`.
- **Problem** Missing. After MP-006 and MP-007, no test reads a real event log file. `EventLogReader` relies on `readAvailable` giving an empty array at end of file, and on a `FileInputStream` giving bytes appended after end of file. Today only `U/EventLogReaderSpec.scala` "keep reading events the run appends until the process exits" shows the second, in passing.
- **End state** Keep out-of-process (new): one unit-module test over a temp file. It shows that `exists` follows the file, that `readAvailable` gives an empty array at end of file, and that bytes appended after that are read next. The external surface is the file system through `FileInputStream`.
- **Depends on** MP-006, MP-007.
- **Source** Levels analysis § 2.2 (`EventLogFile` row), § 3 (`EventLogReader` row).

## Filesystem case check

### MP-009 Keep the filesystem case check's contract tests

- **Subject** `U/JvmTestModuleRunSpec.scala`, "Checking whether the filesystem ignores case when the folder exists should give whether a file is found under its name in upper case, and leave the folder empty" and "… when the folder is missing should give the failure, naming the IOException that caused it".
- **Problem** None. Both tests write in a temp folder, so they are out of process, and the first analysis's kept set does not list them. Their subject, `JvmTestModuleRun.filesystemIgnoresCase`, is the file system's case sensitivity, which no test double can stand in for, so this entry keeps them in the target set under the rule for an out-of-process test that an entry keeps ([SPECIFICATION.md](SPECIFICATION.md) § Test placement rules). Every other caller already takes the check as a parameter.
- **End state** Keep out-of-process, as the contract test of `filesystemIgnoresCase`. The external surface is the file system under the module folder.
- **Source** Levels analysis § 1.1, § 1.2 (`JvmTestModuleRunSpec` contract row).

## Process exit

### MP-010 Give `ProcessExit` a seam over the process lookup

- **Subject** `S/ProcessExit.scala`, `ProcessExit.hasExited`.
- **Problem** No seam. `hasExited` calls the static `ProcessHandle.of`, so no test can give it an absent handle or a live process with no start time.
- **End state** Refactor. `hasExited` takes a lookup `Pid => Option[ProcessState]`. `Pid` is `org.scalatest.consolidation.Pid`. `ProcessState` is `final case class ProcessState(alive: Boolean, startTime: Option[Instant])`. Given a PID that no OS process has, the lookup gives `None`. The production lookup is built on `ProcessHandle.of`.
- **Source** Levels analysis § 3 (`ProcessExit` row).

### MP-011 Test every branch of `ProcessExit`

- **Subject** `S/ProcessExit.scala`, `ProcessExit.hasExited`.
- **Problem** Missing. The PID-reuse branch and the empty-start-time branch run in no test at any level. The absent handle runs only in integration.
- **End state** Add.
  - Solitary, over a stub lookup:
    - `None` from the lookup gives exited;
    - a dead process gives exited;
    - a live process with another start time (PID reuse) gives exited;
    - a live process with no start time gives exited;
    - a live process with the same start time gives not exited.
  - Sociable, over the production lookup and `ProcessHandle.current()`: the test JVM's own PID and start time give not exited, and its PID with another start time gives exited.
  - The empty-start-time case pins today's behaviour: a live process counts as exited, and `EventLogReader` then stops after one more read.
- **Depends on** MP-010.
- **Source** Levels analysis, Short answer finding 4, § 2.4.

## Fail-fast-off evaluator

### MP-012 Extract the copy of Mill's execution with `failFast` off

- **Subject** `S/FailFastOffEvaluator.scala`, `FailFastOffEvaluator.from`.
- **Problem** No seam. The `failFast` lookup, the missing-field check and the copy run only by reflection over Mill's `EvaluatorImpl` and `Execution`, which the unit test classpath lacks. The missing-field check runs in no test at any level.
- **End state** Refactor. Extract a Mill-free `copyWithFailFastOff(execution: Product): AnyRef` holding the field lookup, the `IllegalStateException` for a missing field, the replacement with `FALSE` and the widest-constructor copy. Unwrapping proxies and building `EvaluatorImpl` stay in `from`, under K:evaluator-execute (MP-033). No refactor in R1-R10 covers this.
- **Source** Levels analysis § 2.4, § 3 (`FailFastOffEvaluator` row).

### MP-013 Test the copy with `failFast` off

- **Subject** `copyWithFailFastOff` (MP-012).
- **Problem** Missing, as MP-012 says.
- **End state** Add (solitary). Over a test case class with a `failFast` field, the copy has `failFast` false and every other field equal. Over a case class without one, the copy throws `IllegalStateException` naming the class.
- **Depends on** MP-012.
- **Source** Levels analysis § 2.4, § 3 (`FailFastOffEvaluator` row).

## Test command orchestration

### MP-014 R1: move the test command's steps into a Mill-free class

- **Subject** `S/TestCommand.scala`: `TestCommand.run`, `TestCommand.checkAndRunTests`, `TestCommand.runTests`, and the companion's `ModuleTask`, `CheckedModule` and `RunnableModule`.
- **Problem** No seam. The constructor is private and takes `Evaluator` and `TaskCtx`, so the step order, the JVM and non-JVM split, failed checks against cannot-run reasons, per-module failures and which failure wins after `consolidation.end` are reached only through Mill.
- **End state** Refactor, R1, with the first analysis's qualification 1 to R1 (modules as `ModuleName` or a type parameter). The class also takes the line separator in place of `System.lineSeparator()`. Its output files are the MP-001 `ConsolidatedOutputFiles`, so an in-process test passes a recording target.
- **Depends on** MP-001.
- **Source** First analysis § 6 (R1), § 10; levels analysis § 2.1, § 3 (`TestCommand` row).

### MP-015 R2: put clearing a module folder behind the R1 class

- **Subject** `S/TestCommand.scala`, `TestCommand.clearedModuleFolder`.
- **Problem** No seam. It calls `os.remove.all` and `os.makeDir.all` inside the Mill-typed class.
- **End state** Refactor, R2, changed so that no in-process test touches a folder: the R1 class takes clearing a module's folder as an injected operation, and in-process tests record which modules are cleared and when. The production operation removes and recreates the folder over `java.nio.file.Path`. As the first analysis § 6 words R2, its unit test would clear a real folder, which is out of process.
- **Depends on** MP-014.
- **Source** First analysis § 6 (R2); levels analysis § 3 (`TestCommand` row).

### MP-016 Add a contract test of clearing a module folder

- **Subject** The production clearing operation of MP-015.
- **Problem** Missing. After MP-055 moves the two scenarios that clear a real folder in memory, no test shows that the operation empties a folder.
- **End state** Keep out-of-process (new): one unit-module test over a temp folder, showing that a leftover file is gone and the folder exists, empty. The external surface is the file system; a double would only restate the deletion.
- **Depends on** MP-015.
- **Source** First analysis § 6 (R2).

### MP-017 Test the test command's own decisions

- **Subject** The R1 class of MP-014.
- **Problem** Missing. Only integration reaches these decisions today, and no scenario moved by MP-054 to MP-056 states all of them.
- **End state** Add (solitary, over a stub of the R1 trait and a real `Consolidation`):
  - the step order: parse, delete the output files, select the modules, check them, clear their folders, run them, end the consolidation, write the outputs;
  - a module that is not a JVM module gives `CannotRunReason.NotJvm`;
  - cannot-run reasons and failed checks are sorted by module name;
  - a failed check attaches its failure to its own module, and the other modules still run;
  - a failed run task attaches its failure to its own module only;
  - a write failure wins over failing modules, and no failure gives success.
- **Depends on** MP-014, MP-015.
- **Source** First analysis § 10; levels analysis § 2.1 (`TestCommand` row).

## Evaluated tasks

### MP-018 R3: walk upstream tasks over plain values

- **Subject** `S/EvaluatedTasks.scala`, `EvaluatedTasks.valueOrFailure`, `failedAtOrUpstreamOf` and `atOrUpstreamOf`.
- **Problem** No seam. The class takes Mill's `Evaluator.Result` and keys its map by `Task`.
- **End state** Refactor, R3. `of`, `nameOf` and `errorOf` stay in the Mill adapter, under K:evaluated-task-results (MP-031, MP-033).
- **Source** First analysis § 6 (R3); levels analysis § 3 (`EvaluatedTasks` row).

### MP-019 Test the upstream walk

- **Subject** The Mill-free walk of MP-018.
- **Problem** Missing. Only integration reaches the walk.
- **End state** Add (solitary): a task's own failure is named; a failure upstream is found through `inputs`; a task reached by two paths is visited once; an unnamed failing task gives a failure without a name; a successful task gives its value.
- **Depends on** MP-018.
- **Source** First analysis § 10; levels analysis § 2.1 (`EvaluatedTasks` row).

## Module selection

### MP-020 R4: resolve module selectors through a plain function

- **Subject** `S/ModuleSelection.scala`, `ModuleSelection` and `ResolvedModuleSelector`; `S/SelectedTestModule.scala`, `SelectedTestModule`.
- **Problem** No seam. Selection calls `evaluator.resolveModulesOrTasks`, and `SelectedTestModule` wraps a Mill `TestModule`.
- **End state** Refactor, R4, with `ResolvedModule[M](name, testModule: Option[M], isJvm)`, where `M` is the module handle and `testModule` holds it only for a test module. Selection then gives each selected module's handle without a downcast in the adapter. The Mill adapter, `MillModuleSelection`, keeps `resolveModulesOrTasks` and the `isInstanceOf` tests behind `testModule` and `isJvm`, under K:module-resolve (MP-032). `SelectedTestModule` is deleted.
- **Source** First analysis § 6 (R4); levels analysis § 3 (`ModuleSelection` and `SelectedTestModule` rows).

### MP-021 Test module selection

- **Subject** `ModuleSelection` after MP-020.
- **Problem** Missing. Only integration reaches selection.
- **End state** Add (solitary, over a stub `resolve`): no selector gives `NoModuleSelector`; any failing selector fails the whole selection and every failing selector is named; a selector resolving to no test module gives `NoTestModule`; an unresolved selector carries Mill's error; modules are de-duplicated and sorted by name, overall and per selector.
- **Depends on** MP-020.
- **Source** Levels analysis § 2.1 (`ModuleSelection` and `ResolvedModuleSelector` rows).

## Module run

### MP-022 R5: run a module's workers over a plain launcher

- **Subject** `S/JvmTestModuleRun.scala`, the `JvmTestModuleRun` class body and `JvmTestModuleRun.BatchSelector`.
- **Problem** No seam. The constructor takes `JvmTestModuleInputs`, `os.Path`, `TaskCtx` and `Logger`, so its injected functions are unreachable; `BatchSelector.EmptyQueue` holds `os.Path`.
- **End state** Refactor, R5. `BatchSelector.EmptyQueue` holds `java.nio.file.Path` and converts in `toMill`. `processEndedWith` stays in the Mill adapter, under K:worker-process-result (MP-034).
- **Source** First analysis § 6 (R5); levels analysis § 3 (`JvmTestModuleRun` and `BatchSelector` rows).

### MP-023 Extract the launchers' choices

- **Subject** `S/JvmTestModuleRun.scala`, `QueueLauncher.launch`, `BatchLauncher.layOut` and `BatchLauncher.launch`.
- **Problem** No seam. Three choices stay in the Mill adapter even after R5: a queue worker in its fork group's folder runs on this thread; an empty batch fork group gets an empty queue; batch workers fork only where there is more than one fork group.
- **End state** Refactor. Extract each choice as a function over `PlannedForkGroup`, `PlannedWorker` and the number of fork groups. No refactor in R1-R10 covers this.
- **Depends on** MP-022.
- **Source** Levels analysis § 2.1 and § 3 (`JvmTestModuleRun` rows).

### MP-024 Test the module run's own decisions

- **Subject** The R5 class body (MP-022) and the choices of MP-023.
- **Problem** Missing. Only integration reaches them.
- **End state** Add (sociable, over a stub launcher and a real `Consolidation`): `testBatchFrameworkTasks` chooses batch or queue; `now()` is taken and `startModule` called before any worker starts, and `endModule` after every worker ends; each worker's event log is in its `processFolder`, and its runner argument names that file. Add (solitary) one test per MP-023 choice.
- **Depends on** MP-022, MP-023.
- **Source** First analysis § 10; levels analysis § 2.1 (`JvmTestModuleRun` row).

## Worker log level

### MP-025 R6: clamp the worker log level over plain values

- **Subject** `S/JvmTestModuleInputs.scala`, `JvmTestModuleInputs.testModuleUtil`, the `testLogLevel` argument.
- **Problem** No seam. The clamp to `Info` compares Mill's `TestReporter.LogLevel` values inside a case class of Mill types.
- **End state** Refactor, R6.
- **Source** First analysis § 6 (R6); levels analysis § 3 (`JvmTestModuleInputs` row).

### MP-026 Test the log-level clamp

- **Subject** The function of MP-025.
- **Problem** Missing. Only `IT/CapturedOutputSpec.scala` "At testLogLevel Debug, …" reaches the clamp.
- **End state** Add (solitary): a level below `Info` gives `Info`; `Info` and every level above it are unchanged.
- **Depends on** MP-025.
- **Source** First analysis § 1.4, `CapturedOutputSpec.scala:111` row.
