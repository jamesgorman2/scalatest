# Root output: technical design

## Summary

The test command must capture each line that a task of its two nested evaluations writes. It captures the line against the writing task's node before Mill's prompt prints the line, without stopping Mill's progress summary. Every such line crosses `logPrefixedLine` on the `private[mill]` prompt of the logger passed to `Evaluator.execute`, so the code that intercepts it must live in a package inside `mill` (`research/nested-task-output-capture.md` § 1, § 2). A unit that names no Mill type owns every Rule except "A line is captured only where Mill's console would have shown it", which Mill's own log-level check decides. The test command's own writes to `System.out` and `System.err` never cross that prompt, so the test command captures them separately.

Decisions behind this design are in [TECHNICAL-DESIGN-DECISIONS.md](TECHNICAL-DESIGN-DECISIONS.md).

## Components

Every unit and value type below, except `MillTestCommandBuild`, `TestCommand` and the classes in `mill.scalatest`, names no Mill or os-lib type, so `plugin.test` can load it (`mill-plugin/README.md` § Testing the plugin). Every unit and value type that this feature adds outside `mill.scalatest` is in `org.scalatest.mill`.

A write passes through these units both as one `TaskWrite` and as the `CapturedLine`s of its lines. The units use these value types:

- A `TaskWrite` is one write as it reached the test command: its bytes and its `LineStream`, stdout or stderr. The bytes hold one or more lines, each with its line terminator where it has one. One `logPrefixedLine` call can carry several lines, such as the lines of a compile error (`research/nested-task-output-capture.md` § 5). A `TaskWrite` from `TestCommandStream` holds one line.
- A `CapturedLine` is one line as captured: its decoded text, with the line terminator it was written with where it has one, tagged with its stream.
- A write's `WriteOrigin` is either a nested task, named by its `PromptKey`, or the test command's own streams.
- A `PromptKey` is the key under which Mill's prompt shows a task's lines, such as `1-3`, held as its `-`-separated parts.
- An `OutputNode` is the node a write's lines are captured against: a module or the root.

- **`TaskNodes`** — one for each test command. It answers, for a task label, the `OutputNode` that the task's output is captured against.
  - `MillTestCommandBuild` builds it from each selected JVM test module's goal tasks, a function giving a task's inputs, and a function giving a task's label. A module's goal tasks are its check task and the task that gives its tests their inputs. A module whose check fails keeps its goal tasks, as it is still selected.
  - The check evaluation and the run evaluation use one `TaskNodes`, built once for the test command, so a task in both evaluations maps to the same node. The run evaluation uses a copy of that `TaskNodes` that also holds each module's run task as that module's own task.
  - `TaskNodes` walks each goal task's inputs transitively, as `EvaluatedTasks` walks them for failures. A task reached from exactly one module's goal tasks maps to that module. A task reached from two or more modules' goal tasks maps to the root. A label that `TaskNodes` does not hold maps to the root.
  - `TaskNodes` is generic over the task handle, as `EvaluatedTasks` is. `MillTestCommandBuild` supplies `Task.inputs` and `toString`. `toString` is the label because Mill's `setPromptLine` message is `terminal.toString`, for named and anonymous tasks alike (`research/nested-task-output-capture.md` § 3).
  - `TaskNodes` owns the Rule "A task's output is captured against the one selected test module whose tests depend on the task".
  - The test command stops before the consolidation starts when the selection holds a Scala.js or Native module. No line of such a selection is captured, so `TaskNodes` holds only JVM modules' tasks.
- **`TaskLineText`** — turns a `TaskWrite`, from a nested task or from the test command's own streams, into its `CapturedLine`s, one for each line, in the order written. It is the only unit that splits a `TaskWrite` into lines or decodes a line.
  - It splits the bytes after each `\n`, before decoding, so a split never cuts a character. Each line keeps the terminator it was written with, `\n` or `\r\n`, as `mill-plugin/JSON.md` § Captured output requires. A last line with no `\n` becomes a `CapturedLine` with no terminator.
  - It decodes each line with Mill's JVM's default charset, as discovery's capture decodes, and removes every ANSI escape sequence.
  - A line written to stdout becomes `CapturedLine.Stdout`; any other line becomes `CapturedLine.Stderr`. Mill's own prefix and colours are not in the bytes; the colours the task wrote, such as Zinc's diagnostics, are. `TaskLineText` owns the Rule "A captured line is the text that the task wrote".
- **`NestedTaskLines`** — one for each nested evaluation, since Mill numbers prompt keys from 1 in each `execute`. It receives the two prompt calls as plain values.
  - From a prompt line, it receives a `PromptKey` and a label, and records the label for the key, replacing any earlier label for that key.
  - From a write, it receives a `PromptKey` and a `TaskWrite`. It names the writing task, withholds Mill's failure line, and hands each other write to `TaskOutputCapture`. § Critical code paths gives the steps.
  - `NestedTaskLines` owns the Rule "Mill's own lines reporting that a task of a nested evaluation failed are neither shown on Mill's console nor captured".
- **`TaskOutputCapture`** — one for each test command. It receives each write as both its `CapturedLine`s and its `TaskWrite`. `TaskOutputCapture` decides from the consolidation's phase whether a write is captured or sent to the console. It decides once for the whole write, never line by line. It adds a captured write's `CapturedLine`s to the consolidation in order without releasing its lock, so no other write's lines fall between them. It sends a write that is not captured to the console port as its `TaskWrite`, so the write reaches Mill's console byte for byte as written.
  - `nestedTaskWrote` receives a nested task's write with its `PromptKey` and `OutputNode`. `testCommandWrote` receives a write of the test command's own streams, whose node is the root.
  - Before the consolidation starts, it holds each nested task's write in memory, with all the write's `CapturedLine`s. It sends each of the test command's own writes to the console port immediately.
  - `consolidationStarted`, given the consolidation, adds the held writes' lines in arrival order, then adds each later write's lines as the write arrives: `addModuleOutput` for a module, `addRootOutput` for the root.
  - `endConsolidation` is given `end`, the action that ends the consolidation. It switches to the console, then runs `end` under `TaskOutputCapture`'s lock, so no line is added while the consolidation ends or after it has ended. Every write after the switch goes to the console port.
  - `testCommandStoppedBeforeTheConsolidationStarted` sends the held writes to the console port in arrival order and switches to the console.
  - Every call takes one lock, because writes arrive from many task threads at once.
  - `TaskOutputCapture` owns the Rule "Output that the check writes before the consolidation starts is captured once the consolidation starts" and the Rule "Captured output is withheld from Mill's console".
  - **Port**: `TaskOutputConsole`, Mill's console. It takes a write's `WriteOrigin` and `TaskWrite`. `MillTaskOutputConsole` implements it.
- **`TestCommandStream`** — an `OutputStream` for one `LineStream` of the test command's own streams.
  - An `OutputStream` write can end mid-line, so `TestCommandStream` splits its bytes into whole lines before any line becomes a `TaskWrite`. It splits with the existing `LineSplitter` and puts the `\n` back, so each line keeps its terminator. Its `end` passes on a last line that has no terminator.
  - It turns each line into one `TaskWrite` on its `LineStream`. It passes that `TaskWrite`, with the one `CapturedLine` that `TaskLineText` makes of it, to `TaskOutputCapture.testCommandWrote`. `LineSplitter` splits on `\n` only, so a line written with `\r\n` keeps its `\r`, as a line that `TaskLineText` splits keeps it.
  - § Consolidation end gives its locking.
- **`UnlockedPrintStream`** — the `PrintStream` that `SystemStreams` requires around each `TestCommandStream`. It encodes with the charset that `TaskLineText` decodes with. It passes each `print` or `println` to its `TestCommandStream` as one write, with `println`'s line separator, so no other thread's bytes fall between a line's text and its line ending. § Consolidation end gives its locking.
- **`TestCommandRun`** (changed) — takes the `TaskOutputCapture` and drives its phase. It calls `consolidationStarted` immediately after `Consolidation.start`, ends the consolidation through `endConsolidation`, and calls `testCommandStoppedBeforeTheConsolidationStarted` whenever `execute` returns or throws without having started the consolidation.
- **`MillTestCommandBuild`** (changed) — builds, once for each selected JVM test module, the task that gives the module's tests their inputs, and uses that one task both in `TaskNodes` and in the module's run task. Each call to `JvmTestModuleInputs.task` builds a new anonymous task with a new label, so a second one would be missing from `TaskNodes`.
  - `check` builds the `TaskNodes` from the modules it is given and keeps it for `run`.
  - `resultsOf` builds a `NestedTaskLines` for each `execute` and passes a `CapturingLogger` over `ctx.log` as `execute`'s `logger` argument.
  - The module run task gives its `MillWorkerLauncher`, as `workerLog`, a `TickerDroppingLogger` over the run task's own log. Mill's test runner's lines then reach `CapturingLogger` under the run task's key, and `TaskNodes` maps them to the module.
- **`TestCommand`** (changed) — creates the `TaskOutputCapture` with a `MillTaskOutputConsole`. It runs the test command's body with `SystemStreams.current` set to two `UnlockedPrintStream`s, one over a `TestCommandStream` for stdout and one over a `TestCommandStream` for stderr, and ends both `TestCommandStream`s when the body ends.
- **`mill.scalatest.CapturingLogger`** — a `Logger` over `ctx.log`. It is the inbound seam from Mill's prompt.
  - Its `logKey`, `streams`, `unprefixedStreams` and every `Logger` member delegate to `ctx.log`.
  - Its `prompt` delegates every member to `ctx.log.prompt` except two. `setPromptLine` passes the key and message to `NestedTaskLines`, then to Mill. `logPrefixedLine` copies the bytes into a `TaskWrite` with the write's stream, passes the `PromptKey` and the `TaskWrite` to `NestedTaskLines`, and does not forward to Mill.
  - It delegates `colored`, `debugEnabled`, `warnColor` and `errorColor`. Reporting `colored = false` would add `-color:never` to a Scala 3 compile's options (`research/nested-task-output-capture.md` § 5). Delegating `debugEnabled` applies Mill's log level, which `PrefixLogger.debug` checks before it calls `logPrefixedLine`.
  - `CapturingLogger` owns the Rule "A line is captured only where Mill's console would have shown it". The rule holds through that delegation, with no logic of the plugin's. Every nested line, the worker log's included, passes through a `PrefixLogger` over `CapturingLogger`.
- **`mill.scalatest.MillTaskOutputConsole`** — the `TaskOutputConsole`, over `ctx.log` and the streams that `SystemStreams.current` held before the test command's body ran. `TestCommand` creates it once, so it serves every nested evaluation and the time after each has returned.
  - It sends a nested task's write by passing the write's `PromptKey`, bytes and stream to `ctx.log.prompt.logPrefixedLine`. Mill then prints the write's lines under the original task's prefix and colours (`research/nested-task-output-capture.md` § 4).
  - It sends a write of the test command's own streams, byte for byte, to the original stream of the write's `LineStream`.
- **`mill.scalatest.TickerDroppingLogger`** — a `Logger` over a task's log. It drops `ticker` and delegates every other member. Its prompt drops `setPromptDetail` and delegates every other member. Mill's test queue names each test class it starts through the ticker of its `TaskCtx`'s logger (`.docs/learnings/mill-build-tooling.md`, learning of 2026-11-26). The run task has a line on Mill's prompt, so the ticker would put test class names on the console.

`CapturingLogger`, `MillTaskOutputConsole` and `TickerDroppingLogger` are in package `mill.scalatest` because `Logger.prompt`, `Logger.Upstream.unprefixedStreams` and `Logger.Prompt` are `private[mill]`. Each of the three classes is public in bytecode, because no qualified `private` can reach both `mill.scalatest` and `org.scalatest.mill`.

Every `org.scalatest.mill` type that a `mill.scalatest` class names, and every member of it that such a class calls, is public. `private[mill]` inside `org.scalatest.mill` names that package, so it does not reach `mill.scalatest`. The public `org.scalatest.mill` types are `TaskOutputConsole`, `WriteOrigin`, `TaskWrite`, `LineStream`, `PromptKey`, `NestedTaskLines` and `TaskLabel`.

No public class or type in `mill.scalatest` or `org.scalatest.mill` that this feature adds is public API: `mill-plugin/README.md` documents none of them. Only the test command loads these classes and types, as `.planning/event-stream-reporting/ARCHITECTURE.md` § Modules § Mill plugin requires of `private[mill]` API.

The consolidated output, and progress output, are never captured. The test command writes both through `ctx.log.streams`, which neither the nested evaluations' logger nor the test command's own streams pass through.

The changes to `mill-plugin/JSON.md` and `mill-plugin/README.md` that `SPECIFICATION.md` § Scope lists are part of this feature.

### Seams

- **Mill's prompt**: the inbound calls `setPromptLine` and `logPrefixedLine` through `CapturingLogger`, and `MillTaskOutputConsole`'s outbound call for a nested task's write.
- **The nested evaluation's logger**, in `MillTestCommandBuild.resultsOf`: whether every nested task's logger sits over the `CapturingLogger`.
- **The worker log**, in the module run task: whether Mill's test runner writes through the `TickerDroppingLogger` over the run task's log, and whether test class names stay off the console. `.planning/event-stream-reporting/ARCHITECTURE.md` § Modules § Mill plugin, Process capture, states what the worker's `TaskCtx` delegates.
- **The test command's own streams**: the `SystemStreams.current` value that `TestCommand` runs its body under, and `MillTaskOutputConsole`'s writes of the test command's own output to the original streams.

## Critical code paths

### A write, in `NestedTaskLines`

1. Name the writing task. Among the recorded `PromptKey`s whose parts are the first parts of the write's key, take the longest. The writing task is that key's task. A `Task.fork.async` logger writes under `<task key>-<label>` (`research/nested-task-output-capture.md` § 3). Only keys whose label `TaskNodes` holds count, since a fork's own prompt line can record a label that is not a task. Matching on whole parts means that `1-1` is not the start of `1-12`.
2. Turn the `TaskWrite` into its `CapturedLine`s with `TaskLineText`. Where the write is one line, and that line's captured text without its line terminator is exactly `[error] ` + the label recorded for the write's own key + ` task failed`, drop the write from the console and from capture. Comparing after the escape sequences are removed makes the match independent of `errorColor`.
3. Otherwise look up the `OutputNode` in `TaskNodes`. A write whose task cannot be named goes to the root.
4. Call `TaskOutputCapture.nestedTaskWrote` with the write's own key, its node, its `CapturedLine`s and its `TaskWrite`.

### Consolidation end

Mill's executor can start a nested task after the run evaluation has returned (`TestCommandRun.SelectedModulesRun.runTests`), so a write can race `endConsolidation`. `addModuleOutput` and `addRootOutput` throw once the consolidation has ended. A write that loses the race goes to the console whole, so no task thread throws.

Locks are taken in this order:

1. the locks of a nested task's own streams: `PrefixLogger.streams` are `PrintStream`s over `LineBufferingOutputStream`s, and a nested task's thread that writes through them holds their locks while `CapturingLogger` passes its write on (`research/nested-task-output-capture.md` § 1);
2. `TaskOutputCapture`'s lock;
3. the consolidation's lock;
4. Mill's prompt, or the test command's original streams.

A `TestCommandStream`'s lock can be taken under any of these, and nothing is called while it is held, so it closes no cycle. On a thread that does not already hold `TaskOutputCapture`'s lock, no call made under the consolidation's lock or Mill's prompt reaches `TaskOutputCapture`. No call made under `TaskOutputCapture`'s lock writes through a nested task's logger: `MillTaskOutputConsole` reaches only `ctx.log.prompt` and the original streams, never a `TestCommandStream`.

The ending thread runs `end` under `TaskOutputCapture`'s lock. That thread's `System.out` and `System.err` are the `UnlockedPrintStream`s over the `TestCommandStream`s. A print while `end` runs therefore takes `TaskOutputCapture`'s lock before the locks of the streams between `System.out` and `testCommandWrote`. Any other thread that prints to those streams reaches `testCommandWrote` through the same streams. If that thread held one of their locks while `testCommandWrote` waited for `TaskOutputCapture`'s lock, it would take the locks in the opposite order to the ending thread, and the two threads could deadlock. No thread therefore holds a lock of the streams between `System.out` and `testCommandWrote` when it calls `testCommandWrote`:

- A plain `PrintStream` holds its own lock while it passes bytes on. `UnlockedPrintStream` takes no lock of its own.
- Each `TestCommandStream` splits under its own lock and calls `testCommandWrote` after releasing it.

A line that the ending thread writes while `end` runs re-enters `TaskOutputCapture`'s lock, finds the phase already switched, and goes to the console. One thread's lines on a stream reach `TaskOutputCapture` in the order written. Lines that two threads complete on one stream can reach it in either order.

## Testing

`TaskNodes`, `TaskLineText`, `NestedTaskLines`, `TestCommandStream`, `UnlockedPrintStream` and `TaskOutputCapture` are tested in process. `TaskOutputCapture` is tested through a recording `TaskOutputConsole`. The acceptance criteria whose steps name Mill's console are bound at their owning unit with that recording console.

`TestCommandRun`'s calls to `TaskOutputCapture` are reachable in process through `RecordingTestCommandBuild`.

`CapturingLogger` is tested in process over a stub parent logger, with debug output on and off. An in-process test with a recording parent prompt checks that `MillTaskOutputConsole` passes a nested task's key, copied bytes and stream to `logPrefixedLine`. Both units need Mill's classes, so their tests are in `plugin.millTest`, not `plugin.test` (`mill-plugin/README.md` § Testing the plugin).
