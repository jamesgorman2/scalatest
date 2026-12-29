# Technical design of "JVM runs that do not complete"

## Summary

A run's test event log does not say which test class the run was building when its process died, and it says nothing of a test class that the run never reached. ScalaTest core must therefore report each test class before it builds the class's suite, and the Mill plugin must give the consolidation library what it knows of each worker's test classes. The library then decides, from both, what ran without a reported end, what never ran, and why.

Decisions: [TECHNICAL-DESIGN-DECISIONS.md](TECHNICAL-DESIGN-DECISIONS.md).

## Components

`../ARCHITECTURE-APIS.md` states what crosses between core, the library and the plugin, and `../ARCHITECTURE-MODULES.md` § Consolidation library states the rules for the test classes that no run ran. This section states how each part is built.

Core paths are under `jvm/core/src/main/scala/org/scalatest/tools/` for `Framework` and `AnsiColor`, and under `dotty/core/src/main/scala/org/scalatest/` for the others. Library paths are under `dotty/consolidation/src/main/scala/org/scalatest/consolidation/`. Plugin paths are under `mill-plugin/plugin/src/org/scalatest/mill/`.

### Core: the report that a run starts on a test class

(`SPECIFICATION-SCENARIOS.md` S-025, S-026, S-027.)

**`Framework`'s task** (`ScalaTestTask.execute`). The task writes the report as the first action of the branch that builds the suite: after it has found that the run is not stopped and that the class can be loaded, and before it builds the suite or its wrapper.

- The report goes through a further function given to the task's constructor, beside the function that records a test class as not run. `Framework.createTask` binds both functions to the class name of the task's definition, so the report always gives the name that the build tool gave, and never a wrapper's name.
- The constructor that keeps ScalaTest 3.2.20's signature gives a function that does nothing.
- A class that `Framework` gives no task for never reaches `execute`, so it needs no check of its own.

**`TestEventLogEmitter`** (`tools/`). The emitter gains one operation, which writes the report if the log is open and does nothing if the log has closed. A failed write closes the log, as a failed write of any other event does.

**The test class of a top-level suite** (`tools/TestEventLogEmitter`, `tools/SuiteNodeTable`). `createTask` also binds the test class to the function that starts a top-level suite. A suite, its wrapper and the stand-in for a suite whose constructor threw therefore all pass through that function, and none of them needs a new parameter. `SuiteNodeTable` keeps the test class of a top-level suite, because each further `structure` event replaces the suite's node and must repeat it.

**Only `Framework` reports.** `Runner` and `DiscoverySuite` build every suite before the first suite starts, so a report from them would not separate a class that had started from one that had not. Nothing consolidates a run that `Runner` launches. A top-level suite that they start names no test class of its own, so a reader takes the suite's class name.

**The codec** (`events/TestEventLogEvent`, `TestEventLogEncoder`, `TestEventLogDecoder`, `StructureNode`). The encoder and the decoder must agree on these names:

| What | Form in the log |
|---|---|
| the report | an item `testClassStarting`, whose key `className` holds the fully qualified name of the test class |
| the test class of a top-level suite | the key `testClass` on the suite's node in a `structure` item |

- The encoder writes `testClass` only where it differs from the node's `className`, as it omits every other value that a reader can derive. The decoder gives the suite's class name where the key is absent. The structure of a suite without a wrapper is therefore unchanged.
- The decoder rejects `testClass` on a nested suite.

### Library: what the run state holds

**`RunEventState`** (`testresults/state/`) also holds the test classes that the run started on, in the order of the log. It takes a class from a `testClassStarting` event or, if the log has no such event for the class, from the first structure of the class's top-level suite. The last class in that order is the *last test class* of the run.

**`WorkerResultEntry`** (new, public). One entry of a worker's result: the class name and Mill's text, each as Mill gives it. `WorkerEnd` holds the entries where the worker wrote its result, and `workerEnded` takes them or that no result was written.

**A lost log.** `RunResultStateBuilder` decides once, as it builds the run's final state, that the log is lost: the run has ended, its events do not say how, and its worker wrote its result. In every other case, the entries are ignored.

**`RunTestClasses`** (new, `testresults/state/`). A run drops its events as it closes, but the module's rule needs facts from them later. Before the run drops its events, it keeps this small record for its module:

- the test classes assigned to the run's worker;
- those that the run ran;
- those that it reported as a suite, nested suites and wrapped classes included;
- those that it recorded as not run, having halted on a failure;
- how the run ended: completed, stopped, or neither, and if the worker wrote its result.

`ranNoneOfItsAssignedTestClasses` compares the assigned classes with those that the run ran or reported. It compares test classes, not the classes of suites, so a run whose only class ran in a wrapper does not show its line (`../SPECIFICATION.md` R-144).

### Library: what ran

(`SPECIFICATION-SCENARIOS.md` S-010, S-012, S-019, S-020.)

**`WorkerResultTests`** (new, `testresults/state/`). It takes a run's structure, its executions and the entries of a lost log's worker, and gives the registered tests that the entries name. `RunSuites` uses the answer beside the run's events, so that one definition of *ran* decides the outcome, the ancestors that ran with a test, attribution, and which scopes collapse. The steps are:

1. The entry's class name selects the run's top-level suites that were built from that test class.
2. Each test below those suites has an expected text: its test name if its suite has the top-level suite's `suiteId`, and otherwise its suite's `suiteId`, a full stop and its test name. The entry names the tests whose expected text equals the entry's whole text. The text is never split.
3. Entries with one text are first set against the executions of tests with that text that the log shows. If entries remain, every test with that text that the log does not show running is one that ran.
4. An entry that names no test marks only its test class as run. This covers a suite that aborted, and a test that was registered after the log ended.

The entries never give an outcome, and never add a node below a suite (`TECHNICAL-DESIGN-DECISIONS.md` "Where a worker's result does not say which of several tests ran, every one of them that the log does not show is incomplete.").

**A test class without a suite.** `RunSuites` adds a suite node to the run for each class that the run ran and that no top-level suite was built from.

- Its name, its `suiteId` and its class name are all the fully qualified class name, as they are for a test class directly under a module.
- It counts as started, and has no times and no contents.
- It takes its place among the run's top-level suites by name (`SPECIFICATION-SCENARIOS.md` S-011). A reported suite's name is usually its simple class name, so S-011 gives its test classes no package. The existing order falls back to the place in the structure where names are equal. This node has no such place, so it comes after a suite of the same name.
- It has no outcome while the run is open.

### Library: why a node has no closing event

(`SPECIFICATION-SCENARIOS.md`, Feature "Outcomes of what a run did not finish".)

**`NodeWithoutClosingEvent`** (new, `testresults/state/`) owns the rules for a registered suite, scope or test. `RunSuites` gives it the facts of the node and of the suites above it. It has no dependency on the event types, so its order can be tested apart from the tree. The first that applies decides:

| | The node | Outcome |
|---|---|---|
| 1 | is a test that its structure marks ignored, and has no event | ignored |
| 2 | is in a run that is still open | none |
| 3 | ran | aborted, *incomplete* |
| 4 | did not start because its run halted, by the existing rule, and has no aborted suite above it | not run, *halt on failure* |
| 5 | has a suite above it that reported that it aborted | not run, *could not start* |
| 6 | is in a run that stopped, and its top-level suite was built from the run's last test class or has no closing event | not run, *run stopped* |
| 7 | is in a run that has not ended, or that ended without reporting that it completed or stopped, and its top-level suite has no closing event | not run, *could not start* |
| 8 | any other | aborted, *not run* |

- `RunSuites` leaves out an attributed node before it asks for an outcome, as it does now.
- Row 1 comes before row 3 because Mill's result also has an entry for a test that ScalaTest ignored.
- Row 6 uses the last test class because ScalaTest writes `RunStopped` only as the run ends, after the suite that stopped the run has reported its own completion (`SPECIFICATION-SCENARIOS.md` S-008, S-009; `TECHNICAL-DESIGN-DECISIONS.md` "A stopped run stopped during the last test class that it started on.").
- Where a top-level suite ran more than once, rows 6 and 7 read the execution that contains the node.
- A suite whose run had halted before it started keeps its existing exception to *ran*.

**Outcomes and causes** (`testresults/state/NodeResultState`).

- `NotRunReason` has `HaltOnFailure`, `CouldNotStart` and `RunStopped`. `Other` is removed, so `NotRun` is never a failing outcome.
- `AbortCause` gains `Incomplete` and `NotRun`. `Incomplete` replaces `NoClosingEvent`, `SuiteAbortedAround` and `NeverOpened`. `NotEnded` is then a cause of runs and modules only.
- `isAbortedOrNotRun`, the collapse rule and the not-run count include a node that is aborted with the cause `NotRun`.

**`NodeNotClosed`.** One cause no longer separates the nodes that abort a completed run from those that do not (`../SPECIFICATION.md` R-102). `RunSuites` therefore finds those nodes from the facts and not from the outcome: a node that ran, has no closing event, has no aborted suite above it and, if it is a suite, was opened. A test class without a suite was never opened, so it does not abort a run that completed. It still fails the run's module, because it is itself aborted.

**The end time of an incomplete node** is the time of the nearest event that aborted something around it: the `SuiteAborted` of a suite above it or, without one, the run's `RunAborted`. It has no end time without either. This holds in a run that has not ended too.

### Library: what became of each planned test class

(`SPECIFICATION-SCENARIOS.md` S-013 to S-018, S-024.)

**`ModuleTestClasses`** (new, `testresults/state/`) holds a module's planned classes, the classes assigned to workers without a run, the messages of unreadable assignments and each run's `RunTestClasses`. It applies the rule in `../ARCHITECTURE-MODULES.md` § Consolidation library, and gives the classes that are not run, each with its reason, and the failure to attach, if there is one. It is a function of those facts and of `halted`, so it is tested without the builders or the plugin.

**When it decides.** `ModuleResultStateBuilder` calls it once, at the first of these: `workersEnded`, the module's end, or the consolidation's end while the module is open. In the last two cases, the builder first closes each open run as not ended, so that the rule sees how every run ended. A call that would change a fact after the decision throws. A module that ends as not run does not call it.

**The failure of an unreadable assignment** is `Could not find out which test classes did not run: `, then the class names in order, then each message of the caller.

### Writers

(`SPECIFICATION-SCENARIOS.md` S-029 to S-033.)

**Orange** (`AnsiColor`). `AnsiColor` is sealed, so orange is a further value in ScalaTest's own file: the 256-colour foreground 208, whose sequence is `ESC[38;5;208m`. The basic palette, which the other values use, has no orange. A terminal without 256 colours may not show orange, but the text still gives the reason. `StringReporter` does not use the new value.

**Text and colour** (`HumanReadableOutput`):

| Outcome | Text | Colour |
|---|---|---|
| aborted, *incomplete* | `*** ABORTED *** (incomplete)` | red |
| aborted, *not run* | `*** NOT RUN ***` | red |
| not run, *could not start* | `*** NOT RUN *** (could not start)` | orange |
| not run, *run stopped* | `*** NOT RUN *** (run stopped)` | orange |
| not run, *halt on failure* | `*** NOT RUN *** (halt on failure)` | yellow |

A node that failed because of something below it stays red, whatever its own reason (`../SPECIFICATION.md` R-149).

**Collapsed counts.** The line below a collapsed node counts every node in it that is not run, and has the colour of their reason. All of them have one reason: nothing below a collapsed node started, so no suite in it aborted, and every other fact that the rules read belongs to the run or to the top-level suite. The reason can differ from that of the collapsed node itself: a scope that was open as its suite aborted is red, and its count is orange.

**The summary line** (`SummaryLine`) keeps its numbers. A suite that is aborted with the cause `NotRun` counts only towards the expected suites, as it does now. A test class without a suite counts as an aborted suite.

**JSON** (`JsonOutput`, `mill-plugin/consolidated.schema.json`). The reasons are written as `incomplete`, `couldNotStart` and `runStopped`. The schema accepts only these pairs:

| Node | Outcome | Reasons |
|---|---|---|
| suite, scope or test | `aborted` | `incomplete`, `notRun`, or none where the node reported its own error |
| suite, scope or test | `notRun` | `haltOnFailure`, `couldNotStart`, `runStopped` |
| test class directly under a module | `notRun` | `haltOnFailure`, `couldNotStart`, `runStopped` |
| run | `aborted` | unchanged |
| module | `aborted`, `notRun` | unchanged |

The schema's rule that a suite, scope or test with the reason `notEnded` has no end time goes, because such a node no longer has that reason.

**Documents** (`SPECIFICATION.md` § Scope, "The documentation"). `mill-plugin/JSON.md` § Test class not run and § Test node change with the schema. In `mill-plugin/README.md`, these statements are no longer true:

- that the output does not show the test classes that a test worker did not start after its run stopped or its event log ended;
- that `*** NOT RUN ***` without `(halt on failure)` marks a failure;
- that only a halt can lead to the failure that the claims of a worker cannot be read.

### Plugin: the facts of each worker

(`SPECIFICATION-SCENARIOS.md` S-013, S-014, S-019, S-022, S-024.) The plugin no longer calculates what did not run. `JvmTestModuleRunner`'s `recordTestClassesNotRun` and `testClassesThatMayHaveStarted` are removed.

**Planned classes** (`workers/JvmTestModuleRunner`, `workers/WorkPlanFailure`). `JvmTestModuleRunner` calls `addTestClasses` as soon as `WorkPlanner` answers. `WorkPlanFailure.ForkGroupsShareFolders` gains the test classes of every fork group in the plan that failed, because they are otherwise lost with the plan.

**Assigned classes** (`workers/ScalaTestWorker`). `ScalaTestWorker.recordEnd` reads the worker's claims once: after the worker has exited and the event log reader has ended, and before it ends the run. The claims are final by then, and the run still accepts them.

| The worker | What `recordEnd` gives |
|---|---|
| has a run | `addAssigned`, on the run |
| has no run, and its process started or its launch failed | `addAssignedWithoutRun` |
| did not start (`WorkerExit.NotStarted`) | nothing |
| has claims that cannot be read | `addUnreadableAssignment`, in place of the first two |

- `ScalaTestWorker` receives the claims as a function, so its tests do not need files. `WorkerLauncher.testClassesTaken` is that function in production.
- A batch worker whose launch failed before its process started has no assigned classes. Its classes are then planned and unassigned, which gives the same reason.
- An unreadable claim does not stop the rest of the worker's end from being recorded.

**The module's last worker.** `JvmTestModuleRunner` calls `workersEnded` with `HaltOnFirstFailure`'s flag once `runWorkers` returns, and before `requireTestResult`, which asks if any class is not run. A module that fails before a worker starts, or that ends on a fatal error, does not call it.

**The worker's result** (`workers/WorkerExit`, `workers/WorkerProvider`). `WorkerExit.WithResult` holds the worker's entries. `WorkerProvider` converts Mill's `TestResult` values, and is the only plugin code that names that type. It reads only the class name and the selector's text, so a change to any other field of `TestResult` does not affect it.

- `TestResult` is internal to Mill, and the plugin supports only the Mill releases that its integration tests run on (`mill-plugin/README.md`). On another release, the conversion can throw a `LinkageError`.
- A Scala `Future` does not complete where its `map` function throws a `LinkageError`, so the module would wait for ever. The conversion must therefore turn a `LinkageError` into a failed exit itself. The worker then fails with a message that names it, as where its launch throws one.

### Boundaries

| Seam | What crosses it | What sits at it |
|---|---|---|
| core and the library, through the event log file | the report, and the test class of a top-level suite | the codec |
| the plugin and the library, in process | each module's planned and assigned classes, the entries, and the end of the last worker | the library's builders |
| Mill's worker result and the plugin | the entries | an adapter, in `WorkerProvider` |
| Mill's claim files and the plugin (existing) | the classes that a worker took | `WorkerClaims`, behind the port `WorkerLauncher` |

## Testing

Most scenarios run in process, at the test locations in `SPECIFICATION-SCENARIOS.md`. `NodeWithoutClosingEvent`, `WorkerResultTests` and `ModuleTestClasses` each have a programmer test of their own, for the order of their rules and the cases that no scenario names: twin tests with one text, an entry that names no test, an ignored test in a worker's result, and a class assigned to several workers.

**The in-memory test worker** (`mill-plugin/plugin/millTest/src/org/scalatest/mill/InMemoryTestWorker.scala`) writes the report for each class that it starts, and gains these abilities:

- to report that it starts on a test class without then reporting a suite (S-010, S-011);
- to report a wrapper suite with the test class that it was built from (S-012);
- to stop its run without halting (S-014, S-018);
- to pass over a `@DoNotDiscover` class without an event (S-015);
- to exit before its run starts, and to fail to launch (S-013, S-022);
- to print a line to its captured output (S-022);
- to give, as it exits normally, an entry for each test that completed and each suite that aborted, those after its log ended included (S-019, S-020).

`InMemoryTestWorkerSpec` compares the worker's log with that of a real `Framework`, so it keeps the first two abilities true to ScalaTest. It gains a case for a stop without a halt. The shared-folder example of S-013 needs the real `WorkPlanner.Impl` without test discovery, in place of the stub that the in-memory build uses.

**Each seam** has at least one test that crosses it:

- **Core and the library.** A test in `EmittedRunSpec` (`dotty/consolidation/src/test/scala/org/scalatest/consolidation/`) runs a wrapped class through a real `Framework`, removes the end of the log, and gives the rest to the library.
- **Mill's result.** `WorkerProviderSpec` launches a worker whose `MillTestRunnerMain`, the stand-in for Mill's own, writes real `TestResult` values in place of the empty list that it writes now. A further test makes the conversion throw a `LinkageError`.
- **The plugin and the library.** S-010 to S-024 cross it in memory.
- **Mill's claim files.** `WorkerProviderSpec` covers the files' forms, and the test below covers real ones.

**The out-of-process test.** The feature adds no Mill run. `ScalatestTestResultSpec`, "A stop that a test requests stops its whole run / After a test stops the run, the run's later suite does not run" (`mill-plugin/plugin/integration/src/org/scalatest/mill/`) also asserts that the suite that did not run is shown as not run, with the reason *run stopped*.

- Only a class that is assigned to a stopped worker has that reason, and a class that is not assigned has the reason *could not start*. The assertion therefore holds only if the plugin read the claim files that a real Mill worker wrote.
- The tests of `ExitSuite` cannot show this. The class that a dead worker left has the reason *could not start*, assigned or not.
- No out-of-process test covers the report of a class whose process dies as its suite is built, or the entries of a real Mill worker. S-025 shows that the write is complete before the build begins, and the tests of `ExitSuite` show that what a run wrote outlives its process.

**The test notation** (`dotty/common-test/src/main/scala/org/scalatest/events/`) gains the report and the test class of a top-level suite, and the marker `{orange}` joins the colour markers of `ConsolidatedRuns` and of the plugin's `MillCommandResult`.

**Existing tests whose expected text or outcome changes**, other than those that `SPECIFICATION-SCENARIOS.md` replaces or removes. In `dotty/consolidation/src/test/scala/org/scalatest/consolidation/`:

- `HumanReadableCollapseSpec`: "The count line adds `s` only where a kind's count is not 1", "A scope open when its suite aborted, with no started children, collapses inside a suite that partly ran", "A node that started never collapses into its aborted ancestor".
- `HumanReadableFailureSpec`: "A suite that aborted after some of its children ran shows its abort line after them".
- `HumanReadableFilteringSpec`: "Under all output filters, a collapsed scope keeps its count of what did not run".
- `HumanReadableFormattingSpec`: the scenarios that use `nodesNeverClosed`.
- `HumanReadableNotRunSpec`: "show the scope in red as aborted, and the count of the tests in it in yellow".
- `HumanReadableOutcomeSpec`: "A test open when its suite aborted shows `*** ABORTED ***`, in red", "A scope that had not opened when its suite aborted shows `*** NOT RUN ***`", "A scope open when its suite aborted shows `*** ABORTED ***`".
- `HumanReadableOutputSpec`: "carry the outcome's suffix on its last line".
- `HumanReadableRunSpec`: "A run aborted by a test's fatal error shows its open nodes aborted, and its abort last under the run's line", "A run that stops between two nested suites shows the second as not run, and its stop last under the run's line".
- `testresults/state/NodeResultStateSpec` and `NodeResultStateRulesSpec`: every test whose title or assertion names the cause no closing event, suite aborted around or never opened. In `NodeResultStateSpec`, also the two under "its run ended" that expect a node to be not run.
- `testresults/state/RunSuitesSpec`: the three tests that expect the outcome not run.
- `testresults/state/ModuleResultStateBuilderSpec`: the tests under "given test classes that did not run", whose operation is replaced.

In `dotty/scalatest-test/src/test/scala/org/scalatest/tools/`, each test that compares the whole log of a `Framework` run gains the report:

- `TestEventLogNodeEventsSpec`: "A suite whose beforeAll throws", "Nested suites sit under the suite that nests them", "A suite's constructor throws", "A slowpoke alert", "A test writes to both streams".
- `TestEventLogFurtherStructureSpec`: "A build tool runs a wrapped suite whose constructor throws given an empty config map".
