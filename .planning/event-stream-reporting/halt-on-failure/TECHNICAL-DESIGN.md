# Technical design of `--halt-on-failure`

## Summary

The plugin already takes a `haltOnFailure` setting, but it relies on Mill's fail-fast alone. Mill notices a failure only when a task ends, so a failed test stops nothing until its whole module has ended. The plugin must instead act when a failure is recorded, and must stop work that Mill does not schedule: test workers that wait for a job, and test classes in Mill's on-disk queue. It must also record what did not start without attaching a failure.

Decisions: [TECHNICAL-DESIGN-DECISIONS.md](TECHNICAL-DESIGN-DECISIONS.md).

## Components

Plugin paths are under `mill-plugin/plugin/src/org/scalatest/mill/`. Library paths are under `dotty/consolidation/src/main/scala/org/scalatest/consolidation/`.

### Consolidation library

**First failure** (`testresults/state/ConsolidationStateBuilder`, `Recorder`). `ConsolidationStateBuilder` gains a method that takes an action to run at the first failure.

- What a caller may rely on:
  - the action runs once, after the first write that makes the consolidation failed (`ConsolidationState.failed`), and before the call that made that write returns;
  - where the consolidation has already failed, the action runs at once, on the calling thread;
  - the action runs without the recorder's lock, so it can read and write the consolidation;
  - several actions can be registered, and one that throws does not keep another from running.
- The recorder must not derive the whole state after each event, because that rebuilds a run's suites each time. Each write says whether it can make the consolidation fail. A failing test, suite or run event and an attached failure do so by themselves. The end of a run or a module can do so through what is missing, such as a closing event, so only those writes derive the state.
- Invariant: whenever no write is in progress, the actions have run if and only if `ConsolidationState.failed` is true. A programmer test holds the two together over the event logs that the library's tests already have.

**Not run** (`testresults/state/NodeOutcome`). `NotRun` gains a reason. *Halt on failure* is not failing. The reason that every existing use of `NotRun` takes is failing, and keeps today's output in both writers (`../ROADMAP.md` item 8 replaces it).

**Recording what did not run** (`testresults/state/ModuleStateBuilder`, `ModuleState`) (`SPECIFICATION.md` S-008, S-009). `ModuleStateBuilder` gains two methods:

- one ends a module that has not started, with the outcome not run and the reason halt on failure. It records an end time and no start time, and throws where `failedToStart` does;
- one adds the test classes of a started module that did not run. It does not end the module, does not give it an outcome, and throws where the module or the consolidation has ended.

`ModuleState` holds those test classes apart from its runs, sorted by class name.

**Writers** (`JsonOutput`, `HumanReadableOutput`, `../../../mill-plugin/consolidated.schema.json`, `../../../mill-plugin/JSON.md`). These names must agree in the writer, the schema and the documentation:

| Where | `outcome` | `reason` | Also |
|---|---|---|---|
| a module that did not start | `notRun` | `haltOnFailure` | `failed` is `false`; `endedAt` is present and `startedAt` absent; `contents` is empty |
| a suite node in the module's `contents`, after its run nodes | `notRun` | `haltOnFailure` | `failed` is `false`; `name` and `suiteId` are the fully qualified class name; `contents` is empty; there are no times |

- A module's `contents` can therefore hold suite nodes as well as run nodes, and the schema must allow only suite nodes of this form there.
- The schema's rule that ties a module's `reason` to an absent `endedAt` must hold for `notEnded` alone.
- The human-readable output writes the existing note `*** NOT RUN ***` with the reason after the module's name or the class name, in yellow, as for an ignored test.
- No filtering character omits these nodes, and the summary line does not count them.

### Mill plugin

**`Halt`** (new, `modules/`). Owns the rule that nothing starts after the first failure (`SPECIFICATION.md` § Scenarios, Rules "The first failure that `scalatest/test` is told of halts it" and "What is running at the halt finishes, and what is waiting does not start").

- It says whether the halt has happened, and takes actions to run at the halt. An action given after the halt runs at once.
- It has two forms: one that the consolidation's first failure triggers, and one that never halts, for a `scalatest/test` that does not halt on failure. Callers do not test the setting themselves.
- It does not name any Mill type.

**What consults `Halt`:**

| Before | In | Where the halt has happened |
|---|---|---|
| a module's test discovery | `workers/JvmTestModuleRunner` | the module ends as not run |
| a module's start, after discovery | `workers/JvmTestModuleRunner` | the module ends as not run |
| a test worker's process, once Mill gives the worker a job | `workers/WorkerProvider`, in the launcher's `onStart` step, which precedes Mill's claim of the worker's first class | the worker's exit is `WorkerExit.NotStarted`, and it has no run |

Mill's fail-fast, which is already on for both nested evaluations under `haltOnFailure`, keeps Mill from starting further checks and further modules' tasks.

**`TestClassQueue`** (new, `workers/`) (`SPECIFICATION.md` S-004, S-005). Holds one fork group's queue folder, which `WorkerProvider.Queue` lays out, and the folders of its workers.

- *Empty the queue.* It deletes each class file in the queue folder, and never the folder: a Mill 1.3.1 worker lists the folder once, after its first class, and dies where it is missing. A file that is already gone is a class that a worker has taken. A deletion that fails, as where Windows reports a sharing violation, is retried a bounded number of times and then left, so that class may still run.
- *Say which classes did not run.* Once every worker of the fork group has ended, these are the queued classes that no worker took. A worker took a class where its `claim.log` or its `claim` folder names it. This does not depend on which deletions succeeded.
- `WorkerProvider.Queue` registers the emptying with `Halt` when it lays the queue out, before any worker starts. A queue laid out after the halt is therefore emptied at once.

`WorkerProvider.Batch` has no queue. Its classes that did not run are the whole class list of each worker that did not start (S-006, S-007).

**`JvmTestModuleRunner`** (changed). Once every worker has ended, and only where the halt has happened, it gives the module the test classes that did not run. It does not then attach the failure for a module that gives no test result, nor give the outcome *no tests matched*, where any test class did not run because of the halt.

**Evaluation port** (new, `evaluation/`). `ModuleRunChecker` and `ModuleRunner` build `MillEvaluatedTasks` themselves, so nothing above them can be tested without Mill. Both take the port instead. It evaluates a set of tasks and gives an `EvaluatedTasks` or what the evaluation threw. The Mill implementation is `MillEvaluatedTasks` over `FailFastEvaluator`.

**`ModuleRunChecker`, `ModuleRunner`, `SelectedModules`** (changed) (`SPECIFICATION.md` S-001, S-011).

- A task that the evaluation did not run, with no failure at or upstream of it, gives a module that is not run. It no longer gives a `ModuleStartFailure`. `ModuleStartFailure.notRun` goes.
- `ModuleRunCheckResult` holds the modules whose check did not run apart from those whose check failed. Where `scalatest/test` refuses a module that was checked, the refusal does not list the unchecked ones as unable to start.
- A module that ended as not run inside its own task makes that task succeed.
- Where an evaluation throws, the modules that have neither started nor ended keep today's failure.

**Arguments** (`arguments/ConsolidationArguments`, a new parser in `arguments/`, `Scalatest.Consolidation.Arguments`) (S-012, S-013, S-014). `ConsolidationArguments` holds the setting, off by default, and `ScalatestCommand` passes it on in place of its fixed `false`. The parser matches `--halt-on-failure` exactly, not as a prefix. The parser and `.haltOnFailure` both turn the setting on, so repeating either changes nothing.

### Seams

- **Consolidation library to plugin:** the action at the first failure, and the two recording methods.
- **Plugin to Mill's evaluator:** the evaluation port.
- **Plugin to Mill's test workers:** the queue folder and the claim files. `TestClassQueue` is the adapter.
- **Command line to plugin:** `PluginArgumentParser`, behind Mill's own parsing of the command.

## Critical code paths

**A test fails while other work waits.**

```mermaid
sequenceDiagram
  participant W as Worker of core.test
  participant R as Event log reader
  participant C as Consolidation
  participant H as Halt
  participant Q as Queues of started modules
  W->>R: TestFailed
  R->>C: add event
  C->>H: first failure (lock released)
  H->>Q: empty each queue
  Note over W: finishes its class, finds the queue empty, ends
  Note over C: each module's runner adds the classes that no worker took
```

These interleavings must be safe:

- **A module lays out its queue as the halt happens.** Registering with `Halt` and the halt itself are serialised, so the queue is emptied either by the halt or by the registration.
- **A worker takes a class as the queue is emptied.** Both can succeed on Windows. The claim files decide, so the class is reported once, as run.
- **A worker passes the check just before the halt.** It is running. It runs the class Mill gave it, then finds the queue empty.
- **Two failures at once.** The actions run once.
- **The failure is recorded on a thread that holds other locks.** Emptying a queue must not take the consolidation's lock, and must not wait for a worker.

## Testing

- **Scenarios S-001 to S-012 and both journey tests** run in memory in `plugin.millTest`: no Mill evaluation and no forked JVM. They need one new shared fixture, an in-memory build of several modules, which extends what `InMemoryJvmTestModule` does for one. It runs the real `SelectedModules`, `ModuleRunChecker`, `ModuleRunner`, `JvmTestModuleRunner`, `Halt` and consolidation, over:
  - an in-memory evaluation port, which runs tasks in the order the test gives, and can hold one;
  - in-memory workers that take one class at a time from an in-memory queue, and that the test steps from one event to the next, so that no test waits on a clock.

  S-012 parses its arguments with the real `PluginArgumentParser`.
- **`TestClassQueue`** has programmer tests against a temporary directory: a file already gone, a file that cannot be deleted, a class named only in `claim.log`, a class named only in a `claim` folder, and an emptied queue whose folder remains.
- **The first failure** has programmer tests for each kind of write that can fail the consolidation, for an action registered late, for one that throws, and for the invariant in § Consolidation library.
- **Integration tests**, one for each seam that no in-memory test crosses:
  - *Mill's evaluator:* `SelectedModulesSpec` in `plugin.millTest` already covers a failed check and a failed compile. Its expectations change from a failure to not run.
  - *Mill's workers and the command line:* one new test in `plugin.integration`, tagged `Modules` and `Workers`, runs a real `mill scalatest/test … --halt-on-failure` on a module with `testParallelism` on and more slow test classes than workers. It asserts that some classes are not run, that each class is either run or not run, and that every run completed. It does not assert which classes ran, because Mill's queue decides that.
- **Existing test to change:** `PluginArgumentParserSpec` expects `--halt-on-failure` to be refused.
- **Platforms:** emptying a queue while workers claim from it has been tried on Windows only. The integration test must also pass on Linux before the feature is complete.
