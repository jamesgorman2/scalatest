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

**Costs** A task that writes that exact text itself loses the line. A Mill release that rewords the line puts it back in the captured output with no error.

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

## Mill's test runner writes through the module run task's own log, with its ticker dropped.

**Alternatives**

- The test command's own logger, which Mill's test runner writes through without this feature, reaches Mill's prompt without passing through `CapturingLogger`, so its lines are never captured.
- A logger bound to the module, writing its lines straight to `TaskOutputCapture`, needs its own line splitting and its own log-level check, which would give the log-level rule a second owner.

**Reasoning** Through the run task's log, Mill's test runner's lines take the path every other nested line takes: `TaskNodes` places them, `NestedTaskLines` builds them, and Mill applies the log level. Dropping the ticker keeps test class names off the console, which is what the test command's own logger achieved.

**Costs** A line that reaches the console after the consolidation ends carries the anonymous run task's prefix, not the test command's. Any progress detail that Mill's test runner sets is lost from the prompt.

**Settled by** [Plan: Root output](https://github.com/jamesgorman2/scalatest/issues/369).

**See** `.docs/learnings/mill-build-tooling.md`, learning of 2026-11-26.

---

## The test command captures its own `System.out`, `System.err` and Scala `Console` writes by setting `SystemStreams.current` and `Console` around its body.

**Alternatives**

- `System.setOut` and `System.setErr` replace the streams of every thread in Mill's JVM, including other commands' and the daemon's.
- Leaving the test command's own streams uncaptured leaves their output outside the consolidated output, against the specification's Scope.
- Setting `SystemStreams.current` alone leaves Scala's `println` and `Console` writes going to the `Console` that Mill bound for the test command's task, so they never reach the capture.

**Reasoning** Mill's process-wide `System.out` and `System.err` write to `SystemStreams.current`, which the plugin already sets to capture test discovery's writes. Setting `SystemStreams.current` and `Console` affects only the test command's thread and the threads started from it, and Mill's executor runs each job under the `Console` of the thread that submitted it.

**Costs** A write to `System.out` or `System.err` from a thread that existed before the test command started, such as a thread of Mill's task pool, is not captured and reaches Mill's console.

**Settled by**

- [Plan: Root output](https://github.com/jamesgorman2/scalatest/issues/369).
- per conversation

**See** `mill-plugin/plugin/src/org/scalatest/mill/MillWorkerLauncher.scala`, `MillWorkerLauncher.discover`.

---
