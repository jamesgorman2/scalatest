# Technical design of "Progress output on Mill's console"

## Summary

The consolidation library counts suites and tests only for a consolidation that has ended: in an open run it counts a running suite as completed, and it does not say how many test classes are still waiting. The Mill plugin has a place for progress writers, but calls it only when a module's tests end. The library must therefore give correct counts at any moment, and the plugin must write them at the right times to a prompt line that Mill clears, a console that cannot redraw, and files that can fail while the tests run.

Decisions: [TECHNICAL-DESIGN-DECISIONS.md](TECHNICAL-DESIGN-DECISIONS.md).

## Components

The library decides the text of progress output, as a function of the consolidated test result state. The plugin decides when and where that text is written. `../ARCHITECTURE-MODULES.md` § Consolidation library and § Mill plugin describe the parts that this feature changes.

Library paths are under `dotty/consolidation/src/main/scala/org/scalatest/consolidation/`. Plugin paths are under `mill-plugin/plugin/src/org/scalatest/mill/`, except those that start with `mill/scalatest/`, which are under `mill-plugin/plugin/src/`.

### Library: what the state says of a module's test classes

(`SPECIFICATION.md` S-007 to S-011, S-021, S-022.)

`ModuleResultState` (`testresults/state/`) gains two facts, which `ModuleResultStateBuilder` derives from `ModuleTestClasses` each time it builds the state:

- **The test classes are known.** This is true once the caller has called `addTestClasses`. A module that is open and whose test classes are not known can still add suites. A module that has ended, or whose consolidation has ended, cannot.
- **The waiting test classes.** These are the planned test classes that no run of the module has started on or reported as a suite, ordered by class name. There are none once the module's workers, the module or the consolidation have ended, because `testClassesNotRun` then accounts for them. A module that ended as *not run* has none, and its test classes are not known.

`ModuleTestClasses` already finds the classes that no run ran or reported, for `testClassesNotRun`. The waiting classes use the same rule, so a class never counts both as waiting and as a suite. An open run keeps its `RunTestClasses` with its cached state, because the module now needs them at every read and not only after the workers have ended.

### Library: the counts line

(`SPECIFICATION.md` S-001 to S-013.)

**`CountsLine`** replaces `SummaryLine`, and `SuiteAndTestCounts`, the numbers that it shows, replaces `SummaryCounts`. `CountsLine` takes a `ConsolidatedTestResultState` and gives the line's `Segment`s. `HumanReadableOutput` ends with it, and the plugin's progress writers write it, so the last progress line and the summary line are equal because they are the same function of the same state. `CountsLine` itself leaves out a module whose outcome is `NoTestsMatched`. `HumanReadableOutput` uses the same rule for the modules that it shows.

`CountsLine` is `private[scalatest]`, so the plugin can call it, as it calls `addTestClasses`.

*Suites.* `CountsLine` classifies each suite node by the first rule that applies:

1. Its outcome is `NotRun`, or `Aborted` with the cause `NotRun`: it never ran, so it counts only as expected.
2. Its outcome is any other `Aborted`: it counts as aborted.
3. It has no end time: it is still open, so it counts only as expected.
4. It counts as failed if the node `failed`, and otherwise as succeeded.

The third rule is what makes the counts correct in an open run. A suite without a closing event has no outcome there, and neither does a suite that completed, but only the second has an end time. Once its run has ended, a suite without a closing event always has an outcome, so the third rule never applies to a final state. Each waiting test class and each of `testClassesNotRun` adds one expected suite.

*Tests.* A test whose outcome is `Succeeded`, `Failed`, `Canceled`, `Ignored` or `Pending` has ended. Any other test counts only as expected.

*The `+` of the suites.* A module that can still add suites gives it.

*The `+` of the tests.* Any of these gives it:

- the suites have a `+`;
- a module has a waiting test class;
- a suite has no outcome, no start time and no end time, and no suite above it has ended. Such a suite is a test class whose suite the run is still building, or a nested suite that has not started. A suite whose `run` method is called directly never reports that it started, so it keeps the `+` until its run ends.

**The cases that the state already settles.** Each of these is decided once, in the state, so the counts need no rule of their own:

| Case | Why the counts are right |
|---|---|
| a node attributed to another (`RunSuites`) | It is left out of every state, open or ended. An ignored test that has no event can be left out only later, so the counts can then fall. |
| a suite that the end of its run aborts | It has no outcome until the run closes, and `Aborted` from then on. |
| a lost test event log | The worker's result adds what ran to the state as the run closes, without a closing event. Such a suite counts as aborted, and such a test only as expected. |
| a planned class that its run passes over, such as one with `@DoNotDiscover` | It is waiting until the workers end, and is then not in the state, so the number of suites expected falls by one. |
| a module in which no test matched | Its suites count while its runs execute, and it is left out once `noTestsMatched` is recorded. The counts then fall, to zero where every module is such a module. |

**The text before any counts.** `CountsLine` also gives the text that progress output shows for a state: ScalaTest's own message `Resources.doingDiscovery` while no module's test classes are known and the consolidation is open, and the counts line otherwise. Every writer of counts uses this one function.

### Library: terse progress

(`SPECIFICATION.md` S-030 to S-035.)

**`TerseResults`** (new, `private[scalatest]`) gives the characters for the results that are in a state and were not in an earlier one. One instance serves one file, and keeps what it has given.

It finds these results in a state:

| Character | Result | When it counts |
|---|---|---|
| `.` `F` `C` `I` `P` | a test whose outcome is succeeded, failed, canceled, ignored or pending | as soon as the test has an end time. An ignored test without one counts once its module has closed. |
| `A` | a suite that ran and aborted, a test class without a suite included | as soon as the suite has an end time. Without one, once its run has closed. |
| `R` | a run whose outcome is `Aborted` | once the run has closed |
| `M` | a module whose own outcome is a failing one | once the module has closed |

A run has closed once it, its module or the consolidation has ended. A module has closed once it or the consolidation has ended. An ignored test that has no event waits for its module because, until then, attribution can still remove it, or the module can turn out to have no test that matched. `TerseResults` leaves out a module whose outcome is `NoTestsMatched`, as `CountsLine` does. `R` and `M` wait so that they follow the suites and runs that they end. An open run can already have the outcome `Aborted`, from its `RunAborted` event, while suites in it are open. A stopped run has no character, and neither has an aborted test or scope.

*Exactly once.* `TerseResults` keeps the number of characters that it has given for each combination of module, node path and character, with no node path for `R` and `M`. It gives only the surplus of the new state over that number, and never takes one back. Two nodes can share a path, because a test can run more than once. Counting them, and not identifying them, keeps the result right when the order of such nodes in the tree changes.

*Order.* Within one state, results with an end time come first, in order of that time and then of the tree. The others follow in the order of the tree: in each module, each run's aborted suites and then its `R`, then the ignored tests that have no event, and then the module's `M`.

### Plugin: when progress is written

(`SPECIFICATION.md` S-014, S-016 to S-026, S-031.)

**`ProgressOutput`** (`output/ProgressOutput`, in place of `ProgressWriters`) writes the progress of one evaluation of `scalatest/test` to every output that has it. `ScalatestCommand` owns it. `SelectedModule` no longer calls it, so `SelectedModule.Settings` and `finishTestRun` lose their progress writers. It offers:

- *start*, which takes the consolidation's builder. `ScalatestCommand` calls it once the module selectors have resolved. A rejected argument, a file that `FileHandles.clear` rejects and a selector that names no test module therefore all fail the command before any progress is written. It creates every progress file, writes the discovery message on the caller's thread, and then starts the ticks. If a file cannot be created, *start* deletes those that it created and fails the command before any test starts and before any progress is written. With no progress writer, it starts none.
- *end with a result*, which takes the final state, and writes what each output needs at its end.
- *end without a result*, which also takes the final state, for an evaluation in which no tests run at all (§ Plugin: an evaluation without a result).
- *close*, which only stops the ticks. `ScalatestCommand` calls it however the evaluation ends, so an error that escapes leaves no thread behind.

Either end does nothing if progress output never started.

**The ticks.** Nothing tells `ProgressOutput` that the state has changed. It looks, on one daemon thread, 100 ms after the last look ended:

1. It asks each writer if it could write at this moment. If none could, it stops here. While no line is due, a CI log therefore costs no read.
2. It reads the state once. The library returns the same object where nothing was recorded since the last read.
3. It gives the state and the time to each writer that could write.

Mill redraws its prompt every 100 ms, so a shorter gap would show nothing more. The gap follows the end of a look, so a slow read cannot fill the thread. A change reaches an output that is due within one gap and one read.

**The cost of a read.** One event makes the library build the suites of the whole run again. Measured on the published library with JDK 21 on the development machine, with one event added to each open run before each read:

| Tests recorded | Open runs | Median read | 95th percentile | Walking the state |
|---|---|---|---|---|
| 1,000 | 1 | 3.5 ms | 5.3 ms | 0.1 ms |
| 5,000 | 1 | 19 ms | 24 ms | 0.4 ms |
| 20,000 | 1 | 97 ms | 116 ms | 1.6 ms |
| 20,000 | 8 | 71 ms | 81 ms | 1.6 ms |

The read holds the consolidation's lock, so the threads that read event logs wait for it. Tests do not: a worker writes its log to a file. With 20,000 tests in open runs and a 100 ms gap, a terminal or a terse file would therefore keep the lock for about half of the time. The benchmark did not measure the waiting test classes, or an evaluation with real workers.

**Each writer** keeps its own state and offers three operations: could it write at this time, write this state at this time, and end with this final state, with or without a result.

- **Whole lines** (`output/CountsLines`) are for a console that cannot redraw and for a progress file. The two differ only in the interval, 10 s or 1 s, and in the `Writer`. It writes a line where the text differs from its last line and either the last line was the discovery message or the interval has passed since the last line. It could write only when one of those two is true. It compares the text and not the state, because most events change no count.
- **The prompt line** (`output/PromptLineProgress`) passes each new text to a `ProgressLine` (§ Plugin: the progress line in Mill's prompt).
- **Characters** (`output/TerseProgress`) writes what `TerseResults` gives for the state, in one flushed write, and writes nothing where that is empty.

**The end.** `ScalatestCommand` ends the consolidation, then `ProgressOutput`, and then calls `ResultWriters`.

| Output | With `P` alone | With `H` |
|---|---|---|
| whole lines | the final counts, unless the last line already gives them | nothing |
| the prompt line | the line is removed, and the final counts are written to stdout | the line is removed |
| characters | the characters still missing | the same, then a line ending if the file has a character |

**Threads and order.** `ProgressOutput` has one lock. A tick holds it from its first step to its last, and so do *start* and both ends. Each end sets a flag under it, and a tick that finds the flag does nothing. An end therefore waits for a tick in progress, and no progress is written after it. A tick that reads a consolidation that has ended writes nothing, because the final write belongs to the end.

This lock comes before all the locks that `../ARCHITECTURE-MODULES.md` § Mill plugin lists. A tick takes the consolidation's lock only for the read, and releases it before it writes. No thread takes `ProgressOutput`'s lock while it holds another.

If a read throws, the ticks stop. `ScalatestCommand` makes the same read at the end, and the error escapes there as it does today.

**A module that fails to compile** ends only when the second nested evaluation returns, because Mill does not say before then which task failed (`../ARCHITECTURE-DATA-FLOW.md`). Until then, its test classes can still become known as far as the plugin can tell. The `+` therefore stays on both numbers, and the module's `M` is written only then.

**The caller's side** (`modules/SelectedModules`). `SelectedModules` adds every selected module to the consolidation before it runs the checks. The builder otherwise adds a module only at its first event, and `CountsLine` could not know that another module is still to come.

### Plugin: the progress line in Mill's prompt

(`SPECIFICATION.md` J-001, S-014, S-015, S-022, S-026.)

**`ProgressLineLogger`** (`mill/scalatest/`, new) is a decorator over `Task.log`, built on `DelegatingLogger` and `DelegatingPrompt`. `OutputCapture` receives it in place of `Task.log`, so it is below `CapturingLogger` and below `FailureSignallingLogger`, and both nested evaluations of `scalatest/test` share it.

The progress line is a separate line of the prompt, with the empty key and no message. This route leaves the counts the most room, and the empty key sorts first, so a short terminal hides other lines before it (`../research/mill-1.3.1-progress-in-place.md` § 3.2).

- It implements `ProgressLine` (`output/`), a port with two operations: show a text, and remove the line. The port names no Mill type, so the classes that use it can be tested in `plugin.test`.
- The first text adds the line with `setPromptLine`. Each text is the line's detail, set with `setPromptDetail`.
- It overrides one member of the prompt, `clearPromptStatuses`: after Mill has cleared every line, it adds its own again with the latest text. Mill clears the lines as each nested evaluation ends. Every other member passes through, so Mill's header and task lines are unchanged.
- Removing the line calls `removePromptLine`, and later clears then add nothing.
- Its own lock protects the latest text. It comes after `ProgressOutput`'s lock and before those of Mill's prompt.

Mill measures and cuts the detail as coloured text, so the colours of the counts do not change where the line is cut.

**Which console can redraw** (`mill/scalatest/LivePrompt`, new). `LivePrompt` answers from `Task.log` once, as the command starts:

1. The prompt's `enableTicker` must be true.
2. It follows `mill.internal.MultiLogger.logger1` and `mill.internal.PrefixLogger.logger0`, by reflection, to the `mill.internal.PromptLogger`.
3. That logger's `isInteractive()`, which is true where Mill knows the terminal's width, must be true.

`mill.internal` is outside Mill's compatibility promise. If a logger on the way has another type, or a member is missing or throws, a `LinkageError` included, the answer is that the console cannot redraw. The user then sees whole lines, which are right on every console. The progress line is never set in that case, because Mill would print it to stderr with the rest of its prompt every 60 s.

Two limits follow from asking Mill and not the terminal. A terminal that reports a width of 0 counts as one that can redraw, and Mill draws an empty prompt there. A terminal that is resized needs nothing, because Mill cuts the line at each redraw.

**No error handling for the console.** Neither `setPromptDetail` nor Mill's output stream reports a failed write, so there is nothing to handle.

### Plugin: progress files

(`SPECIFICATION.md` S-036 to S-042.)

**`FileOutput`** (`output/files/`, in place of `FileResultWriter`) owns everything that one `-f` writes: its `FileWriter`, its progress writer if it has `P`, and its result writer if it has `H` or `J`. An `-fP` has no result writer, and today nothing closes its file or reports its failure. `ResultWriters` now holds a `FileOutput` for every `-f`.

- **While the tests run**, `FileOutput` passes each progress write to the file. It catches what the write throws, if `NonFatal` matches it, and keeps the first such error. From then on it writes nothing more. The error goes neither to the consolidation nor to `HaltOnFirstFailure`, so the tests go on and nothing halts. `ProgressOutput` goes on to its other writers.
- **At the end**, `ResultWriters` asks each `FileOutput` for its result. A `FileOutput` that has kept an error does not write its human-readable output. It closes and deletes the file, and returns the `OutputFileFailure`. Every other `FileOutput` writes its result, closes the file, and handles a failure of either as `FileResultWriter` does now. `ScalatestCommand` already adds each returned failure to the command's failure, and still writes every other output.
- **Order.** `ProgressOutput` writes to the files before the console, as `ResultWriters` does.
- **A reader sees each write** because every one is flushed: `FileWriter.println` flushes, and `TerseProgress` asks `FileWriter.print` to. The file exists from the start, because *start* creates it. `FileHandles.clear` has by then deleted the file of the last run, or failed the command.

**`FileWriter`** takes the function that opens its file, so that a test can give a file that fails during the run.

### Plugin: an evaluation without a result

`scalatest/test` writes no human-readable or JSON output where it cannot run a selected module or where no test matched in any module. `ScalatestCommand` then ends the consolidation, calls *end without a result*, and only then writes the captured output to the console.

| Output | At the end, with or without `H` |
|---|---|
| whole lines | the final counts, unless the last line already gives them |
| the prompt line | the line is removed, and the final counts are written to stdout |
| characters | nothing |

- **The counts are zero without a rule for them.** `CountsLine` leaves out a module in which no test matched. Where a selected module cannot be run, no module has a run or a known test class. The consolidation has ended, so the text is the counts line and not the discovery message.
- **Characters need the separate end.** Where a selected module cannot be run, every selected module is still open as the consolidation ends. Each then has the outcome `Aborted`, for which `TerseResults` would give an `M`. Where no test matched, `TerseResults` has nothing to give.
- **Files.** `FileOutput` closes the file after the progress writer's end. An `-f` without `P` has written nothing, so it leaves no file. If a progress write failed, `FileOutput` deletes the file. The command fails in any case, for its own reason, and that failure does not name the file.

### Plugin: arguments

(`SPECIFICATION.md` S-027 to S-029, S-043 to S-045.)

- **`OutputFormatting`** (library) gains `Terse`, with the character `t`. `HumanReadableWriter` ignores it.
- **`ReporterParser`** takes the accepted characters from the reporter and from where the output goes, and no longer from every `OutputFormatting`. The console and file parsers of `P` and of `H` with `P` therefore differ in `t` alone. `ReporterKind` gains a value for `H` with `P`, for the message of the failure.
- **`ConsolidationReporterArgument`.** `Progress` and `ProgressAndHumanReadable` build their progress writer from four things: the formatting, the `Writer`, the interval, and the `ProgressLine` where the console can redraw. `ConsolidationArguments.writers` passes these in, so the arguments know nothing of Mill.
- **`ConsoleOutputArgument.default`** becomes `H` with `P`.
- **`Scalatest.Consolidation`.** `t` on `P`, and on `H` with `P`, returns a reporter of a new type that extends `FileReporter` and not `ConsoleReporter`. `.o` therefore does not compile with it. The new type of `H` with `P` keeps the default file, and that of `P` alone has none, as `P` has none today.

`mill-plugin/README.md` changes as `SPECIFICATION.md` § Scope says.

### Boundaries

| Seam | What crosses it | What sits at it |
|---|---|---|
| the library and the plugin, in process | the state; the text of the counts line and of terse progress; the selected modules, before the checks | `CountsLine`, `TerseResults`, the library's builders |
| time and `ProgressOutput` (new) | the function to run at each tick, and the time since the start at each tick | a function that `ScalatestCommand` receives: in production, a single-threaded scheduler |
| `ProgressOutput` and Mill's prompt (new) | a text to show, and the line's removal | the port `ProgressLine`, with the decorator `ProgressLineLogger` |
| Mill's logger and the plugin (new) | the answer that Mill draws a live prompt, or that it does not | `LivePrompt`, by reflection |
| an output and its text (existing) | characters and lines | the port `Writer` |
| the file system and `FileWriter` (changed) | an open file | a function that `ScalatestCommand` receives |

The time that a tick receives is monotonic. It is not the clock that the consolidation reads, which a change to the system's time can move.

## Testing

**The stand-in for time** (`mill-plugin/plugin/testSteps/src/org/scalatest/mill/`, shared by `plugin.test` and `plugin.millTest`) keeps the tick function that it receives. The test moves the time forward, and each 100 ms that passes runs one tick on the test's own thread. Nothing sleeps, and a tick never overlaps a step of the test. `InMemoryBuild` gives it to `ScalatestCommand`. A step of an in-memory build returns once all its effects are recorded, so the next tick reads a known state.

**The stand-in for Mill's prompt is Mill's own `PromptLogger`**, which `plugin.millTest` has on its class path. Its constructor takes the terminal's size, the clock and the streams, and can leave out the thread that redraws. `MillsConsole` gains a terminal, which is one of these:

- live;
- with the ticker off;
- without a known width, as where the output is a file.

It wraps the `PromptLogger` in the `PrefixLogger` and the `MultiLogger` that Mill puts around it, so the tests also cross `LivePrompt`. Each movement of time redraws the prompt, and the test reads the lines of the last redraw. Mill shows a new line only after 250 ms. `InMemoryTaskEvaluator` gains the calls that Mill's evaluation makes on the prompt: it unpauses it, sets the header and a line for each running task, and clears every line at its end. Without that clear, no test could show that the line outlives the first evaluation.

**The journey test** (J-001) and the scenarios in `SPECIFICATION.md` run in process, at the locations given there. The journey test, `ProgressOutputSpec`, `TerseProgressSpec` and S-039 to S-042 use `InMemoryBuild`. The other scenarios in the plugin use the build that their suite uses now. S-039 to S-042 use a file whose writes fail from a moment that the test chooses.

`InMemoryTestWorker` gains the abilities to cancel a test, to report a test as ignored, and to start a nested suite without finishing it (S-030, S-032).

**The sequenced programmer tests** are in one new `AnyFreeSpec`, `mill-plugin/plugin/test/src/org/scalatest/mill/output/ProgressSequenceSpec.scala`. It has three tests, and each follows one whole evaluation:

1. a console that cannot redraw;
2. a progress file;
3. a terse file.

Each drives `ProgressOutput` and its real writer with the library's builders and `SuiteEventLog`. The only stand-ins are the time and the `Writer`, which records each text with the time at which it was written. Each test asserts the whole record: what was written, when, and nothing else. One evaluation covers the discovery message, the first counts, a change inside the interval, several changes that share one line, a pause without a change, and the end. The third covers results in one tick and in several, a worker that dies, and the end. The prompt line is the fourth kind of output, and the journey test is its sequence.

**Other programmer tests**, for what no scenario names:

- `SummaryCountsSpec` becomes `SuiteAndTestCountsSpec`, and keeps its cases on scopes, nested suites and several runs. It gains a test class whose suite is still being built, a nested suite that has not started, and a module without a matched test.
- `TerseResultsSpec` (library): an ignored test that has no event, the same test in a module in which no test matched, a test that runs twice, a run that reports its abort while suites are open, and the order of results that share a state.
- `ModuleResultStateBuilderSpec`: the two new facts, before and after the workers end, and after the module ends as *not run*.
- `ProgressLineLoggerSpec` and `LivePromptSpec` (`mill-plugin/plugin/millTest/src/mill/scalatest/`), over Mill's own `PromptLogger`: the line after a clear and after its removal, coloured text that is too wide, and each way in which `LivePrompt` can fail to find an answer.

**Each seam** has a test that crosses it. The journey test crosses all of them except real time and the real file system.

**Out of process.** The feature adds no Mill run. An existing scenario of `ScalatestTestOutputFilesSpec` (`mill-plugin/plugin/integration/src/org/scalatest/mill/`) also gives an `-fP` and an `-fPt`. It asserts that the progress file has a line between the discovery message and the final counts, which only a real tick can write, and that the terse file has one character for each test.

**What only a real terminal can show** is checked by hand: that Mill finds the terminal's width through its client, that the line changes in place, and that nothing of it stays on the screen or in the scrollback. The check is one run of several seconds in each of Windows Terminal and a Linux terminal, and one with the output sent to a file. The testkit has no terminal and always passes `--ticker false`, so no automated test reaches this. The research observed the same route on both systems with a prototype. macOS and IntelliJ's terminal remain unchecked.

**Existing tests that change**, other than those that `SPECIFICATION.md` replaces or removes:

- Every test that gives no `-o` and compares the whole console gives `-oH`, because the default now starts with the discovery message, and ends with zero counts where no tests run. `MillCommandResult.isSummaryLine` (`plugin.integration`) matches every counts line, so it must take the last one.
- Every test that asserts the old summary line, in the library and in the plugin, has the new text.
- A library test that asserts the summary line of a consolidation that has not ended must end the module and the consolidation first. The line otherwise has a `+`. `ConsolidatedRuns.stateOfRunFrom` gives such a state.
- `FileResultWriterSpec` becomes `FileOutputSpec`. It gains a progress file that cannot be created although its parent is a folder, which `FileHandles.clear` does not detect.
