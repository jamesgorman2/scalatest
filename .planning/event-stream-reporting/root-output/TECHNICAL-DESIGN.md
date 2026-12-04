# Root output: technical design

## Summary

The test command must capture each line that a task of its two nested evaluations writes. It captures the line against the writing task's node before Mill's prompt prints the line, without stopping Mill's progress summary. Every such line crosses `logPrefixedLine` on the `private[mill]` prompt of the logger passed to `Evaluator.execute`, so the code that intercepts it must live in a package inside `mill` (`research/nested-task-output-capture.md` § 1, § 2). A unit that names no Mill type owns every Rule except "A line is captured only where Mill's console would have shown it", which Mill's own log-level check decides. The test command's own writes to `System.out` and `System.err` never cross that prompt, so the test command captures them separately.

Decisions behind this design are in [TECHNICAL-DESIGN-DECISIONS.md](TECHNICAL-DESIGN-DECISIONS.md).

## Components

Every unit and value type below, except `MillTestCommandBuild`, `TestCommand` and the classes in `mill.scalatest`, names no Mill or os-lib type, so the plugin's in-process tests can load it (`.docs/learnings/mill-build-tooling.md`, learning of 2026-11-27). Every unit and value type that this feature adds outside `mill.scalatest` is in `org.scalatest.mill`.

These units pass a line in two forms, and describe it with three value types:

- A `WrittenLine` is the line as written: its bytes, with its line terminator where it has one, and its `LineStream`, stdout or stderr.
- A `CapturedLine` is the line as captured: its decoded text, tagged with its stream.
- A line's `LineOrigin` is either a nested task, named by its `PromptKey`, or the test command's own streams.
- A `PromptKey` is the key under which Mill's prompt shows a task's lines, such as `1-3`, held as its `-`-separated parts.
- An `OutputNode` is the node a line is captured against: a module or the root.

- **`TaskNodes`** — one for each test command. It answers, for a task label, the `OutputNode` that the task's output is captured against.
  - `MillTestCommandBuild` builds it from each selected JVM test module's goal tasks, a function giving a task's inputs, and a function giving a task's label. A module's goal tasks are its check task and the task that gives its tests their inputs. A module whose check fails keeps its goal tasks, as it is still selected.
  - The check evaluation and the run evaluation use one `TaskNodes`, built once for the test command, so a task in both evaluations maps to the same node. The run evaluation uses a copy of that `TaskNodes` that also holds each module's run task as that module's own task.
  - `TaskNodes` walks each goal task's inputs transitively, as `EvaluatedTasks` walks them for failures. A task reached from exactly one module's goal tasks maps to that module. A task reached from two or more modules' goal tasks maps to the root. A label that `TaskNodes` does not hold maps to the root.
  - `TaskNodes` is generic over the task handle, as `EvaluatedTasks` is. `MillTestCommandBuild` supplies `Task.inputs` and `toString`. `toString` is the label because Mill's `setPromptLine` message is `terminal.toString`, for named and anonymous tasks alike (`research/nested-task-output-capture.md` § 3).
  - `TaskNodes` owns the Rule "A task's output is captured against the one selected test module whose tests depend on the task".
  - The test command stops before the consolidation starts when the selection holds a Scala.js or Native module. No line of such a selection is captured, so `TaskNodes` holds only JVM modules' tasks.
- **`TaskLineText`** — turns a `WrittenLine`, from a nested task or from the test command's own streams, into its `CapturedLine`. It is the only unit that decodes a line. It decodes the bytes with Mill's JVM's default charset, as discovery's capture decodes, removes every ANSI escape sequence and keeps the line terminator. A line written to stdout becomes `CapturedLine.Stdout`; any other line becomes `CapturedLine.Stderr`. Mill's own prefix and colours are not in the bytes; the colours the task wrote, such as Zinc's diagnostics, are. `TaskLineText` owns the Rule "A captured line is the text that the task wrote".
- **`NestedTaskLines`** — one for each nested evaluation, since Mill numbers prompt keys from 1 in each `execute`. It receives the two prompt calls as plain values.
  - From a prompt line, it receives a `PromptKey` and a label, and records the label for the key, replacing any earlier label for that key.
  - From a written line, it receives a `PromptKey` and a `WrittenLine`. It names the writing task, withholds Mill's failure line, and hands each other line to `TaskOutputCapture`. § Critical code paths gives the steps.
  - `NestedTaskLines` owns the Rule "Mill's own lines reporting that a task of a nested evaluation failed are neither shown on Mill's console nor captured".
- **`TaskOutputCapture`** — one for each test command. It decides where each line goes, by the consolidation's phase. It receives each line as both its `CapturedLine` and its `WrittenLine`. It adds a captured line's `CapturedLine` to the consolidation. It sends a line that is not captured to the console port as its `WrittenLine`, so the line reaches Mill's console byte for byte as written.
  - `nestedTaskWrote` receives a nested task's line with its `PromptKey` and `OutputNode`. `testCommandWrote` receives a line of the test command's own streams, whose node is the root.
  - Before the consolidation starts, it holds each nested task's line in memory and sends each of the test command's own lines to the console port at once.
  - `consolidationStarted`, given the consolidation, adds the held lines in arrival order, then adds each later line as it arrives: `addModuleOutput` for a module, `addRootOutput` for the root.
  - `endConsolidation` is given `end`, the action that ends the consolidation. It switches to the console, then runs `end` under `TaskOutputCapture`'s lock, so no line is added while the consolidation ends or after it has ended. Every line after the switch goes to the console port.
  - `testCommandStoppedBeforeTheConsolidationStarted` writes the held lines to the console port in arrival order and switches to the console.
  - Every call takes one lock, because lines arrive from many task threads at once.
  - `TaskOutputCapture` owns the Rule "Output that the check writes before the consolidation starts is captured once the consolidation starts" and the Rule "Captured output is withheld from Mill's console".
  - **Port**: `TaskOutputConsole`, Mill's console. It takes a line's `LineOrigin` and `WrittenLine`. `MillTaskOutputConsole` implements it.
- **`TestCommandStream`** — an `OutputStream` for one `LineStream` of the test command's own streams.
  - It splits its bytes into lines with the existing `LineSplitter` and puts the `\n` back, so each line keeps its terminator. Its `end` passes on a last line that has no terminator.
  - It turns each line into a `WrittenLine` on its `LineStream`, and passes it, with its `CapturedLine` from `TaskLineText`, to `TaskOutputCapture.testCommandWrote`.
  - It splits under its own lock and calls `testCommandWrote` after releasing that lock. § Consolidation end gives why.
- **`TestCommandRun`** (changed) — takes the `TaskOutputCapture` and drives its phase. It calls `consolidationStarted` immediately after `Consolidation.start`, ends the consolidation through `endConsolidation`, and calls `testCommandStoppedBeforeTheConsolidationStarted` whenever `execute` returns or throws without having started the consolidation.
- **`MillTestCommandBuild`** (changed) — builds, once for each selected JVM test module, the task that gives the module's tests their inputs, and uses that one task both in `TaskNodes` and in the module's run task. Each call to `JvmTestModuleInputs.task` builds a new anonymous task with a new label, so a second one would be missing from `TaskNodes`.
  - `check` builds the `TaskNodes` from the modules it is given and keeps it for `run`.
  - `resultsOf` builds a `NestedTaskLines` for each `execute` and passes a `CapturingLogger` over `ctx.log` as `execute`'s `logger` argument.
  - The module run task gives its `MillWorkerLauncher`, as `workerLog`, a `TickerDroppingLogger` over the run task's own log. Mill's test runner's lines then reach `CapturingLogger` under the run task's key, and `TaskNodes` maps them to the module.
- **`TestCommand`** (changed) — creates the `TaskOutputCapture` with a `MillTaskOutputConsole`. It runs the test command's body with `SystemStreams.current` set to two `TestCommandStream`s, one for stdout and one for stderr, and ends both when the body ends.
- **`mill.scalatest.CapturingLogger`** — a `Logger` over `ctx.log`. It is the inbound seam from Mill's prompt.
  - Its `logKey`, `streams`, `unprefixedStreams` and every `Logger` member delegate to `ctx.log`.
  - Its `prompt` delegates every member to `ctx.log.prompt` except two. `setPromptLine` passes the key and message to `NestedTaskLines`, then to Mill. `logPrefixedLine` copies the bytes into a `WrittenLine` with the line's stream, passes the `PromptKey` and the `WrittenLine` to `NestedTaskLines`, and does not forward to Mill.
  - It delegates `colored`, `debugEnabled`, `warnColor` and `errorColor`. Reporting `colored = false` would add `-color:never` to a Scala 3 compile's options (`research/nested-task-output-capture.md` § 5). Delegating `debugEnabled` applies Mill's log level, which `PrefixLogger.debug` checks before it calls `logPrefixedLine`.
  - `CapturingLogger` owns the Rule "A line is captured only where Mill's console would have shown it". The rule holds through that delegation, with no logic of the plugin's. Every nested line, the worker log's included, passes through a `PrefixLogger` over `CapturingLogger`.
- **`mill.scalatest.MillTaskOutputConsole`** — the `TaskOutputConsole`, over `ctx.log` and the streams that `SystemStreams.current` held before the test command's body ran. `TestCommand` creates it once, so it serves every nested evaluation and the time after each has returned.
  - It writes a nested task's line by passing the line's `PromptKey`, bytes and stream to `ctx.log.prompt.logPrefixedLine`. Mill then prints the line under the original task's prefix and colours (`research/nested-task-output-capture.md` § 4).
  - It writes a line of the test command's own streams, byte for byte, to the original stream of the line's `LineStream`.
- **`mill.scalatest.TickerDroppingLogger`** — a `Logger` over a task's log. It drops `ticker` and delegates every other member. Its prompt drops `setPromptDetail` and delegates every other member. Mill's test queue names each test class it starts through the ticker of its `TaskCtx`'s logger (`.docs/learnings/mill-build-tooling.md`, learning of 2026-11-26). The run task has a line on Mill's prompt, so the ticker would put test class names on the console.

`CapturingLogger`, `MillTaskOutputConsole` and `TickerDroppingLogger` are in package `mill.scalatest` because `Logger.prompt`, `Logger.Upstream.unprefixedStreams` and `Logger.Prompt` are `private[mill]`. Each is public in bytecode, because no qualified `private` can reach both `mill.scalatest` and `org.scalatest.mill`. None is public API: `mill-plugin/README.md` documents none. Only the test command loads them, as `.planning/event-stream-reporting/ARCHITECTURE.md` § Modules § Mill plugin requires of `private[mill]` API.

The consolidated output, and progress output, are never captured. The test command writes both through `ctx.log.streams`, which neither the nested evaluations' logger nor the test command's own streams pass through.

The changes to `mill-plugin/JSON.md` and `mill-plugin/README.md` that `SPECIFICATION.md` § Scope lists are part of this feature.

### Seams

- **Mill's prompt**: the inbound calls `setPromptLine` and `logPrefixedLine` through `CapturingLogger`, and `MillTaskOutputConsole`'s outbound call for a nested task's line.
- **The nested evaluation's logger**, in `MillTestCommandBuild.resultsOf`: whether every nested task's logger sits over the `CapturingLogger`.
- **The worker log**, in the module run task: whether Mill's test runner writes through the `TickerDroppingLogger` over the run task's log, and whether test class names stay off the console. `.planning/event-stream-reporting/ARCHITECTURE.md` § Modules § Mill plugin, Process capture, states what the worker's `TaskCtx` delegates.
- **The test command's own streams**: the `SystemStreams.current` value that `TestCommand` runs its body under, and `MillTaskOutputConsole`'s writes of the test command's own lines to the original streams.

These seams rest on Mill behaviour read from source and not run: that `setPromptLine` precedes a task's lines, the exact text of Mill's failure line, and that a class in `mill.scalatest` loads from the published plugin jar (`research/nested-task-output-capture.md` § 8).

## Critical code paths

### A line, in `NestedTaskLines`

1. Name the writing task. Among the recorded `PromptKey`s whose parts are the first parts of the line's key, take the longest. The writing task is that key's task. A `Task.fork.async` logger writes under `<task key>-<label>` (`research/nested-task-output-capture.md` § 3). Only keys whose label `TaskNodes` holds count, since a fork's own prompt line can record a label that is not a task. Matching on whole parts means that `1-1` is not the start of `1-12`.
2. Turn the `WrittenLine` into its `CapturedLine` with `TaskLineText`. Drop the line, from the console and from capture, where the captured text, without its line terminator, is exactly `[error] ` + the label recorded for the line's own key + ` task failed`. Comparing after the escape sequences are removed makes the match independent of `errorColor`.
3. Otherwise look up the `OutputNode` in `TaskNodes`. A line whose task cannot be named goes to the root.
4. Call `TaskOutputCapture.nestedTaskWrote` with the line's own key, its node, its `CapturedLine` and its `WrittenLine`.

### Consolidation end

Mill's executor can start a nested task after the run evaluation has returned (`TestCommandRun.SelectedModulesRun.runTests`), and `addModuleOutput` and `addRootOutput` throw once the consolidation has ended. `TaskOutputCapture` therefore checks its phase and adds a line under the same lock that it holds while `endConsolidation` runs the consolidation's `end`. A line that loses the race goes to the console, never to an ended consolidation, so no task thread throws.

Locks are taken in one order: `TaskOutputCapture`'s lock, then the consolidation's lock, then Mill's prompt or the test command's original streams. No call made under the consolidation's lock or Mill's prompt reaches `TaskOutputCapture`. `MillTaskOutputConsole` writes to the original streams, never to a `TestCommandStream`.

The ending thread runs `end` under `TaskOutputCapture`'s lock. That thread's `System.out` and `System.err` are the `TestCommandStream`s, so it takes `TaskOutputCapture`'s lock, then a stream's lock. If a `TestCommandStream` called `testCommandWrote` while holding its own lock, another thread writing to that stream would take the two locks in the opposite order, and the two threads could deadlock. Each `TestCommandStream` instead splits under its own lock and calls `testCommandWrote` after releasing it. A line that the ending thread writes while `end` runs re-enters `TaskOutputCapture`'s lock, finds the phase already switched, and goes to the console. One thread's lines on a stream reach `TaskOutputCapture` in the order written. Lines that two threads complete on one stream can reach it in either order.

## Testing

`TaskNodes`, `TaskLineText`, `NestedTaskLines`, `TestCommandStream` and `TaskOutputCapture` are tested in process. `TaskOutputCapture` is tested through a recording `TaskOutputConsole`. The acceptance criteria whose steps name Mill's console are bound at their owning unit with that recording console.

`TestCommandRun`'s calls to `TaskOutputCapture` are reachable in process through `RecordingTestCommandBuild`.

`CapturingLogger` is tested in memory over a stub parent logger, with debug output on and off. `MillTaskOutputConsole` is tested in memory with a recording parent prompt, for passing a nested task's key, copied bytes and stream to `logPrefixedLine`. Both need Mill's classes, which `plugin.test` does not have (`.docs/learnings/mill-build-tooling.md`, learning of 2026-11-27).
