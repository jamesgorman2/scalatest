# Failures that belong to no module: technical design

Decisions: [TECHNICAL-DESIGN-DECISIONS.md](TECHNICAL-DESIGN-DECISIONS.md).

## Summary

`TestCommand.runTests` calls Mill's `Evaluator`, tasks, `TaskCtx`, `BuildCtx` and `BuildInfo` directly. The plugin's unit tests have only `mill-core-api-daemon` of Mill, so they cannot run it. This feature moves everything from `Consolidation.start` to the test command's failure into a runner with no Mill dependency. The runner gains the catch of a failure that belongs to no module, the wait for the modules whose tests started, and the refusal to start any module's tests after the failure.

## Components

### `ModuleTestsRunner`

A new class in `mill-plugin/plugin/src/org/scalatest/mill/`. It names no Mill or os-lib type, and neither it nor its companion builds a task, so `plugin.test` can load it. It owns the consolidation from `Consolidation.start` to `Consolidation.end`, and returns either the `TestCommandFailure` the test command fails with or success.

It is given, as values: the `ModuleSelector` of each module selector, the name of each module whose tests are to run, the `FailedModuleCheck` of each module whose check failed, and the stdout characters.

The runner has one catch, over everything from `Consolidation.start` up to `Consolidation.end`. Each non-fatal throw it catches is a failure that belongs to no module, and the runner attaches it to the root with `ThrownException.error`. After a caught throw, the runner still waits for the body of each module whose tests started, then ends the consolidation.

Two of its dependencies shape this feature's tests:

- **`now`**: read once for the root's start time, before `Consolidation.start`, and once for the root's end time, after the body of every module whose tests started has ended.
- **Running the module runs**: a function given the consolidation and one module run for each module whose tests are to run. It runs them, then either throws or returns a function that gives each module's failure. The returned function gives no failure for a module whose task succeeded. The runner calls the returned function only for a module whose tests never started.

`TestCommand` becomes the Mill adapter for the runner. Its module-run dependency wraps the body of each `Task.Anon` that `moduleRunTask` builds in that module's module run.

### Module runs

The runner gives the module-run dependency one module run for each module whose tests are to run. A module run carries its module's name and folder, and runs a body it is given: that module's tests.

What a caller or stub may rely on:

- The runner calls the module-run dependency once, on the runner's own thread, after it attaches each failed check.
- Each module run may be entered once, from any thread.
- A module run runs its body only if it is entered before the module-run dependency returns or throws. A module run entered later returns at once without running the body, and its module is one whose tests never started. The runner checks whether the dependency has returned or thrown, and records that a module's tests started, in one step under the runner's lock. No module's tests therefore start after the dependency returns or throws.
- A module run that runs its body records the body's end, and anything the body throws, then rethrows what the body threw. Mill therefore records the module's task as failed, as it does today. The runner attaches what the body threw as the module's failure, in the text `EvaluatedTasks` gives for a task that threw.
- The runner attaches a failure that belongs to no module to the root before it waits for any body to end. A body held open can therefore see the root's failure through `Consolidation.state`, which takes no lock.
- The runner waits for the bodies on the runner's own thread, parked, so that the thread's state is `WAITING` or `TIMED_WAITING` while it waits.
- After a failure that belongs to no module, the runner attaches the failure saying that its tests did not run to each module whose tests are to run and whose module run did not run its body.

## Testing

Every acceptance criterion in `SPECIFICATION.md` § Acceptance criteria is verified by unit tests in `plugin.test` against `ModuleTestsRunner` with stubs. This feature adds no integration test.

These translations hold in every scenario:

- The Background's step that names a Mill 1.3.1 build needs no set-up. Each step saying that a JVM test module tests with `com.edc::scalatest` at that release makes that module one whose tests are to run: a selected test module whose dependencies resolved.
- `core.test`'s stub body adds a run that reports `StackSuite` and `pushes` as succeeded, in the event-log lines that the existing unit tests write (`EventLogs`), except where a set-up below gives it another body.
- `mill scalatest/test <arguments> is invoked` runs the runner. `TestCommandArguments.parse` reads the output arguments against a temporary folder as the workspace root, and gives the stdout characters and the output files. `ConsolidatedOutputFiles` runs each write directly, not inside `BuildCtx.withFilesystemCheckerDisabled`, as `ConsolidatedOutputFilesSpec` builds it.
- `Mill's report that the test command failed` is the message of the `TestCommandFailure` the runner returns.

### Making a failure that belongs to no module occur

The stub module-run dependency throws the exception the scenario names, after entering the module runs of the modules whose tests the scenario says have started. No test makes a failure that belongs to no module occur anywhere else, so a runner whose catch covers less than the span from `Consolidation.start` to `Consolidation.end` would pass every test.

### Holding a started module open, and a module that had not started

- **Still running at the failure (AC-005, AC-014, AC-016)**: the stub dependency notes the runner's thread, then enters `core.test`'s module run on a new thread. The body starts `StackSuite` and `pushes`, then waits for its release before it ends `pushes`, the suite and the run. The dependency throws once the body has started `pushes`. The body is released once `Consolidation.state` is failed and the runner's thread is `WAITING` or `TIMED_WAITING`. A runner with no wait therefore reaches `Consolidation.end` while the run is open, and the test fails. In this set-up only the root's failure makes the state failed.
- **The root's end time (AC-016)**: the runner, the stub body and the test share a stub `now` that moves forward on each read. Once released, the body stamps the event that ends `pushes` from that `now`. A runner that read the root's end time before its wait reads `now` before the body is released, so it gives an earlier time than the end of `pushes`.
- **A module that had not started (AC-014)**: `core.test` is still running at the failure, and its body, once released, also waits until the `api.test` thread below has returned from its entry. The stub dependency starts a thread that, once `Consolidation.state` is failed, enters `api.test`'s module run, as a task that Mill's executor starts after the evaluation has thrown would. The dependency then throws. `api.test`'s stub body adds a run that reports `QueueSuite` and `enqueues` as succeeded. The runner cannot end the consolidation before `core.test`'s body ends, so an `api.test` body that wrongly ran would have added its run to the JSON output.

### A file that a test put in place (AC-018)

`core.test`'s stub body writes a file at the `-fH` path, as `pushes` does. `ConsolidatedOutputFile` creates its file only where none exists, so writing `tests.txt` fails as it would under Mill.

### Module failures without Mill

- **Compile failure (AC-003, AC-009, AC-013, AC-019)**: the stub dependency never enters the module's run, as Mill skips a task downstream of a failed compile. Where the stub returns, the function it returns gives the module's failure as `EvaluatedTasks` writes a failed task: the compile task's name and its error. For AC-013 the stub throws instead of returning, so no compile failure reaches the runner.
- **Dependency-resolution failure (AC-012)**: the runner is given a `FailedModuleCheck` for `api.test`, and `api.test` is not among the modules whose tests are to run, as `checkAndRunTests` leaves it.
- **Discovery failure (AC-017)**: the stub dependency enters `core.test`'s module run on a new thread, as in the still-running set-up, and throws once the body has started. The body starts no test. Once released, it throws `discovery broke`, as `JvmTestModuleRun`'s discovery throws inside the module's body.
