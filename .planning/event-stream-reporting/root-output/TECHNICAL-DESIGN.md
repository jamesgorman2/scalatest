# Root output: technical design

## Summary

The test command must intercept each line that a task of its two nested evaluations writes, before Mill's prompt prints the line. It names the task that wrote the line and captures the line against a node. Every other prompt call still reaches Mill, so the progress summary keeps working. The single point every such line crosses is `logPrefixedLine` on the prompt of the logger passed to `Evaluator.execute` (`research/nested-task-output-capture.md` § 1, § 2). That prompt is `private[mill]`, so the code that intercepts it must live in a package inside `mill`. That code must stay a thin seam so that every rule can be tested without Mill. The test command's own writes to `System.out` and `System.err` never cross that prompt, so the test command captures them separately.

Decisions behind this design are in [TECHNICAL-DESIGN-DECISIONS.md](TECHNICAL-DESIGN-DECISIONS.md).

## Components

`TaskNodes`, `TaskLineText`, `NestedTaskLines`, `TaskOutputCapture` and `TestCommandRun` are in `org.scalatest.mill` and name no Mill or os-lib type, so the plugin's in-process tests can load them (`.docs/learnings/mill-build-tooling.md`, learning of 2026-11-27).

- **`TaskNodes`** — one for each test command. It answers, for a task label, the node that the task's output is captured against: a module's name or the root.
  - `MillTestCommandBuild` builds it from each selected JVM test module's goal tasks, a function giving a task's inputs, and a function giving a task's label. A module's goal tasks are its check task and the task that gives its tests their inputs. A module whose check fails keeps its goal tasks, as it is still selected.
  - The check evaluation and the run evaluation use one `TaskNodes`, built once for the test command, so a task in both evaluations maps to the same node. The run evaluation uses a copy of that `TaskNodes` that also holds each module's run task as that module's own task.
  - `TaskNodes` walks each goal task's inputs transitively, as `EvaluatedTasks` walks them for failures. A task reached from exactly one module's goal tasks maps to that module. A task reached from two or more modules' goal tasks maps to the root. A label that `TaskNodes` does not hold maps to the root.
  - `TaskNodes` is generic over the task handle, as `EvaluatedTasks` is. `MillTestCommandBuild` supplies `Task.inputs` and `toString`. `toString` is the label because Mill's `setPromptLine` message is `terminal.toString`, for named and anonymous tasks alike (`research/nested-task-output-capture.md` § 3).
  - `TaskNodes` owns the Rule "A task's output is captured against the one selected test module whose tests depend on the task".
  - The test command stops before the consolidation starts when the selection holds a Scala.js or Native module. No line of such a selection is captured, so `TaskNodes` holds only JVM modules' tasks.
- **`TaskLineText`** — turns one decoded line as written, with its stream, into the captured line. It removes every ANSI escape sequence and keeps the line terminator. Every line reaching it was decoded with Mill's JVM's default charset, as discovery's capture decodes. A line written to stdout becomes `CapturedLine.Stdout`; any other line becomes `CapturedLine.Stderr`. Mill's own prefix and colours are not in the bytes; the colours the task wrote, such as Zinc's diagnostics, are. `TaskLineText` owns the Rule "A captured line is the text that the task wrote".
- **`NestedTaskLines`** — one for each nested evaluation, since Mill numbers prompt keys from 1 in each `execute`. It receives the two prompt calls as plain values.
  - From a prompt line, it receives a key and a label, and records the label for the key, replacing any earlier label for that key.
  - From a written line, it receives a key, the line's bytes and its stream. It names the writing task, withholds Mill's failure line, and hands each other line to `TaskOutputCapture`. § Critical code paths gives the steps.
  - `NestedTaskLines` owns the Rule "Mill's own lines reporting that a task of a nested evaluation failed are neither shown on Mill's console nor captured".
- **`TaskOutputCapture`** — one for each test command. It decides where each line goes, by the consolidation's phase. A line reaches it either from a nested task, with its node, or from the test command's own streams, whose node is the root.
  - Before the consolidation starts, it holds each nested task's line in memory and sends each of the test command's own lines to the console port at once.
  - When told that the consolidation has started, and given the consolidation, `TaskOutputCapture` adds the held lines in arrival order, then adds each later line as it arrives: `addModuleOutput` for a module, `addRootOutput` for the root.
  - When given the action that ends the consolidation, it switches to the console and then runs the action under its own lock, so no line is added while the consolidation ends or after it has ended. Every line after the switch goes to the console port.
  - When told that the test command stopped before the consolidation started, it writes the held lines to the console port in arrival order and switches to the console.
  - Every call takes one lock, because lines arrive from many task threads at once.
  - `TaskOutputCapture` owns the Rule "Output that the check writes before the consolidation starts is captured once the consolidation starts" and the Rule "Captured output is withheld from Mill's console".
  - **Port**: the console. It takes the line's origin (a nested task's key, or the test command's own streams), the line as written, and the line's stream.
- **`TestCommandRun`** (changed) — takes the `TaskOutputCapture` and drives its phase. It reports the start immediately after `Consolidation.start`, ends the consolidation through `TaskOutputCapture`, and reports the early stop whenever `execute` returns or throws without having started the consolidation.
- **`MillTestCommandBuild`** (changed) — builds, once for each selected JVM test module, the task that gives the module's tests their inputs, and uses that one task both in `TaskNodes` and in the module's run task. Each call to `JvmTestModuleInputs.task` builds a new anonymous task with a new label, so a second one would be missing from `TaskNodes`.
  - `check` builds the `TaskNodes` from the modules it is given and keeps it for `run`.
  - `resultsOf` builds a `NestedTaskLines` for each `execute` and passes a `CapturingLogger` over `ctx.log` as `execute`'s `logger` argument.
  - The module run task gives its `MillWorkerLauncher`, as `workerLog`, a `TickerDroppingLogger` over the run task's own log. Mill's test runner's lines then reach `CapturingLogger` under the run task's key, and `TaskNodes` maps them to the module.
- **`TestCommand`** (changed) — creates the `TaskOutputCapture` with its console port, and runs the test command's body with `SystemStreams.current` set to a pair of streams that split the test command's own writes into lines and pass each line to `TaskOutputCapture`. The lines are split and decoded with the existing `StreamLines`, under Mill's JVM's default charset. The console port sends such a line to the streams that `SystemStreams.current` held before.
- **`mill.scalatest.CapturingLogger`** — a `Logger` over `ctx.log`. It is the seam to Mill's prompt in both directions.
  - Its `logKey`, `streams`, `unprefixedStreams` and every `Logger` member delegate to `ctx.log`.
  - Its `prompt` delegates every member to `ctx.log.prompt` except two. `setPromptLine` passes the key and message to `NestedTaskLines`, then to Mill. `logPrefixedLine` copies the bytes, passes the key, copy and stream to `NestedTaskLines`, and does not forward to Mill.
  - It delegates `colored`, `debugEnabled`, `warnColor` and `errorColor`. Reporting `colored = false` would add `-color:never` to a Scala 3 compile's options (`research/nested-task-output-capture.md` § 5). Delegating `debugEnabled` applies Mill's log level, which `PrefixLogger.debug` checks before it calls `logPrefixedLine`.
  - `CapturingLogger` owns the Rule "A line is captured only where Mill's console would have shown it". The rule holds through that delegation, with no logic of the plugin's. Every nested line, the worker log's included, passes through a `PrefixLogger` over `CapturingLogger`.
  - It supplies the console port for a nested task's line, by passing the key, bytes and stream to `ctx.log.prompt.logPrefixedLine`. Mill then prints the line under the original task's prefix and colours (`research/nested-task-output-capture.md` § 4).
- **`mill.scalatest.TickerDroppingLogger`** — a `Logger` over a task's log. It drops `ticker` and delegates every other member. Its prompt drops `setPromptDetail` and delegates every other member. Mill's test queue names each test class it starts through the ticker of its `TaskCtx`'s logger (`.docs/learnings/mill-build-tooling.md`, learning of 2026-11-26). The run task has a line on Mill's prompt, so the ticker would put test class names on the console.

`CapturingLogger` and `TickerDroppingLogger` are in a package inside `mill` because `Logger.prompt`, `Logger.Upstream.unprefixedStreams` and `Logger.Prompt` are `private[mill]`. Each is public in bytecode, because no qualified `private` can reach both `mill.scalatest` and `org.scalatest.mill`. Neither is public API: `mill-plugin/README.md` documents neither. Only the test command loads them, as `.planning/event-stream-reporting/ARCHITECTURE.md` § Modules § Mill plugin requires of `private[mill]` API.

The consolidated output, and progress output, are never captured. The test command writes both through `ctx.log.streams`, which neither the nested evaluations' logger nor the test command's own streams pass through.

### Seams

- **Mill's prompt**, through `CapturingLogger`: the inbound calls `setPromptLine` and `logPrefixedLine`, and the outbound console port for a nested task's line.
- **The nested evaluation's logger**, in `MillTestCommandBuild.resultsOf`: whether every nested task's logger sits over the `CapturingLogger`.
- **The worker log**, in the module run task: whether Mill's test runner writes through the `TickerDroppingLogger` over the run task's log, and whether test class names stay off the console. `.planning/event-stream-reporting/ARCHITECTURE.md` § Modules § Mill plugin, Process capture, states what the worker's `TaskCtx` delegates.
- **The test command's own streams**, in `TestCommand`: the `SystemStreams.current` value that its body runs under, and the outbound console port for the test command's own line.

These seams rest on Mill behaviour read from source and not run: that `setPromptLine` precedes a task's lines, the exact text of Mill's failure line, and that a class in `mill.scalatest` loads from the published plugin jar (`research/nested-task-output-capture.md` § 8).

## Critical code paths

### A line, in `NestedTaskLines`

1. Name the writing task. Among the recorded keys that equal the line's key, or that start the line's key and are followed there by `-`, take the longest. The writing task is that key's task. A `Task.fork.async` logger writes under `<task key>-<label>` (`research/nested-task-output-capture.md` § 3). Only keys whose label `TaskNodes` holds count, since a fork's own prompt line can record a label that is not a task. Matching on whole `-`-separated parts means that `1-1` is not the start of `1-12`.
2. Decode the bytes with Mill's JVM's default charset. Drop the line, from the console and from capture, where its text after `TaskLineText`, without its line terminator, is exactly `[error] ` + the label recorded for the line's own key + ` task failed`. Comparing after the escape sequences are removed makes the match independent of `errorColor`.
3. Otherwise look up the node in `TaskNodes`. A line whose task cannot be named goes to the root.
4. Hand `TaskOutputCapture` the captured line, the node, and the key, the copied bytes and the stream, which the console port needs where the line reaches the console.

### Consolidation end

Mill's executor can start a nested task after the run evaluation has returned (`TestCommandRun.SelectedModulesRun.runTests`), and `addModuleOutput` and `addRootOutput` throw once the consolidation has ended. `TaskOutputCapture` therefore checks its phase and adds a line under the same lock that it holds while the consolidation's `end` runs. A line that loses the race goes to the console, never to an ended consolidation, so no task thread throws.

Locks are taken in one order: `TaskOutputCapture`'s lock, then the consolidation's lock, then Mill's prompt or the test command's original streams. No call made under the consolidation's lock or Mill's prompt reaches `TaskOutputCapture`. The console port writes to the original streams, never to the test command's capturing streams. A line that the ending thread itself writes while `end` runs re-enters `TaskOutputCapture`'s lock, finds the phase already switched, and goes to the console.

## Testing

`TestCommandRun`'s calls to `TaskOutputCapture` are reachable in process through `RecordingTestCommandBuild`.
