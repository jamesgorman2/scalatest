# Failures that belong to no module: technical design

## Summary

An exception thrown after `Consolidation.start`, such as the one that `TestCommandBuild.run` throws when Mill's evaluation of the selected modules' tests throws, escapes `TestCommandRun` (`mill-plugin/plugin/src/org/scalatest/mill/TestCommandRun.scala`), so the consolidation is never ended or written. This feature gives `TestCommandRun` the catch of a failure that belongs to no module, the wait for the modules whose tests started, and the refusal to start any module's tests after the failure. It also makes the consolidation library give the root and each module with its outcome, which the tests of the outcomes read.

## Design documents

- [TECHNICAL-DESIGN-DECISIONS.md](TECHNICAL-DESIGN-DECISIONS.md) — the decisions behind this technical design.

## Components

`TestCommandRun` already gives `TestCommandBuild.run` one `ModuleRun` for each module whose tests are to run. `MillTestCommandBuild` already runs each module's tests inside that module's `ModuleRun`. A `ModuleRun` already records what its body threw and rethrows it, so Mill records the module's task as failed. This feature adds the gate, the catch, the wait, the failure saying that a module's tests did not run, and the root in the report of a failed test command. In the consolidation library, it adds the outcome of the root and of each module to `Consolidation.root`, and makes `Consolidation.root` public.

Neither `TestCommandRun`, a module run nor the gate names a Mill or os-lib type, and nothing that `plugin.test` loads builds a task, so `plugin.test` can load all three (`.docs/learnings/mill-build-tooling.md`, the learning that opens "A Mill module's `compileMvnDeps` reach neither").

### Owning units

Each rule of `SPECIFICATION.md` § Acceptance criteria and § Constraints, with the unit whose logic decides it:

- "A failure that belongs to no module is attached to the root": `TestCommandRun`, by its catch.
- "The root has an outcome only when a failure is attached to it", and `../SPECIFICATION.md` R-098e and R-098f: `Consolidation.root`, which decides the outcome of the root and of each module as it builds them. The JSON and human-readable writers only write the outcome that each node carries. The failures attached to the root are those that `TestCommandRun`'s catch catches.
- "The human-readable output shows the root as aborted when a failure is attached to the root": `TestCommandRun`, by writing the ended consolidation after its catch through the same code as after a module's failure.
- "A module whose tests started keeps every test's result after a failure that belongs to no module": `TestCommandRun`, by its wait.
- "A module whose tests started keeps every failure attached to it after a failure that belongs to no module": `TestCommandRun`, by its wait.
- "The root ends once the tests of every module whose tests started have ended": `TestCommandRun`, by calling `Consolidation.end` only after its wait.
- "No module's tests start after a failure that belongs to no module": the gate.
- "After a failure that belongs to no module, a selected test module holds a failure saying that its tests did not run only when its dependencies resolved and its tests never started": `TestCommandRun`, from the gate's record of which module runs started.
- "A module whose tests did not run after a failure that belongs to no module has the outcome aborted": `TestCommandRun`, which attaches the failure saying that the module's tests did not run, from the gate's record of which module runs started. `Consolidation.root` gives the module the outcome aborted because that failure is attached to it.
- "When Mill's evaluation of the selected modules' tests throws, a module holds no failure of its compile or of any other task that its tests depend on", and R-001: `MillTestCommandBuild.run`, the seam to Mill. It lets the throw of `mill.api.Evaluator.execute` propagate, and so gives no task's failure. `TestCommandRun` reads the failure of a task that a module's tests depend on only from the function that a returning `TestCommandBuild.run` gives. No in-process test reaches `MillTestCommandBuild`.
- "Mill's report that the test command failed names the root only when a failure is attached to it": `TestCommandRun`, by its choice of `TestCommandFailure`.

`TestCommandRun`'s ports are `TestCommandBuild`, through which it reaches Mill; `now`, the clock it gives `Consolidation.start`; and the output targets and the `stdout` function that it writes the consolidated output to. `Consolidation.root` has no port. This feature changes no seam.

### `TestCommandRun`

The runner has one catch, over everything after `Consolidation.start` returns up to the `Consolidation.end` call. Each non-fatal throw it catches is a failure that belongs to no module. The runner closes the gate, then attaches the failure to the root as `ThrownException.errorOf` (`mill-plugin/plugin/src/org/scalatest/mill/ThrownException.scala`) gives the error of a task that threw.

After a caught throw, the runner:

1. waits, parked on its own thread, until every module run that the gate started has ended, so that the thread's state is `WAITING` or `TIMED_WAITING` while it waits;
2. attaches to each module whose tests are to run, and whose module run the gate did not start, a failure saying that the module's tests did not run;
3. calls `Consolidation.end`;
4. writes the ended consolidation through the same code as after a module's failure.

`TestCommandFailure.ModulesFailed` names only modules. This feature makes the failure that the runner returns after its tests have run also say whether a failure is attached to the root, and makes its message name the root where one is. The runner knows whether one is, because the runner attaches every failure that belongs to no module.

### The gate

The runner creates one gate for each run of the test command, and gives it to each `ModuleRun` it builds. The gate is the one record of which module runs started and which of those have ended.

What a caller or stub may rely on:

- The runner calls `TestCommandBuild.run` once, on the runner's own thread, after it attaches each failed check.
- Each module run may be entered once, from any thread.
- `ModuleRun.enter` asks the gate to start the module run. Under the gate's lock, in one step, the gate refuses where it is closed, and otherwise records the module run as started. A module run that the gate refuses does not run its body and returns at once.
- The runner closes the gate, under the gate's lock, as soon as `TestCommandBuild.run` returns or throws, and in any case before the runner attaches a failure to the root. A module run entered after the runner has attached a failure to the root is therefore always refused.
- A module run that the gate started records the end of its body with the gate, whether the body returns or throws.

### `Consolidation.root`

`Consolidation.root` (`dotty/consolidation/src/main/scala/org/scalatest/consolidation/Consolidation.scala`) builds the root, with each module under it, from everything added to the consolidation up to the call. It builds the tree afresh on each call, under the consolidation's lock, and keeps no copy. `EndedConsolidation.write` calls it once in normal running, so nothing is gained by keeping the tree.

As `Consolidation.root` builds the root and each module, it gives each of them its outcome, which the node carries:

- A node has the outcome aborted where at least one failure is attached to that node.
- Otherwise the node has no outcome. A failure attached to a module gives the root no outcome, and a run's outcome gives its module no outcome.

The JSON writer writes a node's `outcome` from the outcome that the node carries. The human-readable writer writes `*** CONSOLIDATED TESTS ABORTED ***` and `*** MODULE ABORTED ***` from it. Neither writer derives an outcome from a node's failures: this feature moves that rule out of `JsonOutput` and `HumanReadableOutput` into `Consolidation.root`. The writers still write each failure's message from the node's failures. The human-readable writer still shows the root's line where any output or failure is attached to the root.

`Consolidation.root` becomes public. Its public surface is only what the outcome steps read:

- `ConsolidatedRoot` and `ConsolidatedModule` become public, and only the library can construct them.
- The root gives its outcome and its modules. A module gives its name and its outcome.
- An outcome is optional, and its one value is aborted, a case of a new public enum.
- Every other member of the two nodes stays `private[consolidation]`: the times, the attachments, the runs, the build tool and the module selectors. `Attachments`, `TimeRange`, `ConsolidatedRun` and `AssembledRun` therefore stay private.

The rest of the tree stays private because no caller reads it, and making it public would fix the shape of the run assembly for the plugin.

## Testing

The tests run `TestCommandRun` against a stub `TestCommandBuild`.

Step translations:

- A step saying that the build has a JVM test module makes that module one whose tests are to run: a selected test module whose dependencies resolved.
- A module's stub body adds a run that reports the suites and tests that the steps name, with the outcomes they name, built with `SampleSuite.addRun` and `SampleSuite.run`.
- Priya running the tests of some modules calls `TestCommandRun.execute` with those modules as module selectors. Where a step reads the JSON output, the arguments also hold an `-fJ` to an in-memory target from `RecordingOutputTargets`.
- A step that reads the human-readable output reads the lines that the runner writes to the `stdout` function it is given, which records each line in memory as `TestCommandUnderTest` does.
- A step that reads the outcome of the root or of a module reads `Consolidation.root`, not an output. The test keeps the `Consolidation` that the runner gives the stub `TestCommandBuild.run`, and reads its root once `TestCommandRun.execute` has returned. The step reads the outcome that the root, or the module that the step names, carries.
- Mill's report that the test command failed is the message of the `TestCommandFailure` that the runner returns.

### Making a failure that belongs to no module occur

- Mill's evaluation throwing: the stub `run` throws the exception that the step names, after entering the module runs of the modules whose tests the steps say have started.
- The test command reading the evaluation's results: the function that the stub `run` returns throws when the runner calls it.
- The test command attaching a module's failure: the stub `run` returns while a module run that it entered on another thread is still running its body.

### Holding a module's tests open, and entering a module run after the failure

- **A body still running at the failure**: the stub `run` notes the runner's thread, enters the module's run on a new thread, and throws once the body has started its test. The body waits for its release before it ends the test, the suite and the run. The test releases the body once `Consolidation.state` is failed and the runner's thread is `WAITING` or `TIMED_WAITING`. A runner with no wait therefore reaches `Consolidation.end` while the run is open, and the test fails. In this set-up only the root's failure makes the state failed.
- **The root's end time**: the runner, the stub body and the test share a stub `now` that moves forward on each read, such as `TickingClock`'s. The released body stamps the event that ends its test from that `now`. `Consolidation.end` reads the root's end time from the same `now`, so the root's end time is later than the end of the test only where the runner calls `Consolidation.end` after its wait.
- **A module run entered after the failure**: the stub `run` starts a thread that, once `Consolidation.state` is failed, enters the module's run, as a task that Mill's executor starts after the evaluation has thrown would. The stub `run` then throws. Another module's body is still running at the failure and, once released, waits until that thread has returned from entering. The runner cannot end the consolidation before that body ends, so a body that wrongly ran would have added its run to the consolidated output.

### Module failures without Mill

- **A task that a module's tests depend on fails, such as its compile**: the stub `run` never enters the module's run, as Mill skips a task downstream of a failed task. Where the stub returns, the function it returns gives the module's failure as `EvaluatedTasks` writes a failed task: the task's name and its error.
- **Discovery fails after the failure**: the module's body is held open as above, starts no test, and once released throws, as `JvmTestModuleRun`'s discovery throws inside the module's body.
