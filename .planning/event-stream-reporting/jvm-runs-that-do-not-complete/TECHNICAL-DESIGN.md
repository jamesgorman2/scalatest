# Technical design of "JVM runs that do not complete"

## Summary

A run's test event log does not say which test class the run was building when its process died, and it says nothing of a test class that the run never reached. ScalaTest core must therefore report each test class before it builds the class's suite, and the Mill plugin must give the consolidation library what it knows of each worker's test classes. The library then decides, from these two sources, what ran without a reported end, what never ran, and why.

Decisions: [TECHNICAL-DESIGN-DECISIONS.md](TECHNICAL-DESIGN-DECISIONS.md).

## Components

`../ARCHITECTURE-APIS.md` states what crosses between core, the library and the plugin, and `../ARCHITECTURE-MODULES.md` § Consolidation library states where the library places each test class that no run reported as a suite. This section states how each part is built.

Core paths are under `jvm/core/src/main/scala/org/scalatest/tools/` for `Framework` and `AnsiColor`, and under `dotty/core/src/main/scala/org/scalatest/` for the others. Library paths are under `dotty/consolidation/src/main/scala/org/scalatest/consolidation/`. Plugin paths are under `mill-plugin/plugin/src/org/scalatest/mill/`.

### Core: the report that a run starts on a test class

(`SPECIFICATION-SCENARIOS.md` S-025, S-026, S-027.)

**`Framework`'s task** (`ScalaTestTask.execute`). The task writes the report as the first action of the branch that builds the suite: after it has found that the run is not stopped and that the class can be loaded, and before it builds the suite or its wrapper.

- The task's constructor takes a further function, which writes the report, beside the function that records a test class as not run. `Framework.createTask` binds both functions to the class name of the task's definition, so the report always gives the name that the build tool gave, and never a wrapper's name.
- The constructor that keeps ScalaTest 3.2.20's signature passes a function that does nothing.
- A class that `Framework` gives no task for never reaches `execute`, so it needs no check of its own.

**`TestEventLogEmitter`** (`tools/`). The emitter gains one operation, which writes the report if the log is open and does nothing if the log has closed. A failed write closes the log, as a failed write of any other event does.

**The test class of a top-level suite** (`tools/TestEventLogEmitter`, `tools/SuiteNodeTable`). `createTask` also binds the test class to the function that starts a top-level suite. A suite, its wrapper and the stand-in for a suite whose constructor threw therefore all pass through that function, and none of them needs a new parameter. `SuiteNodeTable` keeps the test class of a top-level suite, because each further `structure` event replaces the suite's node and must repeat it.

**Only `Framework` reports.** `Runner` and `DiscoverySuite` build every suite before the first suite starts, so a report from either would not separate a class that had started from one that had not. A top-level suite that `Runner` or `DiscoverySuite` starts names no test class of its own, so a reader takes the suite's class name.

**The codec** (`events/TestEventLogEvent`, `TestEventLogEncoder`, `TestEventLogDecoder`, `StructureNode`). The encoder and the decoder must agree on these names:

| What | Form in the log |
|---|---|
| the report | an item `testClassStarting`, whose key `className` holds the fully qualified name of the test class |
| the test class of a top-level suite | the key `testClass` on the suite's node in a `structure` item |

- The encoder writes `testClass` only where it differs from the node's `className`, as it omits every other value that a reader can derive. The decoder gives the suite's class name where the key is absent. The structure of a suite without a wrapper is therefore unchanged.
- The decoder rejects `testClass` on a nested suite.

### Library: what the run state holds

(`SPECIFICATION-SCENARIOS.md` S-010, S-019, S-020, S-035, S-036.)

**`RunEventState`** (`testresults/state/`) also holds the test classes that the run started on, in the order of the log. It takes each class from its `testClassStarting` event. The last class in that order is the *last test class* of the run.

**`WorkerResultEntry`** (new, public). One entry of a worker's result: the class name and Mill's text, each as Mill gives it. `WorkerEnd` holds the entries where the worker wrote its result, and `workerEnded` takes either the entries or the fact that the worker did not write a result.

**A lost log.** `RunResultStateBuilder` decides once, as it builds the run's final state, that the log is lost: the run has ended, its events do not say how, and its worker wrote its result. In every other case, the entries are ignored.

**`RunTestClasses`** (new, `testresults/state/`). A run drops its events as it closes, but the module's rule needs facts from them later. Before the run drops its events, it keeps this small record for its module:

- the test classes assigned to the run's worker;
- those that the run ran;
- those that it reported as a suite, nested suites and wrapped classes included;
- those that it recorded as not run, having halted on a failure;
- how the run ended: completed, stopped or neither;
- that the worker wrote its result, where it did.

`ranNoneOfItsAssignedTestClasses` compares the assigned classes with those that the run ran or reported. It compares test classes, not the classes of suites, so a run whose only class ran in a wrapper does not show its line (`../SPECIFICATION.md` R-144).

### Library: what ran

(`SPECIFICATION-SCENARIOS.md` S-010, S-012, S-019, S-020.)

**`WorkerResultTests`** (new, `testresults/state/`). It takes a run's structure, its executions and the entries of a lost log's worker, and gives the registered tests that the entries name. `RunSuites` uses the answer beside the run's events, so that one definition of *ran* decides the outcome, the ancestors that ran with a test, attribution, and which scopes collapse. The steps are:

1. The entry's class name selects the run's top-level suites that were built from that test class.
2. Each test below those suites has an expected text: its test name if its suite has the top-level suite's `suiteId`, and otherwise its suite's `suiteId`, a full stop and its test name. The entry names the tests whose expected text equals the entry's whole text. The text is never split.
3. A test counts as one that ran where an entry names it, it is not ignored, and the log does not show it running. The number of entries with one text does not matter.
4. An entry that names no test marks only its test class as run. Such an entry comes from a suite that aborted, or from a test that no `structure` event read from the log contains.

The entries never give an outcome, and never add a node below a suite (`TECHNICAL-DESIGN-DECISIONS.md` "Where several tests share one text in a worker's result…").

**A test class without a suite.** `RunSuites` adds a suite node to the run for each class that the run ran and that no top-level suite was built from.

- The node's `suiteId`, class name and name are all the fully qualified class name, as they are for a test class directly under a module.
- The node counts as started, and has no start time and no contents. The rule for the end time of an incomplete node (below) applies to the node.
- The node takes its place among the run's top-level suites by name (`SPECIFICATION-SCENARIOS.md` S-011). Among suites of the same name, the position of its `testClassStarting` event is its start order. Where only the worker's result names the class, the node comes last among them.
- The node has no outcome while the run is open.

### Library: why a node has no closing event

(`SPECIFICATION-SCENARIOS.md`, Feature "Outcomes of what a run did not finish", and S-019, S-020 and S-023.)

**`NodeWithoutClosingEvent`** (new, `testresults/state/`) owns the rules for a registered suite, scope or test. `RunSuites` gives it the facts of the node and of the suites above it. It has no dependency on the event types, so the order of its rules can be tested without the node tree. It applies these steps in order:

1. A test that its structure marks ignored, and that has no event, is ignored. This step comes before the second, so an ignored test is ignored even while its run is open.
2. A node in a run that is still open has no outcome.
3. A node that ran is aborted with the reason *incomplete*.
4. Any other node takes the first outcome that applies in the list in `SPECIFICATION.md` § Scope, "The reasons *could not start* and *run stopped*".

The facts for the fourth step are:

- A run stopped during the test class of a node where the node's top-level suite was built from the run's last test class. The last test class identifies the suite that stopped the run because ScalaTest writes `RunStopped` only as the run ends, after that suite has reported its own completion (`SPECIFICATION-SCENARIOS.md` S-008, S-009; `TECHNICAL-DESIGN-DECISIONS.md` "A stopped run stopped during the last test class that it started on.").
- The suite of a node's test class had not ended where the node's top-level suite has no closing event. Where a top-level suite ran more than once, `RunSuites` reads the execution that contains the node.
- The existing rule for *halt on failure* applies only to a node that has no aborted suite above it.

`RunSuites` leaves out an attributed node before it asks for an outcome, as it does now. A suite whose run had halted before the suite started keeps its existing exception to *ran*.

**Outcomes and causes** (`testresults/state/NodeResultState`).

- `NotRunReason` has `HaltOnFailure`, `CouldNotStart` and `RunStopped`. `Other` is removed, so `NotRun` is never a failing outcome.
- `AbortCause` gains `Incomplete` and `NotRun`. `Incomplete` replaces `NoClosingEvent`, `SuiteAbortedAround` and `NeverOpened`. `NotEnded` is then a cause of runs and modules only.
- The not-run count includes a node that is aborted with the cause `NotRun`.

**`NodeNotClosed`.** One cause no longer separates the nodes that abort a completed run from those that do not (`../SPECIFICATION.md` R-102). `RunSuites` therefore finds those nodes from the facts and not from the outcome: a node that ran, has no closing event, has no aborted suite above it and, if it is a suite, was opened. A test class without a suite was never opened, so it does not abort a run that completed. It still fails the run's module, because it is itself aborted.

**The end time of an incomplete node** is the time of the nearest event that aborted something around it: the `SuiteAborted` of a suite above it or, without one, the run's `RunAborted`. A node with neither event has no end time. The rule is the same in a run that has not ended.

### Library: what became of each planned test class

(`SPECIFICATION-SCENARIOS.md` S-013 to S-018, S-024, S-034.)

**`ModuleTestClasses`** (new, `testresults/state/`) holds a module's planned classes, the classes assigned to workers without a run, the messages of unreadable assignments, the `halted` value given to `workersEnded`, and each run's `RunTestClasses`. It gives the classes that are not run, each with its reason, and the failure to attach, if there is one. It is a function of those facts, so it is tested without the builders or the plugin.

A test class is *reported as a suite* where a `structure` of any of the module's runs names it as the class of a suite, nested suites included, or as the test class that a top-level suite was built from. For each planned class that no run ran or reported as a suite, `ModuleTestClasses` finds the outcomes in `SPECIFICATION.md` § Scope, "Test classes that no run ran", in the order of that list, from these facts:

1. Not shown, with a failure: an unreadable assignment exists, and the class was not assigned to any worker that the library knows of.
2. *Halt on failure*: `halted` is true, and every worker that the class was assigned to recorded the class with a `testClassNotRun` event. A class that was not assigned to any worker meets this condition where `halted` is true.
3. *Could not start*: the class was not assigned to any worker, or any of these is true of a worker that it was assigned to:
   - the worker did not have a run;
   - the worker did not write its result;
   - the worker's run has not ended, or ended without reporting that it completed or stopped, as a run whose test event log is lost does.
4. *Run stopped*: a worker that the class was assigned to had a run that stopped.
5. Not shown: every worker that the class was assigned to had a run that completed.

The conditions read the facts of all of a class's workers together, so a class that two workers claimed has one outcome, whatever the order in which the workers ended.

**When it applies.** `ModuleResultStateBuilder` stores the facts, and the end of the workers is one of them. Each time it builds the module's state, it derives from the facts the classes that are not run and the failure to attach. The state has neither until the workers, the module or the consolidation have ended. Once a module has ended as *not run*, its state has neither, even where its workers had ended first. `endAsNotRun` counts the derived failure as a failure of the module, and so throws where there is one. The end of the module or of the consolidation closes each open run as not ended, so that the rule sees how every run ended.

**The failure of an unreadable assignment** has the message `Could not find out which test classes did not run: `, followed by the class names in order and then by each message that the caller gave.

### Writers

(`SPECIFICATION-SCENARIOS.md` S-029 to S-033, S-037.)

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

**Collapsed counts.** The line below a collapsed node counts every node in it that is not run, and has the colour of their reason. All of them have one reason: nothing below a collapsed node started, so no suite in it reported that it aborted, and every other fact that the rules read belongs to the run or to the top-level suite. The reason can differ from that of the collapsed node itself: a scope that was open as its suite aborted is red, and its count is orange.

**The summary line** (`SummaryLine`) keeps its numbers. A suite that is aborted with the cause `NotRun` counts only towards the expected suites, as it does now. A test class without a suite counts as an aborted suite.

**JSON** (`JsonOutput`, `mill-plugin/consolidated.schema.json`). The reasons are written as `incomplete`, `couldNotStart` and `runStopped`. The schema accepts only these pairs:

| Node | Outcome | Reasons |
|---|---|---|
| suite, scope or test | `aborted` | `incomplete`, `notRun`, or none where the node reported its own error |
| suite, scope or test | `notRun` | `haltOnFailure`, `couldNotStart`, `runStopped` |
| test class directly under a module | `notRun` | `haltOnFailure`, `couldNotStart`, `runStopped` |
| run | `aborted` | unchanged |
| module | `aborted`, `notRun` | unchanged |

The schema's rule that a suite, scope or test with the reason `notEnded` has no end time is removed, because these nodes no longer have that reason.

**Documents** (`SPECIFICATION.md` § Scope, "The documentation"). `mill-plugin/JSON.md` § Test class not run and § Test node change with the schema. In `mill-plugin/README.md`, these statements are no longer true:

- § Formatting and filtering characters: that everything that is not run is yellow;
- § Human-readable output:
  - that a run's line is shown only if the run aborted or stopped, or has output of its own;
  - that the output does not show the test classes that a test worker did not start after its run stopped or its event log ended;
  - that `*** NOT RUN ***` without `(halt on failure)` marks a failure;
- § Results and failures: that *not run* applies only to what did not start because `scalatest/test` had halted, and that its only reason is *halt on failure*;
- in the text on the module failure for claims that cannot be read: that only a halt leads to it, and that the output then shows none of the module's test classes as not run.

### Plugin: the facts of each worker

(`SPECIFICATION-SCENARIOS.md` S-013, S-014, S-019, S-024, S-034, S-035.) The plugin no longer calculates what did not run. `JvmTestModuleRunner`'s `recordTestClassesNotRun` and `testClassesThatMayHaveStarted` are removed.

**Planned classes** (`workers/JvmTestModuleRunner`, `workers/WorkPlanFailure`). `JvmTestModuleRunner` calls `addTestClasses` as soon as `WorkPlanner` answers. `WorkPlanFailure.ForkGroupsShareFolders` gains the test classes of every fork group in the plan that failed, because they are otherwise lost with the plan.

**Assigned classes** (`workers/ScalaTestWorker`). `ScalaTestWorker.recordEnd` reads the worker's claims once: after the worker has exited and the event log reader has ended, and before it ends the run. The claims are final by then, and the run still accepts them.

| The worker | What `recordEnd` gives |
|---|---|
| has a run | `addAssigned`, on the run |
| has no run, and its process started or its launch failed | `addAssignedWithoutRun` |
| did not start (`WorkerExit.NotStarted`) | nothing |
| has claims that cannot be read | `addUnreadableAssignment`, in place of the first two |

- `ScalaTestWorker` receives the claims as a function, so its tests do not need files. `WorkerLauncher.assignedTestClasses` is that function in production.
- A batch worker is assigned its whole class list unless its exit is `NotStarted`, so a batch worker whose launch failed is assigned the list too. `WorkerProvider.Batch` therefore gives the whole list in every case, and `ScalaTestWorker` does not ask for it where the exit is `NotStarted`. Without the assignment, the halt that the failed launch causes under `--halt-on-failure` would give the classes the reason *halt on failure*.
- An unreadable claim does not stop the rest of the worker's end from being recorded.

**The module's last worker.** `JvmTestModuleRunner` calls `workersEnded` with `HaltOnFirstFailure`'s flag once `runWorkers` returns, and before `requireTestResult`, which asks if any class is not run. `../ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library, Record, gives the modules for which it does not call `workersEnded`.

**A test class that no test worker took** (`SPECIFICATION-SCENARIOS.md` S-038, S-039). After `workersEnded`, and before `requireTestResult`, `JvmTestModuleRunner` attaches the failure `These test classes did not run, because no test worker took them from Mill's test queue: <class names>` where the module has not failed for another reason and has a test class with the reason *could not start*. Every other cause of that reason has already failed the module, so the plugin does not need to know which classes were left in the queue. A halt gives such a class the reason *halt on failure*, so it does not get this failure. Under `--halt-on-failure`, this failure halts `scalatest/test` as any other failure of a module does.

**The worker's result** (`workers/WorkerExit`, `workers/WorkerProvider`). `WorkerExit.WithResult` holds the worker's entries. `WorkerProvider` converts Mill's `TestResult` values, and is the only plugin code that names that type. It reads only the class name and the selector's text, so a change to any other field of `TestResult` does not affect it.

- The plugin supports only the Mill releases that its integration tests run on (`mill-plugin/README.md`). `TestResult` is `@internal` (`../ARCHITECTURE-EXTERNAL-SYSTEMS.md`), so on another release the conversion can throw a `LinkageError`.
- A Scala `Future` does not complete where its `map` function throws a `LinkageError`, so the module would wait for ever. `WorkerProvider` must therefore turn a `LinkageError` from the conversion into a failed exit itself. The conversion is a function given to `WorkerProvider`, so a test can give one that throws. The worker then fails with a message that names the worker, as it does where the worker's launch throws a `LinkageError`.

### Boundaries

| Seam | What crosses it | What sits at it |
|---|---|---|
| core and the library, through the event log file | the report, and the test class of a top-level suite | the codec |
| the plugin and the library, in process | each module's planned and assigned classes, the entries, and the end of the last worker | the library's builders |
| Mill's worker result and the plugin | the entries | an adapter, in `WorkerProvider` |
| Mill's claim files and the plugin (existing) | the classes that a worker took | `WorkerClaims`, behind the port `WorkerLauncher` |

## Testing

Most scenarios run in process, at the test locations in `SPECIFICATION-SCENARIOS.md`. `NodeWithoutClosingEvent`, `WorkerResultTests` and `ModuleTestClasses` each have a programmer test of their own, for the order of their rules and for these cases, which no scenario names:

- two tests that have the same text in Mill's result;
- an entry that names no test;
- an ignored test in a worker's result;
- a class assigned to several workers;
- a class that a halt kept from starting.

`JvmTestModuleRunnerSpec` gains the case of a batch worker whose launch fails under `--halt-on-failure`: its classes have the reason *could not start*.

**The in-memory test worker** (`mill-plugin/plugin/millTest/src/org/scalatest/mill/InMemoryTestWorker.scala`) writes the report for each class that it starts, and gains these abilities:

- to report that it starts on a test class without then reporting a suite (S-010, S-011, S-022);
- to report a wrapper suite with the test class that it was built from (S-012);
- to stop its run without halting (S-014, S-018);
- to pass over a `@DoNotDiscover` class without an event (S-015, S-035);
- to exit before its run starts, and to fail to launch (S-013);
- to go on running while an error in Mill's process ends its module (S-013);
- to leave claim files that cannot be read (S-034);
- to fail to take a test class from its queue, so that the class's file stays there, as where Mill cannot move the file (S-038, S-039);
- to print a line to its captured output (S-022);
- to give, as it exits normally, an entry for each test that reported an outcome and each suite that aborted, including those after its log ended (S-019, S-020).

`InMemoryTestWorkerSpec` compares the worker's log with that of a real `Framework`, so it keeps the first two abilities true to ScalaTest. It gains a case for a stop without a halt. The shared-folder example of S-013 needs the real `WorkPlanner.Impl` without test discovery, in place of the stub that the in-memory build uses. The example of S-013 whose files cannot be written needs a worker provider that throws for one fork group, as `JvmTestModuleRunnerSpec` has.

**Each seam** has at least one test that crosses it:

- **Core and the library.** A test in `EmittedRunSpec` (`dotty/consolidation/src/test/scala/org/scalatest/consolidation/`) runs a wrapped class through a real `Framework`, removes the end of the log, and gives the rest to the library.
- **Mill's result, as `WorkerProvider` receives it.** `WorkerProviderSpec` launches a worker whose `MillTestRunnerMain`, the stand-in for Mill's own, writes real `TestResult` values in place of the empty list that it writes now. A further test gives `WorkerProvider` a conversion that throws a `LinkageError`.
  - The first test forks a JVM and waits for it to end, which is expensive, so there is only one such test.
  - The class paths of `SampleJvmTestModuleInputs` are all empty now, so its worker always exits without a result. It gains the test-runner class path that `SampleJvmWorker` builds, which puts the stand-in first.
- **Mill's result, as Mill writes its entries.** A new test in `millTest` runs a test class with a nested suite, and a test class with the annotation `@WrapWith`, through a real `Framework` in process, as `InMemoryTestWorkerSpec` does. It converts the events that `Framework` sends with Mill's own `TestRunnerUtils.parseRunTaskResults` and then with the plugin's conversion. It gives the library the entries, with an event log that ends before the tests, and checks that each test is incomplete in its own suite.
- **The plugin and the library.** S-010 to S-024, S-034, S-035, S-038 and S-039 cross it in memory.
- **Mill's claim files.** `WorkerClaimsSpec` covers the files' forms, and the test below covers real ones.

**The out-of-process test.** The feature adds no Mill run. `ScalatestTestResultSpec`, "A stop that a test requests stops its whole run / After a test stops the run, the run's later suite does not run" (`mill-plugin/plugin/integration/src/org/scalatest/mill/`) also asserts that the suite that did not run is shown as not run, with the reason *run stopped*.

- Only a class that is assigned to a stopped worker has that reason, and a class that is not assigned has the reason *could not start*. The assertion therefore holds only if the plugin read the claim files that a real Mill worker wrote.
- The tests of `ExitSuite` cannot show that the plugin read the claim files, because a class that a dead worker left has the reason *could not start*, assigned or not.
- No out-of-process test covers the report of a class whose process dies as its suite is built. S-025 shows that the write is complete before the build begins, and the tests of `ExitSuite` show that what a run wrote outlives its process.
- No test covers Mill's own main class as it writes the entries to `out.json` and Mill reads them back. The risk is small: a Mill release that changed only that step would lose the entries, and a test class or test that ran after a log was lost would then be shown as not run.

**The test notation** (`dotty/common-test/src/main/scala/org/scalatest/events/`) gains the report, as a line of its own, and the test class of a top-level suite. `TestRunBuilder` builds a report only where the notation has that line, because core's tests also use it for the expected logs of runs that `Framework` does not start, which have no report. The consolidation library's test fixtures that build a run's events (`BuiltTrees`, `ConsolidatedRuns` and `StateBuilders`) add the report before the first structure of each top-level suite, unless the notation already has the report. A built log is then like a real one, in which the report of a test class always comes before the structure of the class's suite. The existing library tests therefore do not have to add the report themselves. With the report, a top-level suite is the suite of a test class that its run ran, even if the log has no other event of the suite. A test of a suite that did not run therefore nests that suite in a suite that completed. The marker `{orange}` joins the colour markers of `ConsolidatedRuns` and of the plugin's `MillCommandResult`.

**Existing tests whose titles or expected results change**, other than those that `SPECIFICATION-SCENARIOS.md` replaces or `SPECIFICATION-COVERAGE.md` removes. In `dotty/consolidation/src/test/scala/org/scalatest/consolidation/`:

- `HumanReadableCollapseSpec`: "The count line adds `s` only where a kind's count is not 1", "A scope open when its suite aborted, with no started children, collapses inside a suite that partly ran", "A node that started never collapses into its aborted ancestor".
- `HumanReadableFailureSpec`: "A suite that aborted after some of its children ran shows its abort line after them".
- `HumanReadableFilteringSpec`: "Under all output filters, a collapsed scope keeps its count of what did not run".
- `HumanReadableFormattingSpec`: the scenarios that use `nodesNeverClosed`.
- `HumanReadableNotRunSpec`: "show the scope in red as aborted, and the count of the tests in it in yellow".
- `HumanReadableOutcomeSpec`: "A scope that had not opened when its suite aborted shows `*** NOT RUN ***`", "A scope open when its suite aborted shows `*** ABORTED ***`".
- `HumanReadableOutputSpec`: "carry the outcome's suffix on its last line".
- `HumanReadableRunSpec`: "A run aborted by a test's fatal error shows its open nodes aborted, and its abort last under the run's line", "A run that stops between two nested suites shows the second as not run, and its stop last under the run's line".
- `testresults/state/NodeResultStateSpec` and `NodeResultStateRulesSpec`: every test whose title or assertion names the cause no closing event, suite aborted around or never opened. In `NodeResultStateSpec`, also "A suite, scope or test / its run ended / be not run if it did not start".
- `testresults/state/RunSuitesSpec`: the three tests that expect the outcome not run, and "A test / open when the run aborts, in a run whose module ended before it / have no end time".
- `testresults/state/ModuleResultStateBuilderSpec`: the tests under "given test classes that did not run", and "throw an exception if test classes that did not run are added" under each of "ended" and "its consolidation has ended", whose operation is replaced.

In `dotty/scalatest-test/src/test/scala/org/scalatest/tools/`, each test that compares the whole log of a `Framework` run gains the report:

- `TestEventLogNodeEventsSpec`: "A suite whose beforeAll throws", "Nested suites sit under the suite that nests them", "A suite's constructor throws", "A slowpoke alert", "A test writes to both streams".
- `TestEventLogFurtherStructureSpec`: "A build tool runs a wrapped suite whose constructor throws given an empty config map".

**Existing tests whose set-up changes**, but whose titles and expected results do not. In `dotty/consolidation/src/test/scala/org/scalatest/consolidation/`:

- These tests build a top-level suite that did not run. Each test nests that suite in a suite that completed, and a test that has a `Given` step says so in that step:
  - `HumanReadableOutcomeSpec`: "The count line of a suite that did not start leaves its marked test out", "A suite that did not start, whose only test is marked ignored, shows no count line".
  - `HumanReadableOutputSpec`: "A suite that did not run / show its not-run line in red".
  - `HumanReadableSummaryLineSpec`: "A run with a test of every outcome, an aborted suite and a suite not run". The suite is nested in the test's own `StackFunSuite`, because a further suite would change the counts.
  - `OutputFilterSpec`: "A suite / it did not run / be matched by no output filter".
  - `testresults/state/RunReadSideSpec`: "A module / have no test result where its run's suite did not run".
- `testresults/state/NodeResultStateSpec`: "A suite, scope or test / its run has not ended / have no outcome while it has not run" asserts only on the test "adds", because its top-level suite now ran.
- These tests and this fixture call `addTestClassesNotRun`. Each calls `addTestClasses` in its place and, after the module's run has ended, `workersEnded` with `halted` true:
  - `HumanReadableNotRunSpec`: "a test class did not run / show the class name in yellow as not run, below the module and after its runs".
  - `JsonWriterSpec`: "given a run and a test class that did not run / list the test class after the run, as a suite with the outcome notRun".
  - `MillPluginDocumentationSpec`: the fixture `jsonOutputWithEveryKey`.
