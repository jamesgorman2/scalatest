# Ubiquitous language

This repo is a fork of ScalaTest that keeps test output readable, by people and by tools, on parallel and multi-module runs by reporting the nested structure of tests. This glossary fixes the terms its planning and code use.

## Runs and modules

**Run**:
One ScalaTest execution of tests: one `Runner` run, or the execution by one `Framework` runner constructed to execute tests, whether or not it is given a task. On Scala.js and Native, one run spans a controller process and the worker processes that serve it.
_Avoid_: Build, test session, invocation

**Runtime**:
The platform a run executes on: the JVM, Scala.js or Native.
_Avoid_: Platform, target, backend

**JS environment**:
The JavaScript host a Scala.js run executes in, such as Node, jsdom or a browser. Under Mill, it is the `JsEnvConfig` case that a module's `jsEnvConfig` selects, such as `NodeJs` or `JsDom`.
_Avoid_: JS env, JS runtime

**Execution mode**:
How a run schedules its suites and tests: *sequential*, one after another on one thread, or *concurrent*, on several threads at once; under `Runner`, a concurrent run may also sort its events by suite.
_Avoid_: Parallelism level, run mode

**Module**:
A build tool's unit of build, such as a Mill module or an sbt project, whose tests produce one or more runs, for example one per test-worker JVM.
_Avoid_: Project, subproject, target

**Module name**:
A module's name as its build tool writes it, such as `core.test` for a Mill module.
_Avoid_: Label, test run label

**Worker**:
A JVM process that Mill starts to run some of a module's test classes. A worker hosts at most one run.
_Avoid_: Fork, test JVM, subprocess

**Worker's result**:
The record of a worker's tests that the worker writes for Mill as the worker ends normally. A worker that dies writes none.
_Avoid_: Mill result, test report

**Fork group**:
One of the sets of test classes a Mill module's `testForkGrouping` divides its tests into. Only the workers of a fork group run that group's classes.
_Avoid_: Test group, partition

**Planned test classes**:
The test classes that a module's test manifest names. A planned test class need not be assigned to a worker. A test class that the suite matchers or Mill's test discovery leave out is not planned.
_Avoid_: Expected classes

**Waiting test class**:
A planned test class that no run of its module has started on or reported as a suite, while the module's workers, the module and the consolidation have not ended. Once any of these has ended, the class is either *not run* or left out.
_Avoid_: Pending class, queued class, unclaimed class

**Assigned test classes**:
The test classes a process running tests was to run: on the JVM, those its worker claimed from its fork group's queue or, where the module sets `testBatchFrameworkTasks`, the whole class list its worker was given; on Scala.js and Native, every test class of the module. A run *ran* an assigned test class where it started on that class or, where the run's test event log is lost, where the worker's result names that class.
_Avoid_: Claimed classes, scheduled classes

**Starts on**:
A run starts on a test class when it reports, in its test event log, that it is about to build that class's suite. The report exists even where building the suite ends the process.
_Avoid_: Claims, opens
_Context_: A run and a test class; a suite *starts* later, when ScalaTest reports that it started

## Test structure

**Test structure**:
The tree of a run's nodes as its tests are written, however many times each ran: the run at its root, containing suites, which contain nested suites, scopes and tests. A test also contains the suites it ran.
_Avoid_: Test tree, hierarchy, nesting

**Execution**:
One running of a suite, scope or test at its place, inside one execution of its parent.
_Avoid_: Attempt, invocation, retry
_Context_: A node of the test structure; unrelated to execution mode

**Node**:
An element in the test structure hierarchy as it is planned and/or executed, or the root or a module of a consolidated output. A single declaration (eg, suite, scope, test) may be referenced by multiple nodes when it is executed multiple times.
_Avoid_: Element, item, entry, test case

**Node path**:
The ID that a run's test event log gives a place in the run's test structure: the node path of the place's parent, followed by the place under that parent. Every node at that place, one for each execution, shares that node path.
_Avoid_: Invocation path, minted ID

**Name**:
A node's own text as written in the source file: a suite's suite name, or a scope's or test's text without the text of the scopes around it. ScalaTest's test name, which joins a test's scopes' text with its own, is not a node's name.
_Avoid_: Test name, full name, text
_Context_: A node of the test structure

**Label**:
A scope's or test's name as ScalaTest's formatter renders it, such as `when b` or `- should c`, without its indentation. Suites and the run node have none.
_Avoid_: Formatted name, display name
_Context_: A node of the test structure

**Outcome**:
How a node ended. Succeeded, failed, canceled and ignored belong to tests alone; pending belongs to tests and scopes; aborted may belong to any node or run record; no tests matched belongs to a module alone, if the module has no test result and no test class that is not run, and `scalatest/test` was given a filter argument; stopped belongs to a run alone, recorded on its run node or, in consolidated output, its run record; not run belongs to a module, a test class, or a suite, scope or test.
_Avoid_: Result, status, verdict

**Not run**:
The outcome of a module, test class, suite, scope or test that never ran because of a failure or a stop elsewhere. The reason is the first of these that applies: *halt on failure* if `--halt-on-failure` kept it from starting, and neither the abort of a suite above it nor the end of the event stream read from its run's test event log came first; *could not start* if a failure of its module, worker or run, or the abort of a suite above it, kept it from starting, or if it is a planned test class that was not assigned to a worker; *run stopped* if a stop of its run kept it from starting. A module can have only the reason *halt on failure*. This outcome is never a failure.
_Avoid_: Skipped, withheld, ignored
_Context_: A module, test class, suite, scope or test of the consolidated output. If none of these reasons applies to a suite, scope or test that never ran, as where its suite ended without running it, its outcome is aborted, with the reason *not run*. An ignored test stays ignored even if the run did not reach it.

**Incomplete**:
The reason for the outcome aborted of a suite, scope or test that ran, but whose closing event is not in the event stream read from its run's test event log. The node can still have ended, as where the log could not be read as far as that event.
_Avoid_: Not ended, unclosed
_Context_: A suite, scope or test of the consolidated output; not a run that does not finish

**Ran**:
A suite, scope or test ran if an event that ScalaTest sends to its reporters, including the emitter, reports it, if it is the suite of a test class that its run ran, or if a node below it ran. If the run's test event log is lost, a test that is not ignored and that the worker's result names also ran. These rules do not apply to a suite that did not start because its run had halted on a failure: such a suite ran only if one of its own tests ran, and the tests of its nested suites do not count. A suite's tests can run before the suite starts, because ScalaTest runs the tests of a path trait early.
_Avoid_: Executed, reported
_Context_: A node of the test structure; not a run that *ran* an assigned test class

**Opened**:
A suite, scope or test is opened where an event that ScalaTest sends to its reporters reports that the node started, such as `SuiteStarting`, `ScopeOpened` or `TestStarting`. A suite whose `run` is called directly, such as a suite that a test runs or a suite nested in a `DocSpec`, is never opened.
_Avoid_: Started, began

**Closing event**:
The event that reports how a node ended, such as `TestSucceeded`, `ScopeClosed` or `SuiteCompleted`.
_Avoid_: End event, completion event

**Failed node**:
A node that has a failing outcome or an attached failure, or that has a failed node among its children. A failing outcome is any outcome other than succeeded, ignored, pending, no tests matched or not run. Whether a node failed is a yes-or-no fact about it, separate from its outcome: a suite can fail without having any outcome.
_Avoid_: Red node, node with failures, rolled-up outcome
_Context_: A node of the consolidated output: the root, a module, a run, a suite, a scope or a test; not the outcome *failed* of a test, which is one failing outcome

**Declared order**:
The order in which a sequential run reports a node's children, except that the tests of a suite mixing in `RandomTestOrder` keep the order in which the suite registers them. For top-level suites that never start, it is the order in which the run would have started them.
_Avoid_: Source order

## Output

**Reporter**:
Anything that reports on a run's events through ScalaTest's `Reporter`: a reporter a runner argument such as `-o`, `-f` or `-C` configures, a reporter ScalaTest adds itself, or the emitter. A `-C` reporter is one kind, not the meaning. The reporter of an `-o` or `-f` of `scalatest/test`, `H`, `P` or `J`, is a different thing: it writes the consolidated output, and is not a ScalaTest `Reporter`.
_Avoid_: Listener

**Emitter**:
The reporter that writes a run's test event log when the run is given the runner argument. It receives each event as core sends it, before any other reporter reorders it.
_Avoid_: Event log reporter, writer

**`J` reporter**:
An `-o`, `-e` or `-f` reporter whose configuration characters include `J`, so that it writes JSON in place of text.
_Avoid_: JSON lines reporter

**Event-filter characters**:
The reporter configuration characters `N C X E H L O P Q R M`, each of which drops one kind of event from what the reporter writes.
_Avoid_: Filter flags, suppression characters

**Output argument**:
An `-o` or `-f` argument of `scalatest/test`: an `-o` names the stdout of `scalatest/test`, and an `-f` names the file at the path that follows it.
_Avoid_: Output flag, output option, reporter argument

**Output formatting**:
A change an output argument makes to how its human-readable and progress output is written: without colour, with durations or, for progress output in a file, as terse progress. Its key is its *formatting character* on the output argument, `w`, `d` or `t`, which is not a ScalaTest reporter configuration character.
_Avoid_: Format flag, formatting option

**Counts line**:
The line that gives how many suites and tests are expected to run, how many of each have ended, and how those ended. Progress output that is not terse progress writes it, and human-readable output ends with it.
_Avoid_: Status line, totals

**Progress line**:
The one line that progress output updates in place on a console where Mill redraws its prompt. It shows the latest counts line or, before there are counts, a message that suites are being discovered.
_Avoid_: Prompt line, status line
_Context_: The console; not a counts line that progress output adds to a file or to a console that cannot redraw

**Summary line**:
The counts line that human-readable output ends with. It gives the final counts.
_Avoid_: Footer, final progress output
_Context_: Human-readable output of `scalatest/test`; not ScalaTest's end-of-run summary

**Counted as succeeded, failed or aborted**:
How a counts line classifies a suite that has ended. The suite counts as *aborted* if its outcome is aborted, as *failed* if it is any other failed node, and as *succeeded* otherwise. A suite that never ran has not ended, so it counts only among the suites expected.
_Avoid_: Completed suite
_Context_: A suite in a counts line. *Succeeded* and *failed* are not outcomes of a suite.

**Terse progress**:
Progress output that is one character for each test that ends, each suite or run that aborts, and each module that fails for a reason other than a failed child, in place of counts lines. Only a file can have it.
_Avoid_: Dots, compact progress, character stream

**Output filter**:
A rule of an output argument that omits one kind of node or message from its human-readable or JSON output; the filter *matches* the nodes or messages it omits. Its key is its *filtering character* on the output argument, `c`, `x`, `e`, `o`, `m` or `r`, which is distinct from ScalaTest's event-filter characters, which drop events from what a reporter writes.
_Avoid_: Event-filter character, filter character, filter flag

**Test output**:
Output written from within a suite, scope or test, such as logging. It excludes the test framework's own reporting and I/O that is the behaviour under test or that the test itself captures. It does not depend on the thread, stream or code that writes it, or on whether it can be captured.
_Avoid_: Logs, console output

**Worker output**:
Output from the test harness executing a run, such as a JVM warning or what the build tool's test runner writes. It excludes the test framework's own reporting and comes from no suite, scope or test. It does not depend on whether it can be captured or attributed.
_Avoid_: Other output, raw output, leftover output

**Captured against**:
How captured output relates to a node: output is captured against the most specific node that the means which captured the output ties it to: a suite, scope or test, a run, a module, or the root. Output that is tied to a module which has ended is captured against the root.

**Captured from**:
How captured output relates to a process's stdout or stderr: output is captured from that stream when it is read from the stream from outside the process.

## Consolidation

**Consolidation**:
Bringing things together into a single place.
_Avoid_: Aggregation, merging, report generation

**Consolidated test result state**:
A consolidation's test result at one moment. It contains the root, its modules, their runs and the nodes below them. It is *complete* after it has ended and nothing more can be added to it. It has *failed* after anything has failed the evaluation of `scalatest/test` that it belongs to.
_Avoid_: Consolidation state, result, status, running, snapshot

**Root**:
The top node of a consolidated output, which stands for the consolidation as a whole and contains its modules. Under `scalatest/test`, it stands for an evaluation of `scalatest/test`.
_Avoid_: Top node, report node, summary node
_Context_: Consolidated output; unrelated to the run at the root of a test structure

**Root failure**:
A failure that `scalatest/test` attaches to the root. It is one of:

- an exception that `scalatest/test` captures while the consolidation is open and that cannot be attributed to a module, a run or a test, such as the exception that Mill's evaluation of the selected modules' tests throws. It is not a root failure where it is a fatal exception, or is thrown as `scalatest/test` attaches a failure to the root;
- the failure of the task that runs a module's tests, where the module had already ended without failing.

_Avoid_: Global failure, unowned failure, failure that belongs to no module

**Event stream**:
One run's events, test structure and the output it captures, in the order the run produced them, independent of how they are carried. The event stream read from a test event log ends at the first error in reading the log, as where one of its lines cannot be decoded. To decide what the consolidated output shows, an event that is not in that stream counts as one that the run did not send.
_Avoid_: Event log, event feed

**Test event log**:
The written record of one run's event stream, as the run wrote it and before it is read back into an event stream. Shortened to "event log" where nothing else could be meant.
_Avoid_: Channel, event stream, event file

**Does not finish**:
Said of a run whose event stream ends without recording how the run ended, completed, aborted or stopped, as when its process dies. The run's first `RunCompleted`, `RunAborted` or `RunStopped` records it or, where the run has none of them, its `runEnded` event.

**Lost**:
Said of a run's test event log where the run's worker gives Mill the worker's result, but no event read from the log says how the run ended.
_Avoid_: Truncated, missing
_Context_: A test event log. If the worker dies, the log is not lost.

**Test manifest**:
The test classes one evaluation of `scalatest/test` is to run for one module, each either claimed (picked up to run) by one or more of the module's test processes or not yet claimed by any. It names classes only, not their nested suites, scopes or tests. Shortened to "manifest" where nothing else could be meant.
_Avoid_: Test plan, class list, expected tests

**Check**:
What `scalatest/test` does for each selected test module, before any test starts, to find out if it can run the module's tests. A check *fails* only if an error ends it before it finds the answer.
_Avoid_: Validation, preflight

**Halt on failure**:
What `scalatest/test` does under `--halt-on-failure`. After it finds a failure, it does not start any more modules' tests, test workers or test classes, and it waits for those that are running. It finds a failed check only after every check has ended. A run also stops after its own first failure. A run *halted on a failure* if its own first failure stopped it. If a suite's request stopped it, it did not halt on a failure.
_Avoid_: Stop, abort, fail fast; *halt* as a noun
_Context_: `scalatest/test` and its runs; a suite can also stop its run, without a failure

**Task folder**:
The folder Mill gives a task to write its files in.

**Module directory**:
The directory that `scalatest/test` owns for one test module, in Mill's output folder.
_Avoid_: Module folder, module's output folder, module dest

**Supported Mill release**:
A Mill release on which the Mill plugin's integration tests passed, as listed by the running release of this fork. Any other Mill release is unsupported, even within the same major version.
_Avoid_: Compatible Mill version, Mill version range

**Module selector**:
An argument of `scalatest/test` that names test modules, such as `__.test` or `foo.test`.
_Avoid_: Selector, task selector

**Suite matcher**:
A `-w`, `-m` or `-s` argument, which matches suites by package or class name. It is given to `scalatest/test`, on its command line or by a `ConsolidatedTest` module, or is in a test module's own `testArgsDefault`.
_Avoid_: Class selector, test selector, class filter

**Test matcher**:
A `-t` or `-z` argument, which matches tests by name. It applies to the suite of the latest `-s` before it or, where no `-s` is before it, to every suite that runs. It is given in the same places as a suite matcher.
_Avoid_: Test filter, test selector

**Filter argument**:
A `-w`, `-m`, `-s`, `-t`, `-z`, `-n` or `-l` argument given to `scalatest/test`, on its command line or by a `ConsolidatedTest` module, so that fewer of the selected test modules' tests may run. An argument in a module's own `testArgsDefault` is not a filter argument.
_Avoid_: Test filter, test selector

**Test result**:
A report, in an event that ScalaTest sends to its reporters, of a test as succeeded, failed, ignored, pending or canceled, or of a suite as aborted. Where a suite or test is aborted without an event reporting the abort, such as because it has no closing event or its run never ended, that abort is not a test result.
_Avoid_: Test outcome
_Context_: Events; not a node's outcome

**Test argument**:
An argument of `scalatest/test` after its `--`. The test arguments apply to every run of each test module that `scalatest/test` selects.
_Avoid_: Framework argument
