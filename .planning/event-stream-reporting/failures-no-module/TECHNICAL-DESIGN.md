# Failures that belong to no module: technical design

## Summary

This feature gives `TestCommandRun` (`mill-plugin/plugin/src/org/scalatest/mill/TestCommandRun.scala`) the catch of a failure that belongs to no module, the wait for the modules whose tests started, and the refusal to start any module's tests after the failure. In the consolidation library, this feature makes `Consolidation.root` public and makes the root and each module that `Consolidation.root` builds carry its outcome, which the tests read.

## Components

`TestCommandRun` already gives `TestCommandBuild.run` one `ModuleRun` for each module whose tests are to run. `MillTestCommandBuild` already runs each module's tests inside that module's `ModuleRun`. A `ModuleRun` already records what its body threw and rethrows it, so Mill records the module's task as failed. This feature adds the gate, which starts each module run until the runner closes the gate and refuses every module run after. This feature also adds the catch, the wait, the failure saying that a module's tests did not run, and the root in the report of a failed test command. In the consolidation library, this feature adds the outcome of the root and of each module to `Consolidation.root`, and makes `Consolidation.root` public.

Neither `TestCommandRun`, a module run nor the gate names a Mill or os-lib type, and nothing that `plugin.test` loads builds a task, so `plugin.test` can load all three (`.docs/learnings/mill-build-tooling.md`, the learning that opens "A Mill module's `compileMvnDeps` reach neither").

### Owning units

Each rule of `SPECIFICATION.md` § Acceptance criteria, with the unit whose logic decides it:

- "A failure that belongs to no module is attached to the root": `TestCommandRun`, by its catch.
- "The root has an outcome only when a failure is attached to it", and `../SPECIFICATION.md` R-098e and R-098f: `Consolidation.root`, which decides the outcome of the root and of each module as it builds them. The failures attached to the root are those that `TestCommandRun`'s catch catches.
- "The human-readable output shows the root as aborted when a failure is attached to the root": `HumanReadableOutput`, which writes `*** CONSOLIDATED TESTS ABORTED ***` from the root's outcome.
- "A module whose tests started records every test's result after a failure that belongs to no module": `TestCommandRun`, by its wait.
- "A module whose tests started holds every failure attached to it, including one attached after a failure that belongs to no module": `TestCommandRun`, by its wait and by attaching, after the wait, what each started module run's body threw.
- "The root ends once the tests of every module whose tests started have ended": `TestCommandRun`, by calling `Consolidation.end` only after its wait.
- "No module's tests start after a failure that belongs to no module": the gate.
- "After a failure that belongs to no module, a selected test module holds a failure saying that its tests did not run only when its dependencies resolved and its tests never started": `TestCommandRun`, which attaches that failure to each module whose module run is still not entered.
- "After a failure that belongs to no module, a module whose tests never started has the outcome aborted": `TestCommandRun`, which attaches the failure saying that the module's tests did not run. `Consolidation.root` gives the module the outcome aborted because that failure is attached to it.
- "Mill's report that the test command failed names the root only when a failure is attached to it": `TestCommandRun`, by the failure it returns, which says whether a failure is attached to the root.

`TestCommandRun`'s ports are `TestCommandBuild`, through which it reaches Mill; `clearedModuleFolder`, through which it reaches the filesystem; `now`, the clock it gives `Consolidation.start`; and the output targets and the `stdout` function that it writes the consolidated output to. `Consolidation.root` has no port. The gate has no port. This feature changes no seam.

### `TestCommandRun`

The runner calls `TestCommandBuild.run` once, on the runner's own thread, after it attaches each failed check.

The runner has one catch, over everything from when `Consolidation.start` returns until the runner calls `Consolidation.end`. The `Consolidation.end` call is outside the catch, and the runner makes that call once on either path. Each non-fatal throw that the catch catches is a failure that belongs to no module. The runner closes the gate, then attaches the failure to the root as `ThrownException.errorOf` (`mill-plugin/plugin/src/org/scalatest/mill/ThrownException.scala`) gives the error of a task that threw.

After a caught throw, the runner:

1. waits, parked on its own thread, until every module run that the gate started has ended, so that the thread's state is `WAITING` or `TIMED_WAITING` while it waits;
2. attaches to each module whose module run the gate started and whose body threw the error that `ThrownException.errorOf` gives of what the body threw, except to a module whose failure the runner attached before the throw;
3. attaches to each module whose tests are to run, and whose module run is still not entered, a failure saying that the module's tests did not run;
4. calls `Consolidation.end`;
5. writes the ended consolidation through the same code as after a module's failure.

A throw from `Consolidation.end` escapes the runner. `Consolidation.end` throws only where a run's event stream has not ended, which the wait rules out, and a second call would throw for the same reason.

`TestCommandFailure.ModulesFailed` names only modules. This feature makes the failure that the runner returns after its tests have run also say whether a failure is attached to the root, and makes its message name the root where one is. The runner knows whether a failure is attached to the root, because the runner attaches every failure that belongs to no module.

### The gate

The runner creates one gate for each run of the test command, and gives it to each `ModuleRun` it builds. The gate holds only whether it is closed. Each `ModuleRun` keeps the one record of its module run in `ModuleRun.State`: not entered, running, or ended with what its body threw. The gate changes that record under the gate's lock.

What a caller or stub may rely on:

- Each module run may be entered once, from any thread.
- `ModuleRun.enter` asks the gate to start the module run. Under the gate's lock, in one step, the gate refuses where it is closed, and otherwise moves the module run from not entered to running. A module run that the gate refuses stays not entered, does not run its body and returns at once.
- The runner closes the gate, under the gate's lock, as soon as `TestCommandBuild.run` returns or throws, and in any case before the runner attaches a failure to the root. A module run entered after the runner has attached a failure to the root is therefore always refused.
- A module run that the gate started moves to ended, with what its body threw, under the gate's lock, whether the body returns or throws. That move wakes the runner's wait.

`TestCommandRun.failureOf` still reads `ModuleRun.State`, so `failureOf` still throws where a module run is running when `TestCommandBuild.run` returns.

### `Consolidation.root`

`Consolidation.root` (`dotty/consolidation/src/main/scala/org/scalatest/consolidation/Consolidation.scala`) is **Read the root** (`../ARCHITECTURE.md` § APIs § The Mill plugin and the consolidation library). `Consolidation.root` gives the root and each module the outcome that `../ARCHITECTURE.md` § Modules § Consolidation library, **Consolidation**, states.

This feature moves the rule that a root or module with a failure attached is aborted out of `JsonOutput` and `HumanReadableOutput` into `Consolidation.root`. `JsonOutput` writes the `outcome` of the root and of a module from the outcome that the node carries. `HumanReadableOutput` writes `*** CONSOLIDATED TESTS ABORTED ***` and `*** MODULE ABORTED ***` from that outcome. Both writers still write each failure's message from the node's failures. `HumanReadableOutput` still shows the root's line where any output or failure is attached to the root.

This feature makes these public:

- `Consolidation.root`;
- `ConsolidatedRoot`, with its outcome and its modules;
- `ConsolidatedModule`, with its name and its outcome;
- `NodeOutcome` (`dotty/consolidation/src/main/scala/org/scalatest/consolidation/RunAssembly.scala`) and its cases.

Only the library can construct a `ConsolidatedRoot` or a `ConsolidatedModule`. Every other member of `ConsolidatedRoot`, `ConsolidatedModule` and `NodeOutcome` stays `private[consolidation]`: the times, the attachments, the runs, the build tool, the module selectors and `NodeOutcome.isAbortedOrNotRun`. `Attachments`, `TimeRange`, `ConsolidatedRun` and `AssembledRun` therefore stay private, so the plugin does not fix the shape of the run assembly.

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

Each bullet makes occur one of the failures that the Rule "A failure that belongs to no module is attached to the root" lists.

- Mill's evaluation throwing: the stub `run` throws the exception that the step names, after entering the module runs of the modules whose tests the steps say have started.
- The test command reading the evaluation's results: the function that the stub `run` returns throws when the runner calls it.
- The test command attaching a module's failure: the stub `run` returns while a module run that it entered on another thread is still running its body.

### Holding a module's tests open, and entering a module run after the failure

- **A body still running at the failure**: the stub `run` notes the runner's thread, enters the module's run on a new thread, and throws once the body has started its sample test. The module's stub body waits for its release before it ends the sample test, the suite and the run. The spec's test releases the body once `Consolidation.state` is failed and the runner's thread is `WAITING` or `TIMED_WAITING`. A runner with no wait therefore reaches `Consolidation.end` while the run is open, and the spec's test fails. In this set-up only the root's failure makes the state failed.
- **The root's end time**: the runner, the stub body and the spec's test share a stub `now` that moves forward on each read, such as `TickingClock`'s. The released body stamps the event that ends its sample test from that `now`. `Consolidation.end` reads the root's end time from the same `now`, so the root's end time is later than the end of the sample test only where the runner calls `Consolidation.end` after its wait.
- **A module run entered after the failure**: the stub `run` starts a thread that, once `Consolidation.state` is failed, enters the module's run, as a task that Mill's executor starts after the evaluation has thrown would. The stub `run` then throws. Another module's body is still running at the failure and, once released, waits until the thread that entered the module's run after the failure has returned from `ModuleRun.enter`. The runner cannot end the consolidation before the other module's body ends, so a body that wrongly ran would have added its run to the consolidated output.

### Module failures without Mill

- **A task that a module's tests depend on fails, such as its compile**: the stub `run` never enters the module's run, as Mill skips a task downstream of a failed task. Where the stub returns, the function it returns gives the module's failure as `EvaluatedTasks` writes a failed task: the task's name and its error.
- **Discovery fails after the failure**: the module's body is held open as above, starts no test, and once released throws, as `JvmTestModuleRun`'s discovery throws inside the module's body.
