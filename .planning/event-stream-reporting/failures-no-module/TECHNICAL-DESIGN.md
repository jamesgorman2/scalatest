# Failures that belong to no module: technical design

Decisions: [TECHNICAL-DESIGN-DECISIONS.md](TECHNICAL-DESIGN-DECISIONS.md).

## Summary

An exception that `TestCommandBuild.run` throws, such as the one Mill's evaluation of the selected modules' tests throws, escapes `TestCommandRun` (`mill-plugin/plugin/src/org/scalatest/mill/TestCommandRun.scala`), so the consolidation is never ended or written. `TestCommandRun` reaches Mill only through `TestCommandBuild`, so the plugin's unit tests run it against a stub build. This feature gives `TestCommandRun` the catch of a failure that belongs to no module, the wait for the modules whose tests started, and the refusal to start any module's tests after the failure.

## Components

### `TestCommandRun`

Neither `TestCommandRun` nor a module run names a Mill or os-lib type, and nothing that `plugin.test` loads builds a task, so `plugin.test` can load both (`.docs/learnings/mill-build-tooling.md`, 2026-11-27). `TestCommandRun` owns the consolidation from `Consolidation.start` until it writes the ended consolidation with `EndedConsolidation.write`, and returns either the `TestCommandFailure` the test command fails with or success.

The runner has one catch, over everything from `Consolidation.start` up to `Consolidation.end`. Each non-fatal throw it catches is a failure that belongs to no module, and the runner attaches it to the root with `ThrownException.error`. After a caught throw, the runner still waits for the body of each module whose tests started, then ends the consolidation and writes it.

Two of the runner's dependencies shape this feature's tests:

- **`now`**: the clock the runner gives `Consolidation.start` (`../ARCHITECTURE.md` § APIs § The Mill plugin and the consolidation library, **Start** and **End**). The runner calls `Consolidation.end` only after the body of every module whose tests started has ended.
- **The module-run dependency**: `TestCommandBuild.run`. Today `TestCommandBuild.run` takes the modules' `RunnableModule`s. This feature changes it to take, with the consolidation and the class globs, one module run for each module whose tests are to run, in place of those `RunnableModule`s. `TestCommandBuild.run` runs the module runs, then either throws or returns a function that gives each module's failure, looked up by the module's `RunnableModule`, which the module's module run carries. The returned function gives no failure for a module whose task succeeded. The runner calls the returned function only for a module whose tests never started.

`MillTestCommandBuild`, the Mill adapter, wraps the body of each `Task.Anon` that its `moduleRunTask` builds in the module run of the task's module.

### Module runs

A module run carries its module's `RunnableModule`, and runs a body it is given: that module's tests.

What a caller or stub may rely on:

- The runner calls the module-run dependency once, on the runner's own thread, after it attaches each failed check.
- Each module run may be entered once, from any thread.
- A module run runs its body only if it is entered before the module-run dependency returns or throws. A module run that is entered after the module-run dependency returns or throws does not run the body: it returns at once, and its module is one whose tests never started. The runner checks whether the dependency has returned or thrown, and records that a module's tests started, in one step under the runner's lock. No module's tests therefore start after the dependency returns or throws.
- A module run that runs its body records the body's end and anything the body throws, then rethrows what the body threw. Because of the rethrow, Mill records the module's task as failed when the body throws, as Mill does today. The runner attaches what the body threw as the module's failure, in the text `EvaluatedTasks` gives for a task that threw.
- The runner attaches a failure that belongs to no module to the root before it waits for any body to end. A body held open can therefore see the root's failure through `Consolidation.state`, which takes no lock.
- The runner waits for the bodies on the runner's own thread, parked, so that the thread's state is `WAITING` or `TIMED_WAITING` while it waits.
- After a failure that belongs to no module, the runner attaches a failure to each module whose tests are to run and whose module run did not run its body. That failure says that the module's tests did not run.

## Testing

Every acceptance criterion in `SPECIFICATION.md` § Acceptance criteria is verified by unit tests in `plugin.test` against `TestCommandRun` with a stub `TestCommandBuild`. This feature adds no integration test.

These translations hold in every scenario:

- The Background's step that names a Mill 1.3.1 build needs no set-up. Each step saying that a JVM test module tests with `com.edc::scalatest` at that release makes that module one whose tests are to run: a selected test module whose dependencies resolved.
- `core.test`'s stub body adds a run that reports `StackSuite` and `pushes` as succeeded, in the event-log lines that the existing unit tests write (`EventLogs`), except where a set-up below gives it another body.
- The step that invokes `mill scalatest/test <arguments>` calls `TestCommandRun.execute` with those arguments. The runner writes each `-f` output to an in-memory target from `RecordingOutputTargets`, and each line of stdout to the `stdout` function it is given, which records the line as `TestCommandUnderTest` does.
- In a step, `Mill's report that the test command failed` is the message of the `TestCommandFailure` the runner returns.

### Making a failure that belongs to no module occur

The stub module-run dependency throws the exception the scenario names, after entering the module runs of the modules whose tests the scenario says have started. No test makes a failure that belongs to no module occur anywhere else, so a runner whose catch covers less than the span from `Consolidation.start` to `Consolidation.end` would pass every test.

### Holding a started module open, and a module that had not started

- **Still running at the failure (AC-005, AC-014, AC-016)**: the stub dependency notes the runner's thread, then enters `core.test`'s module run on a new thread. The body starts `StackSuite` and `pushes`, then waits for its release before it ends `pushes`, the suite and the run. The dependency throws once the body has started `pushes`. The test releases the body once `Consolidation.state` is failed and the runner's thread is `WAITING` or `TIMED_WAITING`. A runner with no wait therefore reaches `Consolidation.end` while the run is open, and the test fails. In this set-up only the root's failure makes the state failed.
- **The root's end time (AC-016)**: the runner, the stub body and the test share a stub `now` that moves forward on each read, such as `TickingClock`'s. Once released, the body stamps the event that ends `pushes` from that `now`. `Consolidation.end` reads the root's end time from the same `now`, so the root's end time is later than the end of `pushes` only where the runner calls `Consolidation.end` after its wait.
- **A module that had not started (AC-014)**: the stub dependency starts a thread that, once `Consolidation.state` is failed, enters `api.test`'s module run, as would a task that Mill's executor starts after the evaluation has thrown. The stub dependency then throws. `core.test` is still running at the failure, and its body, once released, also waits until the `api.test` thread has returned from entering `api.test`'s module run. `api.test`'s stub body adds a run that reports `QueueSuite` and `enqueues` as succeeded. The runner cannot end the consolidation before `core.test`'s body ends, so an `api.test` body that wrongly ran would have added its run to the JSON output.

### A file that a test put in place (AC-018)

`core.test`'s stub body makes the `-fH` path's target unwritable through `RecordingOutputTargets`' `unwritable`. The runner's write of `tests.txt` then fails. Under Mill, the write fails the same way once `pushes` puts a file at that path, because `ConsolidatedOutputFile.write` opens its file with `CREATE_NEW`.

### Module failures without Mill

- **Compile failure (AC-003, AC-009, AC-013, AC-019)**: the stub dependency never enters the module's run, as Mill skips a task downstream of a failed compile. Where the stub returns, the function it returns gives the module's failure as `EvaluatedTasks` writes a failed task: the compile task's name and its error. For AC-013 the stub throws instead of returning, so no compile failure reaches the runner.
- **Dependency-resolution failure (AC-012)**: the stub build's check of `api.test` fails.
- **Discovery failure (AC-017)**: the stub dependency enters `core.test`'s module run on a new thread, as in the still-running set-up, and throws once the body has started. The body starts no test. Once released, the body throws an exception with the message `discovery broke`, as `JvmTestModuleRun`'s discovery throws inside the module's body.
