# Failures that belong to no module: technical design

## Summary

This feature gives `TestCommandRun` (`mill-plugin/plugin/src/org/scalatest/mill/TestCommandRun.scala`) the catch of a root failure, the per-module reading and attaching of each module's failure, the wait for the modules whose tests started, and the refusal to start any module's tests after a root failure. In the consolidation library, this feature makes `Consolidation.root` public, makes the root, each module and each run that `Consolidation.root` builds carry its outcome, and leaves the writers only to write that outcome.

## Components

`TestCommandRun` already gives `TestCommandBuild.run` one `ModuleRun` for each module whose tests are to run. `MillTestCommandBuild` already runs each module's tests inside that module's `ModuleRun`. A `ModuleRun` already records what its body threw and rethrows it, so Mill records the module's task as failed. This feature adds the gate, which starts each module run until the runner closes the gate and refuses every module run after. This feature also adds the catch, the per-module handling of module failures, the wait, the failure saying that a module's tests did not run, and the root in the report of a failed test command. In the consolidation library, this feature adds the outcome of the root, of each module and of each run to `Consolidation.root`, and makes `Consolidation.root` public.

Neither `TestCommandRun`, a module run nor the gate names a Mill or os-lib type, and nothing that `plugin.test` loads builds a task, so `plugin.test` can load all three (`.docs/learnings/mill-build-tooling.md`, the learning that opens "A Mill module's `compileMvnDeps` reach neither").

### Owning units

Each rule of `SPECIFICATION.md` § Acceptance criteria, with the unit whose logic decides it:

- "A root failure is attached to the root": `TestCommandRun`, by its catch.
- "The root has an outcome only when a failure is attached to it", and `../SPECIFICATION.md` R-098d, R-098e and R-098f: `Consolidation.root`, which decides the outcome of the root, of each module and of each run as it builds them. The failures attached to the root are those that `TestCommandRun`'s catch catches.
- "The human-readable output shows the root as aborted when a failure is attached to the root": `HumanReadableOutput`, which writes `*** CONSOLIDATED TESTS ABORTED ***` from the root's outcome.
- "A module whose tests started records every test's result after a root failure": `TestCommandRun`, by its wait.
- "A module whose tests started holds every failure attached to it, including one attached after a root failure": `TestCommandRun`, by its wait and by attaching, after the wait, what each started module run's body threw.
- "The root ends once the tests of every module whose tests started have ended": `TestCommandRun`, by calling `Consolidation.end` only after its wait.
- "No module's tests start after a root failure": the gate.
- "After a root failure, each module holds its own failure where the test command can read it": `TestCommandRun`, by reading and attaching each module's failure on its own.
- "After a root failure, a selected test module holds a failure saying that its tests did not run only when its tests never started and its own failure cannot be read": `TestCommandRun`, which attaches that failure to each module whose module run is still not entered and whose failure it could not read.
- "After a root failure, a module whose tests never started has the outcome aborted": `TestCommandRun`, which attaches the failure saying that the module's tests did not run. `Consolidation.root` gives the module the outcome aborted because that failure is attached to it.
- "Mill's report that the test command failed names the root only when a failure is attached to it": `TestCommandRun`, by the failure it returns, which says whether a failure is attached to the root.

`TestCommandRun`'s ports are `TestCommandBuild`, through which it reaches Mill; `clearedModuleFolder`, through which it reaches the filesystem; `now`, the clock it gives `Consolidation.start`; and the output targets and the `stdout` function that it writes the consolidated output to. `Consolidation.root` has no port. The gate has no port. This feature changes no seam.

### `TestCommandRun`

The runner's catch spans every step from when `Consolidation.start` returns until the runner calls `Consolidation.end`, which is the last step before the write. Root output is attached over the same span (`../ARCHITECTURE.md` § APIs § The Mill plugin and the consolidation library, **Attach output or a failure to the root**). Each non-fatal throw in that span is a root failure. The runner catches each step below on its own, and a root failure stops only the step that threw. On each root failure, the runner closes the gate, then attaches the failure to the root as `ThrownException.errorOf` (`mill-plugin/plugin/src/org/scalatest/mill/ThrownException.scala`) gives the error of a task that threw.

The runner:

1. attaches each failed check to its module, each on its own;
2. calls `TestCommandBuild.run` once, on the runner's own thread, where no root failure has occurred. Where one has, the runner does not call `run`: the gate would refuse every module run, so the evaluation would only evaluate the inputs of modules whose tests cannot start. A throw from `run` is a root failure;
3. closes the gate as soon as `run` returns or throws;
4. where `run` returned, takes each module run that is still running as a root failure naming the module, as `TestCommandRun.failureOf` does today;
5. waits, parked on its own thread, until every module run that the gate started has ended, so that the thread's state is `WAITING` or `TIMED_WAITING` while it waits. Where no root failure has occurred, every such run has already ended;
6. reads and attaches, on its own, the failure of each module whose tests are to run:
   - for a module run that the gate started, the error that `ThrownException.errorOf` gives of what the body threw, where the body threw;
   - for a module run still not entered, where `run` returned, the failure that the function `run` returned gives for the module, where it gives one;
   - for a module run still not entered, where `run` threw or was not called, or where reading the module's failure threw, a failure saying that the module's tests did not run;
7. calls `Consolidation.end`, once on every path;
8. writes the ended consolidation through the same code as after a module's failure.

Step 6 reads each module run once, after the wait, so no module run is running when `failureOf` reads it, and the runner attaches no module's failure twice.

A throw while the runner reads or attaches one module's failure is a root failure, not that module's failure. The throw comes from the runner, from Mill's results or from the consolidation library, not from a task, runner or process of the module, so `../SPECIFICATION.md` R-072b does not attribute it to the module. Attaching to the module may also be the step that threw, so a second attachment to the module could throw again. The module keeps what was attached to it before the throw.

Mill's evaluation gives its task results only as the return value of `mill.api.Evaluator.execute` (`com.lihaoyi::mill-core-api:1.3.1`), which `MillTestCommandBuild.resultsOf` reads. Where `execute` throws, `run` throws, and the runner receives no module's compile failure or other upstream failure. A module whose tests started is not affected: its `ModuleRun` records what its body threw as the body ends.

`Consolidation.end` closes the consolidation to every attachment, so the catch ends where the runner calls `end`. A throw from `Consolidation.end` escapes the runner, and the test command writes no consolidated output. `Consolidation.end` throws only where a run's event stream has not ended, which the wait rules out, or where the consolidation has already ended, which the runner's one call rules out. A `Consolidation.end` that throws leaves the consolidation open, but a second call would throw for the same reason, so the runner could not end the consolidation to write the failure. A throw while the runner attaches a failure to the root also escapes the runner.

`TestCommandFailure.ModulesFailed` names only modules. This feature makes the failure that the runner returns after its tests have run also say whether a failure is attached to the root, and makes its message name the root where one is. The runner knows whether a failure is attached to the root, because the runner attaches every root failure.

### The gate

The runner creates one gate for each run of the test command, and gives it to each `ModuleRun` it builds. The gate holds only whether it is closed. Each `ModuleRun` keeps the one record of its module run in `ModuleRun.State`: not entered, running, or ended with what its body threw. The gate changes that record under the gate's lock.

What a caller or stub may rely on:

- Each module run may be entered once, from any thread.
- `ModuleRun.enter` asks the gate to start the module run. Under the gate's lock, in one step, the gate refuses where it is closed, and otherwise moves the module run from not entered to running. A module run that the gate refuses stays not entered, does not run its body and returns at once.
- The runner closes the gate, under the gate's lock, as soon as `TestCommandBuild.run` returns or throws, and in any case before the runner attaches a failure to the root. A module run entered after the runner has attached a failure to the root is therefore always refused.
- A module run that the gate started moves to ended, with what its body threw, under the gate's lock, whether the body returns or throws. That move wakes the runner's wait.

### `Consolidation.root`

`Consolidation.root` (`dotty/consolidation/src/main/scala/org/scalatest/consolidation/Consolidation.scala`) is **Read the root** (`../ARCHITECTURE.md` § APIs § The Mill plugin and the consolidation library). `Consolidation.root` gives the root, each module and each run the outcome that `../ARCHITECTURE.md` § Modules § Consolidation library, **Consolidation**, states.

This feature moves the rule that a root or module with a failure attached is aborted out of `JsonOutput` and `HumanReadableOutput` into `Consolidation.root`. `JsonOutput` writes the `outcome` of the root and of a module from the outcome that the node carries. `HumanReadableOutput` writes `*** CONSOLIDATED TESTS ABORTED ***` and `*** MODULE ABORTED ***` from that outcome. Both writers still write each failure's message from the node's failures. `HumanReadableOutput` still shows the root's line where any output or failure is attached to the root.

This feature makes these public:

- `Consolidation.root`;
- `ConsolidatedRoot`, with its outcome and its modules;
- `ConsolidatedModule`, with its name and its outcome;
- `NodeOutcome` (`dotty/consolidation/src/main/scala/org/scalatest/consolidation/RunAssembly.scala`) and its cases.

Only the library can construct a `ConsolidatedRoot` or a `ConsolidatedModule`. Every other member of `ConsolidatedRoot`, `ConsolidatedModule` and `NodeOutcome` stays `private[consolidation]`: the times, the attachments, the runs, the build tool, the module selectors and `NodeOutcome.isAbortedOrNotRun`. `Attachments`, `TimeRange`, `ConsolidatedRun` and `AssembledRun` therefore stay private, so the plugin does not fix the shape of the run assembly.

### The outcome of a run

Today a run node carries core's `RunOutcome` (`dotty/core/src/main/scala/org/scalatest/events/RunOutcome.scala`) in `AssembledEventStream.outcome`, and the writers decide the run's outcome from it: `JsonOutput.runNode` drops `Completed` with `RunOutcome.isAbnormal`, `HumanReadableOutput.runEndLines` matches `RunOutcome.Aborted` and `RunOutcome.Stopped`, and `HumanReadableOutput.showsItsLine` counts `AssembledEventStream.endedAbnormally` among its reasons to show a run's line.

This feature adds `Stopped` to `NodeOutcome`. `ConsolidatedRun` carries the run's outcome as an optional `NodeOutcome`, which `ConsolidatedModule.of` decides as `Consolidation.root` builds the run node, from the `RunOutcome` that the run's `runEnded` event records:

- `Aborted` gives `Aborted`;
- `Stopped` gives `Stopped`;
- `Completed` gives none;
- an event stream with no `runEnded` event gives none, as today. `../ROADMAP.md` § 8. JVM runs that do not complete aborts such a run.

`JsonOutput.runNode` writes the run's `outcome` from that outcome, and `JsonOutput.outcomeText` writes `Stopped` as `stopped`. `HumanReadableOutput.runEndLines` writes the run's aborted or stopped line from that outcome, and `HumanReadableOutput.showsItsLine` reads whether the run has an outcome. `AssembledEventStream.endedAbnormally` then has no reader, and goes. Every other match on `NodeOutcome` gains the `Stopped` case, which only a run carries. `RunOutcome` stays the type of core's `runEnded` event.

These read `RunOutcome` for purposes other than the run node's outcome, and do not change:

- `RunAssembly.endsRunAbnormally`, through which `RunFeed.add` ends the run's module abnormally when the `runEnded` event records the run as aborted or stopped;
- `AssembledEventStream.endsItsModuleAbnormally`, through which `RunFeed.endEventStream` ends the run's module abnormally when the event stream ends without recording a completed run;
- `AssembledEventStream.failsTestCommand`, which reads whether the event stream holds a `runEnded` event;
- `TreeAssembler`, which aborts the tests that never opened in a run whose `runEnded` event records the run as aborted or stopped.

## Testing

The tests run `TestCommandRun` against a stub `TestCommandBuild`.

Step translations:

- A step saying that the build has a JVM test module makes that module a selected test module. Unless another step says that its dependencies fail to resolve, it is one whose tests are to run.
- A module's stub body adds a run that reports the suites and tests that the steps name, with the outcomes they name, built with `SampleSuite.addRun` and `SampleSuite.run`.
- Priya running the tests of some modules calls `TestCommandRun.execute` with those modules as module selectors. Where a step reads the JSON output, the arguments also hold an `-fJ` to an in-memory target from `RecordingOutputTargets`.
- A step that reads the human-readable output reads the lines that the runner writes to the `stdout` function it is given, which records each line in memory as `TestCommandUnderTest` does.
- A step that reads the outcome of the root or of a module reads `Consolidation.root`, not an output. The test keeps the `Consolidation` that the runner gives the stub `TestCommandBuild.run`, and reads its root once `TestCommandRun.execute` has returned. The step reads the outcome that the root, or the module that the step names, carries.
- Mill's report that the test command failed is the message of the `TestCommandFailure` that the runner returns.

The existing tests of `JsonOutput` and `HumanReadableOutput` prove that each run's outcome is written unchanged.

### Making a root failure occur

Each bullet makes occur one of the failures that the Rule "A root failure is attached to the root" lists.

- Mill's evaluation throwing: the stub `run` throws the exception that the step names, after entering the module runs of the modules whose tests the steps say have started.
- The test command reading the evaluation's results: the function that the stub `run` returns throws for one module when the runner calls it, or the stub `run` returns while a module run that it entered on another thread is still running its body.
- The test command attaching a module's failure: `Consolidation.addModuleFailure` throws only once the consolidation has ended, which only `Consolidation.end` brings about, and after which no failure can be attached to the root either. The runner catches the attachment in the same per-module step as the reading, so the test of a throw while reading reaches that catch.

### Holding a module's tests open, and entering a module run after the failure

- **A body still running at the failure**: the stub `run` notes the runner's thread, enters the module's run on a new thread, and throws once the body has started its sample test. The module's stub body waits for its release before it ends the sample test, the suite and the run. The spec's test releases the body once `Consolidation.state` is failed and the runner's thread is `WAITING` or `TIMED_WAITING`. A runner with no wait therefore reaches `Consolidation.end` while the run is open, and the spec's test fails. In this set-up only the root's failure makes the state failed.
- **The root's end time**: the runner, the stub body and the spec's test share a stub `now` that moves forward on each read, such as `TickingClock`'s. The released body stamps the event that ends its sample test from that `now`. `Consolidation.end` reads the root's end time from the same `now`, so the root's end time is later than the end of the sample test only where the runner calls `Consolidation.end` after its wait.
- **A module run entered after the failure**: the stub `run` starts a thread that, once `Consolidation.state` is failed, enters the module's run, as a task that Mill's executor starts after the evaluation has thrown would. The stub `run` then throws. Another module's body is still running at the failure and, once released, waits until the thread that entered the module's run after the failure has returned from `ModuleRun.enter`. The runner cannot end the consolidation before the other module's body ends, so a body that wrongly ran would have added its run to the consolidated output.

### Module failures without Mill

- **A module's dependencies fail to resolve**: the stub `check` gives the module a failure message, as `ModuleCheckTask` fails where Coursier cannot resolve the module's runtime dependencies. The runner gives such a module no module run.
- **A task that a module's tests depend on fails, such as its compile**: the stub `run` never enters the module's run, as Mill skips a task downstream of a failed task. Where the stub returns, the function it returns gives the module's failure as `EvaluatedTasks` writes a failed task: the task's name and its error.
- **Discovery fails after the failure**: the module's body is held open as above, starts no test, and once released throws, as `JvmTestModuleRun`'s discovery throws inside the module's body.
