# Consolidated JSON output

The consolidated JSON output is a UTF-8 encoded file containing a single RFC 8259 JSON object. The JSON schema is in [consolidated.schema.json](./consolidated.schema.json).

The file contains the consolidated JSON output of one consolidation, such as the file `scalatest/test` writes for `-fJ <path>`. Its one object is the [Root](#root). A key is present unless its entry says when it is absent. An absent value is left out, never written as `null`. Epoch milliseconds are an integer count of milliseconds since the Unix epoch; a duration is an integer count of milliseconds.

The filtering characters of an `-fJ`, such as `c` in `-fJc <path>`, omit nodes and messages from every `contents` and `output` in its file. The root's `filteringCharacters` records the characters, and [README.md](README.md) § Formatting and filtering characters states what each omits.

## Root

The consolidation as a whole, containing its modules.

- `kind` — string, always `root`.
- `scalaTestVersion` — string: the version of the release of this fork that wrote the output, such as `3.2.20`. The format may change between releases, so read the output against that release's documentation.
- `buildTool` — [Build tool](#build-tool) object: the build tool that started the runs, which the consolidation library's caller gives.
- `moduleSelectors` — array of [Module selector](#module-selector) objects, one for each module selector `scalatest/test` was given. Empty where none was given.
- `filteringCharacters` — array of one or more strings: the filtering characters the output was written with, each once, in the order `c`, `x`, `e`, `o`, `m`, `r`. Absent where no filtering character was applied.
- `failed` — boolean: `true` if the root failed, otherwise `false`. A node fails if it has a failing outcome, a failure attached, or a failed node in its `contents`. A failing outcome is any outcome other than `succeeded`, `ignored`, `pending`, `noTestsMatched` or `notRun`. The failures attached to the root are its `failures`.
- `outcome` — string, always `aborted`. Present exactly when `failures` is. No outcome is rolled up from the modules.
- `failures` — array of one or more [Failure](#failure) objects: the root failures that the consolidation library's caller attaches to the root. Under `scalatest/test`, these are an exception that Mill's evaluation of the selected modules' checks or tests throws, and the failure of a module's task after the module's tests ended without a failure, which leaves the module's `outcome` as it was ([README.md](README.md) § Results and failures). Present exactly when `outcome` is; absent where no failure is attached.
- `startedAt` — integer, epoch milliseconds: the time at which the consolidation started, by the clock that the consolidation library's caller gives.
- `endedAt` — integer, epoch milliseconds: the time at which the consolidation ended, by the same clock.
- `duration` — integer, milliseconds: `endedAt` less `startedAt`.
- `contents` — array of [Module](#module) objects: the root's modules. Empty where there are none.
- `output` — array of one or more [Captured output](#captured-output) items: the output captured against the root rather than against any module or run, in the order it was written. Under `scalatest/test` ([README.md](README.md) § Captured output), this is:
  - the output of each task, such as a compile, that the tests of two or more selected test modules depend on, or that no selected test module's tests depend on;
  - what a task that only one selected test module's tests depend on writes after that module has ended, while the consolidation is open;
  - the output of the task of `scalatest/test` itself, while the consolidation is open;
  - what Mill writes directly to stdout or stderr, rather than through its logger, on the thread that evaluates `scalatest/test` or in work that thread hands to Mill's task pool, while the consolidation is open.

  Absent where there is none.

## Build tool

The build tool that started the runs, and its running version.

- `name` — string: the build tool's name, `Mill` under `scalatest/test`.
- `version` — string: the running version of the build tool, such as `1.3.1`.

## Module selector

One module selector as the build tool was given it, with the test modules it resolved to.

- `selector` — string: the module selector as given, such as `__.test`.
- `modules` — array of strings, possibly empty: the module names of the test modules the module selector resolved to.

## Failure

A failure attached to the root, a module or a run. A failure that belongs to one run, such as its test event log not being readable, is attached to that run. One that belongs to no run, such as a module's tests not starting or a worker failing to start, is attached to its module or to the root. A failure attached to a module does not itself name the module, but text from the build tool in it, such as a task name, can.

- `message` — string: the failure's text, such as `Could not run worker 0 of fork group 1: …`.

## Module

A build tool's unit of build. It contains the runs of its tests and its [test classes not run](#test-class-not-run).

- `kind` — string, always `module`.
- `name` — string: the module name, such as `core.test` for a Mill module.
- `failed` — boolean: `true` if the module failed, otherwise `false`. A node fails if it has a failing outcome, a failure attached, or a failed node in its `contents`. A failing outcome is any outcome other than `succeeded`, `ignored`, `pending`, `noTestsMatched` or `notRun`. The failures attached to a module are its `failures`.
- `outcome` — string, `aborted`, `notRun` or `noTestsMatched`: the first of these that applies. Absent if none of them applies. It does not depend on the outcomes of the module's runs.
  - `aborted` if a failure is attached to the module, or if `reason` is `notEnded`.
  - `notRun` if the module did not start because `scalatest/test` had halted on a failure ([README.md](README.md) § Halting on failure).
  - `noTestsMatched` if the arguments that filter which tests run left the module without a test result. Under `scalatest/test`, these arguments are the `-w`, `-m`, `-s`, `-t`, `-z`, `-n` and `-l` of the command, not those of the module's own `testArgsDefault`.
- `reason` — string, `notEnded` or `haltOnFailure`: why the module aborted or did not run. Absent if neither applies, such as when the module aborted only because a failure is attached.
  - `notEnded` if the consolidation ended before the module did, even if failures are attached. The `outcome` is then `aborted`. A module has this reason exactly when it does not have `endedAt`.
  - `haltOnFailure` if `scalatest/test` had halted on a failure before the module started. A module has this reason exactly when its `outcome` is `notRun`.
- `failures` — array of one or more [Failure](#failure) objects: the failures attached to the module, which belong to none of its runs, in the order they were attached. Under `scalatest/test`, these are the failures that [README.md](README.md) § Test arguments, § How each module runs, § Captured output and § Results and failures list as put on the module's node, such as the module's tests not starting, the module giving no test result, or a worker failing to start. Absent where no failure is attached. Present only where `outcome` is `aborted`.
- `startedAt` — integer, epoch milliseconds: the time at which the consolidation library's caller last started the module, by the clock the caller gives. Absent where the caller did not start it, as where its tests did not start under `scalatest/test`.
- `endedAt` — integer, epoch milliseconds: the time at which the caller ended the module, by the same clock. A module that failed to start, or that is not run, has `endedAt` but no `startedAt`. It ended when the caller attached the failure that prevented it from starting, or recorded it as not run. Absent if the caller did not end the module before the consolidation ended.
- `duration` — integer, milliseconds: `endedAt` less `startedAt`. Present exactly when both `startedAt` and `endedAt` are.
- `contents` — array of [Run node](#run-node) objects, one for each of the module's runs, followed by [Test class not run](#test-class-not-run) objects, one for each of its test classes that are not run, ordered by class name. The `kind` of each object shows which it is. Empty if the module has neither, such as when it does not compile.
- `output` — array of one or more [Captured output](#captured-output) items: the output captured against the module rather than against any of its runs, in the order it was written. Under `scalatest/test`, this includes Mill's test discovery output for the module and what a compile that only this module's tests depend on writes before the module ends ([README.md](README.md) § Captured output). Absent where there is none.

## Test class not run

A test class that its module was to run, but that no run ran or reported as a suite. [Run node](#run-node) says when a run *ran* a test class, and when its test event log is *lost*. It is a suite directly in the `contents` of its module, after the module's runs. A *test worker* is a JVM process in which Mill runs test classes. A module does not list such a test class if:

- The module's `outcome` is `notRun`.
- The test class was assigned only to test workers that did not die and whose runs reported that they completed, such as a class with the annotation `@DoNotDiscover`.
- The test classes assigned to one of the module's test workers cannot be read, and the test class is not known to be assigned to any test worker. The module then has a failure that names the test class and starts with `Could not find out which test classes did not run:`.

A test class that is listed appears once, however many test workers it was assigned to.

- `kind` — string, always `suite`.
- `name` — string: the test class's fully qualified class name.
- `suiteId` — string: the test class's fully qualified class name.
- `location` — [Location](#location) object that has only `className`, the test class's fully qualified class name.
- `failed` — boolean, always `false`.
- `outcome` — string, always `notRun`.
- `reason` — string, `haltOnFailure`, `couldNotStart` or `runStopped`: why the test class is not run, the first of these that applies.
  - `haltOnFailure` if `scalatest/test` had halted on a failure before the test class could start ([README.md](README.md) § Halting on failure), and either the test class was not assigned to a test worker, or every test worker that it was assigned to recorded it as not run. This reason does not apply if the module failed before it started a test worker, or if an error in Mill's process, such as running out of memory, ended the module early.
  - `couldNotStart` in any of these cases:
    - The test class was not assigned to a test worker, such as when its module failed before it started one.
    - A test worker that the test class was assigned to could not start, had no run, died, or was still running when the module ended.
    - The run of a test worker that the test class was assigned to did not report that it completed or stopped, such as a run that aborted or whose test event log is lost.
  - `runStopped` if the run of a test worker that the test class was assigned to stopped before it started on the test class.
- `contents` — array, always empty.

## Run node

One run's own state, including how the run ended, and its top-level suites. Besides the absences each entry states, a key is absent where the run never reported the event that supplies it.

A run's *closing event* is its first `RunCompleted`, `RunStopped` or `RunAborted`. A later one changes nothing. The run's event stream records how the run ended by the closing event or, where there is none, by the `runEnded` item of its *test event log*, the file in which the run records what happens in it.

A *test worker's result* is the record of the worker's tests that the worker writes for Mill as it ends normally. It identifies each test that reported an outcome by its test class, its name and, for a test of a nested suite, that suite's `suiteId`. It identifies each suite that aborted by its test class. Where the details that identify a test fit several tests, the result names all of them. A worker whose JVM dies writes none.

Nothing is read from a run's test event log after the first error in reading it, as where the log cannot be opened or one of its lines cannot be decoded. To decide what the output shows, an event or other item that is not read counts as one that the run did not report. A run's test event log is *lost* if the run's test worker writes its result, but nothing read from the log says how the run ended. A run *ran* a test class if its test event log reports that it started on the class, or if that log is lost and the test worker's result names the class.

- `kind` — string, always `run`.
- `number` — integer, at least 1: the run's number, unique within its module and counted from 1. Runs given a worker are numbered by fork group, then by the worker's index within its fork group.
- `forkGroup` — integer, at least 0: the 0-based position of the run's fork group among the fork groups the module's `testForkGrouping` gives. Absent where the consolidation library's caller gives the run no fork group.
- `testCount` — integer: the expected test count of the run's `RunStarting`. Absent where that count is 0, as it is under Mill, or where the run reported no `RunStarting`.
- `configMap` — [Config map](#config-map) object: the config map of the run's `RunStarting`. Absent where the run reported no `RunStarting`.
- `discovery` — [Discovery](#discovery) object: the run's discovery of its suites. Absent where the run reported no `DiscoveryStarting`.
- `failed` — boolean: `true` if the run failed, otherwise `false`. A node fails if it has a failing outcome, a failure attached, or a failed node in its `contents`. A failing outcome is any outcome other than `succeeded`, `ignored`, `pending`, `noTestsMatched` or `notRun`. The failures attached to a run are its `failures`.
- `outcome` — string, `aborted` or `stopped`: `aborted` where `reason` is present, or where the run's event stream records that it aborted; otherwise `stopped` where the event stream records that it stopped; otherwise `aborted` where a failure is attached to the run. Absent otherwise, as where the run completed with no failure attached.
- `reason` — string, `notEnded` or `processFailed`: why the run aborted.
  - `notEnded` where its module or the consolidation ended before the run did, whatever its event stream records.
  - Otherwise `processFailed` where:
    - the run ended, and its event stream does not record how it ended;
    - its event stream records that it completed, and its test worker then ended without writing its result; or
    - its event stream records that it completed while a suite, scope or test that ran in it has no closing event. A suite that was never opened and a node below a suite whose closing event is `SuiteAborted` do not count.

  For a suite, scope or test, *ran*, *opened* and *closing event* are as [Test node](#test-node) defines them.

  Present only where `outcome` is `aborted`; absent otherwise.
- `failures` — array of one or more [Failure](#failure) objects: the failures attached to the run, in the order they were attached. A failure attached to a run is not also in its module's `failures`. Under `scalatest/test`, these are the failures of the run's test worker, such as its test event log not being readable ([README.md](README.md) § How each module runs and § Captured output). Absent where no failure is attached. Present only where `outcome` is.
- `message` — string: the message of the run's closing event, where that is a `RunAborted`. Absent where the run has no such closing event, or where `reason` is `notEnded`.
- `throwable` — [Throwable](#throwable) record: the throwable of the run's closing event, where that is a `RunAborted`. Absent where the run has no such closing event, or where that event carries none. Present only where `message` is.
- `startedAt` — integer, epoch milliseconds: the time of the run's `RunStarting`.
- `endedAt` — integer, epoch milliseconds: the time of the run's closing event. Absent where the run has none.
- `duration` — integer, milliseconds: the duration that the run's closing event carries. Absent where that event carries none. Present only where `endedAt` is.
- `summary` — [Summary](#summary) object: the summary that the run's closing event carries. It counts every test, whatever the filtering characters omit. Absent where that event carries none. Present only where `endedAt` is.
- `contents` — array of [Test node](#test-node) objects: the run's top-level suites, and a suite for each test class that the run ran but did not report as a top-level suite. Examples are a test class whose JVM died as its suite was built, and a test class that only the test worker's result names, because the run's test event log was lost. A test class that runs in a wrapper suite is reported as the wrapper suite. Empty where the run has neither.
- `output` — array of one or more items, each a [Message](#message) or a [Captured output](#captured-output) item, told apart by `kind`: the messages sent outside any suite and the output captured against the run, in one sequence in the order they were received. Absent where there is none, or where the filtering characters omit all of it.

## Config map

A run's config map: one key for each of the config map's entries, its value a string, the entry's value's `toString`. Its keys are the run's own, not the format's.

## Discovery

A run's discovery of its suites, from its `DiscoveryStarting` and `DiscoveryCompleted`.

- `startedAt` — integer, epoch milliseconds: the time of the run's `DiscoveryStarting`.
- `duration` — integer, milliseconds: the time of the run's `DiscoveryCompleted` less that of its `DiscoveryStarting`. Absent where the run reported no `DiscoveryCompleted`.

## Summary

ScalaTest's own counts for a run, as its closing event's summary gives them. They count every test and pending scope, whatever the filtering characters omit. Every key is an integer.

- `testsSucceededCount` — the number of tests that succeeded.
- `testsFailedCount` — the number of tests that failed.
- `testsIgnoredCount` — the number of tests that were ignored.
- `testsPendingCount` — the number of tests that were pending.
- `testsCanceledCount` — the number of tests that were canceled.
- `suitesCompletedCount` — the number of suites that completed.
- `suitesAbortedCount` — the number of suites that aborted.
- `scopesPendingCount` — the number of scopes that were pending.

## Test node

A suite, scope or test: one execution of it, so a node that ran more than once is one node for each time it ran.

This section uses these terms:

- *ran* — any of these is true:
  - an event that ScalaTest sends reports the node;
  - the node is the suite of a test class that its run ran;
  - the node is a test that is not declared ignored, its run's test event log is lost, and the test worker's result names the test;
  - a node below it ran.

  The rule is different for a suite that did not start because its run had halted on a failure. Such a suite ran only if one of its own tests ran. The tests of its nested suites do not count. A suite can run without starting, because ScalaTest runs the tests of its path traits, `PathAnyFunSpec` and `PathAnyFreeSpec`, before the suite starts.
- *opening event* — the first `SuiteStarting`, `ScopeOpened` or `TestStarting` that reports the node. A node is *opened* where it has one.
- *closing event* — the event that reports how the node ended:
  - for a suite, `SuiteCompleted` or `SuiteAborted`;
  - for a scope, `ScopeClosed` or `ScopePending`;
  - for a test, `TestSucceeded`, `TestFailed`, `TestCanceled`, `TestIgnored`, `TestPending`, or the `SuiteAborted` of the `DistributedTestRunnerSuite` that ran it.
- *top-level suite* — the suite directly in the run's `contents` that contains the node, or that is the node.

No node's outcome is rolled up from its children.

- `kind` — string: `suite`, `scope` or `test`.
- `name` — string: the node's name, a suite's suite name, or a scope's or test's own text without that of the scopes around it. It is never ScalaTest's joined test name. The suite of a test class that its run did not report as a top-level suite has the test class's fully qualified class name.
- `label` — string: a scope's or test's label, such as `when b` or `- should c`, without its indentation. Present on every scope and test; absent on a suite.
- `suiteId` — string: a suite's suite ID. The suite of a test class that its run did not report as a top-level suite has the test class's fully qualified class name instead. Present on every suite; absent on a scope or test.
- `location` — [Location](#location) object: for a suite, its class name and the source file its own scopes and tests share; for a scope or test, the location its opening or closing event gives. Present on every suite; absent on a scope or test whose events give none.
- `failed` — boolean: `true` if the node failed, otherwise `false`. A node fails if it has a failing outcome, a failure attached, or a failed node in its `contents`. A failing outcome is any outcome other than `succeeded`, `ignored`, `pending`, `noTestsMatched` or `notRun`. No failure is attached to a suite, scope or test.
- `outcome` — string, in ScalaTest's spelling: `succeeded`, `failed`, `canceled`, `ignored`, `pending`, `aborted` or `notRun`. A test can have any of these. A scope can have `pending`, `aborted` or `notRun`. A suite can have `aborted` or `notRun`.
  - This release writes:
    - on a test that is declared ignored and never ran: `ignored`;
    - on any other node that never ran: `notRun` or `aborted`, with the `reason` that decides which;
    - on a test whose closing event is `TestSucceeded`, `TestFailed`, `TestCanceled`, `TestIgnored`, `TestPending` or `SuiteAborted`: `succeeded`, `failed`, `canceled`, `ignored`, `pending` or `aborted` respectively;
    - on a scope whose closing event is `ScopePending`: `pending`;
    - on a suite whose closing event is `SuiteAborted`: `aborted`;
    - on a node that ran and has no closing event, opened or not: `aborted`, with `reason`, whatever its run's outcome.
  - It writes no outcome on a suite whose closing event is `SuiteCompleted`, or on a scope whose closing event is `ScopeClosed`.
- `reason` — string, `incomplete`, `haltOnFailure`, `couldNotStart`, `runStopped` or `notRun`: why the node aborted or did not run. It is the first of these that applies. The `outcome` is `aborted` for `incomplete` and `notRun`, and `notRun` for the others. Present on every node whose `outcome` is `notRun`, or is `aborted` without a closing event. Absent otherwise.
  - `incomplete` if the node ran and has no closing event.
  - `haltOnFailure` if the node never ran, its run had halted on a failure before its top-level suite ended, and no suite above it has the closing event `SuiteAborted`. A suite with this reason can contain a nested suite that ran.
  - `couldNotStart` if the node never ran, in any of these cases:
    - a suite above it has the closing event `SuiteAborted`;
    - its top-level suite has no closing event, and its module or the consolidation ended before its run did;
    - its top-level suite has no closing event, and its run's event stream does not record that the run completed or stopped, such as where the run's JVM died.
  - `runStopped` if the node never ran, its run's event stream records that the run stopped, and its top-level suite either has no closing event or is the suite of the last test class that the run started on.
  - `notRun` if the node never ran for any other reason, such as a test that its own suite skipped.
- `message` — string: the message of the node's closing event, where that is a `TestFailed`, `TestCanceled` or `SuiteAborted`. Absent where the node has no such closing event.
- `throwable` — [Throwable](#throwable) record: the throwable of the node's closing event, where that is a `TestFailed`, `TestCanceled` or `SuiteAborted`. Absent where the node has no such closing event, or where that event carries none. Present only where `message` is.
- `startedAt` — integer, epoch milliseconds: the time of the node's opening event. Absent where the node has none.
- `endedAt` — integer, epoch milliseconds: the time of the node's closing event. For a node whose `reason` is `incomplete`, it is the time of the `SuiteAborted` of the nearest suite above it that has one, else of the run's `RunAborted`. Absent where there is none of these, and on a node that never ran.
- `duration` — integer, milliseconds: for a suite or test, the duration its closing event carries; for a scope, or a node with no closing event, `endedAt` less `startedAt`. Absent where neither is known.
- `threadName` — string: the thread of the node's opening event, else of its closing event. Never present on a scope; absent on a suite or test with neither event.
- `contents` — array of [Test node](#test-node) objects: the node's children (a suite's nested suites, scopes and tests; a scope's scopes and tests; or the suites a test ran). Empty where it has none, or where the filtering characters omit them all.
- `output` — array of one or more [Message](#message) objects: the node's messages, in the order they were sent. Absent where there are none, or where the filtering characters omit them all. The schema also accepts [Captured output](#captured-output) items here, in one sequence with the messages; this release writes none.

## Message

One `info`, `alert`, `note` or `markup` call's `InfoProvided`, `AlertProvided`, `NoteProvided` or `MarkupProvided`, as an item of an `output`.

- `kind` — string: `info`, `alert`, `note` or `markup`.
- `message` — string: the message's text; for a `markup`, the `MarkupProvided`'s `text`.
- `at` — integer, epoch milliseconds: the time the message was sent.
- `location` — [Location](#location) object: the location the message carries. Absent where it carries none.
- `throwable` — [Throwable](#throwable) record: the throwable the message carries. Absent where it carries none, and always on a `markup`.
- `threadName` — string: the thread that sent the message. Present only where it differs from its node's `threadName`, or the node has none, as on a run node.

## Captured output

One captured line, as an item of an `output`. Joined in order, the `text` of one stream's items in an `output` is everything captured for that stream.

- `kind` — string, always `stdio`.
- `stream` — string: the stream the line is captured as, `stdout` or `stderr`.
- `text` — string: the line's text, with its line ending where it has one. Under `scalatest/test`, a line captured outside a run, other than what Mill's test discovery writes to stdout or stderr, has its colour codes removed ([README.md](README.md) § Captured output).

## Throwable

A throwable record: a throwable with its cause and suppressed throwables, each recorded in full the first time it appears within the record. `location` and `stackTrace` are never both present.

- `id` — integer, at least 1: the throwable's number, from 1, unique within one record. A `ref` within the same record names it.
- `className` — string: the throwable's fully qualified class name.
- `message` — string: the throwable's `getMessage`. Absent where it is `null`.
- `location` — [Failed code location](#failed-code-location) object: for a throwable mixing in `org.scalatest.exceptions.StackDepth`, such as `TestFailedException`, the failed code's file and line, each where known. Absent for any other throwable, and where neither is known.
- `stackTrace` — array of [Stack frame](#stack-frame) objects, innermost call first: for a throwable not mixing in `StackDepth`, every frame of its stack trace. Absent for a throwable mixing in `StackDepth`.
- `cause` — a throwable record or a throwable reference: the throwable's cause, recorded the same way, or a reference where it already appears in the record. Absent where there is none.
- `suppressed` — array of one or more items, each a throwable record or a throwable reference: the throwable's suppressed throwables, each recorded the same way, or a reference where it already appears in the record. Absent where there are none.

A throwable reference, `{ "ref": <id> }`, stands for a throwable already recorded within the same record, and ends any cycle. Only the same object counts, never an equal one.

- `ref` — integer, at least 1: the `id` of the throwable's record.

## Stack frame

One frame of a throwable's stack trace.

- `className` — string: the fully qualified name of the class containing the frame's method.
- `methodName` — string: the name of the frame's method.
- `fileName` — string: the name of the frame's source file. Absent where it is unknown.
- `lineNumber` — integer, at least 0: the frame's line number. Absent where it is unknown, which Java gives as a negative number.
- `isNative` — boolean, always `true`: present only where the frame's method is native.

## Location

Where a node or message is, folded from ScalaTest's `Location`: `TopOfClass` gives `className`, `TopOfMethod` gives `className` and `methodId`, and `LineInFile` gives `filePath` or `fileName` and `lineNumber`. It has at least one key, and each key is present only where known.

- `className` — string: the fully qualified name of the class.
- `methodId` — string: the method's ID, as `TopOfMethod` gives it, such as `def adds(): Unit`. Present only where `className` is.
- `filePath` — string: the source file's path as recorded, usually absolute. Written where ScalaTest has the path. Never present with `fileName`.
- `fileName` — string: the source file's name, written only where ScalaTest has no path, as where the code was compiled without `SCALACTIC_FILL_FILE_PATHNAMES` set to `yes`. Never present with `filePath`.
- `lineNumber` — integer: the line number in the source file.

## Failed code location

The failed code's file and line, as a throwable mixing in `org.scalatest.exceptions.StackDepth` gives them. It has at least one key, and each key is present only where known.

- `filePath` — string: the source file's path as recorded, usually absolute. Written where ScalaTest has the path. Never present with `fileName`.
- `fileName` — string: the source file's name, written only where ScalaTest has no path, as where the code was compiled without `SCALACTIC_FILL_FILE_PATHNAMES` set to `yes`. Never present with `filePath`.
- `lineNumber` — integer: the line number of the failed code.
