# Root output: technical design

## Summary

The test command must take each line that a task of its two nested evaluations writes before Mill's prompt prints it, name the task that wrote it, and capture it against a node, while every other prompt call still reaches Mill so the progress summary keeps working. The single point every such line crosses is `logPrefixedLine` on the prompt of the logger passed to `Evaluator.execute` (`research/nested-task-output-capture.md` § 1, § 2). That prompt is `private[mill]`, so the code that intercepts it must live in a package inside `mill`, and it must stay a thin seam so that every rule can be tested without Mill.

## Components

Every unit except `CapturingLogger` is in `org.scalatest.mill` and names no Mill or os-lib type, so the plugin's in-process tests can load it (`.docs/learnings/mill-build-tooling.md`, learning of 2026-11-27).

- **`TaskNodes`** — built once for each nested evaluation, from each selected module's goal task (its check task, or the task that runs its tests), a function giving a task's inputs, and a function giving a task's label. It answers, for a task label, the node that the task's output is captured against: a module's name or the root.
  - It walks each goal task's inputs transitively, as `EvaluatedTasks` walks them for failures. A task reached from exactly one module's goal task maps to that module. A task reached from two or more maps to the root. A label it does not hold maps to the root.
  - Generic over the task handle, as `EvaluatedTasks` is. `MillTestCommandBuild` supplies `Task.inputs` and `toString`. `toString` is the label because Mill's `setPromptLine` message is `terminal.toString`, for named and anonymous tasks alike (`research/nested-task-output-capture.md` § 3).
  - Owns the Rule "A task's output is captured against the one selected test module whose tests depend on the task".
- **`NestedTaskLines`** — one for each nested evaluation, since Mill numbers prompt keys from 1 in each `execute`. It receives the two prompt calls as plain values and hands each kept line to `TaskOutputCapture`.
  - `promptLine(key, label)`: records the label for the key, replacing any earlier label for that key.
  - `line(key, bytes, toStdout)`: names the writing task, withholds Mill's failure line, builds the captured line, and passes it on with its node and its raw key, bytes and stream.
  - Owns the Rule "Mill's own lines reporting that a task of the nested evaluation failed are neither shown on Mill's console nor captured" and the Rule "A captured line is the text that the task wrote". § Critical code paths gives the steps.
- **`TaskOutputCapture`** — one for each test command. It decides where each line goes, by the consolidation's phase.
  - Before the consolidation starts, it holds each line in memory.
  - On `started(consolidation)`, it adds the held lines in arrival order, then adds each later line as it arrives: `addModuleOutput` for a module, `addRootOutput` for the root.
  - On `ending(end)`, it runs the consolidation's `end` under its own lock and switches to the console, so no line is added while or after the consolidation ends. A line arriving after that goes to the console port.
  - On `stoppedBeforeStart()`, it writes the held lines to the console port in arrival order and switches to the console.
  - Every call takes one lock: lines arrive from many task threads at once.
  - Owns the Rule "Output that the check writes before the consolidation starts is captured once the consolidation starts" and the Rule "Captured output is withheld from Mill's console".
  - **Port**: the console, which takes a raw key, bytes and stream. The Mill side forwards them to `ctx.log`'s prompt `logPrefixedLine`, so Mill prints the line under the original task's prefix and colours (`research/nested-task-output-capture.md` § 4).
- **`TestCommandRun`** (changed) — takes the `TaskOutputCapture` and drives its phase. It calls `started` immediately after `Consolidation.start`, ends the consolidation through `ending`, and calls `stoppedBeforeStart` whenever `execute` returns or throws without having started the consolidation.
- **`MillTestCommandBuild.resultsOf`** (changed) — for each `execute`, builds the `TaskNodes` and `NestedTaskLines` for its goal tasks, and passes a `CapturingLogger` over `ctx.log` as the `logger` argument.
  - Not `withBaseLogger(wrapper)`: that would also route the planning logger and the lock-wait message through the wrapper (`research/nested-task-output-capture.md` § 7), and both are Mill's own output, which the specification leaves on the console.
- **`mill.scalatest.CapturingLogger`** — a `Logger` over `ctx.log`. It is the seam to Mill's prompt in both directions.
  - Its `logKey`, `streams`, `unprefixedStreams` and every `Logger` member delegate to `ctx.log`.
  - Its `prompt` delegates every member to `ctx.log.prompt` except two. `setPromptLine` passes the key and message to `NestedTaskLines`, then to Mill. `logPrefixedLine` copies the bytes, passes the key, copy and stream to `NestedTaskLines`, and does not forward to Mill.
  - It must delegate `colored`, `debugEnabled`, `warnColor` and `errorColor`. Reporting `colored = false` adds `-color:never` to a Scala 3 compile's options (`research/nested-task-output-capture.md` § 5). Delegating `debugEnabled` is what applies Mill's log level, which `PrefixLogger.debug` checks before it calls `logPrefixedLine`, so the Rule "A line is captured only where Mill's console would have shown it" holds with no logic of the plugin's.
  - It also supplies the console port of `TaskOutputCapture`.
  - It is in a package inside `mill` because `Logger.prompt`, `Logger.Upstream.unprefixedStreams` and `Logger.Prompt` are `private[mill]`. It is public in bytecode because no qualified `private` can reach both `mill.scalatest` and `org.scalatest.mill`. It is not public API: `mill-plugin/README.md` does not document it. An abstract member added to `Logger.Prompt` in a later Mill breaks it at link time.

### Seams

- **Mill's prompt**, through `CapturingLogger`: the inbound calls `setPromptLine` and `logPrefixedLine`, and the outbound console port.
- **The nested evaluation's logger**, in `MillTestCommandBuild.resultsOf`: whether every nested task's logger sits over the `CapturingLogger`.
- **The test command's own output** while the consolidation is open: what it writes through `ctx.log`, and what reaches its `System.out` and `System.err`, which are Mill's raw `exclusiveSystemStreams` (`research/nested-task-output-capture.md` § 7). `CapturingLogger` sees none of it, because a direct call such as `ctx.log.info` reaches Mill's prompt without passing through the wrapper. The task decides the mechanism, under two constraints:
  - Mill's test queue writes through the `workerLog` that `MillTestCommandBuild` gives each `MillWorkerLauncher`, which is `ctx.log` today. That output belongs to the module whose tests the queue runs, so it is captured against that module, not the root.
  - The logger given as `workerLog` must still have no line on Mill's prompt, or Mill's test queue shows test class names on the console (`.docs/learnings/mill-build-tooling.md`, learning of 2026-11-26).

## Critical code paths

### A line, in `NestedTaskLines.line`

1. Name the writing task: the label of the longest recorded key that equals the line's key, or prefixes it followed by `-`. A `Task.fork.async` logger writes under `<task key>-<label>` (`research/nested-task-output-capture.md` § 3). Only keys whose label `TaskNodes` holds count, since a fork's own prompt line can record a label that is not a task. Match on whole `-`-separated parts: `1-1` is not a prefix of `1-12`.
2. Decode the bytes with Mill's JVM's default charset, as discovery's capture does, and remove every ANSI escape sequence. Mill's own prefix and colours are not in the bytes; the colours the task wrote, such as Zinc's diagnostics, are.
3. Drop the line, from the console and from capture, where its text, without its line terminator, is exactly `[error] ` + the label recorded for the line's own key + ` task failed`. Comparing after step 2 makes the match independent of `errorColor`. The cost: a task that writes that exact text itself loses the line (`research/mill-task-failure-lines.md` § 4).
4. Otherwise build `CapturedLine.Stdout` where the stream is stdout and `CapturedLine.Stderr` otherwise, keeping the line terminator. Look up the node in `TaskNodes`; a line whose task cannot be named goes to the root.
5. Hand `TaskOutputCapture` the captured line, the node, and the raw key, the copied bytes and the stream, which the console port needs where the line reaches the console.

### Consolidation end

Mill's executor can start a nested task after the second evaluation has returned (`TestCommandRun.SelectedModulesRun.runTests`), and `addModuleOutput` and `addRootOutput` throw once the consolidation has ended. `TaskOutputCapture` therefore checks its phase and adds a line under the same lock that `ending` holds while the consolidation's `end` runs. A line that loses the race goes to the console, never to an ended consolidation, so no task thread throws.

## Testing

- `TaskNodes`, `NestedTaskLines` and `TaskOutputCapture` name no Mill type, so in-process tests reach every rule they own. They take plain task handles, labels, keys and bytes, the real `Consolidation`, and a console port that records what it is given. `TestCommandRun`'s calls to `TaskOutputCapture` are reachable in process through `RecordingTestCommandBuild`.
- A test of what a line is captured against reads it from the `Consolidation` object, not from an output (`CLAUDE.md` § Where a test is bound).
- `CapturingLogger`, the `resultsOf` wiring and the test command's own output are reachable only through Mill, under the plugin's testkit harness. Those tests also show what this design takes from reading Mill's source without running it: that `setPromptLine` precedes a task's lines, the exact text of Mill's failure line, and that a class in `mill.scalatest` loads from the published plugin jar (`research/nested-task-output-capture.md` § 8).
