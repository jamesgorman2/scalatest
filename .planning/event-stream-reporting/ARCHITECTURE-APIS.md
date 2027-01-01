# Event-stream test reporting for Mill: architecture, APIs

Part of [ARCHITECTURE.md](ARCHITECTURE.md).

## The emitter and the Mill plugin

- **The runner argument** — one ScalaTest runner argument, among those `scalatest/test` adds to each run's arguments (`SPECIFICATION.md` R-053a, R-053b). It turns the emitter on, turns off the reporter ScalaTest uses when no reporter is configured (`SPECIFICATION.md` R-002), and makes the framework's `done` return an empty string in place of the end-of-run summary (`SPECIFICATION.md` R-044; `decisions/architecture-test-event-log.md` "Under the runner argument, `Framework.done` returns an empty string…"). It reaches the runner on every runtime and in every JS environment the epic covers. `scalatest/test` gets each run's argument from `RunnerArgument` (§ The Mill plugin and the consolidation library).
  - Where the test event log is a file (below), the argument carries its path. On Scala.js under `NodeJs` and on Native that is the absolute path of the module's one event log file.
  - On the JVM each worker is given the absolute path of the file in its own `processFolder`, whether the module's test sandboxing (`testSandboxWorkingDir`) is on or off. A worker's ScalaTest arguments are those of the `TestModuleUtil` that spawns it, so `scalatest/test` spawns each worker from a `TestModuleUtil` built with that worker's arguments (`research/jvm-per-worker-event-log-path.md` § 1, § 2, § 5).
  - Mill's discovery runner, which is not a run, is not given the runner argument and so does not open a test event log (`SPECIFICATION.md` R-072a; `ARCHITECTURE-DATA-FLOW.md`). Scala.js and Native have no discovery runner (`research/mill-worker-channels.md` § 4).
- **The suite test argument** — gives a JVM run a test matcher that applies to one suite only (`SPECIFICATION.md` R-179; `.docs/ubiquitous-language.md` **Test matcher**). Its form is `--suite-test <class> -t <name>` or `--suite-test <class> -z <substring>`, where `<class>` is the suite's fully qualified class name. `scalatest/test` adds it to each test worker's arguments for each suite that has test matchers of its own, unless another suite matcher selects every test of that suite (`SPECIFICATION.md` R-180). A test matcher that applies to every suite reaches the worker as a plain `-t` or `-z`.
  - `scalatest/test` cannot give the worker the user's `-s` and the test matchers after it, because ScalaTest's `Framework`, which runs the tests under Mill, rejects `-s`.
  - Only this fork's JVM `Framework` accepts the argument. `Runner`, and `Framework` on Scala.js and Native, do not.
  - Like the runner argument, it is internal: no caller outside this fork may rely on it (`SPECIFICATION.md` § Scope).
- **The argument that makes a worker halt on failure** — `--worker-halt-on-failure`, which makes a JVM run stop after its first failure (`SPECIFICATION.md` R-191). The argument takes no value. `scalatest/test` gets the argument from `RunnerArgument`, and adds it to each test worker's arguments under `--halt-on-failure`.
  - Where the emitter takes a `TestFailed`, `TestCanceled` or `SuiteAborted` of any suite of the run while the event log is open, the first such event is the run's first failure. The emitter then requests a stop of the run. A test that is already running finishes, and no further test starts. Each later test class that Mill gives the worker runs nothing, and the run writes only a `testClassNotRun` event for it. The run ends as stopped (R-189), and its worker ends normally.
  - Where the event log ends before the run has had such a failure, because a suite's structure cannot be read or an event cannot be encoded or written, the end of the event log is the run's first failure. The test class that the run is on runs to its end, and each later test class that Mill gives the worker runs nothing.
  - A run whose event log has ended writes nothing for a test class that it passes over, whatever stopped the run. The library aborts the run, because the run does not finish (R-102), and the worker ends normally.
  - Only this fork's JVM `Framework` accepts the argument, and only with the runner argument, because it relies on the emitter. `Runner`, and `Framework` on Scala.js and Native, do not accept it.
  - Like the runner argument, it is internal: no caller outside this fork may rely on it (`SPECIFICATION.md` § Scope).
- **The run's test event log** — carries exactly one run, in the codec's format. The test event log is the internal API between the emitter and the consolidation library. No consumer outside this fork may rely on it. Within one release of this fork, every consumer inside the fork may rely on it: the consolidation library reads every test event log that the release's emitter writes (`SPECIFICATION.md` § Scope; `decisions/event-log-contract.md` "The test event log's format is private to this fork." and "A test event log is read only by the release of this fork that wrote it."). Its events are the consolidator events, `runStarted`, `testClassStarting`, `structure`, `haltedOnFailure`, `testClassNotRun` and `runEnded`, and the ScalaTest events. In order:
  1. the `runStarted` event, written before the runner's construction returns, recording that the run exists, with:
     - on the JVM, under `NodeJs` and on Native, its process's PID;
     - on the JVM and Native, its process's start time;
     - under `JsDom`, the ID the run gives itself at construction;
  2. for each test class, these two events, in this order:
     - a `testClassStarting` event, with the class's fully qualified name. A run that `scalatest/test` starts writes it, on every runtime, just before it builds the class's suite. The event reports that the run starts on the class (`.docs/ubiquitous-language.md` **Starts on**). The write has reached the operating system before the build begins, so the event log contains the event even where building the suite ends the process. The run does not write the event for:
       - a test class that the run passes over, as after a stop;
       - a test class for which ScalaTest gives the build tool no task, such as a `@DoNotDiscover` class;
       - a test class whose loading fails or ends the process, because ScalaTest loads a class before it can build the class's suite;
     - a `structure` event, written when the class's suite, which is a top-level suite, starts running, once ScalaTest's filter is known. The event contains that suite's structure after filtering:
       - the suite, with its node path, name, `suiteId`, class name and the test class that the run built it from, as the `testClassStarting` event names that class. The two class names differ where the test class has the annotation `@WrapWith`, because the suite is then an instance of the wrapper class;
       - its nested suites, scopes and tests, each with:
         - its node path, parent, declared position (its place among its siblings in declared order) and name;
         - for a nested suite, its `suiteId` and class name;
         - for a scope or test, its label;
         - for a test, whether ScalaTest's filter says the suite ignores it.

     The run sends a further `structure` event for one suite, top-level or nested, where a suite instance starts or an event names a node, in each case `ARCHITECTURE-MODULES.md` § ScalaTest core, Emitter lists. The run writes that `structure` before the first event that needs it. It contains that suite's node, with its parent where it is nested, and all its scopes and tests, which replace those the earlier events gave the suite. It contains none of the suite's nested suites, which keep the structure and place they have. A node path does not change between `structure` events, so a test that a further `structure` moves to another scope keeps its node path;
  3. ScalaTest events, captured output, and what the outputs need that events lack (`research/emission-gap-analysis.md` § Short answer):
     - each assigned to its place by its node path, and written after a `structure` event that contains that node path;
     - each written as it reaches the emitter: at its send site where it has an origin, else at the wrapper that hands it off. The event log can therefore be ahead of the run's reporters, as where a user's reporter drops an event or a sorter still withholds one when the process dies;
     - each one assigned to a suite, scope or test with its *execution path*: the number of the execution that the event ran in at each place, from the top-level suite down to the event's own place. Those places are the places of the event's node path, plus, for each test among them, the scopes between the test's suite and the test. The latest `structure` that contains that test gives those scopes. A scope can run more than once in one execution of its suite. A helper suite's events name the execution of the test that ran the helper suite;
     - a nested suite of ScalaTest's path traits runs its tests as its structure is read. If such a suite has not started by the time its top-level suite ends, as after a stop, the run writes the suite's events as the top-level suite ends, before the event that closes the top-level suite. No reporter other than the emitter receives them, and neither does the build tool. If the suite starts after the run wrote its events, the run writes no more events for it;
     - events and messages attached to the run rather than to a suite, assigned to the run. Among them are the run events (`RunStarting`, `RunCompleted`, `RunStopped`, `RunAborted`, `DiscoveryStarting` and `DiscoveryCompleted`), which carry the run's own state: its expected test count, config map, discovery, times and summary and, where the run aborted, its message and throwable (`decisions/architecture-test-event-log.md` "The run's own state travels in the test event log as run events among the ScalaTest events.");
  4. under `--worker-halt-on-failure`, these events:
     - the `haltedOnFailure` event, written once, straight after the ScalaTest event that reports the run's first failure. The run does not write this event where a suite had already requested a stop, or where the ScalaTest event could not be written. Further `structure` and ScalaTest events can follow it, as from tests that were running, or from a nested suite that has not started by the time its top-level suite ends (item 3);
     - a `testClassNotRun` event, with the class's name, for each test class that Mill gives the run after its `haltedOnFailure` event and before the event log ends. The run does not start that class;
  5. the `runEnded` event, written once on every runtime, recording how the run ended (`SPECIFICATION.md` R-074a). The emitter derives it:
     - where the runner sends a closing run event, from that event alone, and writes it after that event: `RunCompleted` as completed, `RunStopped` as stopped and `RunAborted` as aborted. On the JVM, with the emitter on, the run's suites share one `Stopper`: `Framework`'s `done` sends `RunStopped` where a stop was requested through it, and `RunCompleted` otherwise (`decisions/architecture-test-event-log.md` "On the JVM, with the emitter on, a run's suites share one `Stopper`…"). With the emitter off, each suite has its own `Stopper` and `done` always sends `RunCompleted`, as in ScalaTest 3.2.20;
     - otherwise from the runner's `done`, as completed.

  What the run sends:

  - `structure` events and ScalaTest events repeat for each top-level suite. The nodes a run registers are the union of the nodes its `structure` events contain. No run sends a whole-run tree before it starts its first suite (`decisions/run-that-does-not-finish.md` "A suite's scopes and tests come from the run, one suite at a time…").
  - A run given no task does not send a `testClassStarting` or `structure` event. Of the ScalaTest events, such a run sends only those assigned to the run. Such a run sends the `runEnded` event only if the run ends.
  - The event log carries only what the consolidated output shows or uses (`decisions/event-log-contract.md` "A test event log carries what the consolidated output shows or uses, not the whole event."). Event log reading receives everything the event log carries without loss or alteration, so that the consolidated output can meet `SPECIFICATION.md` R-011.
  - What a run sends does not depend on the run's reporter configuration, so that the consolidated output does not depend on it either (`SPECIFICATION.md` R-063).

  What the library takes:

  - The library takes from each `testClassStarting` event a test class that the run started on. A reader of the event log may rely on these facts:
    - The event comes before every event of the class's suite.
    - The class's suite is the top-level suite whose `structure` names the class. The library finds the suite by that name, not by the order of the events.
    - A test class that no top-level suite names is one whose suite the run's event stream does not report, as where the process died while the run built the suite, or where the suite's structure could not be read.
    - Where the run's event stream says how the run ended, the run did not build the suite of any test class that the stream does not name. Where the stream ends without saying how the run ended, the run can have built such suites.
    - A nested suite has no `testClassStarting` event, even where its class is also one of the module's test classes.
  - The library takes three facts from the `haltedOnFailure` event: that the run halted on a failure and, from the event's place, what had started by then and which top-level suites had ended by then. `SPECIFICATION.md` § Outcomes and durations decides from these facts and the run's other events whether a suite, scope or test that never ran is *not run* or aborted. The library takes from each `testClassNotRun` event a test class that the run did not start because it had halted on a failure. A test class that a worker took has the reason *halt on failure* only where a `testClassNotRun` event names the class.
  - The library takes how the run ended from the first closing run event assigned to the run: `RunCompleted`, `RunStopped` or `RunAborted`. Where none arrived, it takes it from the first `runEnded` event. A run whose event stream ends with none of these events does not finish (`.docs/ubiquitous-language.md` **Does not finish**), as where its process dies.
  - The library takes the run's own state from whichever run events arrived (`ARCHITECTURE-MODULES.md` § Consolidation library, Consolidated test result state). A stream with the `runEnded` event but no run events is valid. That run has how it ended and none of the state the run events carry.

  How the event log carries events:

  - **Each event** is one line ending in `\n`, which the `JsDom` channel (below) forces on every runtime, since one codec serves them all. The line's first field names the event's kind.
    - The emitter writes each event as one write under one lock, so events written from different threads never interleave.
    - Event log reading decodes only whole lines, buffering unterminated bytes until more arrive.
    - A whole line that cannot be decoded ends the run's event stream there, so the run does not finish unless an earlier event says how it ended. The plugin attaches to the run a failure naming the line and why it cannot be decoded.
  - **On the JVM, on Scala.js under `NodeJs` and on Native,** the event log is one file per run, at the path the runner argument gives. The run appends each event to the file unbuffered, and the plugin reads the file while the run appends (`decisions/architecture-test-event-log.md` "On the JVM, on Scala.js under `NodeJs` and on Native, a run's test event log is one file per run.").
    - On the JVM the file has one fixed name, which Mill does not use, in the worker's `processFolder`. It is not in the worker's `sandbox`, so nothing new appears in the tests' working directory (`SPECIFICATION.md` R-053a, R-053b). Mill writes a `processFolder`'s `testargs` with `CREATE_NEW`, so it starts at most one JVM there in one evaluation of `scalatest/test` and the name cannot collide (`research/mill-test-worker-args.md` § 2.3). The plugin reads the file in each `processFolder` it starts a worker in.
      - Two fork groups share one `processFolder` where each runs only the same class or, on a case-insensitive filesystem, only classes whose names differ only in case. Mill's `testOnly` or `testForked` then fails.
      - Before it starts any worker, `scalatest/test` compares the names of the module's fork-group folders (each holds its workers' `processFolder`s), ignoring case where the filesystem does. Where two match, it does not start any worker of the module. `scalatest/test` attaches to the module a failure naming the shared folder and its fork groups.
    - On Scala.js and Native the file is in the module directory (R-159). Mill's test task gives the module one run in one process (`ARCHITECTURE-EXTERNAL-SYSTEMS.md`), so the module has one event log file.
    - Mill empties the command's `Task.dest`, which contains every module directory, before each evaluation of `scalatest/test`. The module directory contains every `processFolder`. No file left by an earlier evaluation of `scalatest/test` is then read as a run, and Mill's `CREATE_NEW` write of `testargs` succeeds. Once `scalatest/test` has resolved its selected modules and the check before any test starts has passed (`ARCHITECTURE-DATA-FLOW.md`), it creates each selected module's launcher folder afresh. The launcher folder contains the module's launcher and the file pairs it writes. Each task folder R-160 names is that task's Mill `Task.dest`.
    - The event log file never exists under its name without its complete `runStarted` event. On the JVM a `processFolder` that does not contain an event log file once its worker has ended is therefore a worker in which no run existed.
      - A worker in which no run existed does not give a PID to watch (below), so the worker has ended when its future completes: the future Mill's test queue gives for the worker or, for a module that sets `testBatchFrameworkTasks`, the future `scalatest/test` makes for its `callTestRunnerSubprocess` call. A worker whose start throws before Mill gives it a future has ended when the start throws, unless the error is fatal. `scalatest/test` rethrows a fatal error, and leaves the worker's event log reader and output capture as they are. The plugin takes the future's completion as the worker's end only where the worker's event log file did not appear. Once the future completes successfully, the worker's captured output is complete and the worker's claims are final.
        - Each worker is independent of the module's others. As a worker ends, whatever the order in which the workers started, the plugin captures any line still unterminated, stops capturing that worker's output and ends its run. A worker that fails does not affect how the others are captured or read.
        - A future that fails does not show that the worker's process has stopped. The plugin drops anything the process writes after the worker's future fails and its event log has been read.
      - A worker in which no run existed is a process that ended before any run existed in it, except in the three cases below.
        - Where a worker other than its fork group's first finds the group's queue empty, Mill's test queue starts no process for it. Such a worker is not a run.
        - Where `scalatest/test` has halted before a worker starts (`ARCHITECTURE-DATA-FLOW.md`), the worker has no process and no event log file. Such a worker is not a run, and does not give a failure.
        - Where a worker's future fails or its start throws, `scalatest/test` attaches a failure that names the worker and holds its captured output to the worker's module, with `ModuleResultStateBuilder.addFailure` (§ The Mill plugin and the consolidation library), once the plugin stops capturing (above).
      - Where no run existed in a worker that had taken a test class or had been given a class list, `scalatest/test` gives the library those test classes with `ModuleResultStateBuilder.addAssignedWithoutRun`.
  - **Under `JsDom`,** the event log is framed lines in the launcher's stdout file (`decisions/architecture-test-event-log.md` "Under `JsDom`, a run's test event log is framed lines…"). The run writes each event as one line with the window's `console.log`, which jsdom forwards to Node's stdout.
    - A line is an event only if it begins with the frame: the framing prefix and the nonce of this evaluation of `scalatest/test`, both given by the runner argument, and the run's ID from the `runStarted` event. The event follows the frame. Every other line is ordinary output of the process (below).
    - An unterminated last line of the launcher's stdout file that begins with the framing prefix is a torn event. Any other unterminated last line is the process's last line of output (`SPECIFICATION.md` R-097a).
  - **The end of a run's event stream** is the exit of the run's process (`decisions/architecture-test-event-log.md` "The plugin learns that a run's stream has ended when the run's process exits.").
    - The plugin watches the process with `ProcessHandle`, given its PID and start time. On the JVM and Native these come from the `runStarted` event. On Scala.js they come from the header of the run's launcher (`ARCHITECTURE-MODULES.md` § Mill plugin; below).
    - A PID that is gone counts as exited.
    - On the JVM, a PID that is alive counts as exited only once the worker's future has completed, and then only if its process has no start time or one that differs from the one given (`decisions/architecture-test-event-log.md` "On the JVM, the plugin compares a live process's start time with the run's only once the worker's future has completed."). Where the future failed, that process can still be the worker, so the plugin can stop reading the event log before the worker exits.
    - After the exit the plugin reads the event log to its end, since the exit can be signalled before the reader has caught up.
    - Bytes then left after the last `\n` are a torn event, and do not yield an event.
- **Each process's stdout and stderr** — carry everything the run's processes write that capture did not take against a node. The plugin captures them against the run. On Scala.js and Native they are the launcher's pair of files, without the header and, under `JsDom`, without the event log's events.
  - On the JVM a worker's stdout and stderr belong to the run whose event log file is in the worker's `processFolder`.
  - On Scala.js under `NodeJs` and on Native, a launcher's pair of files belongs to the run whose `runStarted` event carries the PID in the pair's header. Under `JsDom`, a pair belongs to the run whose events the pair's stdout file contains.
  - A pair is complete once the process its header names has exited, so the output of a process that ends before any run exists in it is captured whole (`SPECIFICATION.md` R-097a).
  - On Native the header and the `runStarted` event carry the same PID and start time. The plugin ends the run's event stream on the exit of the process the `runStarted` event names, and completes the pair on the exit of the process the header names.

## The Mill plugin and the consolidation library

The Mill plugin is the library's only caller outside the library's own tests (`decisions/event-log-contract.md` "The consolidation library's API is not promised to stay compatible…").

The plugin parses ScalaTest arguments with core's argument parser (`ARCHITECTURE-MODULES.md` § ScalaTest core). The parser returns one `Arguments.Parsed` record, with a field for each argument type, or the first argument it does not recognise or rejects. The plugin decides which arguments it takes by the fields the record holds. `scalatest/test` parses:

- its test arguments, as it reads its own arguments and before it resolves the module. It parses them with a parser list of only the flags `SPECIFICATION.md` R-125a lists, and accepts them only where they parse;
- the module's `testArgsDefault` arguments, once it has resolved the module and before it runs the module's test discovery or starts its tests. It parses them with `Framework.unrestrictedArgumentParser`, the parser list of ScalaTest's sbt `Framework` extended to accept each flag that `Framework` rejects as not supported from sbt, such as `-s`. It fails where they do not parse (`SPECIFICATION.md` R-162), and keeps the arguments of the flags R-161 lists (`ARCHITECTURE-DATA-FLOW.md`).

The library's API is in package `org.scalatest.consolidation`, and the types of its state and their builders are in `org.scalatest.consolidation.testresults.state`.

### Runner argument

`RunnerArgument.forEventLogFile(path)` returns the arguments that make a run write its test event log to the file at that path (§ The emitter and the Mill plugin). It builds them from core's runner argument definition (`ARCHITECTURE-MODULES.md` § ScalaTest core), which the plugin, outside core's package, cannot read. It throws where the path is not absolute. `scalatest/test` calls it for each worker it starts.

`RunnerArgument.forHaltOnFailure` returns the argument `--worker-halt-on-failure` (§ The emitter and the Mill plugin). `scalatest/test` does not call `RunnerArgument.forHaltOnFailure` for test discovery.

An argument that carries the framing prefix and the nonce of this evaluation of `scalatest/test`, for `JsDom`, is not built yet (`ROADMAP.md` feature 12).

### Decode

`RunEvent.decode(line)` takes one whole line of a run's test event log without its line end, and returns the event the line encodes. It uses core's decoder (`ARCHITECTURE-MODULES.md` § ScalaTest core, Codec), which the plugin, outside core's package, cannot call. Where the line cannot be decoded, it throws an exception naming the line and why.

- A caller can read two facts from a `RunEvent`:
  - `process`: the PID and start time that a `runStarted` event gives, by which the plugin watches the run's process (§ The emitter and the Mill plugin, "The end of a run's event stream"). Every other event has none.
  - `canFailNode`, which only code in `org.scalatest` can read: true where the event reports that a test, suite or run did not complete normally. Such an event can still fail nothing, so a caller reads what has failed from the state (Read, below).
- Event log reading decodes each line, then adds the event to the run with `RunResultStateBuilder.add`.

### Record

The caller records a consolidation through three builders, one for each of the root, a module and a run. Any thread can call them: the library applies one change at a time.

- A call that would change a node throws where that node, or a node above it, has ended, and then records nothing.
- Output is given one line at a time, as a `CapturedIO`: the line's text, tagged with its stream, with its line terminator where it has one.
  - The caller splits each stream into lines and decodes them to text before adding them, since a stream reaches it in chunks that can split a line or a character (`research/mill-worker-channels.md` § 1.3).
  - The caller adds a stream's unterminated last line once that stream ends, so a process that dies keeps its last line (`SPECIFICATION.md` R-097a).
- A failure is given as its message. A node keeps its failures, and its output, in the order in which they were added.

**`ConsolidatedTestResultStateBuilder`** records the root:

- `ConsolidatedTestResultStateBuilder.start(buildTool, now)` starts a consolidation.
  - `buildTool` is the name and version of the build tool that started the runs. Whether that version is supported, and the warning to show where it is not, are not built yet (`ROADMAP.md` feature 6).
  - `now` is the caller's clock. The library reads it for the start and end times of the root and of each module. No test event log holds those times.
- `add(selector)` adds a module selector, with the test modules it resolved to.
- `module(name)` returns the module's `ModuleResultStateBuilder`, adding the module where it does not exist yet. `scalatest/test` is to add every selected module before it runs the checks, so that the state shows which modules' test classes are still unknown ([Progress output on Mill's console](https://github.com/jamesgorman2/scalatest/issues/513)).
- `add(line)` and `addFailure(message)` attach output or a failure to the root (R-156, R-098e).
  - `scalatest/test` attaches to the root each root failure (`.docs/ubiquitous-language.md` **Root failure**). One is either nested evaluation (`ARCHITECTURE-DATA-FLOW.md`) throwing. Another is a module's task failing after the module ended without failing (R-184).
  - `scalatest/test` attaches an exception that a nested evaluation throws only where `scala.util.control.NonFatal` matches the exception. Any other exception escapes `scalatest/test`.
- `addToModuleOrRoot(name, line)` attaches a line of output to the module, adding the module where it does not exist yet, or to the root where the module has ended (R-173). Checking whether the module has ended and attaching the line are one step, so the module cannot end between them.
- `end()` records the root's end time. It throws where the consolidation has already ended. It does not wait for a module or run, end one or write any output. A module or run that is still open is then aborted with reason *not ended* (R-183).
  - `scalatest/test` ends the consolidation once its nested evaluations have returned or thrown and its output capture has stopped, and writes its human-readable and JSON output after that (R-027).

**`ModuleResultStateBuilder`** records one module. A module that has been added appears in every output, even where it has no run, except that the human-readable output leaves out a module whose outcome is `NoTestsMatched`.

- `start()` and `end()` record the module's start and end times, which the human-readable output's durations (`d`) and the JSON output (`../../mill-plugin/consolidated.schema.json` `$defs/module`, `startedAt` and `endedAt`) show. A run that is still open when its module ends is aborted with reason *not ended* (R-183).
  - `scalatest/test` starts a module just before it starts the module's test processes, and ends the module once the last of those processes has ended. It ends a module that has no test class to run without starting it, so that module has no start time.
- `failedToStart(message)` attaches the failure that stopped the module's tests, and ends the module without a start time (R-098e). It throws where the module has started.
- `endAsNotRun()` ends as *not run* a module whose tests the caller never started. The module then has no start time and no failure. The library, not the caller, gives the reason, *halt on failure* (R-186). The call throws where the module has started or has a failure.
- Four operations, each `private[scalatest]`, give the library what it needs to decide which of the module's test classes are *not run*, and with which reason (`ARCHITECTURE-MODULES.md` § Consolidation library, Consolidated test result state). The caller gives facts and does not give a reason:
  - `addTestClasses(classes)` adds the module's *planned* test classes: those the module is to run. The caller calls it as soon as it knows them, and before it starts a worker. The module need not have started, so a module that fails before it starts a worker, as where two of its fork groups share a folder, has planned test classes too. A module that does not compile, or whose test discovery fails, does not have any.
  - `addAssignedWithoutRun(classes)` adds the test classes assigned to a worker in which no run existed, because its process ended before its run started or could not be started. The caller does not call it for a worker that `scalatest/test` did not start because it had halted, or that found its queue empty, because such a worker does not have any assigned test classes.
  - `addUnreadableAssignment(message)` records that the caller could not find out which test classes were assigned to one worker, and why. The call does not attach a failure.
  - `workersEnded(halted)` records that the module's last worker has ended and that the caller has given the assigned test classes of every worker. If `halted` is true, `scalatest/test` had halted by then. From then on, the module's state has the module's *not run* test classes, and any failure that comes from an unreadable assignment.
    - The caller calls `workersEnded` before it reads the *not run* test classes of a module that is still open (Read, below), because the state does not give any of them until then, unless the consolidation has ended.
    - The caller calls `workersEnded` only after every run of the module has ended. `workersEnded` throws where a run of the module is still open. After `workersEnded` has returned, a call to `addRun` or to any of the four operations, `workersEnded` included, throws, because the caller has said that it has given every run and every fact about the module's test classes.
    - The caller calls it for a module that started and in which a halt kept every worker from starting.
    - The caller does not call it for a module that it ends without starting, or where running the module's tests throws. Unless the module ends as *not run*, its state then gives its *not run* test classes, and any failure that comes from an unreadable assignment, once the module or the consolidation has ended, as if `halted` were false.
    - A module that ends as *not run* does not show its planned test classes.
- `noTestsMatched()` records that no tests matched in a module that gives no test result where `scalatest/test` was given a filter argument (`.docs/ubiquitous-language.md` **Filter argument**). The module may have started, and may have runs. The call does not end the module.
- `addRun(worker)` adds a run, and returns its `RunResultStateBuilder`. The worker is optional: the position of its fork group among the groups the module's `testForkGrouping` gives, and its index within that fork group. The library numbers the module's runs from these two values (`../../mill-plugin/consolidated.schema.json` `$defs/run`, `number`).
  - The Mill plugin takes the position from its own enumeration of the module's `testForkGrouping`. It takes the worker index from the index under which it starts the worker, which Mill's folder name `worker-<i>` carries; a fork group's only worker has index 0.
  - The Mill plugin adds a worker's run once the worker's event log file exists.
- `add(line)` attaches output to the module (R-097b). The caller attaches this way the output of a runner that is not a run, such as Mill's discovery runner. Such a runner does not add a node (R-072a).
- `addFailure(message)` attaches a failure to the module (R-155). The caller attaches this way each failure that it can attribute to the module but not to a run:
  - a fork group failing to lay out, or the failure of a runner that is not a run;
  - a worker's start throwing or its future failing, where no run existed in the worker;
  - a process that ended before any run existed in it. The failure names the process's worker, says that it ended before its run started and holds the output captured from its stdout and stderr (R-097b). Several workers' output would otherwise be mixed on the module's node;
  - test classes that are *not run* with the reason *could not start*, where the module has not failed for another reason (R-197);
  - a fatal error (`ARCHITECTURE-DATA-FLOW.md`) or a `LinkageError` that running the module's tests throws. The Mill plugin then ends the module and rethrows the error.

**`RunResultStateBuilder`** records one run:

- `add(event)` adds the next event of the run's event stream, as the test event log is decoded.
- `add(line)` adds the next line captured from the stdout and stderr of the run's processes, in the order the caller read them (R-097a).
- `addFailure(message)` attaches a failure to the run (R-155). Such failures include the run's event log not being readable, the future of the run's worker failing, and the run's worker running with its output uncaptured (`ARCHITECTURE-MODULES.md` § Mill plugin, Event log reading).
- `workerEnded(result)` records, once the run's worker has ended, the result that the worker wrote for Mill, or that it wrote none (R-102). It throws where it was already called with another value. Where the worker's future failed, the caller does not call it, and the library decides what became of the module's test classes as if the worker had not written a result.
  - The caller gives each entry of the result as Mill returns it: the fully qualified name of the assigned test class, and Mill's text for the test or suite (`ARCHITECTURE-EXTERNAL-SYSTEMS.md`). The caller gives them for every worker, and does not decide whether the run's event log is lost.
  - The library uses the entries only where the event log is lost: the run's event stream ended without saying how the run ended, and the worker wrote its result. The entries then say which test classes and tests ran, and nothing else (`SPECIFICATION.md` § Outcomes and durations).
- `end()` ends the run. The caller calls it once the run's event stream has ended (§ The emitter and the Mill plugin, "Each event" and "The end of a run's event stream") and everything above has been added.
- `addAssigned(classes)`, which is `private[scalatest]`, adds the test classes assigned to the run's worker. The caller calls it once the worker has ended, when the worker's claims are final, and before it ends the run.

### Read

`ConsolidatedTestResultStateBuilder.state` returns the consolidated test result state (`.docs/ubiquitous-language.md` **Consolidated test result state**) as a `ConsolidatedTestResultState`: an immutable snapshot of the result of everything recorded up to then. A caller can read it at any time, before or after the consolidation ends. A read takes the consolidation's lock. It waits for a write in progress, and a write waits while the read builds the suites of the runs that have changed (`decisions/architecture-library-and-modules.md` "The library gives its whole state as an immutable snapshot…").

- Every node gives its `outcome`, an optional `NodeResultState`; whether it `failed` (R-046c); its `duration`; and `hasTestResult`, which is whether a test result (`.docs/ubiquitous-language.md` **Test result**) was reported in it or below it.
- The root, each module and each run give `complete`, which is whether the node has ended. The root's `complete` and `failed` are independent of each other.
- The root and each module give `attachments`, the failures and output attached to that node. A run gives its `failures` and `output`.
- The root gives its `modules`, ordered by name, and each module gives its `runs`, in number order.
- Each module gives its test classes that are *not run* (R-186), each with its reason, ordered by class name. A module gives no *not run* test class until its workers, the module or the consolidation have ended (`workersEnded`, above), so a caller that reads the state while workers run does not see a waiting test class as *not run*. For progress output ([Progress output on Mill's console](https://github.com/jamesgorman2/scalatest/issues/513)), each module is also to give its waiting test classes (`.docs/ubiquitous-language.md` **Waiting test class**), and a fact that is true once its test classes are known. A run gives each test class that it started on, or that the result of its worker names, as one of its top-level suites.

`scalatest/test` reads the state:

- while the tests run, at most once every 100 ms, for progress output (`SPECIFICATION.md` R-090c), which is not built yet ([Progress output on Mill's console](https://github.com/jamesgorman2/scalatest/issues/513));
- under `--halt-on-failure`, until it has halted, for whether a module `failed`: after each event that can fail a node, after each test worker's end and after the module's end (`ARCHITECTURE-DATA-FLOW.md`; R-185);
- once a module's workers have ended, or where the module has no test class to run, for whether the module `failed`, whether it `hasTestResult` and which of its test classes are *not run*, each with its reason (`ARCHITECTURE-MODULES.md` § Mill plugin, `scalatest/test`);
- as a module's task ends, for whether the module `failed`, in which case the task fails;
- where a module's task fails, for whether the module is `complete` and `failed`, which decide where the failure is attached (R-184);
- where a nested evaluation throws, for the modules that have neither started nor ended (`ARCHITECTURE-DATA-FLOW.md`);
- once the consolidation has ended, for its result:
  - Where every selected module has the outcome `NoTestsMatched` and no failure is attached to the root, `scalatest/test` fails without writing any human-readable or JSON output (R-175, R-176). The root has then not `failed`, because `NoTestsMatched` is not a failing outcome.
  - Otherwise, `scalatest/test` fails where the root `failed` (R-137), or where it could not write a file (R-165). Its failure names the root, where a failure is attached to it, the modules that `failed`, and every file it could not write.

What Mill's test-runner subprocess call returns affects the consolidation only through `workerEnded`. A test's status in the worker's result is never used.

### Write

A `ConsolidatedWriter` is a function that takes a `ConsolidatedTestResultState` and writes it. It takes any state, whether or not the consolidation has ended, and takes no lock of the consolidation's. The library has two:

- `HumanReadableWriter`, given the formatting and filtering characters of the `-o` or `-f` that names its output (R-138, R-139). It hands its `Writer` one line per call, without a line terminator;
- `JsonWriter`, given the filtering characters of the `-fJ` that names its output. It takes no formatting characters. It hands its `Writer` the text in pieces of bounded length, so the whole text is never in memory. A piece can end anywhere in a line, but never inside a surrogate pair.

The caller implements the trait `Writer`, which takes the text and puts it on stdout or in a file. The library's writers pass on an exception that the `Writer` throws.

- The Mill plugin has one `ConsolidatedWriter` for each human-readable or JSON output that R-048 and R-049a configure. Its `ResultWriters` gives them all one state, read once the consolidation has ended: each file's writer, then stdout's. It catches what stops a file being written, deletes the partly written file (R-147), and goes on to every other output (R-166).
- The library does not have a `ConsolidatedWriter` for progress output. The library is to give the text of progress output in two forms, and the Mill plugin is to write it:
  - the counts line, for any state. Until any module's test classes are known, the text is the message that suites are being discovered;
  - terse progress, for a state and one file: the characters of the results in the state that the library has not yet given for that file.
- The plugin's parser and writers for `P` are stubs until they are built ([Progress output on Mill's console](https://github.com/jamesgorman2/scalatest/issues/513)).

### Version

`ConsolidatedTestResultState.scalaTestVersion` is the version of `com.edc:scalatest-core_3` the library was built at, which the JSON output writes as `scalaTestVersion` (`../../mill-plugin/consolidated.schema.json` `$defs/root`). `scalatest/test` compares it with the version of `com.edc:scalatest-core_3` each selected module resolves (`ARCHITECTURE-DATA-FLOW.md`).
