# Technical design of `--halt-on-failure`

## Summary

Mill's fail-fast acts only when a Mill task ends in failure, so it alone would let a failed test stop nothing until the test's whole module had ended. `scalatest/test` must instead act on each failure of a module's tests as it happens, at three levels:

1. No new module-level work starts: no module's tests or test worker.
2. The queue of each active module is drained, so that its workers find no further test class.
3. A worker stops after its own first failure. Where a suite failed, the worker starts no further test or test class. Where the worker's event log ended before its run, it starts no further test class.

The plugin stops new module-level work and drains the queues. ScalaTest core stops a worker after its first failure, inside that worker, and needs nothing from the plugin once the worker has started.

`scalatest/test` must also record what did not start, and must not attach a failure to it.

Decisions: [TECHNICAL-DESIGN-DECISIONS.md](TECHNICAL-DESIGN-DECISIONS.md).

## Components

`../ARCHITECTURE-DATA-FLOW.md` states when `scalatest/test` halts and what it then does, and `../ARCHITECTURE-APIS.md` states what crosses between core, the library and the plugin. This section states how each part is built.

Plugin paths are under `mill-plugin/plugin/src/org/scalatest/mill/`, except those that start with `mill/scalatest/`, which are under `mill-plugin/plugin/src/`. Library paths are under `dotty/consolidation/src/main/scala/org/scalatest/consolidation/`.

### How the plugin finds a failure

(`SPECIFICATION-SCENARIOS.md` S-001, S-002.) The plugin runs two evaluations, one after the other: `ModuleRunChecker` runs the checks and `ModuleRunner` runs the modules' tests. `HaltOnFirstFailure` (`workers/`) records that `scalatest/test` has halted. `ModuleRunner` creates `HaltOnFirstFailure`, gives it to each module's runner, and gives the evaluation port a function that signals it.

Any thread can signal a failure to `HaltOnFirstFailure`:

- At the first signal, `HaltOnFirstFailure` sets its flag and then drains every module's queues (§ Level 2). A later signal does nothing.
- Where `scalatest/test` does not halt on failure, no signal does anything, so the flag is never set.
- Where the drain throws an ordinary exception, the flag stays set, so no further test worker starts. The exception becomes a failure of the root (`../SPECIFICATION.md` R-156), and does not reach the code that signalled.

**Where the plugin signals** (`workers/JvmTestModuleRunner`, the evaluation port). The plugin makes every write that can fail a node, so it signals the failure itself, after the write. The consolidation library does not call the plugin.

| Failure | Who signals, and when |
|---|---|
| an event of a test, suite or run that did not complete normally | `JvmTestModuleRunner`, on the event log reader's thread, once it has added the event to the run, if the module has then failed |
| a test worker that dies or cannot be launched, an event log that cannot be read, a run without an end, or a suite, scope or test that ran and has no closing event | `JvmTestModuleRunner`, once it has recorded the worker's end, if the module has then failed |
| a fork group whose files cannot be written | `JvmTestModuleRunner`, once it has attached the failure, so that the workers of the module's other fork groups do not start |
| any other failure of a module, such as the failure of a module that gives no test result | `JvmTestModuleRunner`, once it has ended the module |
| a Mill task of the tests' evaluation that fails, such as a compile | the evaluation port |

- The library decides whether the module has failed, and `JvmTestModuleRunner` reads that from the state before it signals (`../ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library, Read). The event alone does not decide it: a `RunAborted` after a `RunCompleted`, for example, fails nothing. For a fork group whose files cannot be written, `JvmTestModuleRunner` instead signals without reading the state, because it has attached a failure to the module, and an attached failure always fails the module.
- `JvmTestModuleRunner` reads the state for this only until `scalatest/test` has halted, and only if `scalatest/test` halts on failure. After it adds an event, `JvmTestModuleRunner` reads the state only if the event can fail a node (`../ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library, Decode), because a read after an event builds the suites of that event's run again.

Nothing signals these failures:

- a failed check. `SelectedModules` finds it in the result of the checks, once every check has ended (§ Level 1);
- a failure that is attached once the evaluation of the modules' tests has ended, when nothing is left to stop;
- a fatal error (`SPECIFICATION.md` § Out of scope). For an error that `scala.util.control.NonFatal` does not match, `JvmTestModuleRunner` attaches the failure to the module, ends the module and rethrows the error, without a signal. `JvmTestModuleRunner` holds its own lock as it attaches the failure and ends the module. It also holds that lock, on the event log reader's thread, as it adds an event and reads the state. An event that fails nothing therefore never signals because of a fatal error. Where that error is a `LinkageError`, the evaluation port then signals, because Mill fails the task. An ordinary failure after a fatal error still signals.

**Evaluation port** (`TaskEvaluator`, new, `evaluation/`) (`SPECIFICATION.md` J-002; `SPECIFICATION-SCENARIOS.md` S-001, S-037). `ModuleRunChecker` and `ModuleRunner` evaluate their tasks through this port.

- The caller gives a set of tasks, a logger and, where the evaluation may stop at a failure, a function to call when a task fails.
- Whether the caller gives the function decides fail-fast, whatever Mill's `--keep-going` says. Where the caller gives the function, the port may leave out each task that has not started when a task fails. Where the caller does not give the function, the port evaluates every task that is not downstream of a failed one.
- `ModuleRunChecker` never gives a function, so every check is evaluated. `ModuleRunner` gives a function that signals `HaltOnFirstFailure` where `scalatest/test` halts on failure, and otherwise gives none.
- The port gives an `EvaluatedTasks`, or what the evaluation threw.
- The port calls the function, where it has one, as soon as any task fails, including a task upstream of those given. The call is on a thread of Mill's evaluation, before the evaluation returns, and while other tasks can still be running. The port can call the function more than once.
- The port does not say which task failed. The caller records a module's own failure from the results, after the evaluation has returned.
- The port does not call the function for a fatal error (`../ARCHITECTURE-DATA-FLOW.md` says which errors are fatal).
- The function must not wait for a worker or a task, and must not throw, because it runs inside Mill's evaluation.

The Mill implementation, `MillTaskEvaluator`, evaluates through `FailFastEvaluator`, with fail-fast on exactly where the caller gives a function. Where the caller gives a function, the Mill implementation also wraps the capturing logger in a `FailureSignallingLogger`. The Mill implementation holds no fail-fast setting, so one instance serves both evaluations.

**`FailureSignallingLogger`** (new, `mill/scalatest/`). An adapter from Mill's progress header to the port's function, built on `DelegatingLogger` and `DelegatingPrompt`. The logger's prompt overrides `setPromptHeaderPrefix`, removes the colour from the header, and calls the function where the header ends in `, <n> failing` with `n` above zero. The prompt then passes the header on unchanged. `../ARCHITECTURE-EXTERNAL-SYSTEMS.md` states what this relies on in Mill, and what is lost if Mill changes it.

**Worker ends in the order in which they happen** (`workers/JvmTestModuleRunner`). `JvmTestModuleRunner` records each worker's end as that worker ends, so the death of a worker is noticed while earlier workers still run:

- the end of a worker that runs on the calling thread is recorded before the next worker is launched;
- the other workers' ends are recorded in the order in which their exits complete. The wait for the next exit is inside Mill's `fork.blocking`.

### Level 1: no new module-level work starts

(`SPECIFICATION.md` FR-001; `SPECIFICATION-SCENARIOS.md` S-001, S-006.) Each kind of work reads `HaltOnFirstFailure`'s flag before it starts:

- A module's tests read the flag before test discovery, and again once the module's queues are laid out. Where the flag is set, the module ends as not run.
- A test worker's process reads the flag once Mill gives the worker a job. Where the flag is set, the worker does not start.

A module's runner and its workers do not hold a flag of their own. They are built inside the module's task, which can be after the failure, so they read the flag of `HaltOnFirstFailure`. `HaltOnFirstFailure` reaches them through `RunnableModule.testRun` and `JvmTestModuleRunner`.

**From the checks to the tests** (`modules/ModuleRunChecker`, `modules/SelectedModules`) (`SPECIFICATION.md` J-003; `SPECIFICATION-SCENARIOS.md` S-001, S-016, S-037). `ModuleRunCheckResult` puts every selected module in one of three groups: the modules that can run, those that `scalatest/test` cannot run (`SPECIFICATION.md` § Scope), and those whose check failed. The evaluation port evaluates every check, so a check that was skipped although nothing at or upstream of it failed is a defect, and `ModuleRunChecker` throws. `SelectedModules` acts on the result:

- Where there is a module that `scalatest/test` cannot run, `SelectedModules` gives the refusal, whether or not `scalatest/test` halts on failure.
- Where nothing is refused, a check failed and `scalatest/test` halts on failure, `SelectedModules` does not evaluate the modules' tests. Each module whose check failed gets its failure, and each module that can run ends as not run.

**Modules' tests** (`modules/ModuleRunner`, `workers/JvmTestModuleRunner`) (`SPECIFICATION-SCENARIOS.md` S-008).

- `ModuleRunner` ends a module as not run where Mill skipped the module's task and nothing at or upstream of that task failed.
- A module that ended as not run inside its own task makes that task succeed.
- A module that has a failure of its own when it finds the flag set, such as a fork group whose files could not be written, ends as failed and not as not run.
- Where an evaluation throws, each module that has neither started nor ended gets the failure that names the root (`../ARCHITECTURE-DATA-FLOW.md`).

**A worker that may not start** (`workers/ScalaTestWorker`, `workers/WorkerTaskCtx`, the launchers in `workers/WorkerProvider`) (`SPECIFICATION-SCENARIOS.md` S-006). The start step that `ScalaTestWorker` passes to the launcher first reads the flag, and starts the event log reader only where the flag is not set.

- `WorkerTaskCtx` runs the start step inside a body whose result type is Mill's, so it cannot give a refusal as a result. It throws a private exception instead. The exception is an ordinary one, because a `Future` boxes a `ControlThrowable`.
- Both launchers turn that exception into `WorkerExit.NotStarted`. It arrives as a failed `Future` where Mill forks the worker's job, and as a throw from the launch where the worker runs on the calling thread.
- Such a worker has no run and no event log, and gives no failure.

**Module selectors** (`modules/ModuleSelectors`, `modules/MillModuleResolver`, `command/ScalatestCommand`). `ModuleSelectors` takes a function from a module selector to the `SelectedModule`s that the selector resolves to, or to why the selector resolves to none. `ScalatestCommand`'s companion builds that function, with `MillModuleResolver`, and the Mill implementation of the evaluation port. The class `ScalatestCommand` therefore does not name Mill's `Evaluator`.

### Level 2: the queue of each active module is drained

(`SPECIFICATION.md` FR-002; `SPECIFICATION-SCENARIOS.md` S-004, S-005, S-018.) A worker takes its next test class from Mill's on-disk queue without asking the plugin, so the plugin's flag cannot stop it. Level 3 stops the worker that saw the failure. The drain stops every other worker.

**`TestQueueDrain`** (new, `workers/`) deletes the class files that no worker has taken. It has two operations. `HaltOnFirstFailure` uses the second.

- Draining one module, given the module's directory, tries each of its class files once, and says whether any could not be deleted.
- Draining every module of the evaluation drains each module in turn. It then makes a small fixed number of further passes over the modules that still have a file that could not be deleted, for example because Windows reported a sharing violation, with one short pause before each pass. The total pause is therefore bounded, however many modules and files are left. A file that still cannot be deleted stays, and the class of that file may then run.

Both follow these rules:

- A module's queues are its folders `test-classes` and `<fork group>/test-classes`. `TestQueueDrain` finds them on disk, so nothing registers a queue with it. A module that has not laid out its queues, or that sets `testBatchFrameworkTasks`, has nothing to drain.
- The child folder `sandbox` of the module's directory is never a fork group. It is the worker's working directory where the module has one fork group and no parallel workers, so the user's tests can write a `test-classes` folder there. `TestQueueDrain` does not touch a `test-classes` folder there, or anywhere deeper under the module's directory.
- It deletes each class file, and never the folder. A Mill 1.3.1 worker lists the folder once, after its first class, and dies where the folder is missing.
- A file that is already gone is a class that a worker has taken.
- It does not read or write the consolidation, and a file that it cannot delete does not make it throw.
- It deletes without Mill's filesystem checker, because it can run on a thread of another module's task.
- Where a failed task caused the drain, the drain delays Mill's own fail-fast, because Mill writes its progress header before it sets its fail-fast flag. Mill can start another module's compile meanwhile, whose tests do not then start (`SPECIFICATION.md` FR-001).

**The order of the flag and the files.** `HaltOnFirstFailure` sets its flag before it drains. A module lays out its queues before it reads the flag for the second time. No lock is needed:

- where the module reads the flag as not set, its files were written before the drain began, so the drain finds them;
- where the module reads the flag as set, it starts no worker, so nothing reads any file that the drain missed.

**Which classes did not run** (`workers/JvmTestModuleRunner`, `workers/WorkerProvider`) (`SPECIFICATION.md` FR-002, FR-004, FR-007; `SPECIFICATION-SCENARIOS.md` S-007, S-009, S-018, S-026, S-031). A worker that has had a failure still takes classes, so that a worker took a class does not show that the class ran. While its event log is open, the worker's run therefore records each class that it passes over, with the event `testClassNotRun` (§ Level 3).

- Once every worker has ended, and only where the flag is set, `JvmTestModuleRunner` records in the module, as not run, each of the module's test classes that did not run. A test class did not run where the run of every started worker that took the class recorded the class as not run. A class that no started worker took meets this condition. In this rule, a worker took each class that is named in its claim files or, for a batch worker, in its class list.
- A class that is named in a worker's claim files or class list, and that the worker's run did not record as not run, is therefore not recorded in the module. Such a class ran, or the worker died before the class started, or the run passed the class over after its event log had ended. The consolidated output shows only what the run recorded of the class, and leaves the class out where the run recorded nothing of it.
- `RunResultState` gives the classes that its run recorded as not run.
- A worker that did not start took no class, because the start step runs before Mill claims the worker's first class.
- In a module that sets `testBatchFrameworkTasks`, a fork group's class list can hold a class that ScalaTest would leave out, such as one marked `@DoNotDiscover`. Where the group's worker did not start, that class is shown as not run too.
- Each `WorkerLauncher` gives the classes that its worker took. That of `WorkerProvider.Queue` reads them from the worker's claim files. That of `WorkerProvider.Batch` gives every class of the fork group, or none where its worker did not start.
- **`WorkerClaims`** (new, `workers/`) reads the claim files of one worker, once it has ended, and gives each class that its `claim.log` or its `claim` folder names. `WorkerClaims` reads both, because each can lack a class that the worker took (`../ARCHITECTURE-MODULES.md` § Mill plugin, Test manifest).
- Where any test class is not run, `JvmTestModuleRunner` does not attach the failure of a module that gives no test result, and does not record the outcome *no tests matched*.

### Level 3: a worker stops after its first failure

(`SPECIFICATION.md` FR-006, FR-008; `SPECIFICATION-SCENARIOS.md` S-020 to S-023, S-025, S-026, S-032.) A worker decides this alone, from the failures of its own suites or from the end of its event log. The loop that gives a worker its test classes is Mill's and cannot be ended early: an exception thrown into it leaves the worker's result unwritten, so the worker would look dead. The worker instead stops its run, and Mill's loop goes on to its normal end without running anything.

**The runner argument** (`WorkerHaltOnFailureArgument`, new, `dotty/core/.../arguments/`; `RunnerArgument` in the library; `workers/WorkerProvider`). `../ARCHITECTURE-APIS.md` § The emitter and the Mill plugin states what the argument `--worker-halt-on-failure` does and which runners accept it.

- `RunnerArgument` gains a method that gives the argument, beside `forEventLogFile`. Both launchers in `WorkerProvider` add it where `scalatest/test` halts on failure. Test discovery does not get it.
- The plugin's parser of test arguments refuses the argument, so a user cannot give it.
- `Framework` refuses the argument at construction where the run has no event log file, because the emitter is what sees the failures.

**Stopping the run** (`dotty/core/.../tools/TestEventLogEmitter`; `Framework` in jvm/core). With the emitter on, the run's suites share one `Stopper`, `ScalaTestRunner`'s `runStopper`. With the argument, `Framework` gives the emitter that `Stopper`. At the first `TestFailed`, `TestCanceled` or `SuiteAborted` of any suite of the run, the emitter does two things:

- It requests a stop of the shared `Stopper`. This needs no other flag in the worker.
- It writes the consolidator event `haltedOnFailure` straight after the failure's own event. The library needs that event to say why a test did not run (§ Recording and showing what did not start).

Where a suite had already requested a stop, the emitter does neither, because the run is stopping for another reason.

The emitter acts where it takes the event: at the send site, or at a wrapper for an event that has no origin. It therefore acts before the next test of the same thread can start. A reporter that watches the suite's events, as `StopOnFailureReporter` does, cannot do this, because ScalaTest sorts the events of parallel tests before that reporter gets them.

An event log can end before its run does: a suite's structure cannot be read, or an event cannot be encoded or written. The emitter takes no event from then on, so it sees no later failure. With the argument, these rules then apply (`SPECIFICATION.md` FR-006):

- Before each test class starts, `ScalaTestTask.execute` calls the emitter, which requests the stop where the event log has ended. The test class that the run was on as the event log ended has run to its end by then.
- The emitter does not request the stop as the event log ends. A suite whose structure cannot be read is run after that, and an earlier stop could keep the suite from aborting with the exception that the build tool must be told.
- Where the event that could not be encoded or written is itself the run's first failure, the emitter requests the stop as it takes that event.
- Once the event log has ended, the emitter writes neither `haltedOnFailure` nor `testClassNotRun`.

**What the stop does**, all of it as for a stop that a suite requests:

- ScalaTest's engines, except `PathEngine`, read the `Stopper` as they come to each test, scope and nested suite, so the failed suite starts none that it has yet to come to. The table below states what happens to a test that the engine has already passed, because the suite distributes, chains or defers the test, and to a test that `PathEngine` reports, which has already run.
- `ScalaTestTask.execute` returns at once for every later test class, whether Mill's loop takes it from the queue or from the worker's own list. No suite of the class is constructed.
- `done` sends `RunStopped`. Where the event log is still open, the run is reported as stopped (`SPECIFICATION-SCENARIOS.md` S-030). Where the event log has ended, the library never gets that event, so the run is shown as aborted.
- `Suite.run` sends its info message that a stop was requested, which is shown as output of the failed suite. A suite of the path traits sends no such message, because its `run` does not call `Suite.run`.

**Recording the classes that the worker did not run** (`ScalaTestTask` and `TestEventLogEmitter`). Where `ScalaTestTask.execute` returns at once because a stop was requested, it first gives the emitter the name of its test class. The emitter writes the consolidator event `testClassNotRun` for that class only where the run halted on a failure and the event log is open.

A worker runs one top-level suite at a time, so no other test class of the worker is running when one fails. `ScalaTestTask.execute` waits for the suite's `Status`, for an asynchronous suite too, before it returns to Mill's loop.

**Tests that have run, or that the engine has passed, when the suite fails:**

| How the suite runs its tests | What happens to a test once the suite has failed | Changed in |
|---|---|---|
| distributed: `ParallelTestExecution`, asynchronous or not, and the suites nested in such a suite | a test on a thread of the pool finishes; a test or nested suite that waits for a thread does not start | `SuiteRunner` |
| asynchronous, in parallel, in a suite with no distributor | every test has started, so every test finishes | nothing |
| asynchronous, one at a time | a later test does not start | `AsyncEngine` |
| in random order: `RandomTestOrder` | a test that is still queued does not start | `RandomTestOrder` |
| all of them before the suite reports the first result: a suite of the path traits, `PathAnyFunSpec` and `PathAnyFreeSpec` | every test has run, so the event log records the result of every test, even if the suite is nested and has not started by the time its top-level suite ends | `PathEngine`, `TestEventLogEmitter` |

Each change acts only with the emitter on. With the emitter off, a run behaves as in ScalaTest 3.2.20 (`../SPECIFICATION.md` R-151).

- `SuiteRunner` does not start a distributed test or nested suite where a stop is requested. `ScalaTestTask.execute` waits for the `Status` of that test or nested suite, so the worker would hang if the `Status` never completed. `SuiteRunner` therefore completes the `Status` where the thread has an invocation context, which `ConcurrentDistributor` carries to the pool's thread only with the emitter on. A test that a suite distributes from a thread of the user's own has no invocation context, so the `Status` of such a test is never completed.
- `AsyncEngine` reads the `Stopper` as it chains the tests and scopes. Where a suite has an `ExecutionContext` of its own, all of them are chained before the first test ends. `AsyncEngine` therefore reads the `Stopper` again as each chained test or scope is about to start. The suite's `SuiteRegistration` tells `AsyncEngine` whether the emitter is on.
- `RandomTestOrder` queues every test as the engine comes to it, then shuffles the queue and runs all of it. `RandomTestOrder` reads the `Stopper` before each queued test, and completes the `Status` of each test that it does not start, because the worker would otherwise hang. The suite's `SuiteRegistration` tells `RandomTestOrder` whether the emitter is on.
- ScalaTest puts the events of distributed and randomly ordered tests back into declared order before they reach the run's reporters and the build tool. A test that does not start never completes there, so events after it are held until ScalaTest's sorting timeout, and an event still held as the run ends does not reach them. The event log is complete, because the emitter takes each event before it is sorted.
- `PathEngine` reports the results of a path trait's tests through the same loop as `Engine`, which reads the `Stopper` before each test (`SPECIFICATION.md` FR-008). With the emitter on, `PathEngine` goes through that loop without reading the `Stopper`, because a test that ran, and may have failed, would otherwise be shown as *not run*. `PathEngine` knows that the emitter is on once the suite's registered tests have been read, because only the emitter reads them.
- `TestEventLogEmitter` records the results of each nested suite of the path traits that has not started by the time its top-level suite ends, such as one that the stop kept from starting (`SPECIFICATION.md` FR-008). Reading the structure of the top-level suite ran the tests of every such suite below it, at any depth.
  - The emitter records them as the run of the top-level suite ends, before the event that closes that suite.
  - The emitter takes the results from the instance whose structure it read, so no test runs again.
  - The emitter records only the tests that the structure contains, so a test that the run's filter leaves out is not recorded. If the structure contains no test of the suite, the emitter records nothing for the suite.
  - The run's reporters and the build tool do not receive these results.
  - If the suite starts after the emitter recorded its results, the emitter drops the suite's events.
  - If the suite starts while the emitter records its results, the two runs do not overlap: `PathEngine` makes the second run wait for the first. With the emitter off, no run waits. The event log then shows one execution of the suite, the emitter's. The late run does not use that execution, and the emitter drops the late run's events, including an event that was sent before the results were recorded but not yet written.

### Recording and showing what did not start

**Not run** (`testresults/state/NodeResultState`) (`SPECIFICATION-SCENARIOS.md` S-008, S-009, S-027). `NotRun` gains a reason:

- *halt on failure*, which is not a failing outcome;
- one reason for a suite, scope or test of a run that never ran for any other reason, which is a failing outcome. The JSON output gives such a node the outcome `aborted` with the reason `notRun`, and the human-readable output gives the node the note `*** NOT RUN ***` in red.

**Nested suites, scopes and tests** (`testresults/state/`, the run's builder and `RunResultState`) (`SPECIFICATION-SCENARIOS.md` S-027, S-029, S-034; `SPECIFICATION.md` FR-008). From the place of the `haltedOnFailure` event in the event stream, the run's builder takes what had started and which top-level suites had ended by then. From the `testClassNotRun` events it takes the classes that `RunResultState` gives as not run by the run. Where a nested suite, scope or test never ran, its outcome is `NotRun`. The reason is *halt on failure* where all of these hold:

- the run halted on a failure;
- the node's top-level suite had not ended by then;
- no suite above the node reported that it aborted.

In every other case the node has the other reason. Where the worker died after the event, the rule is the same, because the node could no longer have started. A test that its suite marks as ignored stays ignored.

The results that the emitter records for a nested suite that has not started by the time its top-level suite ends (§ Level 3) are also below each suite around it, which can itself be a suite that has not started by then. Once the run has halted on a failure, a nested suite therefore never ran where all of these hold:

- the first event at or below it comes after the `haltedOnFailure` event;
- no event or message reports the suite itself;
- none of its own scopes or tests started.

In a run that did not halt on a failure, a suite that never started around such results is aborted, as is a suite whose `run` was called directly. The event log does not tell the two apart.

**Recording** (`testresults/state/ModuleResultStateBuilder`, `ModuleResultState`) (`SPECIFICATION-SCENARIOS.md` S-008, S-009, S-018). `ModuleResultStateBuilder` gains the two methods below, each of which records the reason halt on failure. Each throws in the cases that `../ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library, Record states for it, and where the module or the consolidation has ended.

- One ends a module that has not started, with the outcome not run.
- One adds the test classes of a started module that did not run. It does not end the module or give the module an outcome.

`ModuleResultState` holds those test classes apart from its runs, sorted by class name. Each is a class name and a reason, not a suite of a run, because no run constructed it.

**Summary line** (`SummaryLine`, `SummaryCounts`) (`SPECIFICATION-SCENARIOS.md` S-019, S-028, S-035). The summary line is computed from the shown modules, not only from the trees of their runs, because no run's tree contains a class that no run took. The suites expected are the suites of the modules' runs, plus one for each test class that a module holds as not run. No other count includes such a test class. A module that did not start adds nothing. A nested suite, scope or test of a run that never ran is counted in the same way whatever its reason: a nested suite only in the suites expected, a test only in the tests expected, and a scope not at all.

**Writers** (`JsonOutput`, `HumanReadableOutput`, `mill-plugin/consolidated.schema.json`, `mill-plugin/JSON.md`) (`SPECIFICATION-SCENARIOS.md` S-008, S-009, S-027). The JSON writer, the schema and the documentation must agree on these names:

| Node | `outcome` | `reason` | Other keys |
|---|---|---|---|
| a module that did not start | `notRun` | `haltOnFailure` | `failed` is `false`; `endedAt` is present; `startedAt` is absent; `contents` is empty |
| a suite in its module's `contents`, after the run nodes | `notRun` | `haltOnFailure` | `kind` is `suite`; `failed` is `false`; `name`, `suiteId` and the class name in `location` are the fully qualified class name; `contents` is empty; every time is absent |
| a nested suite, scope or test in a run | `notRun` | `haltOnFailure` | `failed` is `false`, unless a node below it failed; every other key as for a node that never ran for another reason |

The schema changes as follows:

- A module's `contents` also allows suite nodes of the form in the table, which has a definition of its own, and no other suite node.
- A module's outcome `notRun` requires the reason `haltOnFailure` and forbids `failures`. The outcome `aborted` allows only the reason `notEnded`.
- The rule that ties a module's `reason` to an absent `endedAt` applies to the reason `notEnded` alone.
- A test node's outcome `notRun` requires the reason `haltOnFailure`. Its outcome `aborted` allows only the reasons `notRun` and `notEnded`.
- The descriptions that list the outcomes that are not failing include `notRun`.

The human-readable output writes these lines in yellow, as for an ignored test. No filtering character omits them:

- `[web.test] *** NOT RUN *** (halt on failure)` for a module that did not start;
- `api.RefundsSpec *** NOT RUN *** (halt on failure)` for a test class, one level below its module and after the module's runs;
- `- closes the ledger *** NOT RUN *** (halt on failure)` for a test. A scope has the same note after its text, and a nested suite has the same note after its class name, on the line below the suite's name. Where nothing below such a scope or nested suite ran, what is below it is not listed, and a line of its own, also in yellow, counts the nodes below it that are not run. Where a node below it ran, what is below it is listed, without that line.

### Arguments

(`arguments/ConsolidationArguments`, a new parser in `arguments/`, `Scalatest.Consolidation.Arguments`) (`SPECIFICATION-SCENARIOS.md` S-012, S-013, S-014, S-017). `ConsolidationArguments` holds the setting, off by default, and `ScalatestCommand` gives the setting to `ModuleSelectors` and to the selected modules. The parser matches the whole argument `--halt-on-failure`, not a prefix of it. The parser and `.haltOnFailure` each turn the setting on, so repeating either changes nothing.

### Seams

- **Consolidation library and plugin:** what the library says of each event and of the module's state, from which the plugin finds a failure, and the two new recording methods.
- **Plugin and Mill's evaluator:** the evaluation port. `FailureSignallingLogger` is the adapter for a failure during an evaluation.
- **Plugin and Mill's module resolution:** the function that `ModuleSelectors` takes.
- **Plugin and Mill's launch of a test worker:** `WorkerProvider`, whose launchers and `WorkerTaskCtx` carry the refusal to start.
- **Plugin and Mill's queue files:** `TestQueueDrain` deletes them, and `WorkerClaims` reads the claims.
- **Plugin and ScalaTest core:** the runner argument `--worker-halt-on-failure`, given through the library's `RunnerArgument` and accepted by `Framework`.
- **ScalaTest core and the consolidation library:** the test event log, which gains the events `haltedOnFailure` and `testClassNotRun`. Core's codec writes and reads both.
- **Command line and plugin:** `PluginArgumentParser`, behind Mill's own parsing of the command.

## Critical code paths

**A failure stops the work that has not started** (`SPECIFICATION.md` J-001, J-002; `SPECIFICATION-SCENARIOS.md` S-003, S-004, S-005, S-020).

```mermaid
sequenceDiagram
  participant W as Worker of core.test
  participant E as Event log reader's thread
  participant C as Consolidation
  participant M as Mill's evaluation
  participant H as HaltOnFirstFailure
  participant D as TestQueueDrain
  participant J as Runner of each started module
  alt a test fails
    Note over W: requests a stop of its run, so runs nothing more
    W->>E: TestFailed, through the event log
    E->>C: add the event, then read that the module has failed
    E->>H: signal
  else a task fails, such as a compile
    M->>H: signal, through the progress header
  end
  H->>H: set the flag
  H->>D: drain every module
  Note over W: records each further class that it takes as not run, until the queue is empty, then ends
  W->>J: exit
  J->>J: read which classes each worker took, and which its run recorded as not run
  J->>C: record the classes that did not run
  Note over M,C: after the evaluation returns, the failed task's module gets its failure
```

*Either signal sets one flag and drains every module's queue, while the worker that saw the failure stops itself.*

These interleavings must be safe:

- **The worker of the failed suite takes classes before the queue is drained.** The plugin reads the event log at intervals of 10 ms, so this worker can take several. It runs none of them and, while its event log is open, records each as not run, so each is shown once as not run (`SPECIFICATION-SCENARIOS.md` S-031).
- **A worker's event log ends before its run and before it records a failure.** The plugin then learns that the run has failed only once the run has ended, as aborted. Unless `scalatest/test` has halted by then for another failure, no queue is drained meanwhile, and the worker can take every class left in its queue. It passes over each class and records none, so each is left out of the consolidated output (`SPECIFICATION.md` FR-007).
- **Another worker takes a class before the queue is drained.** The class runs, and is shown with its results (FR-002).
- **A worker takes a class as the drain deletes its file.** On Windows both can succeed. The worker names each class in its `claim.log` as it comes to the class, so a class that it then runs is shown with its results, and not as not run.
- **A worker dies after it takes a class that its claim files do not name.** `../ARCHITECTURE-MODULES.md` § Mill plugin, Test manifest, states when this can happen. The plugin decides as if that worker had not taken the class. The class is therefore shown as not run where no other worker took it, or where every other worker that took it recorded it as not run (`SPECIFICATION.md` FR-004). The failure of the worker that died is shown too.
- **Two workers take one class, and one of them has halted.** On Windows both can succeed. Where the other worker runs the class, its run does not record the class as not run, so the class is shown with its results.
- **A worker sees a failure and then dies.** Each class that the worker recorded as not run is shown as not run. A class that is named in its claim files or class list, and that it did not record, is not shown as not run (FR-004).
- **A worker passes the start step just before the flag is set.** The worker is running. Where Mill has already given it a class, it runs that class and then finds the queue empty. Where the queue was drained first, it runs no class and ends normally.
- **Two failures at once.** Only the first signal acts, so the queues are drained once.
- **Mill starts a task just before it sets its own fail-fast flag.** The header signal precedes that flag. A module's task that starts in the gap reads `HaltOnFirstFailure`'s flag before it starts any test.
- **The failure is signalled on a thread that other work depends on.** That thread can be an event log reader's or one of Mill's. The drain runs outside the consolidation's lock and the lock of `JvmTestModuleRunner`, does not wait for a worker, and has bounded pauses.

## Testing

**The in-memory fixture.** The scenarios S-001 to S-010, S-012 to S-014, S-016 to S-019, S-027 to S-031 and S-034 to S-037, and the journey tests of J-001 and J-002, run in `plugin.millTest` over one new shared fixture, without Mill's evaluator and without a forked JVM. It is an in-memory build of several modules, which extends what `InMemoryJvmTestModule` does for one.

- These are real: `ScalatestCommand`, `ModuleSelectors`, `SelectedModules`, `ModuleRunChecker`, `ModuleCheck`, `ModuleRunner`, `JvmTestModuleRunner`, `ScalaTestWorker`, `TestQueueDrain`, `WorkerClaims` and the consolidation library.
- These are doubles:
  - the function that resolves a module selector, which gives in-memory modules. The check task of an in-memory module calls the real `ModuleCheck`, and its test task calls a real `JvmTestModuleRunner`;
  - the evaluation port, which runs the bodies of the tasks in the order that the test gives, and can hold one. It can end a task as failed while another module's task is held, and then calls the port's function, where it was given one, as the Mill implementation does. J-002 depends on this. The in-memory port goes on after a failure whether or not it was given a function, so tests over the in-memory port cannot show that Mill evaluates the remaining checks;
  - the work planner, the event log files and `WorkerProvider`. The provider has a queue form and a batch form. The workers of the queue form take one class at a time from class files that are laid out as Mill lays them out, in a temporary directory.
- The test steps each worker from one event to the next, so no test waits on a clock.
- The workers are doubles, so after a failure they write the events that a real worker would, `haltedOnFailure`, `testClassNotRun` and `RunStopped` among them, and go on taking classes without running them. The scenarios under § The worker level test that a real worker does this.
- A worker double, of either form, can also end its event log before its run. It then goes on taking classes, neither runs nor records them, and exits normally.
- S-012 parses its arguments with the real `PluginArgumentParser`.
- S-013, S-014 and S-036 start from the argument value of a module, resolve it with `argumentsResolvedWith` as `ConsolidatedTest` does, and give the result to the fixture's `ScalatestCommand`. The evaluation port holds `web.it` until the failure of `core.it` is recorded, which fixes the order. The other scenarios of `ArgumentsSetByAModuleSpec` still cover the path from a `mill` command to a `ConsolidatedTest` module.

**The worker level.** The scenarios S-020 to S-023, S-025, S-026 and S-032 run in `scalatestTestDotty`, in process, over a real `Framework` runner given the runner argument, as `FrameworkStopSpec` runs it. The sample suites signal the test when they start, and hold a test until another has failed, so no test waits on a clock. Both rows of S-026 give the runner its test classes as Mill's two loops do: one call of `tasks` for each class, or one call for all of them.

**Integration tests**, for each seam that a fixture replaces:

- *Mill's evaluator and module resolution:* `SelectedModulesSpec` in `plugin.millTest` covers a failed check and a failed compile, and expects a module that did not start because `scalatest/test` had halted to be not run. `SelectedModulesSpec` also shows that, where `scalatest/test` halts on failure, Mill evaluates the checks that come after a failed one (`SPECIFICATION-SCENARIOS.md` S-037).
- *Mill's progress header:* a new spec in `plugin.millTest` runs the port's Mill implementation over Mill's own evaluator. A task fails only once another task is running and held, and the held task goes on only once the port has called its function. A change to Mill's header text therefore fails this spec. The spec also shows that neither a success nor a fatal error calls the function.
- *Mill's launch of a test worker, and the runner argument:* `WorkerProviderSpec` covers a refused start through both real launchers, on a forked job and on the calling thread. It also shows that both launchers give the runner argument where `scalatest/test` halts on failure, and otherwise do not.
- *Mill's workers, the queue files, ScalaTest core and the command line:* one new test in `plugin.integration`, tagged `Modules` and `Workers`, runs a real `mill scalatest/test … --halt-on-failure` on a module with `testParallelism` on and more slow test classes than workers. One class fails in its first test and has a second test.
  - On Windows, Mill's queue can give one class to several workers, so the failed class, or another class, can have several runs. The test asserts that:
    - every run of the failed class shows the second test as not run, and ran no class after the failed class;
    - some classes are not run;
    - the consolidated output shows each class either with its results, in one or more runs, or once as not run, and never both;
    - every run completed or stopped.
  - It does not assert which classes ran, because Mill's queue decides that.

**Programmer tests:**

- **`HaltOnFirstFailure`:** it drains the queues once, however often a failure is signalled. It sets its flag before the drain, and the flag stays set where the drain throws. It does nothing where `scalatest/test` does not halt on failure.
- **Which failures halt:** the library's tests cover which events can fail a node. The plugin's tests cover each row of the table in § How the plugin finds a failure, and an event that can fail a node and fails nothing, after which `scalatest/test` does not halt.
- **What can still start:** a module whose compile ends once `scalatest/test` has halted starts no tests (`SPECIFICATION.md` FR-001), and a class that a worker takes as its queue is drained is shown with its results (FR-002). Both run on the in-memory fixture.
- **Fatal errors:** `scalatest/test` does not halt for a fatal error in a module's own task, even where an event is being recorded as the error is, and halts for an ordinary failure after it.
- **A drain that throws:** the exception becomes a failure of the root.
- **Worker ends:** a later worker dies while an earlier one is still running, and `scalatest/test` halts before the earlier one ends.
- **`TestQueueDrain`,** against a temporary directory: one module and several; a file already gone; a file that cannot be deleted; a drained queue whose folder remains; and the folder `<module directory>/sandbox/test-classes`, which is left alone.
- **`WorkerClaims`,** against a temporary directory: a class named only in `claim.log`, and a class named only in a `claim` folder.
- **Which classes did not run:** a class that a worker took and recorded as not run, and then died; a class that a worker took before it died, and did not record, both after a failure of its own and without one (FR-004); a class that a worker passed over after its event log had ended, for a worker of the queue form and of the batch form (FR-007); a class that ran under a wrapper suite with another class name; a class that two workers took and one of them ran; and a batch worker that did not start. All run on the in-memory fixture.
- **`haltedOnFailure`:** the emitter writes it once, straight after the first failure's event, and not where a suite had already requested a stop. The codec writes and reads the event.
- **`testClassNotRun`:** while the event log is open, the emitter writes it for each test class that comes after the run's `haltedOnFailure` event, and for none where a suite requested the stop. The codec writes and reads the event.
- **Why a test did not run:** a test below a nested suite whose abort is the first failure of the run is aborted with the reason *not run*; a test left unrun by a worker that died after its run halted on a failure is not run; an ignored test that the run did not reach stays ignored; a suite that the stop kept from starting, around a nested suite whose results are recorded, is not run; such a suite that a suite's own stop kept from starting is aborted; and a suite whose `run` was called directly before the run halted is still aborted.
- **An event log that ends before its run (`SPECIFICATION.md` FR-006):** with the argument, a run starts no test class after one whose structure cannot be read, and the build tool is still told what that class aborted with. A run whose event log could not be written stops before its next test class, and stops at once where the event that could not be encoded or written is its first failure. A test class that is running when the event log ends, and has had no failure by then, runs to its end, even where one of its tests then fails. The normal end of an event log requests no stop.
- **The runner argument:** the JVM's `Framework` accepts it with an event log file and refuses it without one; every other parser refuses it.
- **Path traits (`SPECIFICATION.md` FR-008):** with the emitter on, a suite of each path trait whose first test fails reports the result of every later test, a failed one and an ignored one included. With the emitter on, a suite of each path trait that its outer suite runs on a new thread after the stop also reports every result. With the emitter off, a stop still keeps the later results from being reported. These tests check the events that the run's reporters receive, not the event log.
- **Nested suites of a path trait that have not started by the time their top-level suite ends (`SPECIFICATION.md` FR-008):** for each path trait, the event log records every result once if the run halted, if a suite requested the stop, if the suite around the nested suite aborted, if the suite around it did not start either, and if the nested suite is distributed. For each path trait, the results of a nested suite that started are not recorded twice. The remaining cases are tested with `PathAnyFunSpec` only. The event log records every result once for an instance that is nested twice. The results come between the nested suite's opening and closing events. A nested suite that starts after its results were recorded adds no event, a test that the filter leaves out is not recorded, and no test runs again. If a nested suite starts while its results are recorded, the event log records each result once and records that the suite completed, and the run's reporters are told that it completed. The event log also shows only one execution of the suite then, and does not record an event of the suite that was sent before the results were recorded but not yet written. With the emitter off, two runs of one instance do not wait for each other. If the filter leaves out every test of a nested suite, nothing is recorded for that suite. The run's reporters receive none of these results. With the emitter off, nothing reports them.
- **Distributed tests:** with the emitter on, a run returns where a stop keeps a distributed test and a distributed nested suite from starting. With the emitter off, `SuiteRunner` still leaves the `Status` of each incomplete.
- **`RandomTestOrder`:** with the emitter on, a suite starts no queued test once a test has failed, and its run returns. With the emitter off, a stop that such a suite requests leaves its queued tests to run.
- **Asynchronous tests:** a suite with an `ExecutionContext` of its own starts no chained test or scope once a test has failed. With the emitter off, a stop that such a suite requests leaves its chained tests to run.
- **Writers:** the JSON form of each node in § Recording and showing what did not start against the schema, and each human-readable line under the filtering characters.

**Platforms:** draining a queue while workers claim from it has been tried on Windows only. The new `plugin.integration` test must also pass on Linux before the feature is complete.
