# Decisions: Root output technical design

Decisions behind `TECHNICAL-DESIGN.md`, oldest first.

## The test command intercepts its nested tasks' lines through the logger it passes to `Evaluator.execute`.

**Alternatives**

- `withBaseLogger(wrapper)` would also route the planning logger and the lock-wait message through the wrapper. Both are Mill's own output, which the specification leaves on the console.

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

## The test command captures its own `System.out`, `System.err` and Scala `Console` writes by setting `SystemStreams.current` and `Console` around its body.

**Alternatives**

- `System.setOut` and `System.setErr` replace the streams of every thread in Mill's JVM, including other commands' and the daemon's.
- Leaving the test command's own streams uncaptured leaves their output outside the consolidated output, against the specification's Scope.
- Setting `SystemStreams.current` alone leaves Scala's `println` and `Console` writes going to the `Console` that Mill bound for the test command's task, so they never reach the capture.
- `SystemStreamsUtils.withStreams` around the body would also bind `os.Inherit` on the body's own thread, so a subprocess that the body starts would write through the test command's streams for the rest of the subprocess's life.

**Reasoning** Mill's process-wide `System.out` and `System.err` write to `SystemStreams.current`, which the plugin already sets to capture test discovery's writes. Setting `SystemStreams.current` and `Console` affects only the test command's thread and the threads started from it. Mill 1.3.1's executor runs each job that the test command's thread hands it under `SystemStreamsUtils.withStreams` of that thread's `Console`, so such work writes to the test command's streams too.

**Costs** Work that the body hands to Mill's task pool runs with `os.Inherit` bound to the test command's streams, so a subprocess that such work starts with `os.Inherit` has its output captured against the root while the consolidation is open, and shown on Mill's console otherwise. Anything Mill itself writes to `System.out`, `System.err` or `Console` in such work, outside a nested task's body, is captured against the root.

**Settled by**

- [Plan: Root output](https://github.com/jamesgorman2/scalatest/issues/369).
- per conversation

**See**

- `mill-plugin/plugin/src/org/scalatest/mill/MillWorkerLauncher.scala`, `MillWorkerLauncher.discover`.
- `com.lihaoyi:mill-core-exec_3:1.3.1`, `mill.exec.ExecutionContexts.ThreadPool.execute` and `mill.exec.TaskThreadContext.bind`.

---
