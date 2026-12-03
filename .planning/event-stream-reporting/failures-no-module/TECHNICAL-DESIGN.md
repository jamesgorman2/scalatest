# Failures that belong to no module: technical design

## Summary

`Consolidation.root` decides the outcome of the root, of each module and of each run as it builds them, and the writers write the outcome that each node carries. Where a root failure is Mill's evaluation throwing, Mill may still be running some modules' tests and may still start others. So `TestCommandRun` closes a gate so that no further module's tests start, and waits for each started module's tests to end before it ends the consolidation and writes the consolidated output.

## Components

`TestCommandRun` (`mill-plugin/plugin/src/org/scalatest/mill/TestCommandRun.scala`) already gives `TestCommandBuild.run` one `ModuleRun` for each module whose tests are to run. `MillTestCommandBuild` already runs each module's tests inside that module's `ModuleRun`. A `ModuleRun` already records what its body threw and rethrows it, so Mill records the module's task as failed.

This feature adds the gate (§ The gate), which decides whether each module run may start. None of `TestCommandRun`, a module run or the gate names a Mill or os-lib type. None of the three builds a Mill task, so `plugin.test` can load all three (`.docs/learnings/mill-build-tooling.md`, the learning that opens "A Mill module's `compileMvnDeps` reach neither").

### Owning units

Each rule and requirement of `SPECIFICATION.md`, with the unit whose logic decides it:

- "A root failure is attached to the root": `TestCommandRun`, by its catches in steps 1, 2 and 6.
- R-002: `TestCommandRun`, by its catches in steps 1, 2 and 6.
- R-003: `TestCommandRun`, step 6.
- "The root has the outcome aborted when a failure is attached to it, and no outcome otherwise": `Consolidation.root` (§ `Consolidation.root`).
- "A run has an outcome only when it aborted or stopped": `Consolidation.root`, through `ConsolidatedModule.of` (§ The outcome of a run).
- "The human-readable output shows the root as aborted when a failure is attached to it": `HumanReadableOutput` (§ `Consolidation.root`).
- "After a root failure, each test of a module whose tests started has an outcome": `TestCommandRun`, step 5.
- "A failure attached to a module after a root failure is kept": `TestCommandRun`, steps 5 and 6.
- "The root ends once the tests of every module whose tests started have ended": `TestCommandRun`, steps 5 and 7.
- "No module's tests start after a root failure": the gate.
- "After a root failure, each module has its own failure attached where the test command can read it": `TestCommandRun`, steps 1 and 6.
- "A root failure while the test command checks one module for its own failure does not stop the test command attaching the other modules' failures": `TestCommandRun`, by its catch around reading each module's failure in step 6.
- "After a root failure, a module has a failure saying that its tests did not run only when its tests never started and it has no failure of its own attached": `TestCommandRun`, step 6.
- "A module has the outcome aborted when a failure is attached to it, and no outcome otherwise": `Consolidation.root` (§ `Consolidation.root`).
- "Mill's report that the test command failed names the root only when a failure is attached to it": `TestCommandRun`, by the failure it returns after step 8.

`TestCommandRun`'s ports are:

- `TestCommandBuild`, through which it reaches Mill;
- `clearedModuleFolder`, through which it reaches the filesystem;
- `now`, the clock it gives `Consolidation.start`;
- the output targets and the `stdout` function that it writes the consolidated output to.

`Consolidation.root`, `HumanReadableOutput` and the gate have no port.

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

`TestCommandRun` catches a root failure in the catches that steps 1, 2 and 6 below state. A root failure stops only the work inside the catch that caught it. Over the span in which `TestCommandRun` catches root failures, nothing that `TestCommandRun` does outside those catches throws a non-fatal exception, apart from attaching a failure to the root. Each catch takes only an exception that `scala.util.control.NonFatal` matches; any other exception escapes `TestCommandRun`. On each root failure that a catch takes, `TestCommandRun` closes the gate, then attaches the failure to the root in the form in which `ThrownException.errorOf` (`mill-plugin/plugin/src/org/scalatest/mill/ThrownException.scala`) gives the error of a task that threw.

The root failure that step 4 states, a module run still running when `run` returns, is not an exception: nothing throws. `MillTestCommandBuild.run` enters each module run inside a task of Mill's evaluation. Mill's evaluation returns only once every task it runs has ended. A module run still running when `run` returns therefore means that Mill's evaluation returned before one of its tasks ended. Step 4 attaches a failure to the root for each such module run directly, not in a catch, after step 3 has closed the gate.

`TestCommandRun`:

1. attaches each failed check to its module, each in its own catch;
2. calls `TestCommandBuild.run` once, on `TestCommandRun`'s own thread, where no root failure has occurred. Where one has, `TestCommandRun` does not call `run`: the gate would refuse every module run, so the evaluation would only evaluate the inputs of modules whose tests cannot start. A throw from `run` is a root failure, caught in a catch around the call;
3. closes the gate as soon as `run` returns or throws;
4. where `run` returned, treats each module run that is still running as a root failure, and attaches to the root a failure saying that the module's tests were still running when Mill's evaluation of the selected modules' tests returned;
5. waits, parked on its own thread, until every module run that the gate started has ended, so that the thread's state is `WAITING` or `TIMED_WAITING` while it waits. Where no root failure has occurred, every such run has already ended;
6. reads the failure of each module whose tests are to run, each read in its own catch. Once every module's failure is read, `TestCommandRun` attaches each module's failure, each attachment in its own catch, as in step 1. The failure attached to a module is:
   - for a module run that the gate started, the error that `ThrownException.errorOf` gives of what the body threw, where the body threw;
   - for a module run still not entered, where `run` returned, the failure that the function that `run` returned gives for the module, where it gives one;
   - for a module run still not entered for which `TestCommandRun` read no failure, a failure saying that the module's tests did not run, where a root failure occurred before step 6 began attaching. `TestCommandRun` reads no failure for a module where:
     - `run` threw or was not called;
     - reading the module's failure threw; or
     - the function that `run` returned gives no failure for the module;
7. calls `Consolidation.end`, once on every path;
8. writes the ended consolidation through the same code as after a module's failure.

Step 6 reads each module run once, after the wait, so no module run is still running when step 6 reads it. Every module's failure is read before any is attached. A root failure while reading one module's failure therefore occurs before step 6 begins attaching, whatever order the modules are read in. Each module run still not entered for which `TestCommandRun` read no failure then gets the failure saying that its module's tests did not run (`SPECIFICATION.md` § Scope).

A throw while `TestCommandRun` reads or attaches one module's failure is a root failure, not that module's failure. The throw comes from `TestCommandRun`, from Mill's results or from the consolidation library, not from a task, runner or process of the module, so `../SPECIFICATION.md` R-072b does not attribute it to the module. Today `Consolidation.addModuleFailure` throws only once the consolidation has ended. Once feature 9 of `../ROADMAP.md` (§ 9. Progress output on Mill's console) is built, the consolidation builds its node tree as data arrives, so that it can report the current state. Attaching a module's failure then changes that tree while the consolidation is open, and can throw before the consolidated output is written. Step 6 attaches at most one failure to each module, and decides every module's failure before it begins attaching. Where a module's attachment throws, that module holds only what was attached to it before the throw. A root failure thrown while step 6 attaches one module's failure therefore gives no other module a failure saying that the other module's tests did not run.

`MillTestCommandBuild.resultsOf` reads the return value of `mill.api.Evaluator.execute` (`SPECIFICATION.md` R-003). Where `execute` throws, `run` throws, and `TestCommandRun` receives no module's compile failure or other upstream failure. A module whose tests started is not affected: its `ModuleRun` records what its body threw as the body ends.

A throw from `Consolidation.end` escapes `TestCommandRun`, and the test command writes no consolidated output. The wait rules out an event stream that has not ended, and `TestCommandRun` calls `Consolidation.end` only once, so neither cause for which **End** fails (`../ARCHITECTURE.md` § APIs § The Mill plugin and the consolidation library, **End**) arises. Where `Consolidation.end` throws, `TestCommandRun` does not call it a second time. Either cause of the first throw, an ended consolidation or a run's event stream that has not ended, would still hold at the second call. A throw while `TestCommandRun` attaches a failure to the root also escapes `TestCommandRun`.

Where every output file is written and the ended consolidation has failed, `TestCommandRun` returns `TestCommandFailure.NodesFailed`, which holds the failed modules and `rootFailed`. `rootFailed` is true where a failure is attached to the root. The message of `NodesFailed` names the root where `rootFailed` is true. `TestCommandRun` knows whether a failure is attached to the root, because `TestCommandRun` attaches every failure that is attached to the root.

### The gate

The gate starts each module run until `TestCommandRun` closes it, and refuses every module run after it closes. `TestCommandRun` creates one gate for each run of the test command, and gives it to each `ModuleRun` it builds. The gate holds only whether it is closed. Each `ModuleRun` keeps the only record of its module run in `ModuleRun.State`: not entered, running, or ended with what its body threw. The gate changes that record under the gate's lock.

What a caller or stub may rely on:

- Each module run may be entered once, from any thread.
- `ModuleRun.enter` asks the gate to start the module run. Under the gate's lock, in one step, the gate refuses where it is closed, and otherwise moves the module run from not entered to running. A module run that the gate refuses stays not entered, does not run its body and returns at once.
- `TestCommandRun` closes the gate, under the gate's lock, as soon as `TestCommandBuild.run` returns or throws, and in any case before `TestCommandRun` attaches a failure to the root. A module run entered after `TestCommandRun` has attached a failure to the root is therefore always refused.
- A module run that the gate started moves to ended, with what its body threw, under the gate's lock, whether the body returns or throws. That move wakes the wait of `TestCommandRun`.

### `Consolidation.root`

`Consolidation.root` (`dotty/consolidation/src/main/scala/org/scalatest/consolidation/Consolidation.scala`) implements **Read the root** (`../ARCHITECTURE.md` § APIs § The Mill plugin and the consolidation library). `Consolidation.root` gives the root, each module and each run the outcome that `../ARCHITECTURE.md` § Modules § Consolidation library, **Consolidation**, states.

This feature moves the rule that a root or module with a failure attached is aborted out of `JsonOutput` and `HumanReadableOutput` into `Consolidation.root`. `JsonOutput` writes the `outcome` of the root and of a module from the outcome that the node carries. `HumanReadableOutput` writes `*** CONSOLIDATED TESTS ABORTED ***` and `*** MODULE ABORTED ***` from that outcome. Both writers still write each failure's message from the node's failures. `HumanReadableOutput` still shows the root's line where any output or failure is attached to the root.

This feature makes public `Consolidation.root`, the members of `ConsolidatedRoot` and `ConsolidatedModule` that **Read the root** gives, and `NodeOutcome` (`dotty/consolidation/src/main/scala/org/scalatest/consolidation/RunAssembly.scala`) with its cases.

Only the library can construct a `ConsolidatedRoot` or a `ConsolidatedModule`. Every other member of `ConsolidatedRoot`, `ConsolidatedModule` and `NodeOutcome` stays `private[consolidation]`: the times, the attachments, the runs, the build tool, the module selectors and `NodeOutcome.isAbortedOrNotRun`. `Attachments`, `TimeRange`, `ConsolidatedRun` and `AssembledRun` therefore stay private, so the plugin cannot depend on how the library assembles runs.

### The outcome of a run

This feature adds `Stopped` to `NodeOutcome`. `ConsolidatedRun` carries the run's outcome as an optional `NodeOutcome`. As `Consolidation.root` builds the run node, `ConsolidatedModule.of` decides that outcome from core's `RunOutcome` (`dotty/core/src/main/scala/org/scalatest/events/RunOutcome.scala`), which `AssembledEventStream.outcome` carries. This feature does not apply `../SPECIFICATION.md` R-102. Until feature 8 of `../ROADMAP.md` (§ 8. JVM runs that do not complete) is built, each run that R-102 would abort keeps the outcome it has today: the outcome that its `runEnded` event records, or none where its event stream has no `runEnded` event.

`JsonOutput` and `HumanReadableOutput` write a run's outcome from that `NodeOutcome`. `HumanReadableOutput.showsItsLine` reads that `NodeOutcome` in place of `AssembledEventStream.endedAbnormally` to decide whether the run has an outcome. `AssembledEventStream.endedAbnormally` then has no reader, and is deleted. The library's rules for ending a run's module abnormally, for failing the test command and for aborting the tests that never opened in a run still read `RunOutcome`, and do not change.

## Testing

AC-002, AC-003, AC-015, AC-023, AC-024 and AC-025 test rules that `Consolidation.root` owns, and AC-004 tests a rule that `HumanReadableOutput` owns. Each of these tests builds a `Consolidation` from its `Given` steps:

- a step that the root or a module has a failure attached is `Consolidation.addRootFailure` or `Consolidation.addModuleFailure`;
- a step that the root has no failure attached attaches nothing to the root;
- a step that a module has no failure attached is `Consolidation.startModule` then `Consolidation.endModule` for that module, and attaches nothing to it;
- a step that the run of `core.test` has stopped or completed is a run of `core.test`, added through `Consolidation.addRun`, whose `runEnded` event records the run as stopped or completed.

The `When` step that the test command ends is the test calling `Consolidation.end`. The test of AC-004 then runs `HumanReadableWriter` on the root that `Consolidation.root` builds. Each other test reads, from that root, the outcome of the root, module or run that its `Then` step names.

Every other test runs `TestCommandRun` against a stub `TestCommandBuild`, through the existing plugin test harness. That harness already selects modules, runs sample suites, runs the test command, reads its outputs, and gives a module whose dependencies fail to resolve (`RecordingTestCommandBuild.withModuleFailingItsCheck`) or whose compile fails (`RecordingTestCommandBuild.withModuleFailingUpstreamOfItsTests`). The steps "Priya is running the test command on" and "Priya runs the test command on" the named modules are the harness selecting those modules and running the test command. Each of these tests, other than those of AC-008, AC-009 and AC-022, reads the root, module, run or test that its `Then` step names from the JSON output, through `JsonOutputRoot`. In the tests of AC-008 and AC-009, Mill's report that the test command failed is the message of the `TestCommandFailure` that `TestCommandRun` returns. The test of AC-022 checks that the error escapes `TestCommandRun`, and that `TestCommandRun` writes nothing to its output targets or to `stdout`.

The existing tests of `JsonOutput` and `HumanReadableOutput` prove that each run's outcome is written unchanged.

A scenario of `MillPluginDocumentationSpec` (`dotty/consolidation/src/test/scala/org/scalatest/consolidation/MillPluginDocumentationSpec.scala`), beside "The JSON schema refuses a module's outcome without its failures", proves that `mill-plugin/consolidated.schema.json` refuses a test node in a module's `contents`.

### Making a root failure occur

Each bullet below names one root failure that § `TestCommandRun` states, and states how a test makes that root failure occur. Where no test can make it occur, the bullet states which test, if any, reaches the catch around the step that would throw it.

- Mill's evaluation throwing, as a `When` step or, in AC-017, as a `Given` step that it has thrown: the stub `run` throws the exception that the step names. Before it throws, the stub `run` enters the module run of each module whose tests the `Given` steps say have started, are running or have ended, and lets the body of each module whose tests have ended return. Before it throws, the stub `run` enters no module run of a module whose tests the `Given` steps say have not started.
- `TestCommandRun` reading the evaluation's results: the function that the stub `run` returns throws for one module when `TestCommandRun` calls it, as the `When` step of AC-020 states for `api.test`.
- A module run still running when `run` returns (step 4): the stub `run` returns while a module run that it entered on another thread is still running its body.
- `TestCommandRun` attaching a module's failure: no test can make this occur today (§ `TestCommandRun`). A test could make the attachment throw only by ending the consolidation first, and `TestCommandRun` could then not attach the resulting root failure to the root either. No test reaches the catch around attaching a module's failure, in step 1 or in step 6.

### Holding a module's tests open, and entering a module run after the failure

- **A body still running at the failure**, for the `Given` step that a test is running (AC-005, AC-016) or that a module's tests have started (AC-017): the stub `run` notes the thread of `TestCommandRun`, enters the module's run on a new thread, and throws once the body has started its sample test. The module's stub body waits for its release before it ends the sample test, the suite and the run. The test of AC-005, AC-016 or AC-017 releases the body once `Consolidation.state` is failed and the thread of `TestCommandRun` is `WAITING` or `TIMED_WAITING`. A `TestCommandRun` with no wait therefore reaches `Consolidation.end` while the run is open, and each of those tests fails. In this set-up only the root's failure makes the state failed.
- **The root's end time**: `TestCommandRun`, the stub body and the test of AC-016 share a stub `now` that moves forward on each read, such as `TickingClock`'s. The released body stamps the event that ends its sample test from that `now`. `Consolidation.end` reads the root's end time from the same `now`, so the root's end time is later than the end of the sample test only where `TestCommandRun` calls `Consolidation.end` after its wait.
- **A module run entered after the failure**, for the `Given` step of AC-014 that the tests of `api.test` have not started: the stub `run` starts a thread that, once `Consolidation.state` is failed, enters the module's run, imitating a task that Mill's executor starts after the evaluation has thrown. The stub `run` then throws. The body of `core.test` is still running at the failure and, once released, waits until the thread that entered the run of `api.test` after the failure has returned from `ModuleRun.enter`. `TestCommandRun` cannot end the consolidation before the body of `core.test` ends, so if the gate wrongly started `api.test`'s body, that body would have added its run to the consolidated output.
- **Discovery fails after the failure**, for the `When` step of AC-017: the module's body is held open as above, starts no test, and once released throws the exception that the step names, as `JvmTestModuleRun`'s discovery throws inside the module's body.
