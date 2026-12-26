# Technical design of `--halt-on-failure`

## Summary

The plugin already takes a `haltOnFailure` setting, but the setting only turns on Mill's fail-fast. Fail-fast acts when a Mill task ends in failure, which leaves two gaps:

- a failed test stops nothing until its whole module has ended;
- a check that finds a module that `scalatest/test` cannot run stops nothing at all, because the check's task succeeds.

`scalatest/test` must instead act on each kind of failure as it happens, at three levels:

1. No new module-level work starts: no check, module's tests or test worker.
2. The queue of each active module is drained, so that its workers find no further test class.
3. A suite that has failed starts no further tests.

The plugin does the first two. The third happens inside each test worker, in ScalaTest core, and needs nothing from the plugin once the worker has started.

`scalatest/test` must also record what did not start, and must not attach a failure to it.

Decisions: [TECHNICAL-DESIGN-DECISIONS.md](TECHNICAL-DESIGN-DECISIONS.md).

## Components

`../ARCHITECTURE-DATA-FLOW.md` states when `scalatest/test` halts and what it then does, and `../ARCHITECTURE-APIS.md` states what crosses between core, the library and the plugin. This section states how each part is built.

Plugin paths are under `mill-plugin/plugin/src/org/scalatest/mill/`, except those that start with `mill/scalatest/`, which are under `mill-plugin/plugin/src/`. Library paths are under `dotty/consolidation/src/main/scala/org/scalatest/consolidation/`.

### How the plugin learns of a failure

(`SPECIFICATION.md` S-001, S-002, S-015.) The plugin runs two evaluations, one after the other: `ModuleRunChecker` runs the checks and `ModuleRunner` runs the modules' tests. Each of the two classes holds one flag, which says whether it has halted, and one *halting method*, which sets the flag. The first call of a halting method acts, and later calls do nothing. Where `scalatest/test` does not halt on failure, the method does nothing, so nothing sets a flag.

A failure reaches a halting method as a plain function call:

| Failure | Who calls | Which halting method |
|---|---|---|
| a check finds a module that `scalatest/test` cannot run | the module check step | `ModuleRunChecker`'s |
| a task of the checks' evaluation fails | the evaluation port | `ModuleRunChecker`'s |
| a task of the tests' evaluation fails, such as a compile | the evaluation port | `ModuleRunner`'s |
| a failure is recorded in the consolidation, such as a failed test or a dead worker | the consolidation library | `ModuleRunner`'s |

**The library's failure callback** (`testresults/state/ConsolidationStateBuilder`, `Recorder`). `ConsolidationStateBuilder` gains a method that takes a function to call at each failure. `ModuleRunner` gives it the halting method before it evaluates the modules' tests, and only where `scalatest/test` halts on failure. The only failures recorded before then are those of the checks, after which the modules' tests are not evaluated.

- The library calls the function after a write that attaches a failure to the root, or that leaves the module it changed failed. It can call the function more than once.
- The call is on the thread that made the write, before the write's own call returns, and without the recorder's lock. The function can therefore read and write the consolidation. It must not block or throw.
- The recorder must not derive the state after every write, because that rebuilds the suites of the run that changed. It derives the state only where a function was given, and only after a write that can fail a node:
  - an event of a test, suite or run that did not complete normally;
  - an attached failure;
  - the end of a run or a module, which can fail a node because something is missing, such as a closing event.

**Fatal errors** (`testresults/state/ModuleStateBuilder`) (`SPECIFICATION.md` § Out of scope). `ModuleStateBuilder` gains a method that attaches the failure of a fatal error and ends the module, without a call of the failure callback. It makes one write, not two, because ending the module also ends its open runs, whose failures must not count as ordinary ones. A later ordinary failure still calls the callback.

**Evaluation port** (new, `evaluation/`) (`SPECIFICATION.md` S-001, J-002). Today `ModuleRunChecker` and `ModuleRunner` call Mill's evaluator themselves. Both take this port instead.

- The caller gives a set of tasks, a logger, and a function to call when a task fails.
- The port gives an `EvaluatedTasks`, or what the evaluation threw.
- It calls the function as soon as any task fails, including a task upstream of those given. The call is on a thread of Mill's evaluation, before the evaluation returns, and while other tasks can still be running. The port can call the function more than once.
- It does not say which task failed. The caller records a module's own failure from the results, after the evaluation has returned.
- It does not call the function for a fatal error.
- The function must not block or throw, because it runs inside Mill's evaluation.

The Mill implementation evaluates through `MillEvaluatedTasks` over `FailFastEvaluator`, with fail-fast on where `scalatest/test` halts on failure. It then also wraps the capturing logger in a `FailureSignallingLogger`.

**`FailureSignallingLogger`** (new, `mill/scalatest/`). An adapter from Mill's progress header to the port's function, built on `DelegatingLogger` and `DelegatingPrompt`. It overrides `setPromptHeaderPrefix`, which Mill calls as each task ends. It removes the colour from the header, and calls the function where the header ends in `, <n> failing` with `n` above zero. It then passes the header on unchanged. `../ARCHITECTURE-EXTERNAL-SYSTEMS.md` states what this relies on in Mill, and what is lost if Mill changes it.

**Worker ends in the order in which they happen** (`workers/JvmTestModuleRunner`). Today the runner waits for its workers in their starting order, so a worker that dies is not noticed until every earlier worker has ended. It must record each worker's end as that worker ends:

- the end of a worker that runs on the calling thread is recorded before the next worker is launched;
- the other workers' ends are recorded in the order in which their exits complete. The wait for the next exit is inside Mill's `fork.blocking`, as the wait for a worker is today.

For a fatal error, which is one that `scala.util.control.NonFatal` does not match, `JvmTestModuleRunner` uses the library's method for fatal errors and rethrows, as it rethrows today. `NonFatal` does not match a `LinkageError` either, but Mill treats one as an ordinary failure of the task, so the evaluation port calls its function for it.

### Level 1: no new module-level work starts

(`SPECIFICATION.md` S-001, S-006, S-011, S-015, S-016, FR-001.) Each kind of work reads a flag before it starts:

| Work | Reads the flag of | Where the flag is set |
|---|---|---|
| a module's check, before it resolves the module's dependencies | `ModuleRunChecker` | the check answers that the module was not checked |
| a module's tests, before test discovery, and again once the module's queues are laid out | `ModuleRunner` | the module ends as not run |
| a test worker's process, once Mill gives the worker a job | `ModuleRunner` | the worker does not start |

A module's runner and its workers do not hold a flag of their own. They are built inside the module's task, which can be after the failure, so they are given a function that reads `ModuleRunner`'s flag. The function goes through `RunnableModule.testRun` and `JvmTestModuleRunner`.

**Checks** (`modules/ModuleRunChecker`; the module check step, new, `modules/`).

- The module check step holds the decisions of one module's check, and does not name any Mill type. The body of the check task in `SelectedModule.Impl` calls it, giving it the module's own test arguments and a function that resolves the module's dependencies.
- The step gives one of three answers: the module can run, the reasons that `scalatest/test` cannot run the module, or that the module was not checked.
- Where it finds that `scalatest/test` cannot run the module, it calls the halting method before it answers. Mill's fail-fast cannot stop the other checks here, because the check task succeeds.
- Each selected module builds its check task once, so the functions that read `ModuleRunChecker`'s flag and call its halting method are given to the selected module as it is built. `ScalatestCommand` therefore builds `ModuleRunChecker` before it resolves the module selectors.
- `ModuleRunChecker` finds that `scalatest/test` cannot run a Scala.js or Native module without evaluating a check task. Where there is such a module and `scalatest/test` halts on failure, it evaluates no check task, and every other module was not checked.
- `ModuleRunCheckResult` holds the modules that were not checked apart from the modules whose check failed. A module was not checked where its check gave that answer, or where Mill skipped the check and nothing at or upstream of it failed.

**From the checks to the tests** (`modules/SelectedModules`). It needs no flag, because the checks have ended and `ModuleRunCheckResult` says what they found.

- A refusal lists the modules that `scalatest/test` cannot run and the modules whose check failed. It never lists a module that was not checked.
- Where nothing is refused, a check failed and `scalatest/test` halts on failure, it does not evaluate the modules' tests. Each module that can run, and each module that was not checked, ends as not run.

**Modules' tests** (`modules/ModuleRunner`, `workers/JvmTestModuleRunner`) (`SPECIFICATION.md` S-008).

- `ModuleRunner` ends a module as not run where Mill skipped the module's task and nothing at or upstream of that task failed. `ModuleStartFailure.notRun` is deleted.
- A module that ended as not run inside its own task makes that task succeed.
- A module that has a failure of its own when it finds the flag set, such as a fork group whose files could not be written, ends as failed and not as not run.
- Where an evaluation throws, each module that has neither started nor ended gets the failure that it gets today.

**A worker that may not start** (`workers/ScalaTestWorker`, `workers/WorkerTaskCtx`, the launchers in `workers/WorkerProvider`) (`SPECIFICATION.md` S-006). Today the start step that `ScalaTestWorker` passes to the launcher only starts the event log reader. It must read the flag first, and start the reader only where the flag is not set.

- `WorkerTaskCtx` runs the start step inside a body whose result type is Mill's, so it cannot give a refusal as a result. It throws a private exception instead. The exception is an ordinary one, because a `Future` boxes a `ControlThrowable`.
- Both launchers turn that exception into `WorkerExit.NotStarted`. It arrives as a failed `Future` where Mill forks the worker's job, and as a throw from the launch where the worker runs on the calling thread.
- Such a worker has no run and no event log, and gives no failure.

**Selection port** (new, `modules/`). `ScalatestCommand` and `ModuleSelectors` take Mill's `Evaluator` today, to resolve the module selectors. They take this port instead. It takes a module selector and gives the `SelectedModule`s that the selector resolves to, or why it resolves to none. Its Mill implementation holds the evaluator and builds each `SelectedModule.Impl`. `ScalatestCommand`'s companion builds the Mill implementations of both ports, so `ScalatestCommand` itself no longer names `Evaluator`.

### Level 2: the queue of each active module is drained

(`SPECIFICATION.md` S-004, S-005, S-018, FR-002.) A worker takes its next test class from Mill's on-disk queue without asking the plugin, so a flag cannot stop it.

**`TaskDrain`** (new, `workers/`) deletes the class files that no worker has taken. It drains one module, given the module's directory, or every module of the evaluation. `ModuleRunner`'s halting method sets the flag and then drains every module.

- A module's queues are its folders `test-classes` and `<fork group>/test-classes`. `TaskDrain` finds them on disk, so nothing registers a queue with it. A module that has not laid out its queues, or that sets `testBatchFrameworkTasks`, has nothing to drain.
- It must not touch a `test-classes` folder anywhere else under the module's directory, such as in a worker's sandbox, because the user's tests can write there.
- It deletes each class file, and never the folder. A Mill 1.3.1 worker lists the folder once, after its first class, and dies where the folder is missing.
- It tries every file once. It then retries each file that could not be deleted, for example because Windows reported a sharing violation, a small fixed number of times with a short pause. It leaves a file that still cannot be deleted, and the class of that file may then run.
- A file that is already gone is a class that a worker has taken.
- It throws no ordinary exception, and does not read or write the consolidation.
- It deletes without Mill's filesystem checker, because it can run on a thread of another module's task.

**The order of the flag and the files.** `ModuleRunner` sets its flag before it drains. A module lays out its queues before it reads the flag for the second time. No lock is needed:

- where the module reads the flag as not set, its files were written before the drain began, so the drain finds them;
- where the module reads the flag as set, it starts no worker, so nothing reads any file that the drain missed.

**Which classes did not run** (`workers/JvmTestModuleRunner`, `workers/WorkerProvider`) (`SPECIFICATION.md` S-007, S-009, S-018, FR-002). The claim files say which classes a worker took, whatever `TaskDrain` deleted.

- `WorkerProvider` gives, for each fork group, the group's launchers and the classes that workers took. `WorkerProvider.Queue` reads those from the claim files. `WorkerProvider.Batch` gives every class of the group where its worker started, and none otherwise.
- **`WorkerClaims`** (new, `workers/`) reads the claim files of the workers of one fork group that started. A worker took a class where the worker's `claim.log` or its `claim` folder names the class. The files are read once every worker of the group has ended.
- Once every worker has ended, and only where the flag is set, `JvmTestModuleRunner` records in the module, as not run, the test classes that no worker took.
- Where any test class is not run, it does not attach the failure of a module that gives no test result, and does not record the outcome *no tests matched*.

### Level 3: a suite that has failed starts no further tests

(`SPECIFICATION.md` S-020 to S-025.) A worker decides this alone, from the failures of its own suites. *Suite* here is a top-level suite, which is one test class, with the suites nested in it.

**The runner argument** (`StopSuiteOnFailureArgument`, new, `dotty/core/.../arguments/`; `RunnerArgument` in the library; `workers/WorkerProvider`). The argument `--stop-suite-on-failure` takes no value.

- `RunnerArgument` gains a method that gives the argument, beside `forEventLogFile`. Both launchers in `WorkerProvider` add it where `scalatest/test` halts on failure. Test discovery does not get it.
- Only the JVM's `Framework` accepts it, as with the suite test argument. `Runner`, the Scala.js and Native frameworks, and the plugin's parser of test arguments refuse it, so a user cannot give it.
- `Framework` refuses it at construction where the run has no event log file, because the emitter is what sees the failures.

**`SuiteStopper`** (new, jvm/core, beside `Stopper`). Today, with the emitter on, `Framework` gives every suite the run's one shared `Stopper`. With the argument, it gives each top-level suite a `SuiteStopper` over the shared one:

- A stop is requested where the suite has failed, or where a stop was requested of the shared `Stopper`.
- A suite that itself requests a stop still requests it of the shared `Stopper`, so that the run still stops and ends with `RunStopped`.
- The suite's failure does not reach the shared `Stopper`. The run's other suites therefore start, and the run ends with `RunCompleted`.

ScalaTest already reads the `Stopper` before each test, each scope and each nested suite, so a suite that runs its tests one at a time needs no other change.

**Seeing the failure** (`dotty/core/.../tools/TestEventLogEmitter`, `RegisteredSuite`). `Framework` gives the emitter, as each top-level suite starts, a function that marks the suite's `SuiteStopper` as failed. The emitter calls it for each `TestFailed`, `TestCanceled` and `SuiteAborted` of the suite or of a suite nested in it.

- The call is where the emitter takes the event: at the send site, or at a wrapper for an event that has no origin. It is before the next test of the same thread can start.
- A reporter that watches the suite's events, as `StopOnFailureReporter` does, cannot do this. ScalaTest sorts the events of parallel tests before that reporter gets them, so it can see a failure only after earlier tests have ended.

**Tests that run in parallel or asynchronously:**

| How the suite runs its tests | Already started when the suite fails | Must change |
|---|---|---|
| `ParallelTestExecution` | a test on a thread of the pool finishes; a test that waits for a thread does not start | `SuiteRunner` |
| asynchronous, in parallel | every test has started, so every test finishes | nothing |
| asynchronous, one at a time | the running test finishes; a later test does not start | `AsyncEngine` |

- `SuiteRunner` does nothing for a test where a stop is requested, and never completes the test's `Status`. `Framework` waits for that `Status`, so the worker would hang. `SuiteRunner` must complete it. This also lets a `Runner` run return that today never does, where a suite requests a stop before every suite has started. It changes nothing that a reporter receives.
- `AsyncEngine` reads the `Stopper` as it chains the tests. Where a suite has an `ExecutionContext` of its own, every test is chained before the first one ends. `AsyncEngine` must therefore read again whether the suite has failed as each chained test is about to start. It does so for a `SuiteStopper` only, so that a run without the argument behaves as in ScalaTest 3.2.20.
- A suite that does not read its `Stopper` runs to its end, such as a suite of the path traits, which runs its tests before it reports the first.

### Recording and showing what did not start

**Not run** (`testresults/state/NodeOutcome`) (`SPECIFICATION.md` S-008, S-009). `NotRun` gains a reason:

- *halt on failure*, which is not a failing outcome;
- one reason for every use that `NotRun` has today, which is a failing outcome. Both writers keep today's output for it.

**Recording** (`testresults/state/ModuleStateBuilder`, `ModuleState`) (`SPECIFICATION.md` S-008, S-009, S-018). `ModuleStateBuilder` gains two methods:

- One ends a module that has not started, with the outcome not run and the reason halt on failure. It records an end time and no start time. It throws where the module has started or ended, where the consolidation has ended, and where the module has a failure attached.
- One adds the test classes of a started module that did not run, each with its reason. It does not end the module or give the module an outcome. It throws where the module has not started, or the module or the consolidation has ended.

`ModuleState` holds those test classes apart from its runs, sorted by class name. Each is a class name and a reason, not a suite of a run, because no run reported it.

**Summary line** (`SummaryLine`, `SummaryCounts`) (`SPECIFICATION.md` S-019). Today the summary line is computed from the suites in the trees of the shown modules' runs, so it cannot know of a class that no run took. It is instead computed from the shown modules. The suites expected are the suites of their runs, as today, plus one for each test class that the module holds as not run. No other count changes. A module that did not start adds nothing.

**Writers** (`JsonOutput`, `HumanReadableOutput`, `mill-plugin/consolidated.schema.json`, `mill-plugin/JSON.md`) (`SPECIFICATION.md` S-008, S-009, S-011). The JSON writer, the schema and the documentation must agree on these names:

| Node | `outcome` | `reason` | Other keys |
|---|---|---|---|
| a module that did not start | `notRun` | `haltOnFailure` | `failed` is `false`; `endedAt` is present; `startedAt` is absent; `contents` is empty |
| a suite in its module's `contents`, after the run nodes | `notRun` | `haltOnFailure` | `kind` is `suite`; `failed` is `false`; `name`, `suiteId` and the class name in `location` are the fully qualified class name; `contents` is empty; every time is absent |

The schema changes as follows:

- A module's `contents` also allows suite nodes of the form in the table, which has a definition of its own, and no other suite node.
- A module's outcome `notRun` requires the reason `haltOnFailure` and forbids `failures`. The outcome `aborted` still allows only the reason `notEnded`.
- The rule that ties a module's `reason` to an absent `endedAt` applies to the reason `notEnded` alone.
- The descriptions that list the outcomes that are not failing include `notRun`.

The human-readable output writes these lines in yellow, as for an ignored test. No filtering character omits them:

- `[web.test] *** NOT RUN *** (halt on failure)` for a module that did not start;
- `api.RefundsSpec *** NOT RUN *** (halt on failure)` for a test class, one level below its module and after the module's runs.

### Arguments

(`arguments/ConsolidationArguments`, a new parser in `arguments/`, `Scalatest.Consolidation.Arguments`) (`SPECIFICATION.md` S-012, S-013, S-014, S-017). `ConsolidationArguments` holds the setting, off by default, and `ScalatestCommand` uses it in place of its fixed `false`. The parser matches the whole argument `--halt-on-failure`, not a prefix of it. The parser and `.haltOnFailure` each turn the setting on, so repeating either changes nothing.

### Seams

- **Consolidation library and plugin:** the failure callback, and the three new recording methods.
- **Plugin and Mill's evaluator:** the evaluation port. `FailureSignallingLogger` is the adapter for a failure during an evaluation.
- **Plugin and Mill's module resolution:** the selection port.
- **Plugin and Mill's launch of a test worker:** `WorkerProvider`, whose launchers and `WorkerTaskCtx` carry the refusal to start.
- **Plugin and Mill's queue files:** `TaskDrain` deletes them, and `WorkerClaims` reads the claims.
- **Plugin and ScalaTest core:** the runner argument `--stop-suite-on-failure`, given through the library's `RunnerArgument` and accepted by `Framework`.
- **Command line and plugin:** `PluginArgumentParser`, behind Mill's own parsing of the command.

## Critical code paths

**A failure stops the work that has not started** (`SPECIFICATION.md` J-001, J-002, S-003, S-004, S-005, S-020).

```mermaid
sequenceDiagram
  participant W as Worker of core.test
  participant C as Consolidation
  participant M as Mill's evaluation
  participant R as ModuleRunner
  participant D as TaskDrain
  participant J as Runner of each started module
  alt a test fails
    Note over W: the failed suite starts no further tests
    W->>C: TestFailed, through the event log reader
    C->>R: failure callback, with the lock released
  else a task fails, such as a compile
    M->>R: failed-task function, through the progress header
  end
  R->>R: set the flag
  R->>D: drain every module
  Note over W: finds the queue empty, ends
  W->>J: exit
  J->>J: read which classes were taken
  J->>C: the classes that no worker took are not run
  Note over M,C: after the evaluation returns, the failed task's module gets its failure
```

*Either signal sets one flag and drains every module's queue, while a failed suite stops itself inside its worker.*

These interleavings must be safe:

- **The worker of the failed suite asks for its next class before the queue is drained.** The failed suite ends at once, and the plugin reads the event log at intervals of 10 ms, so this worker can often take one more class. That class runs and is shown with its results (`SPECIFICATION.md` FR-002).
- **A worker takes a class as the drain deletes its file.** On Windows both the worker's move and the plugin's deletion can succeed. The claim files decide whether the worker took the class, so the class is reported once, with its results.
- **A worker passes the start step just before the flag is set.** The worker is running. Where Mill has already given it a class, it runs that class and then finds the queue empty. Where the queue was drained first, it runs no class and ends normally.
- **Mill gives a worker its first class before the start step refuses the worker.** The claim files name the class, but the worker did not start, so the class is not run.
- **Two failures at once.** Only the first call of the halting method acts, so the queues are drained once.
- **Mill starts a task just before it sets its own fail-fast flag.** The header signal precedes that flag. A module's task that starts in the gap reads `ModuleRunner`'s flag before it starts any test, and a check reads `ModuleRunChecker`'s before it resolves anything.
- **The failure is recorded on a thread that other work depends on.** That thread can be an event log reader's or one of Mill's. Draining a queue takes no lock of the consolidation and does not wait for a worker.

## Testing

**The in-memory fixture.** The scenarios S-001 to S-019 and both journey tests run in `plugin.millTest` over one new shared fixture, without Mill's evaluator and without a forked JVM. It is an in-memory build of several modules, which extends what `InMemoryJvmTestModule` does for one.

- These are real: `ScalatestCommand`, `ModuleSelectors`, `SelectedModules`, `ModuleRunChecker`, `ModuleRunner`, the module check step, `JvmTestModuleRunner`, `ScalaTestWorker`, `TaskDrain`, `WorkerClaims` and the consolidation library.
- These are doubles:
  - the selection port, which gives in-memory modules. The check task of an in-memory module calls the real module check step, and its test task calls a real `JvmTestModuleRunner`;
  - the evaluation port, which runs the bodies of the tasks in the order that the test gives, and can hold one. It can end a task as failed while another module's task is held, and then calls the port's function, as the Mill implementation does. J-002 depends on this;
  - the work planner, the event log files and `WorkerProvider`. The provider has a queue form and a batch form. The workers of the queue form take one class at a time from class files that are laid out as Mill lays them out, in a temporary directory.
- The test steps each worker from one event to the next, so no test waits on a clock.
- The workers are doubles, so the journey test of J-001 steps the failed test class of `core.test` to its end as a real worker would. S-020 to S-025 test that a real worker does this.
- S-012 parses its arguments with the real `PluginArgumentParser`.
- S-013 and S-014 start from the argument value of a module, resolve it with `argumentsResolvedWith` as `ConsolidatedTest` does, and give the result to the fixture's `ScalatestCommand`. The evaluation port holds `web.it` until the failure of `core.it` is recorded, which fixes the order. The other scenarios of `ArgumentsSetByAModuleSpec` still cover the path from a `mill` command to a `ConsolidatedTest` module.

**The suite level.** The scenarios S-020 to S-025 run in `scalatestTestDotty`, in process, over a real `Framework` runner given the runner argument, as `FrameworkStopSpec` runs it. The sample suites signal the test when they start, and hold a test until another has failed, so no test waits on a clock.

**Integration tests**, for each seam that a fixture replaces:

- *Mill's evaluator and module resolution:* `SelectedModulesSpec` in `plugin.millTest` already covers a failed check and a failed compile. Where it expects a failure for a module that did not start because `scalatest/test` had halted, it must expect not run instead.
- *Mill's progress header:* a new spec in `plugin.millTest` runs the port's Mill implementation over Mill's own evaluator. A task fails only once another task is running and held, and the held task goes on only once the port has called its function. A change to Mill's header text therefore fails this spec. The spec also shows that neither a success nor a fatal error calls the function.
- *Mill's launch of a test worker, and the runner argument:* `WorkerProviderSpec` covers a refused start through both real launchers, on a forked job and on the calling thread. It also shows that both launchers give the runner argument where `scalatest/test` halts on failure, and otherwise do not.
- *Mill's workers, the queue files, ScalaTest core and the command line:* one new test in `plugin.integration`, tagged `Modules` and `Workers`, runs a real `mill scalatest/test … --halt-on-failure` on a module with `testParallelism` on and more slow test classes than workers. One class fails in its first test and has a second test.
  - It asserts that the second test did not run, that some classes are not run, that the consolidated output shows each class exactly once, either with its results or as not run, and that every run completed.
  - It does not assert which classes ran, because Mill's queue decides that.

**Programmer tests:**

- **Failure callback:** each kind of write that can fail a node; a write of such a kind that fails nothing; and a function that itself reads and writes the consolidation.
- **What can still start:** a module whose compile ends once `scalatest/test` has halted starts no tests (`SPECIFICATION.md` FR-001), and a class that a worker takes as its queue is drained is shown with its results (FR-002). Both run on the in-memory fixture.
- **Fatal errors:** `scalatest/test` does not halt for a fatal error in a module's own task, and halts for an ordinary failure after it.
- **Worker ends:** a later worker dies while an earlier one is still running, and `scalatest/test` halts before the earlier one ends.
- **`TaskDrain`,** against a temporary directory: one module and several; a file already gone; a file that cannot be deleted; a drained queue whose folder remains; and a `test-classes` folder in a worker's sandbox, which is left alone.
- **`WorkerClaims`,** against a temporary directory: a class named only in `claim.log`, and a class named only in a `claim` folder.
- **`SuiteStopper` in a run:** a suite that itself requests a stop still ends the run with `RunStopped`, and a suite that fails leaves the run to end with `RunCompleted`.
- **The runner argument:** the JVM's `Framework` accepts it with an event log file and refuses it without one; every other parser refuses it.
- **Asynchronous tests:** a suite with an `ExecutionContext` of its own starts no chained test once a test has failed.
- **Writers:** the JSON form of both nodes against the schema, and both human-readable lines under the filtering characters.

**Existing tests and documents to change:**

- `PluginArgumentParserSpec` expects `--halt-on-failure` to be refused.
- `ModuleStartFailureSpec` tests `ModuleStartFailure.notRun`, which is deleted.
- `ScalatestCommandSpec`, `ModuleSelectorsSpec`, `InMemoryJvmTestModule` and `WorkerProviderSpec` build classes whose parameters or results change.
- `.docs/mill-plugin-test-map.md` needs a row for each new source file that its folder rows do not cover.
- `.docs/learnings/scalatest-internals.md` says that `SuiteRunner` never completes the `Status` of a suite that a stop keeps from starting.

**Platforms:** draining a queue while workers claim from it has been tried on Windows only. The new `plugin.integration` test must also pass on Linux before the feature is complete.
