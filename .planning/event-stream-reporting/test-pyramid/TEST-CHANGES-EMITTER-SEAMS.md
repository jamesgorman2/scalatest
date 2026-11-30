# Test changes: emitter seams and units

Part of [TEST-CHANGES-EMITTER.md](TEST-CHANGES-EMITTER.md). Sources and path prefixes are defined in [TEST-CHANGES-EMITTER.md](TEST-CHANGES-EMITTER.md) § Sources and paths.

## Launcher seams

### EM-001 Inject the start of the event log into the launchers (R7)

- **Subject:** `J/tools/Framework.scala` `Framework.runner`; `J/tools/Runner.scala` `Runner.runOptionallyWithPassFailReporter`, the method that `Runner.run` calls.
- **Problem:** No seam. Both methods call the static `TestEventLogEmitter.startedIfGiven(Option[String])`, which reads `ProcessHandle` and writes a file. Each launcher decides its default reporter, rejects `-g`, and ends the log when it fails part-way, before or around that call. A test reaches those decisions only through a temporary file.
- **End state:** Refactor (R7). Each method gains a `private[scalatest]` overload that takes `Option[String] => Option[TestEventLogEmitter]` in place of `startedIfGiven`. The public entry points pass `TestEventLogEmitter.startedIfGiven`. The consolidation library's in-process `Framework` runs use the same overload.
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
  - The emitter seam: a suite instance runs through `SuiteRunner` with the hand-off and start of an `appendingTo` emitter, as `E/SuiteRegistrationSitesSpec.scala` does. The helper takes a `Filter` and a config map, and hands the emitter the run events that `Framework` sends.
  - `Framework#ScalaTestRunner`: built with `Some(appendingTo(…))` or `None` and the slowpoke parameters, then its tasks are executed.
  - `Runner.doRunRunRunDaDoRunRun`: the overload that takes `handOffToTestEventLog` and `startOfTopLevelSuite`. The helper gives it suites as `SuiteParam`s, the test's class loader, and a `DispatchReporter` with the hand-off registered, as `Runner.run` wires it. `E/DispatchReporterHandOffSpec.scala` already builds a `DispatchReporter`.
  - The structure seam: `SuiteStructure.read(suite, filter)` is passed to an `appendingTo` emitter's `addTopLevelSuite`. `TestEventLogEncoder.structure` takes nodes, not a `SuiteStructure`, so the first analysis's chain from `read` to `structure` must go through `addTopLevelSuite`.

  `TemporaryEventLog` stays only for the tests of the target set.
- **Depends on:** none
- **Source:** first analysis § 4, the emitter seam and the structure seam; § 8 item 5; emitter analysis § 3.

## TestEventLogEmitter

### EM-004 Move the emitter start tests that need no file

- **Subject:** `E/TestEventLogEmitterStartSpec.scala`: "appends it as one line assigned to the run"; "writes that the run ended completed after a RunCompleted"; "writes that the run ended stopped after a RunStopped"; "writes that the run ended aborted after a RunAborted"; "writes nothing handed to it afterwards"; "does not throw, and ends the event log before that event"; "saying why, and creates no file, where the JVM has no ProcessHandle".
- **Problem:** Out of place. Each test writes a temporary file, but asserts only what the emitter writes. They are the only tests of the run-end lines (`TestEventLogEmitter.append`).
- **End state:** Move to `E/TestEventLogEmitterSpec.scala`, over `TestEventLogEmitter.appendingTo` with a `RecordingEventLog`. The ProcessHandle test calls `TestEventLogEmitter.startedIfGiven(Some(path), throw …)` with a path in a folder that does not exist. If the start reached the file system, it would throw `NoSuchFileException` in place of the expected message.
- **Depends on:** none
- **Source:** first analysis § 4.1, I row; emitter analysis § 2.3; § 3, the run-end lines row.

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

### EM-008 Test the thread name of a message sent from another thread

- **Subject:** `E/TestMessageHandOffSpec.scala`, a new test.
- **Problem:** Missing. No emitter test checks the thread name of a message that a test sends from a thread of its own, and `E/StatedLines.scala` drops `threadName` from every run scenario's comparison.
- **End state:** Add a sociable unit test at the emitter seam. A test calls `info` from a thread it starts, and the message's line holds that thread's name.
- **Depends on:** none
- **Source:** first analysis § 10, "Unit cases missing"; § 1.3, the row for `JsonOutputNodesSpec.scala:34`.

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

### EM-012 Assert the line-separator edits on the JVM

- **Subject:** `J/Checkpoints.scala` `Checkpoints.Checkpoint.reportAll`; `J/tools/ReporterFactory.scala` `ReporterFactory.getCustomReporter`; `dotty/scalactic/src/main/scala/org/scalactic/anyvals/RegexStringMacro.scala`, and its Scala 2 twin in `jvm/scalactic-macro`.
- **Problem:** Missing. Each unit now joins its message with `Prettifier.lineSeparator`, and no test asserts the joined text. `JT/CheckpointsSpec.scala` checks each line with `include`.
- **End state:** Add solitary unit tests that assert each message against `Prettifier.lineSeparator`:
  - `reportAll`'s message for two failed checkpoints, in `JT/CheckpointsSpec.scala`;
  - `getCustomReporter`'s message for a reporter class that does not exist, in a new spec in `JT/tools/`;
  - the compile error that `RegexString` gives for an invalid regex, read through `scala.compiletime.testing.typeCheckErrors`, in a new spec in `dotty/scalatest-test`'s own sources. `jvm/scalactic-test` is also compiled by Scala 2, which has no `typeCheckErrors`.

  The Scala 2 macro is compiled only by the Scala 2 build, which `test-all.sh` does not run, so it gets no test. Each test tells the new text from the old only on Windows.
- **Depends on:** none
- **Source:** emitter analysis § 2.4; § 3, the line-separator row.

### EM-013 Assert MasterRunner's summary separator on Scala.js and Scala Native

- **Subject:** `js/core/src/main/scala/org/scalatest/tools/MasterRunner.scala` and `native/core/src/main/scala/org/scalatest/tools/MasterRunner.scala`, the summary that `MasterRunner.done` returns.
- **Problem:** Missing. No test asserts that the summary joins its fragments with `Prettifier.lineSeparator`.
- **End state:** Add a solitary unit test of `MasterRunner.done`'s summary, which asserts that its lines are joined with `Prettifier.lineSeparator`. The test goes in a test source that only `scalatestTestDottyJS` and `scalatestTestDottyNative` compile. `GenScalaTestDotty.genTestJS` and `genTestNative` (`project/GenScalaTestDotty.scala`) generate those projects' tests from `jvm/scalatest-test`, which has no such source today. On Scala.js the separator is `"\n"`, so only Scala Native on Windows tells the new text from the old.
- **Depends on:** none
- **Source:** emitter analysis § 2.4; § 3, the line-separator row.
