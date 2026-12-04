# Decisions: Root output technical design

Decisions behind `TECHNICAL-DESIGN.md`, oldest first.

## The test command intercepts its nested tasks' lines through the logger it passes to `Evaluator.execute`.

**Alternatives**

- `withBaseLogger(wrapper)` would also route the planning logger and the lock-wait message through the wrapper. Both are Mill's own output written through Mill's logger rather than the test command's own streams, and the specification leaves such output on the console.

**Reasoning** Every nested task's logger is a `PrefixLogger` over the logger passed to `execute`, so that argument alone reaches every line a nested task writes and nothing else.

**Costs** Mill's writes through the evaluator's base logger reach the console uncaptured and can interleave with the progress summary.

**Settled by** [Capture nested tasks' output while keeping Mill's progress summary](https://github.com/jamesgorman2/scalatest/issues/370).

**See** `research/nested-task-output-capture.md` § 2, § 7.

---

## Mill's `task failed` line is recognised by its text.

**Alternatives**

- Recognising the line by the call it arrives through is impossible: it reaches the same `logPrefixedLine` call, with the same key and stream, as the task's own `Task.log.error` lines.
- Recognising the line by its absence from the task's `.log` file needs the file read for every stderr line, while the task may still be writing it.

**Reasoning** The line's text is exactly `[error] ` + the task's label + ` task failed` once colour codes are removed, and the label is known from the key's `setPromptLine`.

**Costs** A Mill release that rewords the line puts it back in the captured output with no error.

**Settled by** [Mill's per-task failure lines in the nested evaluation](https://github.com/jamesgorman2/scalatest/issues/371).

**See** `research/mill-task-failure-lines.md` § 4.

---

## The loggers that implement Mill's `private[mill]` logger members are compiled in package `mill.scalatest`.

**Alternatives**

- Reaching the members through reflection from `org.scalatest.mill` cannot implement the `private[mill]` abstract members of `Logger.Upstream` and `Logger.Prompt`, which a capturing logger must define.
- Shipping the logger as a meta-build source puts it in every user's build rather than in the plugin jar.

**Reasoning** Only a class inside package `mill` can implement those members, and Mill 1.3.1's build class loader loads a plugin jar's `mill.<x>` package as it loads any other plugin class.

**Costs** The classes are public in bytecode though they are not API. An abstract member added to `Logger.Prompt` in a later Mill breaks them at link time.

**Settled by** [Capture nested tasks' output while keeping Mill's progress summary](https://github.com/jamesgorman2/scalatest/issues/370).

**See** `research/nested-task-output-capture.md` § 6.

---

## The test command captures its own `System.out`, `System.err`, Scala `Console` and `os.Inherit` writes by running its body under Mill's `SystemStreamsUtils.withStreams`.

**Alternatives**

- `System.setOut` and `System.setErr` replace the streams of every thread in Mill's JVM, including other commands' and the daemon's.
- Leaving the test command's own streams uncaptured leaves their output outside the consolidated output, against the specification's Scope.
- Setting `SystemStreams.current` alone leaves Scala's `println` and `Console` writes going to the `Console` that Mill bound for the test command's task, so they never reach the capture.
- Setting `SystemStreams.current` and `Console` only, leaving `os.Inherit` as Mill bound it, binds the test command's thread differently from its pool work. Mill's executor runs that pool work with `os.Inherit` bound to the test command's streams anyway.

**Reasoning** Mill's process-wide `System.out` and `System.err` write to `SystemStreams.current`, which the plugin already sets to capture test discovery's writes. `SystemStreamsUtils.withStreams` affects only the test command's thread and the threads started from it. Binding the test command's thread this way binds the work that the thread hands to Mill's task pool the same way.

**Costs** A subprocess that the test command's body or its pool work starts with `os.Inherit` pipes its output through the test command's streams for as long as the subprocess runs. That output is captured against the root while the consolidation is open. Anything Mill itself writes to `System.out`, `System.err` or `Console` on the test command's thread or in its pool work, outside a nested task's body, is captured against the root while the consolidation is open.

**Settled by**

- [Plan: Root output](https://github.com/jamesgorman2/scalatest/issues/369).
- per conversation

**See**

- `mill-plugin/plugin/src/org/scalatest/mill/MillWorkerLauncher.scala`, `MillWorkerLauncher.discover`.
- `com.lihaoyi:mill-core-exec_3:1.3.1`, `mill.exec.ExecutionContexts.ThreadPool.execute` and `mill.exec.TaskThreadContext.bind`.

---

## The worker log has no contract test.

**Alternatives**

- Binding a contract test to a line that the run task writes itself tests the run task's log, not the `TickerDroppingLogger`, since that line never passes through the `TickerDroppingLogger`.
- Checking on the console, under `--ticker true`, that no test class name shows on the run task's prompt line is flaky, because Mill draws its prompt on a timer.

**Reasoning** Mill 1.3.1's test runner writes through the worker log only `ticker`, the prompt's `highlightColor`, `colored` and the Chrome-profile calls, and none of these writes a console line. The worker JVM's own output goes through `os.Inherit`, which the worker's `TaskCtx` already captures. No code of a fixture build runs on the worker's thread with the worker's `TaskCtx`, so no contract test can send a real line through the worker log. In-process tests cover `TickerDroppingLogger`, over Mill's real `PrefixLogger`, and the run task's node in `TaskNodes`.

**Costs** No test notices if the run task stops passing the `TickerDroppingLogger` to Mill's test runner, or if a later Mill writes lines through the worker log.

**Settled by** per conversation

**See**

- `com.lihaoyi:mill-libs-javalib_3:1.3.1`, `mill.javalib.TestModuleUtil`.
- `com.lihaoyi:mill-libs-util_3:1.3.1`, `mill.util.Jvm.spawnProcess`.
- `com.lihaoyi:mill-core-exec_3:1.3.1`, `mill.exec.ExecutionContexts.ThreadPool.async`, which implements `Task.fork.async`.

---
