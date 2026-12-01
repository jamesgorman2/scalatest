# Test changes: emitter seams and units

Part of [TEST-CHANGES-EMITTER.md](TEST-CHANGES-EMITTER.md). Sources and path prefixes are defined in [TEST-CHANGES-EMITTER.md](TEST-CHANGES-EMITTER.md) § Sources and paths.

## Launcher seams

### EM-001 Inject the start of the event log into the launchers (R7)

- **Subject:** `J/tools/Framework.scala` `Framework.runner`; `J/tools/Runner.scala` `Runner.runOptionallyWithPassFailReporter`, the method that `Runner.run` calls.
- **Problem:** No seam. Both methods call the static `TestEventLogEmitter.startedIfGiven(Option[String])`, which reads `ProcessHandle` and writes a file. Each launcher decides its default reporter, rejects `-g`, and ends the log when it fails part-way, before or around that call. A test reaches those decisions only through a temporary file. `Runner` also reads each file of suites to run again through the static `Memento.readFromFile`, so a test of a missing file asks the file system for it.
- **End state:** Refactor (R7). Each method gains a `private[scalatest]` overload that takes `Option[String] => Option[TestEventLogEmitter]` in place of `startedIfGiven`. The public entry points pass `TestEventLogEmitter.startedIfGiven`. The consolidation library's in-process `Framework` runs use the same overload. `Runner`'s overload also takes the reader of a file of suites to run again (`-A`), `String => List[Memento]`, in place of `Memento.readFromFile`, and passes it through `Runner.doRunRunRunDaDoRunRun` to `Runner.readMemoryFiles`. The public entry point passes `Memento.readFromFile`.
- **Depends on:** none
- **Source:** first analysis § 6, R7; emitter analysis § 3, the `Framework.runner` and `Runner.run` rows.

### EM-002 Extract the event-log choice under remote arguments (R8)

- **Subject:** `J/tools/Framework.scala` `Framework.runner`, the choice of `testEventLogFile` from the event-log argument and `remoteArgs`.
- **Problem:** No seam. The choice is written inline. Remote arguments also make `Framework` build a socket reporter while it constructs the runner, so a test of the choice must open a `ServerSocket`.
- **End state:** Refactor (R8). Extract the choice as a pure function of the event-log argument and the remote arguments.
- **Depends on:** none
- **Source:** first analysis § 6, R8.

## In-memory run helpers

### EM-003 Add the in-memory run helpers

- **Subject:** `E/TestEventLogRuns.scala` `TestEventLogRuns` (`launched`, `eventsReportedWhenLaunched`, `frameworkRunner`, `runnerRun`); `E/TemporaryEventLog.scala`.
- **Problem:** Repeated setup. Every run scenario reads its event log from a launch that creates a temporary folder and file. The Labels group alone makes 53 such launches.
- **End state:** Share setup. Add four helpers. Each returns the lines that a `TestEventLogEmitter.appendingTo` emitter wrote, and the events that the run's reporters received.
  - The Framework mock, `runThroughSuiteRunner`: a helper that stands in for `Framework#ScalaTestRunner` at the emitter seam, the edge where reported events enter `TestEventLogEmitter`. A suite instance runs through `SuiteRunner` with the hand-off and start of an `appendingTo` emitter, as `E/SuiteRegistrationSitesSpec.scala` does. The Framework mock takes a `Filter` and a config map. It copies by hand the part of `Framework#ScalaTestRunner`'s wiring between the suites and the emitter: it hands the emitter the run events that `Framework` sends, gives the suite one `Stopper` for the run only where the Framework mock has an emitter, ends the run with `RunStopped` where a stop was requested through that `Stopper`, and reports the suite's events through a `SuiteSortingReporter`.
  - `Framework#ScalaTestRunner`: built with `Some(appendingTo(…))` or `None` and the slowpoke parameters, then its tasks are executed.
  - `Runner.doRunRunRunDaDoRunRun`: the overload that takes `handOffToTestEventLog` and `startOfTopLevelSuite`. The helper gives it suites as `SuiteParam`s, the test's class loader, and a `DispatchReporter` with the hand-off registered, as `Runner.run` wires it. `E/DispatchReporterHandOffSpec.scala` already builds a `DispatchReporter`.
  - The structure seam: `SuiteStructure.read(suite, filter)` is passed to an `appendingTo` emitter's `addTopLevelSuite`. `TestEventLogEncoder.structure` takes nodes, not a `SuiteStructure`, so the first analysis's chain from `read` to `structure` must go through `addTopLevelSuite`.

  `TemporaryEventLog` stays only for the tests of the target set.

  These tests run a real `Framework#ScalaTestRunner` whose events reach a real `TestEventLogEmitter`, so they catch a drift of the Framework mock from `Framework` ([SPECIFICATION-DECISIONS.md](SPECIFICATION-DECISIONS.md) § "A scenario of a build tool's run whose rule belongs to the emitter …"). Each must stay, and must keep running a real `Framework#ScalaTestRunner`:
  - `E/TestEventLogRunSpec.scala` "The events of a build tool's run that fall outside every suite are assigned to the run" (EM-028), in process. It checks the run events that `Framework` hands the emitter.
  - `E/TestEventLogRunSpec.scala` "A build tool's run whose suite requests a stop ends the events assigned to the run with RunStopped" (EM-028), in process. It checks that a stop requested through the `Stopper` that `Framework` keeps for the run makes `Framework` end the run with `RunStopped`.
  - `E/TestEventLogNodeEventsSpec.scala` "A test writes to both streams" (EM-037), out of process. It runs `Framework.runner`, the public entry point, in a JVM of its own onto a real event-log file. It compares the whole event log line by line: the run's start, `RunStarting`, the suite's structure, the suite's and the test's events, `RunCompleted` and the run's end.
  - `E/TestEventLogNodeEventsSpec.scala` "Nested suites sit under the suite that nests them" (EM-021), in process. Its reporter step states the order in which the `SuiteSortingReporter` of `Framework` tells the reporters the run's suite events: each nested suite's events after the `SuiteCompleted` of the suite that nests it.

  `E/FrameworkStopSpec.scala`'s tests with the emitter off (EM-027) check the `Stopper` of a `Framework#ScalaTestRunner` that has no emitter: a stop that one suite requests does not stop the suites after it.
- **Depends on:** none
- **Source:** first analysis § 4, the emitter seam and the structure seam; § 8 item 5; emitter analysis § 3.

## TestEventLogEmitter

### EM-004 Move the emitter start tests that need no file

- **Subject:** `E/TestEventLogEmitterStartSpec.scala`: "appends it as one line assigned to the run"; "writes that the run ended completed after a RunCompleted"; "writes that the run ended stopped after a RunStopped"; "writes that the run ended aborted after a RunAborted"; "writes nothing handed to it afterwards"; "does not throw, and ends the event log before that event"; "saying why, and creates no file, where the JVM has no ProcessHandle".
- **Problem:** Out of place. Each test writes a temporary file, but asserts only what the emitter writes.
- **End state:** Move to `E/TestEventLogEmitterSpec.scala`, over `TestEventLogEmitter.appendingTo` with a `RecordingEventLog`. The ProcessHandle test calls `TestEventLogEmitter.startedIfGiven(Some(path), throw …)` with a path in a folder that does not exist. If the start reached the file system, it would throw `NoSuchFileException` in place of the expected message.
- **Depends on:** none
- **Source:** first analysis § 4.1, I row; emitter analysis § 2.3; § 3, the row "`TestEventLogEmitter`: the run-end line after the closing event".

### EM-039 Delete the emitter tests of the run-end line

- **Subject:** `E/TestEventLogEmitterSpec.scala`, under "handed the event that closes the run": "write that the run ended completed after a RunCompleted"; "write that the run ended stopped after a RunStopped"; "write that the run ended aborted after a RunAborted".
- **Problem:** Duplicate. Each test asserts that the emitter writes the closing event's line and then the run-end line of that event's outcome. The `E/TestEventLogRunSpec.scala` scenarios listed under End state assert the same. The first analysis § 4.1, I row, rates these tests S. The code shows that they are duplicates.
- **End state:** Delete. These `E/TestEventLogRunSpec.scala` scenarios still test the rule:
  - "A build tool's runner relays a sub-process's RunStopped and still ends its event log with its own RunCompleted", which EM-028 moves to `ScalaTestRunner`, asserts the whole event log, which ends with the `RunCompleted` line and then the line that the run ended completed.
  - "The command-line runner, given a suite by name, writes the suite's structure and events between the run's events", which EM-032 moves to `doRunRunRunDaDoRunRun`, asserts a whole event log that ends with the same two lines.
  - "A run by the command-line runner given … ends aborted", which EM-034 moves to the R7 overloads, asserts the whole event log: the run's start, the `RunAborted` line, and then the line that the run ended aborted.
  - "A run of a suite mixing in StopOnFailure whose first test fails, launched by a build tool, ends stopped", which EM-028 moves to `ScalaTestRunner`, asserts that the event log's last line is the line that the run ended stopped. It does not assert the line before it.

  `TestEventLogEmitter.append` writes the closing event's line and the run-end line in one `synchronized` block on the emitter, whatever the outcome. So the stopped outcome's two lines come in the same order that the completed and aborted scenarios prove.
- **Depends on:** EM-004
- **Source:** first analysis § 4.1, I row; emitter analysis § 2.3, the `TestEventLogEmitter` row.

### EM-005 Unit-test ending and starting the event log

- **Subject:** `T/TestEventLogEmitter.scala` `TestEventLogEmitter.endedAfter`, `TestEventLogEmitter.endedIfThrownBy` and `TestEventLogEmitter.startedIfGiven(Option[String], => ProcessIdentity)`.
- **Problem:** Missing. Only the launches reach these three methods.
- **End state:** Add solitary unit tests to `E/TestEventLogEmitterSpec.scala`, over an `appendingTo` emitter:
  - `endedAfter` closes the log after a body that returns, and after a body that throws, and it rethrows.
  - `endedIfThrownBy` closes the log and rethrows when the body throws, and leaves the log open when the body returns.
  - Both do nothing for `None`.
  - `startedIfGiven(None, …)` returns `None` without reading the process identity.
- **Depends on:** none
- **Source:** emitter analysis § 2.3; § 3, the `endedAfter`, `endedIfThrownBy` row.

### EM-006 Add a contract test that a closed event-log file can be moved

- **Subject:** `E/TestEventLogEmitterStartSpec.scala`, a new test.
- **Problem:** Missing. The first analysis § 5.2 says that K:event-log-file covers "a closed log can be moved", but neither of its kept tests moves a file. Only two `E/TestEventLogRunSpec.scala` scenarios move one. They are "A build tool's runner that fails at construction leaves an event log that holds only the run's start" and "A build tool's runner whose done() is interrupted while it waits for a sub-process's events closes its event log". EM-028 and EM-034 move both of them into memory.
- **End state:** Keep out-of-process (a new member of the target set). An emitter started on the file system is told that its run ends (`endWithoutRunEnded`), then `Files.move` moves its file. The external surface is the operating system's file locking: Windows refuses to move a file that a process holds open. No test double can show it.
- **Depends on:** none
- **Source:** first analysis § 5.2, K:event-log-file.

### EM-007 Keep the tests of file-system and JVM semantics

- **Subject:** `E/TestEventLogEmitterStartSpec.scala`: "has written the run's PID and start time as the event log's one line"; "leaves the event log file as the only file of its folder"; "replaces a file an earlier run left under the event log's name"; "replaces a temporary file an earlier run left behind"; "writes that event and those handed to it afterwards"; "and creates no event log file, where it cannot write its temporary file"; "without writing to the link's target, where its temporary file's path is a symbolic link"; "where its event log's folder does not exist".
- **Problem:** None. Each test is a member of the target set.
- **End state:** Keep out-of-process.
- **Depends on:** none
- **Source:** first analysis § 7, sbt projects; § 4.1, I row.

## RegisteredSuite and SuiteNodeTable

### EM-009 Unit-test RegisteredSuite's node placement

- **Subject:** `T/RegisteredSuite.scala` `RegisteredSuite`: `fixNode`, `addNewNode`, the private `placeBy` they call, and `tryClaimSuiteIdRead`.
- **Problem:** Missing. Only sociable tests that run real suites through the emitter reach these branches, so one defect fails many of those tests.
- **End state:** Add solitary unit tests on `new RegisteredSuite(TestEventLogEmitter.appendingTo(…), suite, None)`, each called inside `emitter.synchronized`, as `E/StructureWrapperSpec.scala` builds one. They cover fixing the node, placing a nested node and a new node, and claiming the suite-ID read and the suite-name read once. The branches that need several threads stay with the sociable tests.
- **Depends on:** none
- **Source:** emitter analysis § 2.3, the `RegisteredSuite` row; § 3, the `RegisteredSuite`, `SuiteNodeTable` row.

### EM-010 Unit-test SuiteNodeTable's execution numbering

- **Subject:** `T/SuiteNodeTable.scala`: `Execution`, `NodeExecutions`, `SuiteNodeTable.executionPathAbove`, `SuiteNodeTable.takeExecutionForStartingRun` and `SuiteNodeTable.filterKeepingEarlier`.
- **Problem:** Missing. Only `E/SuiteEventHandOffSpec.scala`, which runs real suites, reaches the execution numbering.
- **End state:** Add solitary unit tests on `SuiteNodeTable.ofTopLevelSuite(emitter, structure, index)`, each called inside `emitter.synchronized`. They cover the numbering of a node's executions, the execution path above a node, the execution that a starting run takes, and `filterKeepingEarlier`, which keeps the verdict that the first structure gave a test over a new one.
- **Depends on:** none
- **Source:** emitter analysis § 2.3, the `SuiteNodeTable` row; § 3, the `RegisteredSuite`, `SuiteNodeTable` row.

## Engine

### EM-011 Unit-test a registration failure held until first use

- **Subject:** `J/Engine.scala` `Engine.throwFailureOfRegistrationAheadOfFirstUse`, as `RefSpecLike` and the path engine call it.
- **Problem:** Missing. Only the `E/TestEventLogStructureSpec.scala` launches "A build tool runs …" and "… runs …" in the Feature "Each suite's structure" reach it.
- **End state:** Add a sociable unit test to `E/SuiteStructureSpec.scala`. `SuiteStructure.read` throws, as its registration did, the `NotAllowedException` for each of `samples.ThrowingScopeRefSpec`, `samples.ThrowingSecondScopePathFunSpec` and `samples.ThrowingSecondScopePathFreeSpec`.
- **Depends on:** none
- **Source:** emitter analysis § 2.3, the `Engine` row; § 3, the `Engine.throwFailureOfRegistrationAheadOfFirstUse` row.

## Line-separator edits

### EM-012 Assert the line-separator edits in Checkpoints and ReporterFactory

- **Subject:** `J/Checkpoints.scala` `Checkpoints.Checkpoint.reportAll`; `J/tools/ReporterFactory.scala` `ReporterFactory.getCustomReporter`; `dotty/scalactic/src/main/scala/org/scalactic/anyvals/RegexStringMacro.scala`, and its Scala 2 twin in `jvm/scalactic-macro`.
- **Problem:** Missing. Each unit now joins its message with `Prettifier.lineSeparator`, and no test asserts the joined text. `JT/CheckpointsSpec.scala` checks each line with `include`. The emitter analysis § 3, the line-separator row, says that a test can assert each edit's text. The compile error that `RegexString` gives for an invalid regex never holds the text that the Scala 3 `RegexStringMacro` joins. `RegexStringMacro.apply` adds the regex's error message to its compile error only where `value.asTerm` matches `Literal`. `value.asTerm` never matches `Literal`, because `RegexString.apply` passes `value` as an `inline` parameter.
- **End state:** Add solitary unit tests that assert each message against `Prettifier.lineSeparator`:
  - `reportAll`'s message for two failed checkpoints, in `JT/CheckpointsSpec.scala`;
  - `getCustomReporter`'s message for a reporter class that does not exist, in a new spec in `JT/tools/`.

  Neither the Scala 3 nor the Scala 2 `RegexStringMacro` gets a test. Matching the Scala 3 macro on `value.asTerm.underlyingArgument`, as `CompileTimeAssertions.ensureValidStringLiteral` does, would make the joined text reachable. That match would also change the compile error that users see, which [SPECIFICATION.md](SPECIFICATION.md) § Scope rules out. The Scala 2 macro is compiled only by the Scala 2 build, which `test-all.sh` does not run. Each test that this entry adds tells the new text from the old only on Windows.
- **Depends on:** none
- **Source:** emitter analysis § 2.4; § 3, the line-separator row.

### EM-013 Assert MasterRunner's summary separator on Scala.js and Scala Native

- **Subject:** `js/core/src/main/scala/org/scalatest/tools/MasterRunner.scala` and `native/core/src/main/scala/org/scalatest/tools/MasterRunner.scala`, the summary that `MasterRunner.done` returns.
- **Problem:** Missing. No test asserts that the summary joins its fragments with `Prettifier.lineSeparator`.
- **End state:** Add a solitary unit test of `MasterRunner.done`'s summary, which asserts that its lines are joined with `Prettifier.lineSeparator`. The test goes in a test source that only `scalatestTestDottyJS` and `scalatestTestDottyNative` compile. `GenScalaTestDotty.genTestJS` and `genTestNative` (`project/GenScalaTestDotty.scala`) generate those projects' tests from `jvm/scalatest-test`, which has no such source today. On Scala.js the separator is `"\n"`, so only Scala Native on Windows tells the new text from the old.
- **Depends on:** none
- **Source:** emitter analysis § 2.4; § 3, the line-separator row.
