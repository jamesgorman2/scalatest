# Root output: technical design

## Summary

The test command must capture each line that a task of its two nested evaluations writes. It captures the line against the writing task's node before Mill's prompt prints the line, without stopping Mill's progress summary. Every such line crosses `logPrefixedLine` on the `private[mill]` prompt of the logger passed to `Evaluator.execute`, so the code that intercepts it must live in a package inside `mill` (`research/nested-task-output-capture.md` § 1, § 2). The test command must also capture its own output against the root: it binds its own streams with Mill's `SystemStreamsUtils.withStreams`, and `TestCommandStream` cuts what they carry into lines. Units that name no Mill type own every Rule except two, which § Components gives to `CapturingLogger` and `TestCommand`.

Decisions behind this design are in [TECHNICAL-DESIGN-DECISIONS.md](TECHNICAL-DESIGN-DECISIONS.md).

## Components

Every unit and value type below, except `MillTestCommandBuild`, `TestCommand` and the classes in `mill.scalatest`, names no Mill or os-lib type, so `plugin.test` can load it (`mill-plugin/README.md` § Testing the plugin). Every unit and value type that this feature adds outside `mill.scalatest` is in `org.scalatest.mill`.

A write passes through these units both as one `TaskWrite` and as the `CapturedLine`s of its lines. The units use these value types:

- A `TaskWrite` is one write as it reached the test command: its bytes and its `LineStream`, stdout or stderr. The bytes hold one or more lines, each with its line ending where it has one. One `logPrefixedLine` call can carry several lines, such as the lines of a compile error (`research/nested-task-output-capture.md` § 5). A `TaskWrite` that `TestCommandStream` cuts before its `end` holds one line.
- A `CapturedLine` is one line as captured: its decoded text, with the line ending it was written with where it has one, tagged with its stream.
- A write's `WriteOrigin` is either a nested task, named by its `PromptKey`, or the test command's own streams.
- A `PromptKey` is the key under which Mill's prompt shows a task's lines, such as `1-3`, held as its `-`-separated parts.
- A `TaskLabel` is the name under which Mill's prompt shows a task: the message of the task's `setPromptLine` call, such as `app.test.compile`.
- An `OutputNode` is the node a write's lines are captured against: a module or the root.

- **`TaskNodes`** — one for each test command. It answers, for a `TaskLabel`, the `OutputNode` that the task's output is captured against.
  - `MillTestCommandBuild` builds it from each selected JVM test module's own tasks, a function giving a task's inputs, and a function giving a task's label. A module's own tasks are its check task and the task that gives its tests their inputs. A module whose check fails keeps its own tasks, as it is still selected.
  - The check evaluation and the run evaluation use one `TaskNodes`, built once for the test command, so a task in both evaluations maps to the same node. The run evaluation uses a copy of that `TaskNodes` that also holds each module's run task as that module's own task. That copy maps every line written through a module's run task's log, or under the run task's key, to that module. It does so because, under the Rule "A task's output is captured against the one selected test module whose tests depend on the task", the run task is one of the module's own tasks. Any line that Mill's test runner writes through the worker log is among those lines (`.planning/event-stream-reporting/ARCHITECTURE-MODULES.md` § Mill plugin, Process capture).
  - `TaskNodes` walks each own task's inputs transitively, as `EvaluatedTasks` walks them for failures. A task reached from exactly one module's own tasks maps to that module. A task reached from two or more modules' own tasks maps to the root. `TaskNodes` answers the root for a label that it does not hold, and where it is given no label.
  - `TaskNodes` is generic over the task handle, as `EvaluatedTasks` is. `MillTestCommandBuild` supplies `Task.inputs` and `toString`. `toString` is the label because Mill's `setPromptLine` message is `terminal.toString`, for named and anonymous tasks alike (`research/nested-task-output-capture.md` § 3).
  - `TaskNodes` owns the Rule "A task's output is captured against the one selected test module whose tests depend on the task".
  - The test command stops before the consolidation starts when the selection holds a Scala.js or Native module. No line of such a selection is captured, so `TaskNodes` holds only JVM modules' tasks.
- **`TaskLineText`** — turns a `TaskWrite`, from a nested task or from the test command's own streams, into its `CapturedLine`s, one for each line, in the order written. `TaskLineText` is the only unit that splits a `TaskWrite` into lines or decodes a line. `TestCommandStream` cuts a byte stream into `TaskWrite`s, but never splits a `TaskWrite`.
  - `TaskLineText` splits the bytes after each `\n`, before decoding, so a split never cuts a character. Each line keeps the line ending it was written with, `\n` or `\r\n`, as `mill-plugin/JSON.md` § Captured output requires. A last line with no `\n` becomes a `CapturedLine` with no line ending.
  - `TaskLineText` decodes each line with Mill's JVM's default charset, as discovery's capture decodes, and removes every ANSI escape sequence.
  - A line written to stdout becomes `CapturedLine.Stdout`; any other line becomes `CapturedLine.Stderr`. Mill's own prefix and colours are not in the bytes; the colours the task wrote, such as Zinc's diagnostics, are. `TaskLineText` owns the Rule "A captured line is the text that the task wrote".
- **`NestedTaskLines`** — one for each nested evaluation, since Mill numbers prompt keys from 1 in each `execute`. It receives Mill's two prompt calls, `setPromptLine` and `logPrefixedLine`, as plain values.
  - From a prompt line, `NestedTaskLines` receives a `PromptKey` and a `TaskLabel`, and records the label for the key, replacing any earlier label for that key.
  - From a write, `NestedTaskLines` receives a `PromptKey` and a `TaskWrite`. `NestedTaskLines` names the writing task, withholds Mill's failure line, and hands every other write to `TaskOutputCapture`. § Critical code paths gives the steps.
  - `NestedTaskLines` owns the Rule "Mill's own lines reporting that a task of a nested evaluation failed are neither shown on Mill's console nor captured".
- **`TaskOutputCapture`** — one for each test command. It receives each write as both its `CapturedLine`s and its `TaskWrite`. `TaskOutputCapture` decides from the consolidation's phase, once for the whole write and never line by line, whether a write is captured or sent to the console. `TaskOutputCapture` adds a captured write's `CapturedLine`s to the consolidation in order without releasing `TaskOutputCapture`'s lock, so no other write's lines fall between them. `TaskOutputCapture` sends a write that is not captured to the console port as its `TaskWrite`, so the write reaches Mill's console byte for byte as written.
  - `nestedTaskWrote` receives a nested task's write with its `PromptKey` and `OutputNode`. `testCommandWrote` receives a write of the test command's own streams and captures it against the root. `testCommandWrote` owns the Rule "The test command's own output is captured against the root".
  - Before the consolidation starts, `TaskOutputCapture` holds each nested task's write in memory, with all the write's `CapturedLine`s. `TaskOutputCapture` sends each of the test command's own writes to the console port immediately.
  - `consolidationStarted`, given the consolidation, adds the held writes' lines in arrival order, then adds each later write's lines as the write arrives: `addModuleOutput` for a module, `addRootOutput` for the root.
  - `endConsolidation` is given `end`, the action that ends the consolidation. `endConsolidation` switches to the console, then runs `end` under `TaskOutputCapture`'s lock, so no line is added while the consolidation ends or after it has ended. Every write after the switch goes to the console port.
  - `testCommandStoppedBeforeTheConsolidationStarted` sends the held writes to the console port in arrival order and switches to the console.
  - `testCommandStoppedWithTheConsolidationOpen` switches to the console and does not end the consolidation. Every write after the switch goes to the console port.
  - Every call takes one lock, because writes arrive from many task threads at once.
  - `TaskOutputCapture` owns the Rule "Output is captured, and withheld from Mill's console, only until the consolidation ends". Where that Rule cuts a line of the test command's own output at the consolidation's start or end, `TestCommandStream.withPartialLinesPassed` owns the cut.
  - **Port**: `TaskOutputConsole`, Mill's console. It takes a write's `WriteOrigin` and `TaskWrite`. `MillTaskOutputConsole` implements it.
- **`TestCommandStream`** — an `OutputStream` for one `LineStream` of the test command's own streams.
  - An `OutputStream` write can end mid-line, so `TestCommandStream` buffers its bytes and cuts them after each `\n` into one `TaskWrite` per whole line, on its `LineStream`. `TestCommandStream` cuts with the existing `LineSplitter` and puts the `\n` back. `LineSplitter` cuts on `\n` only, so a line written with `\r\n` keeps its `\r`, as a line that `TaskLineText` splits keeps it.
  - `TestCommandStream` passes each `TaskWrite`, with the `CapturedLine`s that `TaskLineText` makes of it, to `TaskOutputCapture.testCommandWrote`. A line that a `TestCommandStream` cuts before `TestCommandStream.withPartialLinesPassed` takes that stream's lock therefore reaches `TaskOutputCapture` before the consolidation's phase changes.
  - A partial line is the bytes after the last `\n`. Passing it on sends those bytes, where there are any, as one `TaskWrite`, and empties the buffer. `TaskLineText` makes those bytes a `CapturedLine` with no line ending. Bytes written after it start a new line. Only `withPartialLinesPassed` passes on a partial line.
  - `TestCommandStream`'s `end` passes on a last line that has no line ending. After `end`, `TestCommandStream` buffers nothing: it passes each later write's bytes on at once as one `TaskWrite`, so a pool thread or subprocess that writes after the test command's body has ended loses nothing.
  - § Consolidation end gives its locking.
- **`TestCommandStream.withPartialLinesPassed`** — a method on `TestCommandStream`'s companion. It is given the stdout `TestCommandStream`, the stderr `TestCommandStream` and an action.
  - `withPartialLinesPassed` takes the stdout stream's lock and passes on its partial line, then takes the stderr stream's lock and passes on its partial line. It runs the action under both locks, then releases them.
  - While `withPartialLinesPassed` holds both `TestCommandStream` locks, no byte of the test command's own output reaches `TaskOutputCapture` except the two partial lines that `withPartialLinesPassed` passes on.
- **`TestCommandRun`** (changed) — takes the `TaskOutputCapture` and drives its phase. It runs `consolidationStarted` immediately after `Consolidation.start`, ends the consolidation through `endConsolidation`, and calls `testCommandStoppedBeforeTheConsolidationStarted` whenever `execute` returns or throws without having started the consolidation.
  - `TestCommand` gives `TestCommandRun` a function that runs an action through `TestCommandStream.withPartialLinesPassed`. `TestCommandRun` decides only when the consolidation starts and ends.
  - `TestCommandRun` runs `consolidationStarted` as the action of the function from `TestCommand`. Where `execute` ends the consolidation, `TestCommandRun` also runs `endConsolidation` as that action. Each cut therefore falls where the Rule "Output is captured, and withheld from Mill's console, only until the consolidation ends" places it.
  - When `execute` throws after the consolidation starts and before it ends, `TestCommandRun` calls `testCommandStoppedWithTheConsolidationOpen` directly, not as the action of the function from `TestCommand`, and does not pass on the partial lines. The consolidation is never ended or written, because ending it could throw in place of the exception that `execute` threw. The lines already captured appear nowhere. A partial line reaches the console when `TestCommand` ends the `TestCommandStream`s. The exception that `execute` threw escapes unchanged.
  - `TestCommandRun` owns the Rule "Output that the check writes before the consolidation starts is captured once the consolidation starts", because `TestCommandRun` decides whether the consolidation starts. `TaskOutputCapture` releases the held writes as `TestCommandRun` directs.
  - **Ports**: `TestCommandBuild`, through which `TestCommandRun` checks and runs the selected modules in Mill, and the clock.
- **`MillTestCommandBuild`** (changed) — builds, once for each selected JVM test module, the task that gives the module's tests their inputs, and uses that one task both in `TaskNodes` and in the module's run task. Each call to `JvmTestModuleInputs.task` builds a new anonymous task with a new label, so a task from a second call would be missing from `TaskNodes`.
  - `check` builds the `TaskNodes` from the modules it is given and keeps it for `run`.
  - `resultsOf` builds a `NestedTaskLines` for each `execute` and passes a `CapturingLogger` over `ctx.log` as `execute`'s `logger` argument.
  - The module run task gives its `MillWorkerLauncher`, as `workerLog`, a `TickerDroppingLogger` over the run task's own log. That `TickerDroppingLogger` is the worker log that `.planning/event-stream-reporting/ARCHITECTURE-MODULES.md` § Mill plugin, Process capture, requires.
- **`TestCommand`** (changed) — creates the `TaskOutputCapture` with a `MillTaskOutputConsole`. It builds the one `TaskLineText` of the test command, and gives it to `MillTestCommandBuild`, for each `NestedTaskLines`, and to both `TestCommandStream`s. It creates a `TestCommandStream` for stdout and one for stderr before it creates the `TestCommandRun`, and gives the `TestCommandRun` a function that runs an action through `TestCommandStream.withPartialLinesPassed` over those two streams. It builds two plain `PrintStream`s, one over each `TestCommandStream`, each encoding with the charset that `TaskLineText` decodes with. It runs the test command's body under Mill's `SystemStreamsUtils.withStreams` of those two streams, which binds `SystemStreams.current`, `Console.out`, `Console.err` and `os.Inherit` to them together, and ends both `TestCommandStream`s when the body ends.
  - Mill 1.3.1's executor runs each job that a thread hands it under `SystemStreamsUtils.withStreams` of that thread's `Console.out` and `Console.err` (`mill.exec.ExecutionContexts.ThreadPool.execute`, `mill.exec.TaskThreadContext`). Mill's executor therefore runs work that the body hands to Mill's task pool over the test command's own streams. A nested task's body runs under its own logger's streams, which Mill binds over the test command's own streams.
  - What Mill itself writes to `System.out`, `System.err` or `Console` on the test command's thread, or in work that the thread hands to Mill's task pool, outside a nested task's body, therefore passes through the test command's own streams to `testCommandWrote`.
  - `TestCommand` owns the Rule "Output of another task named on the same `mill` command line is not captured". Mill runs such a task neither on the test command's thread nor in work that the thread hands to Mill's task pool, so the `SystemStreamsUtils.withStreams` binding never reaches that task's writes.
- **`mill.scalatest.DelegatingLogger` and `mill.scalatest.DelegatingPrompt`** — abstract base classes. `DelegatingLogger` passes every non-final `Logger` member except `prompt`, `withRedirectOutToErr` and `withOutStream` to a parent logger. `withRedirectOutToErr` and `withOutStream` keep Mill's default of returning the `DelegatingLogger` itself, so a logger they return keeps the changes that the `DelegatingLogger`'s subclass makes. `Logger`'s final members, such as `debugEnabled`, go through the `prompt` of the `DelegatingLogger`'s subclass. `DelegatingPrompt` passes every `Logger.Prompt` member to a parent prompt. `CapturingLogger` and `TickerDroppingLogger` extend `DelegatingLogger`, and each of their prompts extends `DelegatingPrompt`, so each logger and each prompt overrides only the members it changes.
- **`mill.scalatest.CapturingLogger`** — a `Logger` over `ctx.log`. It is the inbound seam from Mill's prompt.
  - `CapturingLogger`'s `prompt` delegates every member to `ctx.log.prompt` except two. `setPromptLine` passes the key and message to `NestedTaskLines`, then to Mill. `logPrefixedLine` copies the bytes into a `TaskWrite` with the write's stream, passes the `PromptKey` and the `TaskWrite` to `NestedTaskLines`, and does not forward to Mill.
  - `CapturingLogger` delegates `colored`, `debugEnabled`, `warnColor` and `errorColor`. Reporting `colored = false` would add `-color:never` to a Scala 3 compile's options (`research/nested-task-output-capture.md` § 5). Delegating `debugEnabled` applies Mill's log level, which `PrefixLogger.debug` checks before it calls `logPrefixedLine`.
  - `CapturingLogger` owns the Rule "A line is captured only where Mill's console would have shown it". `CapturingLogger`'s delegation of `debugEnabled` holds the Rule, with no logic of the plugin's. Every nested line, including any line the worker log carries, passes through a `PrefixLogger` over `CapturingLogger`.
- **`mill.scalatest.MillTaskOutputConsole`** — the `TaskOutputConsole`, over `ctx.log` and the streams that `SystemStreams.current` held before the test command's body ran. `TestCommand` creates it once, so it serves every nested evaluation and the time after each has returned.
  - `MillTaskOutputConsole` sends a nested task's write by passing the write's `PromptKey`, bytes and stream to `ctx.log.prompt.logPrefixedLine`. Mill then prints the write's lines under the original task's prefix and colours (`research/nested-task-output-capture.md` § 4).
  - `MillTaskOutputConsole` sends a write of the test command's own streams, byte for byte, to the original stream of the write's `LineStream`.
- **`mill.scalatest.TickerDroppingLogger`** — a `Logger` over a task's log. `TickerDroppingLogger` drops `ticker`, as `.planning/event-stream-reporting/ARCHITECTURE-MODULES.md` § Mill plugin, Process capture, requires. `TickerDroppingLogger`'s prompt drops `setPromptDetail`.

`DelegatingLogger`, `DelegatingPrompt`, `CapturingLogger`, `MillTaskOutputConsole` and `TickerDroppingLogger` are in package `mill.scalatest` because `Logger.prompt`, `Logger.Upstream.unprefixedStreams` and `Logger.Prompt` are `private[mill]`. `MillTestCommandBuild` and `TestCommand`, in `org.scalatest.mill`, construct `CapturingLogger`, `TickerDroppingLogger` and `MillTaskOutputConsole`. No qualified `private` can reach both `mill.scalatest` and `org.scalatest.mill`, so those three classes are public. `DelegatingLogger` is public because `CapturingLogger` and `TickerDroppingLogger` extend it. `DelegatingPrompt` is also declared public, although only private prompt classes in `mill.scalatest` extend it.

Every `org.scalatest.mill` type that a `mill.scalatest` class names, and every member of it that such a class calls, is public. Inside `org.scalatest.mill`, `private[mill]` means private to `org.scalatest.mill`, so it does not reach `mill.scalatest`.

No public class or type in `mill.scalatest` or `org.scalatest.mill` that this feature adds is public API: `mill-plugin/README.md` documents none of them. Only the test command loads these classes and types, as `.planning/event-stream-reporting/ARCHITECTURE-MODULES.md` § Mill plugin requires of `private[mill]` API.

The consolidated output, and progress output, are never captured. The test command writes both through `ctx.log.streams`, which neither the nested evaluations' logger nor the test command's own streams pass through.

### Seams

- **Mill's prompt**: the inbound calls `setPromptLine` and `logPrefixedLine` through `CapturingLogger`, and `MillTaskOutputConsole`'s outbound call for a nested task's write.
- **The nested evaluation's logger**, in `MillTestCommandBuild.resultsOf`: whether every nested task's logger sits over the `CapturingLogger`.
- **The worker log**, in the module run task: whether Mill's test runner writes through the `TickerDroppingLogger` over the run task's log, and whether test class names stay off the console. `.planning/event-stream-reporting/ARCHITECTURE-MODULES.md` § Mill plugin, Process capture, states what the worker's `TaskCtx` delegates.
- **The test command's own streams**: the `SystemStreamsUtils.withStreams` binding that `TestCommand` runs its body under, and `MillTaskOutputConsole`'s writes of the test command's own output to the original streams.

The nested evaluation's logger wiring also holds the Rule "Output of another task named on the same `mill` command line is not captured". `MillTestCommandBuild.resultsOf` passes the `CapturingLogger` only to `execute`, so no other task's logger sits over the `CapturingLogger`. Only review checks this part of the Rule.

## Critical code paths

### A write, in `NestedTaskLines`

1. Name the writing task. Among the recorded `PromptKey`s whose parts are the first parts of the write's key, take the longest. The writing task is that key's task. A `Task.fork.async` logger writes under `<task key>-<label>` (`research/nested-task-output-capture.md` § 3). Only keys whose label `TaskNodes` holds count, since a fork's own prompt line can record a label that is not a task. Matching on whole parts means that `1-1` is not the start of `1-12`.
2. Turn the `TaskWrite` into its `CapturedLine`s with `TaskLineText`. Where the write is one line, and that line's captured text without its line ending is exactly `[error] ` + the label recorded for the write's own key + ` task failed`, drop the write from the console and from capture. Comparing after the escape sequences are removed makes the match independent of `errorColor`.
3. Otherwise ask `TaskNodes` for the `OutputNode` of the writing task's label, or of no label where step 1 names no task.
4. Call `TaskOutputCapture.nestedTaskWrote` with the write's own key, its node, its `CapturedLine`s and its `TaskWrite`.

### Consolidation end

Mill's executor can start a nested task after the run evaluation has returned, so a write can race `endConsolidation`. `addModuleOutput` and `addRootOutput` throw once the consolidation has ended. A write that loses the race goes to the console whole, so no task thread throws.

Locks are taken in the order that `.planning/event-stream-reporting/ARCHITECTURE-MODULES.md` § Mill plugin, Test command output capture, gives. Under Mill 1.3.1, each step of that order takes these locks:

1. The locks of the streams that a write passes through, outermost first:
   - the locks of `System.out` and `System.err`, which are Mill's JVM-wide proxies (`SystemStreamsUtils.ThreadLocalStreams.Out` and `Err`): `PrintStream` subclasses that hold their own lock while they forward a write to the thread's current stream. The locks of the two `PrintStream`s that `TestCommand` binds are taken here too;
   - the locks of a nested task's own streams: `PrefixLogger.streams` are `PrintStream`s over `LineBufferingOutputStream`s, and a nested task's thread that writes through them holds their locks while `CapturingLogger` passes its write on (`research/nested-task-output-capture.md` § 1);
   - the locks of the two `TestCommandStream`s, stdout's before stderr's: `TestCommandStream` holds its lock from taking a write's bytes until `testCommandWrote` has returned for every `TaskWrite` cut from those bytes. `withPartialLinesPassed` and `end` hold a stream's lock until they have passed on its `TaskWrite`. `TestCommandStream.withPartialLinesPassed` takes the stdout `TestCommandStream`'s lock before the stderr `TestCommandStream`'s lock, and takes `TaskOutputCapture`'s lock under both. No other code takes one `TestCommandStream`'s lock while it holds the other's, because code run under a `TestCommandStream`'s lock writes only through `TaskOutputCapture`.
2. `mill.internal.PromptLogger`'s `prompt.logLock`. `DelegatingPrompt.logLock` passes through to that lock, so every line that a nested task logs through Mill's logger, such as a compile warning or Mill's `task failed` line, reaches `TaskOutputCapture` while its thread holds `logLock`.
3. `TaskOutputCapture`'s lock.
4. The consolidation's lock.
5. The `PromptLogger`'s own lock and the lock of the stream it writes to, both taken by `PromptLogger.prompt.logPrefixedLine`; the locks of the test command's original streams; and the locks of each stream or file that a progress sink writes to when `end` hands the sink its last progress output.

Code run under `TaskOutputCapture`'s lock writes only through `MillTaskOutputConsole`'s two outbound calls:

- `ctx.log.prompt.logPrefixedLine`, where `ctx.log.prompt` is Mill's own prompt and never the `CapturingLogger`'s;
- raw writes to the original streams that `TestCommand` read before it bound the test command's own streams.

Code run under `TaskOutputCapture`'s lock never writes to `System.out`, `System.err`, Scala's `Console`, `SystemStreams.current` or a nested task's logger. That code never takes `logLock`, and never calls a `Logger` action such as `info`, `warn`, `error`, `debug` or `ticker` on any Mill logger. That code therefore never takes a lock from steps 1 or 2, and no cycle can form. On a thread that does not already hold `TaskOutputCapture`'s lock, no call made under the consolidation's lock, under the `PromptLogger`'s own lock or under the lock of a stream that `logPrefixedLine` writes to reaches `TaskOutputCapture`.

One thread's lines on a stream reach `TaskOutputCapture` in the order written. Lines that two threads complete on one stream can reach `TaskOutputCapture` in either order.

## Testing

`TaskNodes`, `TaskLineText`, `NestedTaskLines`, `TestCommandStream`, `TestCommandStream.withPartialLinesPassed` and `TaskOutputCapture` are tested in process. `TaskOutputCapture` is tested through a recording `TaskOutputConsole`. The acceptance criteria whose steps name Mill's console are bound at their owning unit with that recording console.

`TestCommandRun` is tested in process through `RecordingTestCommandBuild`, with a real `TaskOutputCapture` over a recording `TaskOutputConsole`.

`CapturingLogger` is tested in process over a stub parent logger, with debug output on and off. An in-process test with a recording parent prompt checks that `MillTaskOutputConsole` passes a nested task's key, copied bytes and stream to `logPrefixedLine`. `TestCommand`'s binding of the test command's own streams is tested in process over a `MillTaskOutputConsole` over a stub log with a recording prompt. AC-015, of the Rule "Output of another task named on the same `mill` command line is not captured", is bound there, through a write from a thread that the test command's body did not start. `TickerDroppingLogger` is tested in process over Mill's real `PrefixLogger`. These four units need Mill's classes, so their tests are in `plugin.millTest`, not `plugin.test` (`mill-plugin/README.md` § Testing the plugin).

The worker log seam has no contract test ([TECHNICAL-DESIGN-DECISIONS.md](TECHNICAL-DESIGN-DECISIONS.md) § The worker log has no contract test.).
