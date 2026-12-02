# Failures that belong to no module: technical design

## Summary

Today a root failure escapes `TestCommandRun` (`mill-plugin/plugin/src/org/scalatest/mill/TestCommandRun.scala`), so the test command writes no consolidated output. Where the root failure is Mill's evaluation throwing, Mill may still be running some modules' tests and may still start others. The writers decide the outcome of the root and of each module from that node's failures, so a caller has nothing to read those outcomes from but an output.

## Components

`TestCommandRun` already gives `TestCommandBuild.run` one `ModuleRun` for each module whose tests are to run. `MillTestCommandBuild` already runs each module's tests inside that module's `ModuleRun`. A `ModuleRun` already records what its body threw and rethrows it, so Mill records the module's task as failed.

This feature adds the gate (§ The gate), which decides whether each module run may start. Neither `TestCommandRun`, a module run nor the gate names a Mill or os-lib type, and nothing that `plugin.test` loads builds a task, so `plugin.test` can load all three (`.docs/learnings/mill-build-tooling.md`, the learning that opens "A Mill module's `compileMvnDeps` reach neither").

### Owning units

Each rule of `SPECIFICATION.md` § Acceptance criteria, with the unit whose logic decides it:

- "A root failure is attached to the root": `TestCommandRun`, by its catch around each step.
- "The root has an outcome only when a failure is attached to it": `Consolidation.root`, which decides the outcome of the root, of each module and of each run as it builds them (`../ARCHITECTURE.md` § Modules § Consolidation library, **Consolidation**).
- "A run has an outcome only when it is aborted or stopped": `Consolidation.root`, through `ConsolidatedModule.of` (§ The outcome of a run).
- "The human-readable output shows the root as aborted when a failure is attached to it": `HumanReadableOutput`, which writes `*** CONSOLIDATED TESTS ABORTED ***` from the root's outcome.
- "After a root failure, each test of a module whose tests started has an outcome": `TestCommandRun`, step 5.
- "A failure attached to a module after a root failure is kept": `TestCommandRun`, steps 5 and 6.
- "The root ends once the tests of every module whose tests started have ended": `TestCommandRun`, steps 5 and 7.
- "No module's tests start after a root failure": the gate.
- "After a root failure, each module has its own failure attached where the test command can read it": `TestCommandRun`, step 6.
- "A root failure while the test command reads one module's failure does not stop it attaching the other modules' failures": `TestCommandRun`, by its catch around reading and attaching each module's failure in step 6.
- "After a root failure, a module whose tests never started has a failure saying that its tests did not run": `TestCommandRun`, step 6.
- "After a root failure, a module whose tests never started has the outcome aborted": `Consolidation.root`, which gives a module with a failure attached and no run the outcome aborted.
- "Mill's report that the test command failed names the root only when a failure is attached to it": `TestCommandRun`, by the failure it returns after step 8.

`TestCommandRun`'s ports are `TestCommandBuild`, through which it reaches Mill; `clearedModuleFolder`, through which it reaches the filesystem; `now`, the clock it gives `Consolidation.start`; and the output targets and the `stdout` function that it writes the consolidated output to. `Consolidation.root` has no port. `HumanReadableOutput` has no port. The gate has no port.

This feature leaves each existing seam unchanged:

- Mill's evaluation: `MillTestCommandBuild.run`, behind `TestCommandBuild`;
- Mill's report of the test command's result: `TestCommand.run` (`mill-plugin/plugin/src/org/scalatest/mill/TestCommand.scala`), which turns the message of the `TestCommandFailure` that `TestCommandRun` returns into a `Result.Failure`;
- the `-f` files: `ConsolidatedOutputTarget`;
- stdout: the `stdout` function that `TestCommand.run` gives `TestCommandRun`.

### `TestCommandRun`

`TestCommandRun` catches each root failure over the span that `../ARCHITECTURE.md` § APIs § The Mill plugin and the consolidation library, **Attach output or a failure to the root**, states. Root failures include an exception thrown:

- by Mill's evaluation of the selected modules' tests;
- as `TestCommandRun` reads that evaluation's results;
- as `TestCommandRun` attaches a module's failure.

`TestCommandRun` catches each step below on its own, and a root failure stops only the step that threw. On each root failure, `TestCommandRun` closes the gate, then attaches the failure to the root as `ThrownException.errorOf` (`mill-plugin/plugin/src/org/scalatest/mill/ThrownException.scala`) gives the error of a task that threw.

`TestCommandRun`:

1. attaches each failed check to its module, each on its own;
2. calls `TestCommandBuild.run` once, on `TestCommandRun`'s own thread, where no root failure has occurred. Where one has, `TestCommandRun` does not call `run`: the gate would refuse every module run, so the evaluation would only evaluate the inputs of modules whose tests cannot start. A throw from `run` is a root failure;
3. closes the gate as soon as `run` returns or throws;
4. where `run` returned, takes each module run that is still running as a root failure naming the module, as `TestCommandRun.failureOf` does today;
5. waits, parked on its own thread, until every module run that the gate started has ended, so that the thread's state is `WAITING` or `TIMED_WAITING` while it waits. Where no root failure has occurred, every such run has already ended;
6. reads and attaches, on its own, the failure of each module whose tests are to run:
   - for a module run that the gate started, the error that `ThrownException.errorOf` gives of what the body threw, where the body threw;
   - for a module run still not entered, where `run` returned, the failure that the function `run` returned gives for the module, where it gives one;
   - for a module run still not entered, a failure saying that the module's tests did not run, where `run` threw or was not called, where reading the module's failure threw, or where a root failure has occurred and the function that `run` returned gives no failure for the module;
7. calls `Consolidation.end`, once on every path;
8. writes the ended consolidation through the same code as after a module's failure.

Step 6 reads each module run once, after the wait, so no module run is running when `failureOf` reads it, and step 6 attaches each module's failure once.

A throw while `TestCommandRun` reads or attaches one module's failure is a root failure, not that module's failure. The throw comes from `TestCommandRun`, from Mill's results or from the consolidation library, not from a task, runner or process of the module, so `../SPECIFICATION.md` R-072b does not attribute it to the module. Today `Consolidation.addModuleFailure` throws only once the consolidation has ended. Once feature 9 of `../ROADMAP.md` (§ 9. Progress output on Mill's console) is built, the consolidation builds its node tree as data arrives, so that it can report the current state. Attaching a module's failure then changes that tree while the consolidation is open, and can throw before the consolidated output is written. Where attaching a module's failure throws, `TestCommandRun` attaches no failure saying that the module's tests did not run, as that second attachment to the module could also throw. The module keeps what was attached to it before the throw.

Mill's evaluation gives its task results only as the return value of `mill.api.Evaluator.execute` (`com.lihaoyi::mill-core-api:1.3.1`), which `MillTestCommandBuild.resultsOf` reads. Where `execute` throws, `run` throws, and `TestCommandRun` receives no module's compile failure or other upstream failure. A module whose tests started is not affected: its `ModuleRun` records what its body threw as the body ends.

A throw from `Consolidation.end` escapes `TestCommandRun`, and the test command writes no consolidated output. The wait rules out an event stream that has not ended, and `TestCommandRun` calls `Consolidation.end` only once, so neither cause for which **End** fails (`../ARCHITECTURE.md` § APIs § The Mill plugin and the consolidation library, **End**) arises. Where `Consolidation.end` throws, `TestCommandRun` does not call it a second time, as the cause of the first throw, an ended consolidation or a run's event stream that has not ended, would still be true at the second call. A throw while `TestCommandRun` attaches a failure to the root also escapes `TestCommandRun`.

`TestCommandFailure.ModulesFailed` names only modules. This feature makes the failure that `TestCommandRun` returns after the selected modules' tests have run also say whether a failure is attached to the root, and makes its message name the root where one is. `TestCommandRun` knows whether a failure is attached to the root, because `TestCommandRun` attaches every root failure.

### The gate

The gate starts each module run until `TestCommandRun` closes it, and refuses every module run after it closes. `TestCommandRun` creates one gate for each run of the test command, and gives it to each `ModuleRun` it builds. The gate holds only whether it is closed. Each `ModuleRun` keeps the one record of its module run in `ModuleRun.State`: not entered, running, or ended with what its body threw. The gate changes that record under the gate's lock.

What a caller or stub may rely on:

- Each module run may be entered once, from any thread.
- `ModuleRun.enter` asks the gate to start the module run. Under the gate's lock, in one step, the gate refuses where it is closed, and otherwise moves the module run from not entered to running. A module run that the gate refuses stays not entered, does not run its body and returns at once.
- `TestCommandRun` closes the gate, under the gate's lock, as soon as `TestCommandBuild.run` returns or throws, and in any case before `TestCommandRun` attaches a failure to the root. A module run entered after `TestCommandRun` has attached a failure to the root is therefore always refused.
- A module run that the gate started moves to ended, with what its body threw, under the gate's lock, whether the body returns or throws. That move wakes the wait of `TestCommandRun`.

### `Consolidation.root`

`Consolidation.root` (`dotty/consolidation/src/main/scala/org/scalatest/consolidation/Consolidation.scala`) is **Read the root** (`../ARCHITECTURE.md` § APIs § The Mill plugin and the consolidation library). `Consolidation.root` gives the root, each module and each run the outcome that `../ARCHITECTURE.md` § Modules § Consolidation library, **Consolidation**, states.

This feature moves the rule that a root or module with a failure attached is aborted out of `JsonOutput` and `HumanReadableOutput` into `Consolidation.root`. `JsonOutput` writes the `outcome` of the root and of a module from the outcome that the node carries. `HumanReadableOutput` writes `*** CONSOLIDATED TESTS ABORTED ***` and `*** MODULE ABORTED ***` from that outcome. Both writers still write each failure's message from the node's failures. `HumanReadableOutput` still shows the root's line where any output or failure is attached to the root.

This feature makes public `Consolidation.root`, the members of `ConsolidatedRoot` and `ConsolidatedModule` that **Read the root** gives, and `NodeOutcome` (`dotty/consolidation/src/main/scala/org/scalatest/consolidation/RunAssembly.scala`) with its cases.

Only the library can construct a `ConsolidatedRoot` or a `ConsolidatedModule`. Every other member of `ConsolidatedRoot`, `ConsolidatedModule` and `NodeOutcome` stays `private[consolidation]`: the times, the attachments, the runs, the build tool, the module selectors and `NodeOutcome.isAbortedOrNotRun`. `Attachments`, `TimeRange`, `ConsolidatedRun` and `AssembledRun` therefore stay private, so the plugin cannot depend on how the library assembles runs, and the library can change how it assembles runs without changing the plugin.

### The outcome of a run

Today the writers decide a run's outcome from core's `RunOutcome` (`dotty/core/src/main/scala/org/scalatest/events/RunOutcome.scala`), which `AssembledEventStream.outcome` carries.

This feature adds `Stopped` to `NodeOutcome`. `ConsolidatedRun` carries the run's outcome as an optional `NodeOutcome`, which `ConsolidatedModule.of` decides as `Consolidation.root` builds the run node. This feature does not apply `../SPECIFICATION.md` R-102. Until feature 8 of `../ROADMAP.md` (§ 8. JVM runs that do not complete) is built, each run that R-102 would abort keeps the outcome it has today: the outcome that its `runEnded` event records, or none where its event stream has no `runEnded` event.

`JsonOutput` and `HumanReadableOutput` write a run's outcome from that `NodeOutcome`. `HumanReadableOutput.showsItsLine` reads that `NodeOutcome` in place of `AssembledEventStream.endedAbnormally` to decide whether the run has an outcome. `AssembledEventStream.endedAbnormally` then has no reader, and goes. Every other match on `NodeOutcome` gains the `Stopped` case. The library's rules for ending a run's module abnormally, for failing the test command and for aborting the tests that never opened in a run still read `RunOutcome`, and do not change.

## Testing

AC-002, AC-003, AC-015, AC-018 and AC-019 test rules that `Consolidation.root` owns, so each of these tests reads the root that `Consolidation.root` builds. Each test sets up its `Given` and `When` steps as the result that the test command leaves in a `Consolidation`, ends the consolidation, and reads the outcome of the root, module or run that the `Then` step names:

- AC-002: a failure attached to the root;
- AC-003: a failure attached to `core.test`, and none attached to the root;
- AC-015: a failure attached to `api.test`, which has no run;
- AC-018: a run of `core.test` whose `runEnded` event records the run as stopped;
- AC-019: a run of `core.test` whose `runEnded` event records the run as completed.

A run's outcome is `private[consolidation]` (§ `Consolidation.root`), so the tests of AC-018 and AC-019 sit in the package `org.scalatest.consolidation`.

AC-004 tests a rule that `HumanReadableOutput` owns, so the test of AC-004 runs `HumanReadableWriter` on the root of a consolidation that has a failure attached to the root. The test gives `HumanReadableWriter` a `write` function that appends to a string buffer, not one that writes to a file.

None of these six tests runs `TestCommandRun`. AC-001 proves that `TestCommandRun` attaches a root failure to the root. The tests of the Rule "After a root failure, a module whose tests never started has a failure saying that its tests did not run" prove that `TestCommandRun` attaches the failure that AC-015 sets up.

Every other test runs `TestCommandRun` against a stub `TestCommandBuild`, through the existing plugin test harness. That harness already selects modules, runs sample suites, runs the test command, reads its outputs, and gives a module whose dependencies fail to resolve (`RecordingTestCommandBuild.withModuleFailingItsCheck`) or whose compile fails (`RecordingTestCommandBuild.withModuleFailingUpstreamOfItsTests`). The step "Priya is running the tests of" the named modules is the harness selecting those modules and running the test command. Each of these tests, other than those of AC-008 and AC-009, reads the root, module, run or test that its `Then` step names from the JSON output, through `JsonOutputRoot`. In the tests of AC-008 and AC-009, Mill's report that the test command failed is the message of the `TestCommandFailure` that `TestCommandRun` returns.

The existing tests of `JsonOutput` and `HumanReadableOutput` prove that each run's outcome is written unchanged.

### Making a root failure occur

Each bullet below names one root failure that § `TestCommandRun` lists, and states how a test makes that root failure occur. Where no test can make it occur, the bullet states which test reaches the catch around the step that would throw it.

- Mill's evaluation throwing, as a `When` step or, in AC-017, as a `Given` step that it has thrown: the stub `run` throws the exception that the step names. Before it throws, the stub `run` enters the module run of each module whose tests the `Given` steps say have started, are running or have ended, and lets the body of each module whose tests have ended return. Before it throws, the stub `run` enters no module run of a module whose tests the `Given` steps say have not started.
- `TestCommandRun` reading the evaluation's results: the function that the stub `run` returns throws for one module when `TestCommandRun` calls it, as the `When` step of AC-020 states for `api.test`, or the stub `run` returns while a module run that it entered on another thread is still running its body.
- `TestCommandRun` attaching a module's failure: no test can make this occur today (§ `TestCommandRun`). A test could make the attachment throw only by ending the consolidation first, and `TestCommandRun` could then not attach the resulting root failure to the root either. `TestCommandRun` catches a throw from attaching a module's failure in the same per-module catch as a throw from reading that failure, so the test of AC-020 reaches that catch.

### Holding a module's tests open, and entering a module run after the failure

- **A body still running at the failure**, for the `Given` step that a test is running (AC-005, AC-016) or that a module's tests have started (AC-017): the stub `run` notes the thread of `TestCommandRun`, enters the module's run on a new thread, and throws once the body has started its sample test. The module's stub body waits for its release before it ends the sample test, the suite and the run. The test of AC-005, AC-016 or AC-017 releases the body once `Consolidation.state` is failed and the thread of `TestCommandRun` is `WAITING` or `TIMED_WAITING`. A `TestCommandRun` with no wait therefore reaches `Consolidation.end` while the run is open, and each of those tests fails. In this set-up only the root's failure makes the state failed.
- **The root's end time**: `TestCommandRun`, the stub body and the test of AC-016 share a stub `now` that moves forward on each read, such as `TickingClock`'s. The released body stamps the event that ends its sample test from that `now`. `Consolidation.end` reads the root's end time from the same `now`, so the root's end time is later than the end of the sample test only where `TestCommandRun` calls `Consolidation.end` after its wait.
- **A module run entered after the failure**, for the `Given` step of AC-014 that the tests of `api.test` have not started: the stub `run` starts a thread that, once `Consolidation.state` is failed, enters the module's run, as a task that Mill's executor starts after the evaluation has thrown would. The stub `run` then throws. Another module's body is still running at the failure and, once released, waits until the thread that entered the module's run after the failure has returned from `ModuleRun.enter`. `TestCommandRun` cannot end the consolidation before the other module's body ends, so a body that wrongly ran would have added its run to the consolidated output.
- **Discovery fails after the failure**, for the `When` step of AC-017: the module's body is held open as above, starts no test, and once released throws the exception that the step names, as `JvmTestModuleRun`'s discovery throws inside the module's body.
