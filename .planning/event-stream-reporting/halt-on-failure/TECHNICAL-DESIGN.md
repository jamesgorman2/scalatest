# Technical design of `--halt-on-failure`

## Summary

The plugin already takes a `haltOnFailure` setting, but the setting only turns on Mill's fail-fast. Fail-fast acts when a Mill task ends in failure, which leaves two gaps:

- a failed test stops nothing until its whole module has ended;
- a check that finds a module that `scalatest/test` cannot run stops nothing at all, because the check's task succeeds.

The plugin must instead act on each kind of failure as it happens. It must also stop work that Mill does not schedule: test workers that wait for a job, and test classes in Mill's on-disk queue. It must record what did not start, and must not attach a failure to it.

Decisions: [TECHNICAL-DESIGN-DECISIONS.md](TECHNICAL-DESIGN-DECISIONS.md).

## Components

`../ARCHITECTURE-DATA-FLOW.md` states what begins a halt and what a halt does, and `../ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library states what crosses between the plugin and the library. This section states how each part is built.

Plugin paths are under `mill-plugin/plugin/src/org/scalatest/mill/`, except those that start with `mill/scalatest/`, which are under `mill-plugin/plugin/src/`. Library paths are under `dotty/consolidation/src/main/scala/org/scalatest/consolidation/`.

### Consolidation library

**First failure** (`testresults/state/ConsolidationStateBuilder`, `Recorder`) (`SPECIFICATION.md` S-001, S-002). `ConsolidationStateBuilder` gains a method that takes an action to run at the first failure.

- The first failure is the first moment at which this condition is true: the root has a failure attached, or a module that was not ended by a fatal error (below) has failed.
- What a caller may rely on:
  - the action runs once, after the first write that makes the condition true, and before the call that made that write returns;
  - where the condition is already true, the action runs at once, on the calling thread;
  - the action runs without the recorder's lock, so it can read and write the consolidation;
  - an ordinary exception that the action throws does not reach the call that recorded the failure. The library attaches the exception to the root as a failure.
- The recorder must not derive the whole state after each write, because that rebuilds the suites of the run that changed. It derives the state only while an action is registered and has not run, and only after a write that can make the condition true:
  - an event of a test, suite or run that did not complete normally;
  - an attached failure;
  - the end of a run, a module or the consolidation, each of which can fail a node because something is missing, such as a closing event.
- Such a write does not always make the condition true, so the action runs only where the derived state says that it is.
- Invariant: while an action is registered and no write is in progress, the action has run if and only if the condition is true.

**Fatal errors** (`testresults/state/ModuleStateBuilder`) (`SPECIFICATION.md` § Out of scope). `ModuleStateBuilder` gains a method that attaches the failure of a fatal error and ends the module.

- The module fails as it does today, but does not make the condition of the first failure true. The registered action stays registered, so a later ordinary failure still runs it.
- The method makes one write, not two. Ending the module also ends its open runs, whose failures must not count as ordinary ones.

**Not run** (`testresults/state/NodeOutcome`) (`SPECIFICATION.md` S-008, S-009). `NotRun` gains a reason:

- *halt on failure*, which is not a failing outcome;
- one reason for every use that `NotRun` has today, which is a failing outcome. Both writers keep today's output for it.

**Recording what did not run** (`testresults/state/ModuleStateBuilder`, `ModuleState`) (`SPECIFICATION.md` S-008, S-009, S-018). `ModuleStateBuilder` gains two methods:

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

### Mill plugin

**`Halt`** (new, `modules/`) (`SPECIFICATION.md` § Scenarios, Rules "The first failure that `scalatest/test` is told of halts it" and "What is running at the halt finishes, and what is waiting does not start"). `Halt` owns whether the halt has begun. It does not name any Mill type.

- *Begin.* Beginning a halt that has begun changes nothing. Three callers begin it:
  - the action that `ScalatestCommand` registers with the consolidation;
  - the evaluation port, when a task fails;
  - a check that finds a module that `scalatest/test` cannot run.
- *Ask.* It says whether the halt has begun.
- *Register.* It takes an action to run when the halt begins. An action registered after that runs at once, on the calling thread. Registering and beginning are serialised, so each action runs exactly once. The actions run outside `Halt`'s own lock.
- It has a second form that never begins, for a `scalatest/test` that does not halt on failure. No other class tests the `haltOnFailure` setting to decide what may start. The only other class that reads the setting is the Mill implementation of the evaluation port, which sets Mill's fail-fast from it.

`ScalatestCommand` builds `Halt` from the parsed arguments, before it builds the selected modules, because each selected module builds its check task once and that task consults `Halt`.

**What consults `Halt`:**

| Before | In | Where the halt has begun |
|---|---|---|
| a module's check resolves the module's dependencies | the module check step (below) | the check answers that the module was not checked |
| the evaluation of the modules' tests | `modules/SelectedModules` | the evaluation does not start, and each module that can run ends as not run |
| a module's test discovery, and again before its start | `workers/JvmTestModuleRunner` | the module ends as not run |
| a test worker's process, once Mill gives the worker a job and before Mill claims the worker's first class | `workers/ScalaTestWorker`, in the start step that it passes to the launcher | the worker does not start (below) |

**Module check step** (new, `modules/`) (`SPECIFICATION.md` S-011, S-015, S-016). This class holds the decisions of one module's check, and does not name any Mill type. The body of the check task in `SelectedModule.Impl` calls it, giving it the module's own test arguments and a function that resolves the module's dependencies.

- It gives one of three answers: the module can run, the reasons that `scalatest/test` cannot run the module, or that the module was not checked.
- Where it finds that `scalatest/test` cannot run the module, it begins the halt before it answers. The other checks then stop at their first step. Mill's fail-fast cannot do this, because the check task succeeds.

**`ModuleRunChecker`, `ModuleRunner`, `SelectedModules`** (changed) (`SPECIFICATION.md` S-001, S-008, S-011, S-015, S-016).

- `ModuleRunChecker` finds that `scalatest/test` cannot run a Scala.js or Native module without evaluating a check task. Where there is such a module, it begins the halt before it evaluates any check task.
- `ModuleRunCheckResult` holds the modules that were not checked apart from the modules whose check failed. A module was not checked where its check gave that answer, or where Mill skipped the check and nothing at or upstream of it failed.
- A refusal lists the modules that `scalatest/test` cannot run and the modules whose check failed. It never lists a module that was not checked.
- Where nothing is refused, each module that was not checked ends as not run.
- `ModuleRunner` ends a module as not run where Mill skipped the module's task and nothing at or upstream of that task failed. `ModuleStartFailure.notRun` is deleted.
- A module that ended as not run inside its own task makes that task succeed.
- Where an evaluation throws, each module that has neither started nor ended gets the failure that it gets today.

**Evaluation port** (new, `evaluation/`) (`SPECIFICATION.md` S-001, J-002). Today `ModuleRunChecker` and `ModuleRunner` call Mill's evaluator themselves. Both take this port instead.

- The caller gives a set of tasks, a logger, and an action to run when a task fails.
- The port gives an `EvaluatedTasks`, or what the evaluation threw.
- It calls the action at most once in an evaluation, as soon as any task fails, including a task upstream of those given. The call is on the failed task's thread, before the evaluation returns, and while other tasks can still be running.
- It does not say which task failed. The caller records a module's own failure from the results, after the evaluation has returned.
- It does not call the action for a fatal error.
- The action must not block or throw, because it runs inside Mill's evaluation of a task. Beginning the halt meets this rule: the only work it does is to empty queues, which is bounded and throws no ordinary exception.

The Mill implementation evaluates through `MillEvaluatedTasks` over `FailFastEvaluator`, with fail-fast on where `scalatest/test` halts on failure. Mill's fail-fast then keeps Mill from starting further tasks. Where `scalatest/test` halts on failure, the implementation wraps the capturing logger in a `FailureSignallingLogger`.

**`FailureSignallingLogger`** (new, `mill/scalatest/`). An adapter from Mill's progress header to the port's action, built on `DelegatingLogger` and `DelegatingPrompt`.

- It overrides `setPromptHeaderPrefix`, which Mill calls as each task ends. It removes the colour from the header, and runs the action the first time that the header ends in `, <n> failing` with `n` above zero. It then passes the header on unchanged.
- `../ARCHITECTURE-EXTERNAL-SYSTEMS.md` states what this relies on in Mill, and what is lost if Mill changes it.

**Selection port** (new, `modules/`). `ScalatestCommand` and `ModuleSelectors` take Mill's `Evaluator` today, to resolve the module selectors. They take this port instead. It takes a module selector and gives the `SelectedModule`s that the selector resolves to, or why it resolves to none. Its Mill implementation holds the evaluator and builds each `SelectedModule.Impl`. `ScalatestCommand`'s companion builds the Mill implementations of both ports, so `ScalatestCommand` itself no longer names `Evaluator`.

**`JvmTestModuleRunner`** (changed) (`SPECIFICATION.md` S-003 to S-007, S-009, S-018, FR-001). It decides which of a module's test classes did not run, and takes the facts it needs from `WorkerProvider`.

- Once it has laid out a fork group, and before it starts any worker, it registers with `Halt` the withdrawal of that fork group's waiting classes.
- It records each worker's end when that worker ends, whatever the order in which the workers started. Today it waits for the workers in their starting order, so a worker that dies is not noticed until every earlier worker has ended.
  - The end of a worker that runs on the calling thread is recorded before the next worker is launched.
  - The other workers' ends are recorded in the order in which their exits complete. The wait for the next exit is inside Mill's `fork.blocking`, as the wait for a worker is today.
- Once every worker has ended, and only where the halt has begun, it records in the module, as not run, the test classes that no worker took.
- Where any test class is not run, it does not attach the failure of a module that gives no test result, and does not record the outcome *no tests matched*.
- A module that has a failure of its own when it finds the halt, such as a fork group whose files could not be written, ends as failed and not as not run.
- For a fatal error, which is one that `scala.util.control.NonFatal` does not match, it uses the library's method for fatal errors and rethrows, as it rethrows today. `NonFatal` does not match a `LinkageError` either, but Mill treats one as an ordinary failure of the task, so the evaluation port's action begins the halt for it.

**`WorkerProvider`** (changed) (`SPECIFICATION.md` S-004 to S-007). For each fork group it now gives the group's launchers and two operations. It decides nothing about the halt.

| Operation | `WorkerProvider.Queue` | `WorkerProvider.Batch` |
|---|---|---|
| withdraw the waiting classes | empties the queue, through `TestClassQueue` | does nothing |
| give the classes that workers took | reads the claim files, through `TestClassQueue` | gives every class of the group once its worker has passed the start step, and none before |

**A worker that may not start** (`workers/ScalaTestWorker`, `workers/WorkerTaskCtx`, the launchers in `workers/WorkerProvider`) (`SPECIFICATION.md` S-006). Today the start step only starts the event log reader. It now says whether the worker may start, and starts the reader only where the worker may.

- `WorkerTaskCtx` runs the start step inside a body whose result type is Mill's, so it cannot give a refusal as a result. It throws a private exception instead. The exception is an ordinary one, because a `Future` boxes a `ControlThrowable`.
- Both launchers turn that exception into `WorkerExit.NotStarted`. It arrives as a failed `Future` where Mill forks the worker's job, and as a throw from the launch where the worker runs on the calling thread.
- Such a worker has no run and no event log, and gives no failure.

**`TestClassQueue`** (new, `workers/`) (`SPECIFICATION.md` S-004, S-005, FR-002). The adapter to Mill's on-disk queue for one fork group. It holds the classes that `WorkerProvider.Queue` queued, the group's queue folder and the folders of the group's workers.

- *Empty the queue.* It deletes each class file, and never the folder: a Mill 1.3.1 worker lists the folder once, after its first class, and dies where the folder is missing.
  - It tries every file once. It then retries each file that could not be deleted, for example because Windows reported a sharing violation, a small fixed number of times with a short pause. It leaves a file that still cannot be deleted, and the class of that file may then run.
  - A file that is already gone is a class that a worker has taken.
  - It throws no ordinary exception, and does not read or write the consolidation.
- *Say which classes were taken.* A worker took a class where the worker's `claim.log` or its `claim` folder names the class. The answer is read once every worker of the group has ended, and does not depend on which deletions succeeded.

**Arguments** (`arguments/ConsolidationArguments`, a new parser in `arguments/`, `Scalatest.Consolidation.Arguments`) (`SPECIFICATION.md` S-012, S-013, S-014, S-017). `ConsolidationArguments` holds the setting, off by default, and `ScalatestCommand` uses it in place of its fixed `false`. The parser matches the whole argument `--halt-on-failure`, not a prefix of it. The parser and `.haltOnFailure` each turn the setting on, so repeating either changes nothing.

### Seams

- **Consolidation library and plugin:** the action at the first failure, and the three new recording methods.
- **Plugin and Mill's evaluator:** the evaluation port. `FailureSignallingLogger` is the adapter for a failure during an evaluation.
- **Plugin and Mill's module resolution:** the selection port.
- **Plugin and Mill's launch of a test worker:** `WorkerProvider`, whose launchers and `WorkerTaskCtx` carry the refusal to start.
- **Plugin and Mill's queue files:** `TestClassQueue`.
- **Command line and plugin:** `PluginArgumentParser`, behind Mill's own parsing of the command.

## Critical code paths

**A failure begins the halt while other work waits** (`SPECIFICATION.md` J-001, J-002, S-003, S-004, S-005).

```mermaid
sequenceDiagram
  participant W as Worker of core.test
  participant C as Consolidation
  participant M as Mill's evaluation
  participant H as Halt
  participant Q as Queues of started modules
  participant J as Runner of each started module
  alt a test fails
    W->>C: TestFailed, through the event log reader
    C->>H: first failure, with the lock released
  else a task fails, such as a compile
    M->>H: a task failed, through the progress header
  end
  H->>Q: withdraw the waiting classes
  Note over W: finishes its class, finds the queue empty, ends
  W->>J: exit
  J->>Q: which classes were taken?
  J->>C: the classes that no worker took are not run
  Note over M,C: after the evaluation returns, the failed task's module gets its failure
```

*Either signal empties every started module's queue while the running workers go on.*

These interleavings must be safe:

- **A module lays out its queue as the halt begins.** Registering with `Halt` and beginning the halt are serialised, so either the halt or the registration empties the queue.
- **A worker takes a class as the queue is emptied.** On Windows both the worker's move and the plugin's deletion can succeed. The claim files decide whether the worker took the class, so the class is reported once, with its results.
- **A worker passes the start step just before the halt.** The worker is running. Where Mill has already given it a class, it runs that class and then finds the queue empty. Where the queue was emptied first, it runs no class and ends normally.
- **Two failures at once.** Beginning the halt twice changes nothing, so the queues are emptied once.
- **Mill starts a task just before it sets its own fail-fast flag.** The header signal precedes that flag. A module's task that starts in the gap finds the halt before it starts any test, and a check finds it before it resolves anything.
- **The failure is recorded on a thread that other work depends on.** That thread can be an event log reader's or one of Mill's. Emptying a queue takes no lock of the consolidation and does not wait for a worker.

## Testing

**The in-memory fixture.** The scenarios S-001 to S-019 and both journey tests run in `plugin.millTest` over one new shared fixture, without Mill's evaluator and without a forked JVM. It is an in-memory build of several modules, which extends what `InMemoryJvmTestModule` does for one.

- These are real: `ScalatestCommand`, `ModuleSelectors`, `SelectedModules`, `ModuleRunChecker`, `ModuleRunner`, the module check step, `JvmTestModuleRunner`, `ScalaTestWorker`, `Halt` and the consolidation library.
- These are doubles:
  - the selection port, which gives in-memory modules. The check task of an in-memory module calls the real module check step, and its test task calls a real `JvmTestModuleRunner`;
  - the evaluation port, which runs the bodies of the tasks in the order that the test gives, and can hold one. It can end a task as failed while another module's task is held, and then calls the port's action, as the Mill implementation does. J-002 depends on this;
  - the work planner, the event log files and `WorkerProvider`. The provider has a queue form, whose workers take one class at a time from an in-memory queue, and a batch form.
- The test steps each worker from one event to the next, so no test waits on a clock.
- S-012 parses its arguments with the real `PluginArgumentParser`.
- S-013 and S-014 start from the argument value of a module, resolve it with `argumentsResolvedWith` as `ConsolidatedTest` does, and give the result to the fixture's `ScalatestCommand`. The evaluation port holds `web.it` until the failure of `core.it` is recorded, which fixes the order. The other scenarios of `ArgumentsSetByAModuleSpec` still cover the path from a `mill` command to a `ConsolidatedTest` module.

**Integration tests**, for each seam that the fixture replaces:

- *Mill's evaluator and module resolution:* `SelectedModulesSpec` in `plugin.millTest` already covers a failed check and a failed compile. Where it expects a failure for a module that the halt kept from starting, it must expect not run instead.
- *Mill's progress header:* a new spec in `plugin.millTest` runs the port's Mill implementation over Mill's own evaluator. A task fails only once another task is running and held, and the held task goes on only once the port's action has run. A change to Mill's header text therefore fails this spec. The spec also shows that neither a success nor a fatal error runs the action.
- *Mill's launch of a test worker:* `WorkerProviderSpec` covers a refused start through both real launchers, on a forked job and on the calling thread.
- *Mill's workers, the queue files and the command line:* one new test in `plugin.integration`, tagged `Modules` and `Workers`, runs a real `mill scalatest/test … --halt-on-failure` on a module with `testParallelism` on and more slow test classes than workers. It asserts that some classes are not run, that the consolidated output shows each class exactly once, either with its results or as not run, and that every run completed. It does not assert which classes ran, because Mill's queue decides that.

**Programmer tests:**

- **First failure:** each kind of write that can fail the consolidation; a write of such a kind that fails nothing; an action registered late; an action that throws; and the invariant in § Consolidation library, over the event logs that the library's tests already have.
- **What can still start:** a module whose compile ends after the halt starts no tests (`SPECIFICATION.md` FR-001), and a class that a worker takes as its queue is emptied is shown with its results (FR-002). Both run on the in-memory fixture.
- **Fatal errors:** a fatal error in a module's own task does not begin the halt, and an ordinary failure after it does.
- **Worker ends:** a later worker dies while an earlier one is still running, and the halt begins before the earlier one ends.
- **`Halt`:** an action registered as the halt begins runs once.
- **`TestClassQueue`,** against a temporary directory: a file already gone, a file that cannot be deleted, a class named only in `claim.log`, a class named only in a `claim` folder, and an emptied queue whose folder remains.
- **Writers:** the JSON form of both nodes against the schema, and both human-readable lines under the filtering characters.

**Existing tests and documents to change:**

- `PluginArgumentParserSpec` expects `--halt-on-failure` to be refused.
- `ModuleStartFailureSpec` tests `ModuleStartFailure.notRun`, which is deleted.
- `ScalatestCommandSpec`, `ModuleSelectorsSpec`, `InMemoryJvmTestModule` and `WorkerProviderSpec` build classes whose parameters or results change.
- `.docs/mill-plugin-test-map.md` needs a row for each new source file that its folder rows do not cover.

**Platforms:** emptying a queue while workers claim from it has been tried on Windows only. The new `plugin.integration` test must also pass on Linux before the feature is complete.
