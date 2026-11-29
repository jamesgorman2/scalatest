# Failures that belong to no module: technical design

Decisions: [TECHNICAL-DESIGN-DECISIONS.md](TECHNICAL-DESIGN-DECISIONS.md).

## Summary

`TestCommand.runTests` calls Mill's `Evaluator`, tasks, `TaskCtx`, `BuildCtx` and `BuildInfo` directly. The plugin's unit tests have only `mill-core-api-daemon` of Mill, so they cannot run it. This feature moves everything from `Consolidation.start` to the test command's failure into a runner with no Mill dependency. The runner gains the catch of a failure that belongs to no module, the wait for the modules whose tests started, and the refusal to start any module's tests after the failure. Every acceptance criterion is verified against the runner with stubs.

## Components

### `ModuleTestsRunner`

A new class in `mill-plugin/plugin/src/org/scalatest/mill/`. It names no Mill or os-lib type, and neither it nor its companion builds a task, so `plugin.test` can load it. It owns the consolidation from `Consolidation.start` to `Consolidation.end`, and returns either the `TestCommandFailure` the test command fails with or success.

It is given, as values: the `ModuleSelector` of each module selector, the name of each module whose tests are to run, the `FailedModuleCheck` of each module whose check failed, and the stdout characters.

Its dependencies are plain functions, or the existing classes named:

- **Module folders**: clears each selected module's folder and returns it as a `java.nio.file.Path`. The runner calls it once, before `Consolidation.start`.
- **Stdout**: takes one line of the human-readable output. The runner builds the stdout writer over it from the stdout characters.
- **The build tool's version**: the version in the `BuildTool` the runner gives `Consolidation.start`.
- **`now`**: read once for the root's start time, before `Consolidation.start`, and once for the root's end time, after the body of every module that started has ended.
- **`ConsolidatedOutputFiles`**: its `writers` follow the stdout writer among the writers given to `Consolidation.start`, and the runner reads its `writeFailure` after `Consolidation.end`.
- **Running the module runs**: given the consolidation and one module run for each module whose tests are to run, runs them, then returns a read of each module's failure, or throws. The read gives no failure where the module's task succeeded.

### Module runs

The runner gives the module-run dependency one module run for each module whose tests are to run. A module run carries its module's name and folder, and runs a body it is given: that module's tests.

What a caller or stub may rely on:

- The runner calls the module-run dependency once, on its own thread, after it attaches each failed check.
- Each module run may be entered once, from any thread.
- A module run runs its body only if entered before the module-run dependency returns or throws. Entered later, it returns at once without running the body, and its module is one whose tests never started. Checking this and recording that the module's tests started are one step under the runner's lock, so no module's tests start after the dependency returns or throws.
- A module run that runs its body records the body's end, and anything the body throws, then rethrows what the body threw. Mill therefore records the module's task as failed, as it does today.
- Where the module-run dependency throws, the runner attaches the throw to the root before it waits for any body to end. A body held open can therefore see the root's failure through `Consolidation.state`, which takes no lock.
- The runner reads the returned failure only of a module whose tests never started, once, in the order the modules were given.
- A started module's failure is what its body threw. The runner turns it into text with `ThrownException.error`, trimmed as `EvaluatedTasks` trims a task's error, as it attaches the failure. That text is what `EvaluatedTasks` gives for the module's task today, so where no failure that belongs to no module occurs, a started module holds the failures it holds today.

### `TestCommand`

`TestCommand` keeps `checkAndRunTests` and becomes the Mill adapter for the runner. `runTests` builds the runner with:

- module folders: `clearedModuleFolder` under `BuildCtx.withFilesystemCheckerDisabled`, converted to `java.nio.file.Path`;
- stdout: `ctx.log.streams.out`;
- the build tool's version: `BuildInfo.millVersion`;
- running the module runs: for each module run, the `Task.Anon` that `moduleRunTask` builds today, which now calls the module run with `JvmTestModuleRun.execute` as its body. The dependency then runs those tasks with `failFastOffEvaluator.execute`, and returns as the read `ModuleTask.failureIn` over `EvaluatedTasks.of` of the evaluation's result.

### `TestCommandFailure.ModulesFailed`

`ModulesFailed` also carries whether a failure is attached to the root, so that its message can name the root (`SPECIFICATION.md` § Scope). The runner sets this where it attached a failure to the root.

## Critical code paths

After `Consolidation.start`, and after attaching each failed check, the runner:

1. Calls the module-run dependency. Once it returns or throws, no module run runs its body.
2. Where the dependency returned, reads and attaches the failure of each module whose tests never started.
3. Waits until the body of each module whose tests started has ended.
4. Attaches each started module's failure that its body threw.
5. Where a failure that belongs to no module has occurred, attaches the failure saying that its tests did not run to each module whose tests never started.
6. Calls `Consolidation.end` with `now()`.
7. Returns `writeFailure` where it holds a failure. Otherwise, where the ended state is failed, it returns `ModulesFailed` with the root and `modulesFailingTheTestCommand`.

A non-fatal throw from the dependency, from a read in step 2, or from attaching a module's failure in steps 2, 4 or 5 is a failure that belongs to no module. The runner attaches each such throw to the root, with `ThrownException.error`, and goes on with the next item. The runner does not catch a throw from attaching to the root or from `Consolidation.end`.

## Testing

Every acceptance criterion in `SPECIFICATION.md` § Acceptance criteria is verified by unit tests in `plugin.test` against `ModuleTestsRunner` with stubs. This feature adds no integration test. The tests are `AnyFeatureSpec` with `GivenWhenThen`. The Gherkin keeps its wording, and the test code translates each step.

These translations hold in every scenario:

- The Background's `core.test` is a module whose tests are to run. Its stub body adds a run that reports `StackSuite` and `pushes` as succeeded, in the event-log lines that the existing unit tests write (`EventLogs`).
- `mill scalatest/test <arguments> is invoked` runs the runner. `TestCommandArguments.parse` reads the output arguments against a temporary folder as the workspace root, and gives the stdout characters and the output files. `ConsolidatedOutputFiles` writes those files with no wrapper, as `ConsolidatedOutputFilesSpec` builds it.
- `Mill's report that the test command failed` is the message of the `TestCommandFailure` the runner returns. `TestCommand.run` gives that message to Mill.

### Making each failure that belongs to no module occur

The sources are those in `SPECIFICATION.md` § Scope.

- **Mill's evaluation throws**: the stub module-run dependency throws the exception the scenario names, after entering the module runs of the modules whose tests the scenario says have started.
- **Reading the evaluation's results throws**: the stub dependency returns a read that throws for a module whose run it never entered, as one that Mill skipped.
- **Attaching a module's failure throws**: a stub body throws an exception whose `getMessage` throws. The runner's attach throws as `ThrownException` reads that message.

### Holding a started module open, and a module that had not started

- **Still running at the failure (AC-005, AC-016)**: the stub dependency enters `core.test`'s module run on a thread of its own. The body starts `StackSuite` and `pushes`, then waits until `Consolidation.state` is failed before it ends `pushes`, the suite and the run. The dependency throws once the body has started `pushes`. In this scenario only the root's failure makes the state failed.
- **The root's end time (AC-016)**: the runner, the stub body and the test share a stub `now` that moves forward on each read. The body stamps the event that ends `pushes` from that `now`, after it is released. A runner that read the root's end time before its wait would give an earlier time than the end of `pushes`.
- **A module that had not started (AC-014)**: the stub dependency starts a thread that, once `Consolidation.state` is failed, enters `api.test`'s module run, as a task that Mill's executor starts after the evaluation has thrown would. The dependency then throws. The test joins that thread before its `Then`, which reads `api.test`'s node in the JSON output.

### A file that a test replaced (AC-018)

The `-fH` and `-fJ` files are real files in the temporary folder. `core.test`'s stub body writes a file at the `-fH` path, as `pushes` does. `ConsolidatedOutputFile` creates its file only where none exists, so writing `tests.txt` fails as it would under Mill.

### Module failures without Mill

- **Compile failure (AC-003, AC-009, AC-013)**: the stub dependency never enters the module's run, as Mill skips a task downstream of a failed compile. Its read gives the failure as `EvaluatedTasks` writes a failed task: the compile task's name and its error. For AC-013 the stub throws instead of returning, so the compile failure never reaches the runner (`SPECIFICATION.md` R-001).
- **Dependency-resolution failure (AC-012)**: the runner is given a `FailedModuleCheck` for `api.test`, and `api.test` is not among the modules whose tests are to run, as `checkAndRunTests` leaves it.
- **Discovery failure (AC-017)**: `core.test`'s stub body waits until `Consolidation.state` is failed, then throws `discovery broke`, as `JvmTestModuleRun`'s discovery throws inside the module's body.
