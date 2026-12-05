# Can the test command capture its nested tasks' output while keeping Mill's progress summary?

Whether a logger the test command passes to its nested evaluations can see each line a task writes before Mill's prompt prints it, tell which task wrote it, keep it off Mill's console, and leave the progress summary working. Answers [Capture nested tasks' output while keeping Mill's progress summary](https://github.com/jamesgorman2/scalatest/issues/370). Read from source. Only the facts marked *Observed* were checked by running Mill.

Three notes hold facts this one builds on and does not repeat:

- `.planning/event-stream-reporting/research/nested-prompt-console.md`, cited as `NPC`: `execute(tasks, logger = Task.log)` keeps the summary (§ Short answer, § 6).
- `.planning/event-stream-reporting/research/mill-command-lifetime.md`, cited as `MCL`: how a task's lines reach the console (§ 4.1, § 4.2).
- `.planning/event-stream-reporting/research/mill-worker-channels.md`, cited as `MWC`: line buffering and prefixing (§ 1.5).

## Short answer

- **Yes, through a delegating `Logger` whose `prompt` intercepts `logPrefixedLine`.** Every nested task's logger is a `PrefixLogger` over the logger passed to `execute`, and every line it emits, from `println`, `System.out`, `System.err`, a subprocess or `Task.log`, ends in one call: `logger0.prompt.logPrefixedLine(key, bytes, logToOut)` (§ 1). A wrapper of `ctx.log` that forwards every other `Prompt` member to Mill and does not forward that call captures the line and keeps it off the console. The summary keeps working, because `setPromptLine`, `setPromptDetail`, `setPromptHeaderPrefix` and `withPromptUnpaused` still reach Mill (§ 2).
- **The writer is known.** Before a task's body runs, Mill calls `setPromptLine(key, suffix, message)` on the same prompt, with `message = terminal.toString`. The wrapper can record key to task, and give each line to the task with the longest matching key (§ 3).
- **Both nested evaluations are covered.** `MillTestCommandBuild.resultsOf` makes both `execute` calls, so passing the wrapper there covers the check and the test runs. A wrapper for the check can hold lines in memory until the consolidation starts, or release them to Mill's prompt (§ 4).
- **Where the line is captured, Mill's prefix is absent, and so are Mill's own colour codes.** Colour codes that the task wrote itself are still there, among them Zinc's coloured diagnostics and the colour of `[warn]` and `[error]` tags. The plugin must strip them (§ 5).
- **Limit: the wrapper must be compiled in a package inside `mill`.** `Logger.prompt`, `Logger.Upstream.unprefixedStreams` and the `Logger.Prompt` trait are `private[mill]`. *Observed* on Mill 1.3.1: a `Logger` in package `mill.scalatest` loads from the published plugin jar (§ 6).
- **Other limits** (§ 7): Mill's `<task> task failed` line arrives through the same call as the task's own lines, and only its text distinguishes it. A cached task writes nothing. A few Mill-level writes bypass the passed logger.

## Sources

| Tag | Source | Version |
|---|---|---|
| `[mill]` | <https://github.com/com-lihaoyi/mill> | tag `1.3.1` (`e5e91a4fac1edbfa1c8c96a3cf1c5f474579132f`), the only version `mill-plugin/README.md` § What it supports and `mill-plugin/build.mill` (`Versions.mill`) support |
| `[this]` | this repo | branch `feature/event-stream-reporting--root-output` at `6e5aface9` |

Permalink base: `https://github.com/com-lihaoyi/mill/blob/e5e91a4fac1edbfa1c8c96a3cf1c5f474579132f/`. Abbreviations:

- `LOG` is `core/api/daemon/src/mill/api/daemon/Logger.scala`.
- `EV` is `core/api/src/mill/api/Evaluator.scala`.
- `EX` is `core/exec/src/mill/exec/Execution.scala`.
- `GE` is `core/exec/src/mill/exec/GroupExecution.scala`.
- `PFX` is `core/internal/src/mill/internal/PrefixLogger.scala`.
- `ML` is `core/internal/src/mill/internal/MultiLogger.scala`.
- `FL` is `core/internal/src/mill/internal/FileLogger.scala`.
- `PL` is `core/internal/src/mill/internal/PromptLogger.scala`.
- `LBO` is `core/internal/src/mill/internal/LineBufferingOutputStream.scala`.
- `PWR` is `core/internal/src/mill/internal/PromptWaitReporter.scala`.
- `TCB` is `[this] mill-plugin/plugin/src/org/scalatest/mill/MillTestCommandBuild.scala`.

*Inferred* marks a statement that follows from the cited source and was not observed.

## 1. Every line of a nested task reaches one call on the passed logger's prompt

- **The task's logger.** For each terminal, `execute0Once` builds `contextLogger = PrefixLogger(logger0 = logger, key0 = Seq(countMsg), message = terminal.toString, …)`, where `logger` is the one passed to `executeTasks` (`EX` lines 132–137, 289–295). `Evaluator.execute` takes it as `logger: Logger = baseLogger` (`EV` lines 99–103).
- **The task body's logger and streams.** `resolveLogger` wraps the context logger in `MultiLogger(contextLogger, FileLogger(<task>.log))` (`GE` lines 798–811). That is the body's `Task.log` (`GE` line 684). Its streams become the thread's `System.out` and `System.err` for a non-exclusive task (`GE` lines 977–985). Subprocesses inherit them as pumped pipes (`MWC` § 1.3).
- **One exit.** `PrefixLogger.streams` are `LineBufferingOutputStream`s whose completed lines go to `prompt.logPrefixedLine(logKey, logMsg, logToOut)`. `info`, `warn`, `error` and `debug` go to the same call (`PFX` lines 47–56, 71–101). `PrefixLogger.prompt` is `logger0.prompt` (`PFX` line 93). `MultiLogger` fans out to `logger1.prompt`, the context logger's, and to `FileLogger`'s no-op prompt (`ML` lines 13–17, 63–70; `FL` line 55).
- **`Task.fork.async` loggers** are further `PrefixLogger`s over the task's `ctx.log` (`MWC` § 1.4). *Inferred:* their lines reach the same prompt, under the key `<task key>-<label>`.
- **The prefix is added after this call.** `PromptLogger.logPrefixedLine` prints the key, the header the first time a key writes, the continuation colour and a reset (`PL` lines 169–262).

So the passed logger's `prompt.logPrefixedLine` is the single point every nested task's line crosses before Mill's prompt.

## 2. A wrapper that captures and keeps the summary

- **Shape.** A `Logger` whose `logKey` is `ctx.log.logKey`, whose `streams` and `unprefixedStreams` are `ctx.log`'s, and whose `prompt` is a `Logger.Prompt` that delegates every member to `ctx.log.prompt` except `logPrefixedLine`. `MultiLogger.prompt` is Mill's own example of a delegating `Prompt` (`ML` lines 42–130). Its `Actions` (`info` and others) are called directly only by Mill's retry `debug` line (`EX` line 161).
- **Keys stay `1-<n>`.** Nested keys extend the passed logger's `logKey` (`PFX` line 37). With the command's key kept, the summary's ordering behaves as `NPC` § 6 observed for `logger = Task.log`.
- **The summary.** `executeTasks` runs under `logger.prompt.withPromptUnpaused` (`EX` line 137). Each task sets and removes its prompt line through `withPromptLine` (`LOG` lines 27–31; `EX` line 298), and the header is set through `logger.prompt.setPromptHeaderPrefix` (`EX` lines 299, 338, 450). Each task's ticker is `prompt.setPromptDetail` (`PFX` line 91). A delegating wrapper passes all of these to Mill.
- **What it changes on the console.** Without the forwarded `logPrefixedLine`, Mill neither prints the line nor the per-key header line, which `logPrefixedLine` alone emits (`PL` lines 180–186, 248–270).
- **What it does not change.** `execute` still ends with `clearPromptStatuses()` (`EX` line 452), so `NPC` § 4 still applies.
- **The plugin today** passes `logger = ctx.log` in `resultsOf` (`TCB` lines 37–41). The route replaces that argument. `withBaseLogger(wrapper)` would also work, and would route the planning logger and the evaluation-level wait fallback through the wrapper too (`EX` lines 113–122, 180–184, 400).
- **Concurrency.** The call comes from many task threads at once. The `ByteArrayOutputStream` it receives is reset after the call returns (`LBO` lines 22–27), so the wrapper must copy the bytes before it returns.

## 3. Which task wrote the line

- `contextLogger.withPromptLine` calls `prompt.setPromptLine(logKey, keySuffix, message)` before the task body runs (`LOG` lines 27–31; `EX` lines 289–298). `message` is `terminal.toString`.
  - For a named task this is its segments, such as `app.compile` (`core/api/src/mill/api/Task.scala` line 471).
  - For a `Task.Anon` it is `Task.Anon@<identity hash>(<enclosing>)` (`Task.scala` lines 551–552). The plugin holds each module's own tasks, so it can compute their strings.
- This call is made whether or not the ticker is on (`EX` line 298); Mill itself records the pair in `seenIdentifiers` (`PL` line 285).
- *Observed* on Mill 1.3.1, with the ticker on and off: every `logPrefixedLine` call's key had an earlier `setPromptLine` for exactly that key, carrying the task's label.
- Keys count from 1 in each `execute0Once` (`EX` lines 177, 282–287), so the two nested evaluations, and a retried one (`EX` lines 158–162), reuse keys. *Inferred:* the wrapper must take the mapping from the latest `setPromptLine` for a key, or use one wrapper per `execute`.
- A line from a `fork.async` logger, under the key `<task key>-<label>`, belongs to the task with the longest key that prefixes its key (§ 1).
- Which selected test module depends on that task needs the plan; mapping one to the other is outside this note.

## 4. The two nested evaluations, and holding the check's output

- `check` and `run` both go through `resultsOf`, which makes one `failFastOffEvaluator.execute(…, logger = ctx.log)` call each (`TCB` lines 21–22, 30, 37–41). Passing the wrapper there covers both.
- **Holding.** Nothing in Mill waits on the wrapper. It can keep the check's lines, with their key and `logToOut`, in memory until the consolidation starts.
- **Releasing to the console when the command stops before the consolidation.** Either:
  - write each line to `ctx.log.streams`, prefixed with the command's key; or
  - call Mill's `ctx.log.prompt.logPrefixedLine(key, bytes, logToOut)` from the wrapper's package. *Inferred:* Mill prints the original task key. It also prints the task header, since `seenIdentifiers` still holds the key's message and the key was never reported (`PL` lines 180–186, 285).

## 5. What the captured bytes hold

- **Mill's line prefix: absent.** The key, `[n/total]` header and prefix colour are added inside `PromptLogger.logPrefixedLine` (`PL` lines 221–227, 248–270).
- **Mill's continuation colour and trailing reset: absent.** Both are added there too (`PL` lines 195–211).
- **Line ends: present.** A call from a task's streams holds one line with its `\n`, `\r\n` or lone `\r` (`LBO` lines 40–55). An unterminated last line is passed only on `close()` (`LBO` lines 85–87). `flush()` passes nothing (`LBO` lines 79–83).
- **One call can hold several lines.** *Observed* on Mill 1.3.1: Zinc's compile error arrived as one call holding six `\n`-terminated lines. *Inferred:* a message logged through `Task.log` reaches the call whole, without passing through a `LineBufferingOutputStream`.
- **Line terminators differ by source.** *Observed* on Mill 1.3.1 on Windows: a task's `System.out` and `System.err` lines end in `\r\n`, and `Task.log` lines end in `\n`.
- **Colour the task wrote: present, with any other escape sequence.** Mill strips non-colour ANSI only when printing (`PL` lines 237–246).
  - `PrefixLogger.warn` and `error` wrap their tag in `prompt.warnColor` and `prompt.errorColor` (`PFX` lines 75–89). The wrapper's own prompt supplies those, so it can return the text unchanged.
  - Zinc's diagnostics are coloured when `log.prompt.colored` is true (`libs/javalib/worker/src/mill/javalib/worker/JvmWorkerImpl.scala` line 48; `libs/javalib/worker/src/mill/javalib/zinc/ZincWorker.scala` lines 404, 489–496, 535).
  - Reporting `colored = false` from the wrapper would add `-color:never` to a Scala 3 compile's options (`ZincWorker.scala` lines 476–486). It also changes the `colored` flag Mill's test runner receives (`libs/javalib/src/mill/javalib/TestModule.scala` line 291; `TestModuleUtil.scala` line 141). *Inferred:* the changed compiler options make Zinc recompile on every switch between the test command and a plain `mill <module>.compile`. Stripping colour from the captured bytes avoids that.
- **Log level: already applied.** `PrefixLogger.debug` calls `logPrefixedLine` only when `prompt.debugEnabled` is true (`PFX` lines 95–101). `Logger.debugEnabled` reads the same flag (`LOG` line 71). A wrapper that delegates `debugEnabled` sees debug lines only under `--debug`.
- **Stream: known.** `logToOut` is false for stderr, `info`, `warn`, `error` and `debug` (`PFX` lines 47–56, 71–101).

## 6. Compiling the wrapper

- `Logger.Upstream` declares the abstract members `prompt` and `unprefixedStreams` as `private[mill]`, and `Logger.Prompt` is a `private[mill]` trait with `private[mill]` abstract members (`LOG` lines 83–98, 180–214). A class outside package `mill` cannot implement them (`MCL` § 2.5).
- Under Mill 1.1.10, a `Logger` and `Prompt` in package `mill.ntp`, compiled as a meta-build source, compiled and ran: `.planning/event-stream-reporting/research/mill-runner-progress-without-trait.md` § 5.1.
- Mill 1.3.1 loads the build's classpath, plugin jars included, in a `MillURLClassLoader` that sends only `java.`, `javax.`, `scala.`, `mill.api.daemon` and `sbt.testing.` to the shared loader (`runner/daemon/src/mill/daemon/MillBuildBootstrap.scala` lines 501–506; `core/api/daemon/src/mill/api/daemon/MillURLClassLoader.scala` lines 28–40). *Observed* on Mill 1.3.1: a `Logger` in package `mill.scalatest`, published in the plugin's jar and passed to `execute`, loaded through `MillURLClassLoader` once for each nested evaluation.
- **Compatibility.** These members are not public API. Adding an abstract member to `Logger.Prompt` breaks the wrapper at link time. The plugin supports Mill 1.3.1 only (`[this] mill-plugin/README.md` § What it supports).

## 7. Limits

- **Mill's `task failed` line.** Under fail-fast off, which `failFastOffEvaluator` sets, `executeGroup` calls `logger.error(s"$taskLabel task failed")` on the failed task's context logger after the task ends (`GE` lines 735–738). It reaches the wrapper through `logPrefixedLine`, under the failed task's key, as `[` + `errorColor("error")` + `] <task> task failed`.
  - Nothing but its text separates it from the task's own `error` output. With `errorColor` returning the text unchanged (§ 5), it is exactly `[error] <label> task failed`, where `<label>` is the key's `message` (§ 3).
  - *Observed* on Mill 1.3.1, for a task that throws and for a failed compile: the line ends in `\n`, and its `<label>` is the label of the key's `setPromptLine`. With colour on, `error` is wrapped in ANSI escapes, and the text matches once they are removed. The line arrives before `removePromptLine` for its key.
  - It is written only where `executeGroup` is given a task label, on the path that also gives it the task's `paths`; the other path passes `None` (`GE` lines 456, 623). *Inferred:* only a named task gets the line.
  - A nested evaluation prints no formatted account of a failure: only the top-level evaluation does (`MCL` § 4.3).
- **Cached tasks write nothing.** A task whose cached result is used runs no body. Its old log is replayed to `logger.streams.err` only when `replayLogs` is set (`GE` lines 363–366).
- **Writes that bypass the passed logger:**
  - `execute0Once`'s planning logger is a `PrefixLogger` over the evaluator's `baseLogger`, not the passed logger (`EX` lines 180–184). `withBaseLogger` would route it through the wrapper (§ 2).
  - With the ticker off, the evaluation's lock-wait message goes to `baseLogger.streams.err` (`EX` line 400; `PWR` lines 37–38).
  - Writes to the process's original streams or file descriptors, which Mill documents as uncaptured (`MCL` § 4.2).
- **The test command's own output** does not pass through the wrapper. Its `Task.log` is `ctx.log` itself, and its `System.out` is the raw `exclusiveSystemStreams` (`MCL` § 4.2). This note does not cover capturing it.

## 8. What was not determined

- Whether a wrapper that does not forward `logPrefixedLine` keeps the line off Mill's console while the progress summary keeps working (§ 2).
- Whether a `Task.fork.async` logger's lines arrive under `<task key>-<label>` (§ 1, § 3).
- Whether Zinc recompiles when only `-color:never` changes (§ 5).
- Whether `NPC`'s observations at Mill 1.1.10 hold at 1.3.1. The `PrefixLogger` key and `withPromptUnpaused` code read here matches what `NPC` § 2 and § 6 cite.
