# Technical design of "Progress output on Mill's console"

## Summary

The consolidation library counts suites and tests only for a consolidation that has ended: in an open run it counts a running suite as completed, and it does not say how many test classes are still waiting. The Mill plugin has a place for progress writers, but calls it only when a module's tests end. The library must therefore give correct counts at any moment, and the plugin must write them at the right times to a progress line that Mill clears, a console that cannot redraw, and files that can fail while the tests run.

Decisions: [TECHNICAL-DESIGN-DECISIONS.md](TECHNICAL-DESIGN-DECISIONS.md).

## Components

`../ARCHITECTURE-MODULES.md` § Consolidation library and § Mill plugin describe the parts that this feature changes, and what each decides about progress output.

Library paths are under `dotty/consolidation/src/main/scala/org/scalatest/consolidation/`. Plugin paths are under `mill-plugin/plugin/src/org/scalatest/mill/`, except those that start with `mill/scalatest/`, which are under `mill-plugin/plugin/src/`.

### Library: what the state says of a module's test classes

(`SPECIFICATION-SCENARIOS-COUNTS-LINE.md` § Scenarios, S-007 to S-011; `SPECIFICATION-SCENARIOS-PROGRESS-OUTPUT.md` § Scenarios, S-021 and S-022.)

`ModuleResultState` (`testresults/state/`) gains two facts, which `ModuleResultStateBuilder` derives from `ModuleTestClasses` each time it builds the state:

- **The test classes are known.** This is true once the caller has called `addTestClasses`, and stays true even if the module ends as *not run*. Counts that have been shown are therefore never replaced by the discovery message. A module that is open and whose test classes are not known can still add suites. A module that has ended, or whose consolidation has ended, cannot add suites.
- **The waiting test classes.** These are the planned test classes that no run of the module has started on or reported as a suite, ordered by class name. A module has no waiting test classes once its workers, the module itself or the consolidation have ended, because `testClassesNotRun` then accounts for its test classes.

`ModuleTestClasses` already finds the classes that no run ran or reported, for `testClassesNotRun`. The waiting classes use the same rule, so a class never counts both as waiting and as a suite. An open run keeps its `RunTestClasses` with its cached state, because the module now needs them at every read and not only after the workers have ended.

`ModuleResultStateBuilder` keeps the state that it last built until something is recorded in the module or the consolidation ends. Today it builds its state at every read. Without this change, each read would find the test classes of every module again, including those of modules that have ended.

### Library: the counts line

(`SPECIFICATION-SCENARIOS-COUNTS-LINE.md` § Scenarios, S-001 to S-013 and S-051.)

**`CountsLine`** replaces `SummaryLine`. `SuiteAndTestCounts`, which holds the numbers that `CountsLine` shows, replaces `SummaryCounts`. `CountsLine` takes a `ConsolidatedTestResultState` and gives the line's `Segment`s. `HumanReadableOutput` ends with it, and the plugin's progress writers write it, so a counts line of progress output and a summary line that are made from the same state are equal. `CountsLine` itself leaves out a module whose outcome is `NoTestsMatched`. `HumanReadableOutput` uses the same rule for the modules that it shows.

`CountsLine` is `private[scalatest]`, so the plugin can call it, as it calls `addTestClasses`.

*Suites.* `CountsLine` classifies each suite node by the first rule that applies:

1. Its outcome is `NotRun`, or `Aborted` with the cause `NotRun`: it never ran, so it counts only as expected.
2. Its outcome is any other `Aborted`: it counts as aborted.
3. It has no end time: it is still open, so it counts only as expected.
4. It counts as failed if the node `failed`, and otherwise as succeeded.

The third rule is what makes the counts correct in an open run. In an open run, neither a suite without a closing event nor a suite that completed has an outcome, but only the suite that completed has an end time. Once its run has ended, a suite without a closing event always has an outcome, so the third rule never applies to a final state. Each waiting test class and each of `testClassesNotRun` adds one expected suite.

*Tests.* A test whose outcome is `Succeeded`, `Failed`, `Canceled`, `Ignored` or `Pending` has ended. Any other test counts only as expected.

*The `+` of the suites.* The number of suites expected has a `+` while any module can still add suites.

*The `+` of the tests.* The number of tests expected has a `+` while any of these is true:

- the number of suites expected has a `+`;
- a module has a waiting test class;
- a suite has no outcome, no start time and no end time, and no suite above it has ended. Such a suite is a test class whose suite the run is still building, or a nested suite that has not started. A suite whose `run` method is called directly never reports that it started, so it meets this condition even while it runs.

**The cases that the state already settles.** Each of these is decided once, in the state, so `CountsLine` does not need a rule for any of them:

| Case | Why the counts are right |
|---|---|
| a node attributed to another (`RunSuites`) | It is left out of every state, open or ended, as soon as its attribution is known. The attribution of an ignored test that has no event is known at the end of its run. |
| a suite that the end of its run aborts | It has no outcome until the run closes, and `Aborted` from then on. |
| a lost test event log | The worker's result adds what ran to the state as the run closes, without a closing event. A suite added in this way counts as aborted, and a test added in this way counts only as expected. |
| a planned class that its run passes over, such as one with `@DoNotDiscover` | It is waiting until the workers end, and is then not in the state. |
| a module in which no test matched | Its suites count while its runs execute, and it is left out once `noTestsMatched` is recorded. |

**The text before any counts.** `CountsLine` also gives the text that progress output shows for a state: ScalaTest's own message `Resources.doingDiscovery` while no module's test classes are known and the consolidation is open, and the counts line otherwise. Every writer of counts uses this one function.

### Library: terse progress

(`SPECIFICATION-SCENARIOS-PROGRESS-OUTPUT.md` § Scenarios, S-030 to S-035.)

**`TerseResults`** (new, `private[scalatest]`) gives the characters for the results that are in a state and were not in an earlier one. One instance serves one file, and remembers which characters it has given.

It finds these results in a state:

| Character | Result | When `TerseResults` gives the character |
|---|---|---|
| `.` `F` `C` `I` `P` | a test whose outcome is succeeded, failed, canceled, ignored or pending | as soon as the test has an end time. For an ignored test without an end time, once its module has closed. |
| `A` | a suite that ran and aborted, including a test class without a suite | as soon as the suite has an end time. For a suite without an end time, once its run has closed. |
| `R` | a run whose outcome is `Aborted` | once the run has closed |
| `M` | a module whose own outcome is a failing one | once the module has closed |

A run has closed once the run, its module or the consolidation has ended. A module has closed once the module or the consolidation has ended.

- **Why an ignored test that has no event waits.** Until its module closes, attribution can still remove the test, or the module can turn out to have no test that matched.
- **Why `R` and `M` wait.** An `R` must follow the characters of the suites in its run, and an `M` must follow the characters of the runs in its module. An open run can already have the outcome `Aborted`, from its `RunAborted` event, while suites in it are open.
- **What has no character.** A stopped run, an aborted test and an aborted scope do not have a character. `TerseResults` leaves out a module whose outcome is `NoTestsMatched`, as `CountsLine` does.

*Exactly once.* For each run, `TerseResults` counts the characters that it has given for each combination of node path and character. At each look (§ Plugin: when progress is written, **The ticks**), up to and including the first look after the run closed, it gives only the surplus of the run's new state over these counts, and never takes a character back. Two nodes of a run can share a path, because a test can run more than once. Counting such nodes, and not identifying each one, keeps the result right when their order in the tree changes. Each run needs its own counts, because a test can also run in two runs of a module, and the first of them can have closed before the second gives its result. An `R`, an `M` and the character of an ignored test that has no event need no count, because each is given at one look only.

*The identity of a run.* `TerseResults` identifies a run by its module, its worker and its position among the runs of that module that have the same worker, in the order in which they were added. The library accepts two runs with equal workers, and runs without a worker, which count here as runs with the same worker. Only the position tells such runs apart. A run's number does not identify it, because the number changes when a run is added before it.

*Closed runs.* `TerseResults` walks a closed run only twice: at the first look after the run closed, and at the first look after its module closed, which settles the ignored tests that have no event. The cost of a look therefore follows the runs that are open.

*Order.* Within one state, results with an end time come first, in order of that time and then of the tree. The others follow in the order of the tree. Within each module, that order is:

1. for each run, its aborted suites and then its `R`;
2. the ignored tests that have no event;
3. the module's `M`.

### Plugin: when progress is written

(`SPECIFICATION-SCENARIOS-PROGRESS-OUTPUT.md` § Scenarios, S-014, S-016 to S-026, S-031, S-046 and S-047.)

**`ProgressOutput`** (`output/ProgressOutput`, in place of `ProgressWriters`) writes the progress of one evaluation of `scalatest/test` to every output that has it. `ScalatestCommand` owns it. `SelectedModule` no longer calls it, so `SelectedModule.Settings` and `SelectedModule.resultOf` lose their progress writers. It offers:

- *start*, which takes the consolidation's builder. `ScalatestCommand` calls it once the module selectors have resolved. A rejected argument, a file that `FileHandles.clear` rejects and a selector that names no test module therefore all fail the command before any progress is written. *start* creates every progress file and terse file, writes the discovery message on the caller's thread, and then starts the ticks. If a file cannot be created, *start* fails the command before any test starts and before any progress is written. If *start* fails or throws, it first tries to delete every file that it created. Where no output of the command includes progress output, *start* does not start the ticks.
- *end with a result*, which takes the final state, and writes what each output needs at its end.
- *end without a result*, which also takes the final state, for an evaluation in which no tests run at all (§ Plugin: an evaluation without a result).
- *close*, which stops the ticks and removes the progress line. `ScalatestCommand` calls *close* however the evaluation ends, so an error that escapes does not leave a thread, a later write or the progress line behind.

Both *end* operations do nothing if progress output never started.

**The ticks.** Nothing tells `ProgressOutput` that the state has changed. It looks at the state at each tick, on one daemon thread. The *gap* is the time between the end of one look and the start of the next. It is the longer of 100 ms and three times as long as the last look took. A look has three steps:

1. It asks each writer if it could write at this moment. If no writer could, the look stops here. Where progress output goes only to a CI log, a look therefore does not read the state while no line is due.
2. It reads the state once. The library returns the same object where nothing was recorded since the last read.
3. It gives the state to each writer that could write. A writer reads the clock as it writes, and not as the look starts, so a slow read does not bring two lines closer together than the interval.

Where an output is due a write, a change reaches it within one gap and one look. A gap of three times the last look keeps the consolidation's lock free for about three quarters of the time or more, however many tests the runs hold.

**The port for time** (§ Boundaries) follows these rules, on which `ProgressOutput` relies:

- Ticks run one at a time.
- The first tick starts once the first gap has passed. Each later tick starts once its gap has passed since the end of the tick before it.
- No tick follows a tick that says that it is the last.
- After a stop, no new tick starts. The stop does not wait for a tick that has started, so that tick can still be running after the stop.

**The cost of a read.** One event makes the library build the suites of the whole run again. The table gives medians, measured on the published library with JDK 21 on the development machine. Events were added to every open run during 15 seconds of looks, and 1,000 test classes were waiting:

| Tests recorded | Open runs | Read of the state | Finding the waiting classes | Counting the characters | Whole look | Share of time the lock is held |
|---|---|---|---|---|---|---|
| 1,000 | 1 | 5 ms | 0.4 ms | 1 ms | 6 ms | 5% |
| 5,000 | 1 | 20 ms | 1 ms | 2 ms | 24 ms | 18% |
| 20,000 | 1 | 94 ms | 4 ms | 11 ms | 110 ms | 22% |
| 20,000 | 8 | 66 ms | 4 ms | 11 ms | 83 ms | 22% |
| 100,000 | 1 | 597 ms | 30 ms | 78 ms | 696 ms | 22% |
| 100,000 | 8 | 449 ms | 23 ms | 75 ms | 549 ms | 21% |

- **The delay.** From these medians, a change can reach an output about 2.8 seconds late with 100,000 tests in one run, and about 0.5 seconds late with 20,000.
- **What waits.** A read holds the consolidation's lock. These threads wait for that lock, for at most the time that one read and the finding of the waiting classes take:
  - the threads that read event logs;
  - the threads that end test workers and modules;
  - the check of `--halt-on-failure`, which reads the state;
  - Mill's threads whose lines the capture records, while they hold Mill's `logLock`;
  - the thread that runs `scalatest/test`.
- **What does not wait.** Tests do not wait, because a test worker writes its event log to a file.
- **What is not measured.** The benchmark used neither real test workers nor Mill. It did not have the two savings that this design adds: the module state that is kept until it changes, and the closed runs that `TerseResults` skips.

**Each writer** keeps its own state and offers three operations: say if it could write now, write a given state now, and end with a given final state, with or without a result.

- **Whole lines** (`output/CountsLines`) are for a console that cannot redraw and for a progress file. These two outputs differ only in the interval, 10 s or 1 s, and in the `Writer`. `CountsLines` could write only where its last line was the discovery message or the interval has passed since its last line. Where it could write, it writes a line only if the text differs from its last line. It compares the text and not the state, because most events do not change a count.
- **The progress line** (`output/RedrawnCounts`) passes each new text to a `ProgressLine` (§ Plugin: the progress line in Mill's prompt).
- **Characters** (`output/TerseProgress`) writes what `TerseResults` gives for the state, in one flushed write. Where `TerseResults` gives no character, it does not write.

**The end.** `ScalatestCommand` ends the consolidation, then `ProgressOutput`, and then calls `ResultWriters`. Each writer then writes what this table gives:

| Output | With `P` alone | With `H` |
|---|---|---|
| whole lines | the final counts, unless the last line already gives them | nothing |
| the progress line | the line is removed, and the final counts are written to stdout | the line is removed |
| characters | the characters still missing | the same, then a line ending if the file has a character |

**Threads and order.** `ProgressOutput` has one lock. A look holds this lock from its first step to its last, and so do *start*, both ends and *close*. Both ends and *close* set a flag while they hold the lock, and a tick that finds the flag set does nothing. An end or *close* therefore waits for a look in progress, and no progress is written after it. A look that reads a consolidation that has ended writes nothing, because the final write belongs to the end. `../ARCHITECTURE-MODULES.md` § Mill plugin gives the place of this lock in the order of locks. A look takes the consolidation's lock only for the read, and releases it before it writes.

**An error in a look or in a writer's end.** `FileOutput` keeps an error of its own progress writer (§ Plugin: progress files). `ProgressOutput` keeps the first throwable, of any type, that reaches it from a look or from a writer's end.

- A throwable from a look stops the ticks. Both ends still write from the final state.
- A throwable from one writer's end does not stop the other writers from ending.
- `ScalatestCommand` throws the kept throwable once every other output is written, so the command does not succeed where progress output is incomplete.

**A module that fails to compile** ends only when the second nested evaluation returns, because Mill does not say before then which task failed (`../ARCHITECTURE-DATA-FLOW.md`). `SPECIFICATION.md` § Requirements FR-001 gives the effect.

**The caller's side** (`modules/SelectedModules`). `SelectedModules` adds every selected module to the consolidation before it runs the checks (`../ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library, Record). Otherwise `CountsLine` could not know that another module is still to come.

### Plugin: the progress line in Mill's prompt

(`SPECIFICATION.md` § Journeys, J-001, and § Requirements, FR-002 to FR-006; `SPECIFICATION-SCENARIOS-PROGRESS-OUTPUT.md` § Scenarios, S-014, S-015, S-022, S-026 and S-053.)

**`ProgressLineLogger`** (`mill/scalatest/`, new) is a decorator over `Task.log`, built on `DelegatingLogger` and `DelegatingPrompt`. `OutputCapture` receives it in place of `Task.log`, so it is below `CapturingLogger` and below `FailureSignallingLogger`, and both nested evaluations of `scalatest/test` share it.

The progress line is a separate line of the prompt, which leaves the counts more room than the other routes do (`../research/mill-1.3.1-progress-in-place.md` § 3.2). The line has no message. Its key is `scalatest` after the escape sequence that resets colour, `ESC[0m`. `../ARCHITECTURE-EXTERNAL-SYSTEMS.md` says how Mill sorts and shows the key, which has two effects:

- The progress line starts with `scalatest]`, and the escape sequence does not show.
- The progress line is the first line below Mill's header, so Mill hides the other lines of a short terminal before it. A task's key starts with a digit, which sorts before a letter but after the escape sequence.

Mill's limit on a terminal of 8 rows or fewer (FR-004) stays.

- It implements `ProgressLine` (`output/`), a port with two operations: show a text, and remove the line. The port names no Mill type, so the classes that use it can be tested in `plugin.test`.
- The first text adds the line with `setPromptLine`. Each text is the line's detail, set with `setPromptDetail`. Mill writes the line's age before the detail (FR-006).
- It overrides one member of the prompt, `clearPromptStatuses`: after Mill has cleared every line, the decorator adds the progress line again with the latest text. `../ARCHITECTURE-EXTERNAL-SYSTEMS.md` says when Mill clears them. Every other member passes through, so Mill's header and task lines are unchanged.
- Removing the line calls `removePromptLine`. A later clear then does not add the line again.
- It has a lock of its own, which protects the latest text. `../ARCHITECTURE-MODULES.md` § Mill plugin gives the place of this lock in the order of locks.

Mill measures and cuts the detail as coloured text, so the colours of the counts do not change where the line is cut.

**Which console can redraw** (`mill/scalatest/LivePrompt`, new). `LivePrompt` answers from `Task.log` once, as the command starts:

1. The prompt's `enableTicker` must be true.
2. It follows `mill.internal.MultiLogger.logger1` and `mill.internal.PrefixLogger.logger0`, by reflection, to the `mill.internal.PromptLogger`.
3. That logger's `isInteractive()`, which is true where Mill knows the terminal's width, must be true.

`mill.internal` is outside Mill's compatibility promise. If a logger on the way has another type, or a member is missing or throws anything, including a `LinkageError`, the answer is that the console cannot redraw. `scalatest/test` then writes whole lines, which are right on every console. The progress line is never set in that case, because Mill would print it to stderr with the rest of its prompt every 60 s.

`isInteractive()` is also true for a terminal that reports a width of 0, which is why FR-005 exists. A terminal that is resized does not need any handling, because Mill cuts the line at each redraw.

**No error handling for the console.** Neither `setPromptDetail` nor Mill's output stream reports a failed write, so there is nothing to handle.

### Plugin: progress files

(`SPECIFICATION-SCENARIOS-PROGRESS-OUTPUT.md` § Scenarios, S-036 to S-042 and S-050.)

**`FileOutput`** (`output/files/`, in place of `FileResultWriter`) owns everything that one `-f` writes: its `FileWriter`, its progress writer if it has `P`, and its result writer if it has `H` or `J`. An `-fP` has no result writer, so today nothing reports a failure to write its file, and nothing then deletes the file. `ResultWriters` and `FileHandles` now hold a `FileOutput` for every `-f`.

- **Kept errors.** `FileOutput` keeps the first throwable that comes from making a text for its file, from writing to the file or from closing the file. A failure to close the file is a failure to write it. Once `FileOutput` has kept a throwable, it writes nothing more. If `NonFatal` does not match the throwable, `FileOutput` both keeps it and throws it on.
- **Closing a `FileOutput`** closes its file. If the `FileOutput` has kept an error, closing also deletes the file, even if the error came from closing and is then thrown on. If the `FileOutput` has not kept an error, the file keeps the progress that it has. Closing a `FileOutput` again has no effect.
- **`FileHandles.close`** closes every `FileOutput`, even if closing one of them throws. It then throws the first error that closing a `FileOutput` threw. `FileHandles.close` runs however the evaluation ends, even if an error escapes. It runs after the *close* of `ProgressOutput`, so no look is writing to a file as `FileHandles.close` closes that file.
- **As *start* writes the discovery message**, a `FileOutput` can already keep an error. If `NonFatal` matches the error, *start* succeeds and the tests run. If `NonFatal` does not match the error, *start* throws it.
- **While the tests run**, `FileOutput` passes each progress write to the file. An error that is kept and not thrown on goes neither to the consolidation nor to `HaltOnFirstFailure`, so the tests go on and nothing halts. `ProgressOutput` then goes on to its other writers. If a `FileOutput` throws an error on instead, the look ends and the ticks stop (§ Plugin: when progress is written, **An error in a look or in a writer's end**).
- **At the end**, `ResultWriters` asks each `FileOutput` in turn for its result:
  - A `FileOutput` that has already kept an error does not write its result. It closes and deletes its file, and returns the `OutputFileFailure`.
  - Every other `FileOutput` writes its result, if it has a result writer, and closes its file. If `NonFatal` matches an error in writing the result or in closing the file, the `FileOutput` deletes the file and returns the `OutputFileFailure`. If `NonFatal` does not match the error, the `FileOutput` throws it on, and `FileHandles.close` then deletes the file. `ResultWriters` does not write the outputs that follow that file, and the command throws the error.
  - The `OutputFileFailure` gives the kept error and, if the file could not be deleted, what stopped the deletion. `../ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library, Read, says what the command does with the failure.
- **Order.** `ProgressOutput` writes to the files before the console, as `ResultWriters` does.
- **A reader sees each write** because every one is flushed: `FileWriter.println` flushes, and `TerseProgress` asks `FileWriter.print` to flush. The file exists from the start, because *start* creates it. `FileHandles.clear` has by then deleted the file of the last run, or failed the command.

**`FileWriter`** takes the function that opens its file, so that a test can give a file that cannot be opened, or a file whose writes fail from a moment that the test chooses. After `FileHandles.clear`, `FileWriter` deletes only a file that it created:

- If something else has put a file at the path since `FileHandles.clear`, opening fails and that file stays.
- Once `FileWriter` has tried to delete its file, deleting again has no effect, even if something else has since put a file at the path.

### Plugin: an evaluation without a result

(`SPECIFICATION-SCENARIOS-PROGRESS-OUTPUT.md` § Scenarios, S-048 and S-049.)

Where *no tests run at all* (`SPECIFICATION.md` § Scope), `ScalatestCommand` takes these steps in order:

1. It ends the consolidation.
2. It calls *end without a result* on `ProgressOutput`, which writes what this table gives.
3. It writes the captured output to the console.

| Output | At the end, with or without `H` |
|---|---|
| whole lines | the final counts, unless the last line already gives them |
| the progress line | the line is removed, and the final counts are written to stdout |
| characters | nothing |

- **The counts are zero without a rule for them.** `CountsLine` leaves out a module in which no test matched. Where a selected module cannot be run, no module has a run or a known test class. The consolidation has ended, so the text is the counts line and not the discovery message.
- **Characters need the separate end.** Where a selected module cannot be run, every selected module is still open as the consolidation ends. Every selected module then has the outcome `Aborted`, for which `TerseResults` would give an `M`. Where no test matched, `TerseResults` does not give any character.
- **Files.** `ScalatestCommand` does not call `ResultWriters`. `FileHandles.close` closes the files after the captured output is written to the console. An error that a `FileOutput` keeps and does not throw on is not reported, because the command already fails for its own reason. An `-f` without `P` has not written anything, so it does not leave a file.

### Plugin: arguments

(`SPECIFICATION-SCENARIOS-PROGRESS-OUTPUT.md` § Scenarios, S-027 to S-029, S-043 to S-045 and S-052.)

- **`OutputFormatting`** (library) gains `Terse`, with the character `t`. `HumanReadableWriter` ignores it.
- **`ReporterParser`** takes the accepted characters from the reporter and from where the output goes, and no longer from every `OutputFormatting`. The console and file parsers of `P` and of `H` with `P` therefore differ in `t` alone. `ReporterKind` gains a value for `H` with `P`, for the message of the failure.
- **`ConsolidationReporterArgument`.** `Progress` and `ProgressAndHumanReadable` build their progress writer from four things: the formatting, the `Writer`, the interval, and the `ProgressLine` where the console can redraw. `ConsolidationArguments.writers` passes these in, so the arguments do not depend on Mill.
- **`ConsoleOutputArgument.default`** becomes `H` with `P`.
- **`Scalatest.Consolidation`.** `t` on `P`, and on `H` with `P`, returns a reporter of a new type that extends `FileReporter` and not `ConsoleReporter`. `.o` therefore does not compile with it. The new type for `H` with `P` keeps the default file. The new type for `P` alone does not have a default file, because `P` does not have one today.

`mill-plugin/README.md` changes as `SPECIFICATION.md` § Scope says.

### Boundaries

| Seam | What crosses it | What sits at it |
|---|---|---|
| the library and the plugin, in process | the state; the text of the counts line and of terse progress; the selected modules, before the checks | `CountsLine`, `TerseResults`, the library's builders |
| time and `ProgressOutput` (new) | the first gap; the function to run at each tick; from each tick, the gap before the next tick or the answer that it is the last; the stop; the time now | the port `TickScheduler` (`output/`), which `ScalatestCommand` receives: in production, `MonotonicTickScheduler`, a single-threaded scheduler on the JVM's monotonic clock |
| `ProgressOutput` and Mill's prompt (new) | a text to show, and the line's removal | the port `ProgressLine`, with the decorator `ProgressLineLogger` |
| Mill's logger and the plugin (new) | the answer that Mill draws a live prompt, or that it does not | `LivePrompt`, by reflection |
| an output and its text (existing) | characters and lines | the port `Writer` |
| the file system and `FileWriter` (changed) | an open file | a function that `ScalatestCommand` receives |

The time in this table is not the clock that the consolidation reads, because a change to the system's time can move that clock.

## Testing

**The stand-in for time** (`mill-plugin/plugin/testSteps/src/org/scalatest/mill/`, shared by `plugin.test` and `plugin.millTest`) keeps the tick function that it receives. The test moves the time forward, and each gap that passes runs one tick on the test's own thread. A look takes no time on this clock unless the test says so, so the gap is 100 ms. The stand-in never sleeps, and its ticks never overlap a step of the test. `InMemoryBuild` gives it to `ScalatestCommand`. A step of an in-memory build returns once all its effects are recorded, so the next tick reads a known state.

**The stand-in for Mill's prompt is Mill's own `PromptLogger`**, which `plugin.millTest` has on its class path. Its constructor takes the terminal's size, the clock and the streams, and can leave out the thread that redraws. `MillsConsole` gains a terminal, which is one of these:

- live;
- with the ticker off;
- without a known width, as where the output is a file.

`MillsConsole` wraps the `PromptLogger` in the `PrefixLogger` and the `MultiLogger` that Mill puts around it, so the tests also cross `LivePrompt`.

`PromptLogger` passes every write through a pipe, which a thread of its own empties. The pipe is empty before the text has arrived in the stream that `MillsConsole` records, so an empty pipe does not show that a step has finished. `MillsConsole` therefore writes a marker after each step, waits until the marker arrives in that stream, and leaves the marker out of what the test reads. It closes the `PromptLogger` after each test, which ends that thread. Each movement of time redraws the prompt, and the test reads the lines of the last redraw. Mill shows a new line only after 250 ms.

`InMemoryTaskEvaluator` gains the calls that Mill's evaluation makes on the prompt: it unpauses the prompt, sets the header and a line for each running task, and clears every line as the evaluation ends. Without that clear, no test could show that the line outlives the first evaluation.

**The journey test** (`SPECIFICATION.md` § Journeys, J-001) and the scenarios in `SPECIFICATION-SCENARIOS-COUNTS-LINE.md` and `SPECIFICATION-SCENARIOS-PROGRESS-OUTPUT.md` run in process, at the locations given there. The journey test, `ProgressOutputSpec`, `TerseProgressSpec`, S-037 to S-042 and S-050 use `InMemoryBuild`. The other scenarios in the plugin use the build that their suite uses now. S-038 uses a file that cannot be opened. S-039 to S-042 and S-050 use a file whose writes fail from a moment that the test chooses.

`InMemoryTestWorker` gains the abilities to cancel a test, to report a test as ignored, and to start a nested suite without finishing it (S-030, S-032).

**The sequenced programmer tests** are in one new `AnyFreeSpec`, `mill-plugin/plugin/test/src/org/scalatest/mill/output/ProgressSequenceSpec.scala`. `ProgressSequenceSpec` has three tests, and each of them follows one whole evaluation, on the timeline of a journey (`SPECIFICATION.md` § Journeys):

1. a console that cannot redraw, on the timeline of J-004;
2. a progress file, on the timeline of J-002;
3. a terse file, on the sequence of J-003.

Each test drives `ProgressOutput` and its real writer with the library's builders and `SuiteEventLog`. The only stand-ins are the time and the `Writer`, which records each text with the time at which it was written. Each test asserts the whole record: when the `Writer` was used, the text that it received, and that it received nothing else.

- **The first two tests.** The `Writer` must receive each line at the time that the journey gives, and nothing between those times. Where the journey says that a line is written at once, the time is that of the next tick, at most 100 ms later. The final counts do not wait for a tick, because the end writes them.
- **The end of the first test.** Human-readable output follows progress output, so the end writes nothing, and the last text that the `Writer` receives is the line at 35 seconds.
- **The third test.** J-003 has no times, so the test gives each event a tick of its own, except that the two successes share one tick. The `Writer` must receive three texts: `..`, `F` and `AR`.

The journey test covers the sequence of the progress line, the fourth kind of output.

**Other programmer tests**, for what no scenario names:

- `SummaryCountsSpec` becomes `SuiteAndTestCountsSpec`, and keeps its cases on scopes, nested suites and several runs. It gains cases for a test class whose suite is still being built, a nested suite that has not started, a nested suite that has not started when the suite around it ends, and a module without a matched test.
- `TerseResultsSpec` (library): an ignored test that has no event, the same test in a module in which no test matched, a test that runs twice in one run, a test that runs again in a second run of its module after the first run has closed, the same node path in runs of two modules whose workers are equal, a run that is added before a run that has closed, a run that reports its abort while suites are open, and the order of results that share a state.
- `ModuleResultStateBuilderSpec`: the two new facts, before and after the workers end, and after the module ends as *not run*. It also tests that a read after each kind of write gives the new state, and not the one that was kept.
- `ProgressOutputTicksSpec` (`mill-plugin/plugin/test/src/org/scalatest/mill/output/`): a slow look, which makes the gap longer and does not bring two lines closer together than the interval; an error that a look throws, which ends the looks but not the writing of each output's end; an error that one writer's end throws, after which the other writers still end; a second error, which does not replace the first; and a tick that was waiting for the lock of `ProgressOutput` as *close* ran, which writes nothing.
- `ScalatestCommandSpec` (`mill-plugin/plugin/millTest/src/org/scalatest/mill/command/`): four errors whose effects only the whole command can show. The first is an error that a look throws, which the command throws after the other outputs are written. The second is an error that escapes, after which *close* stops the ticks and removes the progress line. The third is an error that `NonFatal` does not match, in writing human-readable output to a file that has progress, after which the file is deleted. The fourth is an error in writing a progress file where no test matches, after which the command fails because no test matched, the failure does not name the file, and the file is deleted.
- `ProgressOutputStartSpec` (`mill-plugin/plugin/test/src/org/scalatest/mill/output/`): an error that `NonFatal` does not match, in creating a later file and in the first write to a file. In both cases, *start* throws the error and does not leave a file that it created.
- `TickSchedulerSpec` (`mill-plugin/plugin/test/src/org/scalatest/mill/output/`): the rules of the port for time, run against both the real scheduler and the stand-in for time. The run against the real scheduler waits in real time, and a busy machine can start a tick late, so the test asserts only the shortest time between two ticks and not the longest.
- `MonotonicTickSchedulerSpec` (`mill-plugin/plugin/test/src/org/scalatest/mill/output/`): the real scheduler's thread, which is a daemon thread and ends when the ticks stop, even if the next tick is not due.
- `ProgressLineLoggerSpec` and `LivePromptSpec` (`mill-plugin/plugin/millTest/src/mill/scalatest/`), over Mill's own `PromptLogger`: the line's age, its place above the tasks' lines, the line after a clear and after its removal, coloured text that is too wide, and each way in which `LivePrompt` can fail to find an answer.

**Each seam** has a test that crosses it. The journey test crosses all of them except real time and the real file system.

**Out of process.** The feature does not add a Mill run. An existing scenario of `ScalatestTestOutputFilesSpec` (`mill-plugin/plugin/integration/src/org/scalatest/mill/`) also gives an `-fP` and an `-fPt`. It asserts that the progress file has a line between the discovery message and the final counts, which only a real tick can write, and that the terse file has one character for each test.

**What only a real terminal can show** is checked by hand: that Mill finds the terminal's width through its client, that the line changes in place, and that nothing of it stays on the screen or in the scrollback. The check is one run of several seconds in each of Windows Terminal and a Linux terminal, and one with the output sent to a file. The testkit has no terminal and always passes `--ticker false`, so no automated test can make this check. The research observed the same route on Windows and on Linux with a prototype. macOS and IntelliJ's terminal remain unchecked.

**Existing tests that change**, other than those that `SPECIFICATION-COVERAGE.md` removes or renames and the scenarios replace:

- Every test that gives no `-o` and compares the whole console gives `-oH`, because the default output now starts with the discovery message, and ends with counts of zero where *no tests run at all*. `MillCommandResult` (`plugin.integration`) finds the summary line with `isSummaryLine`, which matches every counts line, so `MillCommandResult` must take the last match.
- Every test that asserts the old summary line, in the library and in the plugin, has the new text.
- A library test that asserts the summary line of a consolidation that has not ended must end the module and the consolidation first. The line otherwise has a `+`. `ConsolidatedRuns.stateOfRunFrom` gives such a state.
- `FileResultWriterSpec` becomes `FileOutputSpec`. It gains these cases:
  - a progress file that cannot be created although its parent is a folder, because something else has put a file at the path, which `FileHandles.clear` does not detect;
  - a write to a progress file that throws a throwable that `NonFatal` does not match, which `FileOutput` keeps and also throws on;
  - a file whose progress could not be written, which is deleted when its `FileOutput` is closed;
  - a file without an error, which keeps its progress when its `FileOutput` is closed;
  - an error in closing the file, which deletes the file, both where `NonFatal` matches the error and where `FileOutput` throws the error on;
  - an error that `NonFatal` does not match in writing the result, after which closing the `FileOutput` deletes the file.
- `FileHandlesSpec` gains two cases: a file whose closing throws, after which the files that follow it are still closed; and two files whose closing throws, of which `FileHandles.close` throws the first error.
- `FileWriterSpec` gains the two cases in which something else has put a file at the path, and that file stays: deleting after the file could not be created, and deleting a second time.
