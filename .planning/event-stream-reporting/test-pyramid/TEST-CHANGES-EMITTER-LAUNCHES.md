# Test changes: launches of Framework and Runner

Part of [TEST-CHANGES-EMITTER.md](TEST-CHANGES-EMITTER.md). Sources and path prefixes are defined in [TEST-CHANGES-EMITTER.md](TEST-CHANGES-EMITTER.md) § Sources and paths.

This part covers the tests whose rule `Framework`, `Runner` or discovery decides. A rule decided after the emitter exists moves to an existing seam: `Framework#ScalaTestRunner`'s emitter parameter, or `Runner.doRunRunRunDaDoRunRun`'s hand-off and start parameters. A rule that only the launcher's entry point reaches moves to the overloads that R7 adds, or to the function that R8 extracts.

## Framework: ScalaTestRunner and ScalaTestTask

### EM-027 Move FrameworkStopSpec to ScalaTestRunner

- **Subject:** `E/FrameworkStopSpec.scala`, all 12 tests. The production code is `Framework.ScalaTestTask`'s stop check and `Framework.ScalaTestRunner.done`'s `RunStopped`.
- **Problem:** Out of place. The 9 tests "with the emitter on" write a temporary file through `Framework.runner`. Whether a stop leaves later suites without tasks, and whether `done` sends `RunStopped`, is decided in `ScalaTestRunner` and `ScalaTestTask`. The first analysis calls the 3 tests "with the emitter off" in-memory-today stubs. They already run in process, with no file. Their narrowest location is still `ScalaTestRunner`, which decides `runStopper` from the emitter it is given.
- **End state:** Move to `ScalaTestRunner` (EM-003), given `Some(appendingTo(…))` or `None`.
- **Depends on:** EM-003
- **Source:** first analysis § 4.1, the S and S\* rows; emitter analysis § 2.1, the `ScalaTestTask` and `ScalaTestRunner` rows; § 3.

### EM-028 Move the build-tool run scenarios to ScalaTestRunner

- **Subject:** `E/TestEventLogRunSpec.scala`:
  - "A run of a suite mixing in StopOnFailure whose first test fails, launched by a build tool, ends stopped";
  - "The events of a build tool's run that fall outside every suite are assigned to the run";
  - "A build tool's runner whose done() is interrupted while it waits for a sub-process's events closes its event log";
  - "A build tool's run whose first suite requests a stop gives its later suite no structure";
  - "A build tool's run whose suite requests a stop ends the events assigned to the run with RunStopped";
  - "A build tool's runner relays a sub-process's RunStopped and still ends its event log with its own RunCompleted";
  - "A build tool's run given the runner argument returns no end-of-run summary".
- **Problem:** Out of place. Each scenario writes a temporary file through `Framework.runner`. Each rule is decided after the emitter exists:
  - in `ScalaTestRunner`: `sendRunEvent`, `RunStopped` in `done`, the empty summary, and closing the log when `done` throws;
  - in `ScalaTestTask`: no structure after a stop.

  The sub-process socket is incidental in two of these scenarios:
  - For the interrupted `done()`, a plain thread blocked on a latch, set in the public `serverThread`, makes `done` wait.
  - For the relayed `RunStopped`, the test calls `dispatchReporter(RunStopped(…))` itself, as the server thread does.
- **End state:** Move to `ScalaTestRunner` (EM-003). The step "the event log file is not held open, so it can be moved" asserts that the in-memory event log of EM-003's helper is closed. EM-006 tests moving a real file.
- **Depends on:** EM-003, EM-006
- **Source:** first analysis § 4.1, S\* row, and "The socket is incidental"; § 5.2, K:event-log-file; emitter analysis § 2.1, the `ScalaTestRunner` row.

### EM-029 Move the scenarios of suite instances that Framework builds to ScalaTestRunner's tasks

- **Subject:**
  - `E/TestEventLogFurtherStructureSpec.scala`: "A suite run through ConfigMapWrapperSuite, by a build tool"; "A build tool runs a wrapped suite whose constructor throws given an empty config map"; "A wrapped suite's constructor throws given the run's config map".
  - `E/TestEventLogNodeEventsSpec.scala` "A suite's constructor throws".
  - `E/TestEventLogStructureSpec.scala`: "A suite's constructor throws"; "A build tool runs a RefSpec whose scope object throws as it is registered", and its two twins for `PathAnyFunSpec` and `PathAnyFreeSpec`; "A build tool runs a suite nesting …" (×3).
  - `E/TestEventLogUserCodeRunsSpec.scala`: "A custom @WrapWith wrapper runs the class it wraps"; "A suite annotated @WrapWith with a wrapper other than ConfigMapWrapperSuite".
  - The production code: `Framework.ScalaTestTask`'s handling of a `ConfigMapWrapperSuite` and `handOffAbortOfSuiteThatCannotStart`; `ConfigMapWrapperSuite.instanceWithEmptyConfigMap`.
- **Problem:** Out of place, and wrong wording. Each scenario writes a temporary file through `Framework.runner`. `ScalaTestTask` builds the suite instance, or fails to, and reports the failure. `ScalaTestRunner`'s tasks reach that code in memory. These scenarios are the only tests of that code.
  - In `E/TestEventLogStructureSpec.scala`, "A build tool runs a RefSpec whose scope object throws as it is registered" and its two twins have the step "the suite's task throws what the registration threw, as in ScalaTest 3.2.20". That step claims a comparison with ScalaTest 3.2.20. The step's automation runs no ScalaTest 3.2.20: it compares what the task throws with an exception text that `E/TestEventLogStructureSpec.scala` states by hand. That claim is an essential error under [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 5.
- **End state:** Move to `ScalaTestRunner`'s tasks (EM-003). In `E/TestEventLogStructureSpec.scala` "A build tool runs a RefSpec whose scope object throws as it is registered" and its two twins for `PathAnyFunSpec` and `PathAnyFreeSpec`, reword the step "the suite's task throws what the registration threw, as in ScalaTest 3.2.20" to "the suite's task throws what the registration threw".
- **Depends on:** EM-003
- **Source:** first analysis § 4.1, S\* row: "instances the launcher builds" and "registrations that throw"; emitter analysis § 2.1, the `ScalaTestTask` and `ConfigMapWrapperSuite.instanceWithEmptyConfigMap` rows; the code, for the reworded step.

### EM-030 Move SuiteRegistrationUnderABuildToolSpec to ScalaTestRunner

- **Subject:** `E/SuiteRegistrationSitesSpec.scala` `SuiteRegistrationUnderABuildToolSpec`: "runs its test in the context of its registration, when given the runner argument"; "finds no registration while it runs without the runner argument".
- **Problem:** Out of place. The first test writes a temporary file through `Framework.runner`. The second already runs in process, but through `Framework.runner`, which is wider than it needs. Whether a suite finds a registration is decided by the emitter that `ScalaTestRunner` is given.
- **End state:** Move to `ScalaTestRunner` (EM-003), given `Some(appendingTo(…))` or `None`.
- **Depends on:** EM-003
- **Source:** first analysis § 4.1, the S and S\* rows.

### EM-031 Move the slowpoke scenario to ScalaTestRunner

- **Subject:** `E/TestEventLogNodeEventsSpec.scala` "A slowpoke alert".
- **Problem:** Out of place. The scenario writes a temporary file through `Framework.runner`. The slowpoke alert comes from the `DispatchReporter` that `ScalaTestRunner` builds from its slowpoke parameters. The first analysis § 8 item 5 would cut the sample's 3 s sleep to just over 1 s. The scenario's Given states 3 seconds and its When states `-W 1 1`, so the sleep stays.
- **End state:** Move to `ScalaTestRunner` (EM-003), with slowpoke detection on and a delay and period of 1 s. The scenario is not tagged `Slow`, and no timer seam is added ([SPECIFICATION-DECISIONS.md](SPECIFICATION-DECISIONS.md) § "The slowpoke-alert scenario waits on the real clock …").
- **Depends on:** EM-003
- **Source:** first analysis § 4.1, S row; § 8 item 5.

## Runner: doRunRunRunDaDoRunRun

### EM-032 Move the command-line runner scenarios to doRunRunRunDaDoRunRun

- **Subject:**
  - `E/TestEventLogRunSpec.scala`: "A run of a suite mixing in StopOnFailure whose first test fails, launched by the command-line runner, ends stopped"; "A run of a suite whose one property succeeds, launched by the command-line runner, ends completed"; "The command-line runner, given a suite by name, writes the suite's structure and events between the run's events".
  - `E/TestEventLogNodeEventsSpec.scala`: "Tests run in parallel by the command-line runner"; "The suite running one test in parallel throws"; "The command-line runner aborts on an OutOfMemoryError".
  - `E/TestEventLogFurtherStructureSpec.scala`: "A suite run through ConfigMapWrapperSuite, by the command-line runner with -s"; "The command-line runner, given -s, runs a wrapped suite whose constructor throws given an empty config map".
  - `E/TestEventLogStructureSpec.scala`: "The command-line runner runs a RefSpec whose scope object throws as it is registered", and its two path-spec twins; "The command-line runner runs a suite nesting …" (×3).
  - The production code: `Runner.doRunRunRunDaDoRunRun`'s `sendRunEvent` and its run endings.
- **Problem:** Out of place. Each scenario writes a temporary file through `Runner.run`, which also builds a class loader over the test-classes runpath. Each rule is decided in `doRunRunRunDaDoRunRun`, after the emitter exists.
- **End state:** Move to `doRunRunRunDaDoRunRun` (EM-003), with the suites as `SuiteParam`s and the test's class loader. `-P2` becomes `concurrent` with two threads.
- **Depends on:** EM-003
- **Source:** first analysis § 4.1, S\* row: the run endings, the `-P2`, `OutOfMemoryError`, instance and registration rows; emitter analysis § 2.1, the `Runner.doRunRunRunDaDoRunRun` row; § 3.

## Discovery

### EM-033 Move the discovery scenarios to a DiscoverySuite built from class names

- **Subject:**
  - `E/TestEventLogNodeEventsSpec.scala` "A suite's constructor throws under discovery".
  - `E/TestEventLogStructureSpec.scala`: "A suite the command-line runner discovers and runs sequentially is a top-level suite"; "… in parallel is a top-level suite".
  - `E/TestEventLogFurtherStructureSpec.scala`: "A suite run through ConfigMapWrapperSuite, discovered by the command-line runner with -R and no -s"; "The command-line runner discovers with -R, without -s, a wrapped suite whose constructor throws given an empty config map".
  - `E/TestEventLogRunSpec.scala`: "The events outside every suite are assigned to the run when the command-line runner discovers its suites and runs them sequentially"; "… in parallel".
- **Problem:** Out of place. Each scenario copies class files into a temporary runpath and writes a temporary event log. Reading a real runpath is K:runpath-discovery, and EM-038 keeps its test. What each scenario adds is the run of the `DiscoverySuite`.
- **End state:** Move to a `DiscoverySuite` built from class names, as `E/TopLevelSuiteReporterSpec.scala` builds one. It runs through `SuiteRunner`, sequentially or through a `ConcurrentDistributor`, with the hand-off and start that `doRunRunRunDaDoRunRun` gives a `DiscoverySuite`, and an `appendingTo` emitter (EM-003). The helper hands the emitter the discovery and run events that `doRunRunRunDaDoRunRun` sends. It copies that part of `doRunRunRunDaDoRunRun`'s wiring by hand, so it can drift from `Runner` as the Framework mock can drift from `Framework` ([SPECIFICATION-DECISIONS.md](SPECIFICATION-DECISIONS.md) § "A scenario of a build tool's run whose rule belongs to the emitter …"). EM-038's kept test runs the real `Runner` over a real runpath, so it catches that drift: it proves that `doRunRunRunDaDoRunRun` routes a `DiscoverySuite`'s events to the run, and it must stay.
- **Depends on:** EM-003
- **Source:** first analysis § 4.1, S\* row, "discovery"; § 5.2, K:runpath-discovery; emitter analysis § 3, the `Runner.doRunRunRunDaDoRunRun` row.

## Decisions at the launchers' entry points

### EM-034 Move the launcher-decision scenarios to the R7 overloads, and delete the emitter's ProcessHandle test

- **Subject:**
  - `E/TestEventLogRunSpec.scala`:
    - "A run by the command-line runner given a custom reporter class that does not exist ends aborted";
    - "A run by the command-line runner given a file of suites to run again that does not exist ends aborted";
    - "A build tool's runner that fails at construction leaves an event log that holds only the run's start";
    - "A build tool's runner given the runner argument fails at construction";
    - "The command-line runner given the runner argument fails before it runs a suite";
    - "A build tool's run given the runner argument and no reporter writes nothing to the loggers";
    - "The command-line runner rejects the graphic reporter given alongside the runner argument".
  - `E/TestEventLogEmitterSpec.scala` "An emitter" "fail to start saying why, and create no file, where the JVM has no ProcessHandle", which EM-004 moves there.
  - The production code: in `Framework.runner`, the default reporter (`useStdout`) and `endedIfThrownBy`; in `Runner.runOptionallyWithPassFailReporter`, the default reporter, the `-g` rejection and `endedAfter`.
- **Problem:** Out of place, and duplicate. Each scenario writes a temporary file. Each one gives the launcher arguments that only its entry point acts on: an unknown reporter class, a run-again file, `-g`, or no reporter argument. Only R7 makes that entry point reachable in memory.
  - The two ProcessHandle scenarios are cancelled on every JDK from 9, so they never run in this build. Once the two ProcessHandle scenarios run, the `E/TestEventLogEmitterSpec.scala` ProcessHandle test asserts their rule: a start whose ProcessHandle read throws fails with the message that each scenario asserts.
  - `Runner`'s default reporter has no test of its own. The "file of suites to run again" example is the only `Runner` run given the runner argument and no reporter argument. A graphic default reporter there would trip the `-g` rejection.
- **End state:** Move to the R7 overloads. EM-003 gains a helper for them, which is given the event log file that the runner argument names. Given `None`, the helper's start function gives no emitter, as `TestEventLogEmitter.startedIfGiven` does. Given the named file, the start function gives an emitter onto an in-memory log that holds the run's start. Given any other file, the start function fails the test. The launchers also call the start function where they have no runner argument, and pass it `None`. A start function that gave a log for `None` would let each scenario pass even where the launcher ignored the runner argument.
  - The ProcessHandle scenarios pass `TestEventLogEmitter.startedIfGiven(_, throw …)` with a path in a folder that does not exist. If the start reached the file system, it would throw `NoSuchFileException` in place of the expected message. The scenarios then run on every JDK.
  - A "writes no event log" step asserts that the helper's start function started no log.
  - The "can be moved" step asserts that the log is closed. EM-006 tests moving a real file.
  - The "file of suites to run again" example passes EM-001's run-again reader a function that throws `FileNotFoundException` for the file's name, as `Memento.readFromFile` does for a missing file. No file is read. EM-040 shows that the reader that `Runner.run` passes fails for a missing file.
  - Then delete the `E/TestEventLogEmitterSpec.scala` ProcessHandle test, as [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 7, states. The two ProcessHandle scenarios, "A build tool's runner given the runner argument fails at construction" and "The command-line runner given the runner argument fails before it runs a suite", still test the deleted test's rule. Each scenario asserts the deleted test's message for a start given the same path and the same throwing ProcessHandle read. Each scenario also asserts that the failure's cause is the exception that the ProcessHandle read throws.
- **Depends on:** EM-001, EM-003, EM-004, EM-006
- **Source:** first analysis § 4.1, S\* row, "launcher decisions" and the cancelled rows; emitter analysis § 2.1, the `Framework.runner` and `Runner.run` rows; § 3.

### EM-035 Move the remote-arguments scenario to R8's function, and reword it

- **Subject:** `E/TestEventLogRunSpec.scala` "A build tool's runner given remote arguments writes no event log".
- **Problem:** Out of place, and wrong wording. The scenario opens a `ServerSocket` and a temporary folder to check a choice that R8 makes a pure function. Once the scenario's automation calls R8's function, the automation opens no server, constructs no runner, calls no `done()` and looks in no folder. The automation then checks only that R8's function, given the runner argument and remote arguments, chooses no event log. The scenario's `Given` and `When` then claim a server and a runner that the automation does not create, and its title and `Then` claim checks that the automation does not make. Each such claim is an essential error under [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 5.
- **End state:** Move to the function that EM-002 extracts, `Framework.testEventLogFileOfRunner`, and reword the scenario to state only its rule: given remote arguments and the runner argument, the function chooses no event log. The new wording:
  - The title "A build tool's runner given remote arguments writes no event log" becomes "A build tool's runner given remote arguments has no event log to write".
  - The `Given` "a server for the runner's events, as sbt's main runner opens for a sub-process it forks" becomes two steps: `Given` "the runner argument names an event log file", and `And` "the remote arguments are a host and a port, as sbt's main runner gives a sub-process it forks".
  - The `When` "a build tool's runner is constructed with the runner argument and that server as its remote arguments, and is done" becomes "a build tool's runner chooses its event log from those arguments".
  - The `Then` "the event log's folder holds no file" becomes "the runner has no event log to write".

  EM-041 shows that `Framework.runner` acts on `Framework.testEventLogFileOfRunner`'s choice when `Framework.runner` is given remote arguments.
- **Depends on:** EM-002
- **Source:** first analysis § 4.1, S\* row; § 6, R8.

## Target set

### EM-036 Keep the K:event-log-file tests

- **Subject:**
  - `E/TestEventLogRunSpec.scala` "A build tool's runner writes the run's start when it is constructed".
  - `E/TestEventLogStructureSpec.scala` "A suite a build tool runs has its structure in the event log when it starts to run", and "A suite the command-line runner runs has its structure in the event log when it starts to run".
- **Problem:** None. These are the members of the target set for K:event-log-file. The first analysis § 5.2 extends the seam with a `Runner.run` twin of the first test, in case R7 removes the file from every `Runner` scenario. That twin is not needed: the third test runs `Runner.run` onto a real file, and it stays.
- **End state:** Keep out-of-process.
- **Depends on:** none
- **Source:** first analysis § 5.2, K:event-log-file.

### EM-037 Keep the K:own-JVM-streams test

- **Subject:** `E/TestEventLogNodeEventsSpec.scala` "A test writes to both streams".
- **Problem:** None. This scenario is the member of the target set for K:own-JVM-streams. It is also one of the tests that EM-003 names as running a real `Framework#ScalaTestRunner` into a real `TestEventLogEmitter`.
- **End state:** Keep out-of-process.
- **Depends on:** none
- **Source:** first analysis § 5.2, K:own-JVM-streams.

### EM-038 Keep the K:runpath-discovery test

- **Subject:** `E/TestEventLogNodeEventsSpec.scala` "Suites the command-line runner discovers are top-level".
- **Problem:** None. This scenario is the member of the target set for K:runpath-discovery. It is also the test that `doRunRunRunDaDoRunRun` routes a `DiscoverySuite`'s events to the run, which EM-033 relies on.
- **End state:** Keep out-of-process.
- **Depends on:** none
- **Source:** first analysis § 5.2, K:runpath-discovery.

### EM-040 Add a contract test that the command-line runner fails a run whose file of suites to run again does not exist

- **Subject:** `J/tools/Runner.scala` `Runner.run`, the public entry point, which passes `Memento.readFromFile` as the reader of a file of suites to run again (`-A`).
- **Problem:** Missing. EM-034 gives "A run by the command-line runner given a file of suites to run again that does not exist ends aborted" a reader that throws `FileNotFoundException` for the file's name. No test then shows that the reader that `Runner.run` passes fails for a file that does not exist.
- **End state:** Keep out-of-process (a new member of the target set). Add a test that calls `Runner.run` with `-A` naming a file that does not exist in a temporary folder, and with a reporter argument, so that no graphic reporter starts. The test asserts that `Runner.run` returns that not all tests passed. A reader that read the missing file as a file of no suites would let the run complete with every test passed.
  - The external surface is the file system. `Memento.readFromFile` opens the named path through `scala.io.Source.fromFile`.
  - No test double can stand in for the file system here. The test's claim is what the file system and `Source.fromFile` do for a path that names no file. A double gives only what it was written to give, which is the assumption that EM-034's reader already makes.
- **Depends on:** EM-034
- **Source:** the code. No analysis lists this seam.

### EM-041 Add a contract test that a build tool's runner given remote arguments writes no event log

- **Subject:** `J/tools/Framework.scala` `Framework.runner`, the public entry point, given the runner argument and remote arguments.
- **Problem:** Missing. EM-035 moves "A build tool's runner given remote arguments has no event log to write" to `Framework.testEventLogFileOfRunner`, the function that EM-002 extracts. No test then shows that `Framework.runner` starts its event log from that function's choice when it is given remote arguments.
- **End state:** Keep out-of-process (a new member of the target set). Add a test that opens a `ServerSocket`, as sbt's main runner does for a sub-process it forks. The test constructs a runner through `Framework.runner`, with the runner argument naming a file in a temporary folder and the server's host and port as the remote arguments, and calls the runner's `done()`. The test asserts that the folder holds no file. The runner starts its event log through the real `TestEventLogEmitter.startedIfGiven`, so an empty folder shows that the runner started no event log.
  - The external surface is a socket that accepts a connection. Given remote arguments, `Framework.runner` builds a socket reporter (`-K`) that connects to the host and port while the runner is constructed.
  - No test double can stand in for the socket. `Framework.runner` builds the socket reporter itself from the remote arguments, and takes no parameter that could replace it. So no runner can be constructed with remote arguments unless a real server listens at the host and port.
- **Depends on:** EM-035
- **Source:** the code. No analysis lists this seam.

## Run endings

### EM-042 Delete the run-ending scenarios whose ending another run scenario's steps state

- **Subject:** `E/TestEventLogRunSpec.scala`:
  - "A run of a suite whose one property succeeds, launched by a build tool, ends completed";
  - "A run of a suite whose one test throws OutOfMemoryError, launched by the command-line runner, ends aborted".
- **Problem:** Duplicate. Each scenario's one step states that the event log's last event is that the run ended with the stated outcome. A step of another run scenario of the same launcher states the same ending. The first analysis § 4.1 lists these scenarios as run endings to move, not as duplicates.
- **End state:** Delete, under [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 6. Each remaining scenario runs at the same launcher seam as the deleted one, and its steps state every check of the deleted one:
  - For a build tool's run that ends completed, `E/TestEventLogRunSpec.scala` "A build tool's runner relays a sub-process's RunStopped and still ends its event log with its own RunCompleted" (EM-028) remains. Its step "the event log is the run's start, its RunStarting, its RunCompleted and its end, completed" states a whole event log that ends with the line that the run ended completed.
  - For the command-line runner's run that ends aborted, `E/TestEventLogNodeEventsSpec.scala` "The command-line runner aborts on an OutOfMemoryError" (EM-032) remains. It runs the same suite, and its step states a whole event log that ends with the line that the run ended aborted.

  "A run of a suite whose one property succeeds, launched by the command-line runner, ends completed" stays, and EM-032 moves it. No step of another scenario of the command-line runner states that the run ended completed. "A run of a suite mixing in StopOnFailure whose first test fails, launched by a build tool, ends stopped" (EM-028) and its twin launched by the command-line runner (EM-032) also stay. No other scenario asserts that a run ends stopped.
- **Depends on:** none
- **Source:** first analysis § 4.1, S\* row, the run endings; the code.
