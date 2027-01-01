# Decisions: capture and the console

Decisions behind `../SPECIFICATION.md` on what is captured from each run and how the console is shared with Mill, oldest first.

## What a run's processes write to stdout and stderr is captured and shown with the run's results.

**Alternatives**

- Streaming it to the console shows it as it is written, but it interleaves across runs, which is the problem this epic addresses.
- Writing it to a file for each run keeps the consolidated output to what came in the test event log, but separates a crash message from the run it explains.
- Discarding it loses the only account of some runs that did not complete.

**Reasoning** A JVM or native-code message is often the only explanation of a run that did not complete, and the run's results are where a reader looks for it. Capturing everything also means no run prints for itself, so nothing interleaves.

**Costs** What a run's processes write reaches the console only with the human-readable output, once every run has ended, not as they write it.

**Settled by** [Under the plugin, what happens to each run's own reporter output and raw worker output?](https://github.com/jamesgorman2/scalatest/issues/23).

---

## Under `scalatest/test`, Mill's own console results for a module's tests are replaced by the consolidated output.

**Alternatives** Leaving Mill's list of failed tests, its test progress and ScalaTest's end-of-run summary on the console does not need Mill's test task to change, but each speaks for one run and misleads when several runs are active.

**Reasoning** Progress output and human-readable output report every run of the command at once, so a second per-run account of the same results adds only repetition in another format (`../SPECIFICATION.md` R-044).

**Costs** The result of `scalatest/test` does not list the failed tests, so a tool reading Mill's failure report sees only that `scalatest/test` failed.

**Settled by** [Under the plugin, what happens to each run's own reporter output and raw worker output?](https://github.com/jamesgorman2/scalatest/issues/23).

---

## `../SPECIFICATION.md` R-040, R-097a and R-044 hold on every runtime, though meeting them needs Mill API that Mill does not keep stable.

**Alternatives**

- Holding only what Mill's stable API allows survives Mill releases, but its one route into a JVM worker's streams, a shim `testFramework`, takes only writes made through `System.out` and `System.err`, so JVM warnings, native code and child processes still write to the console.
- Relaxing R-040, R-097a and R-044 on the runtimes where taking a run's output is hardest leaves that output interleaved on the console, which is the problem this epic addresses.
- Running Mill's JVM test runner under a plugin `TaskCtx` with Mill's own logger takes each worker's streams but still shows that runner's progress (R-044).
- Passing the public `Logger.DummyLogger` as that `TaskCtx`'s `log` keeps that runner's progress off the console, but still evaluates Mill's own JVM test task, which passes the runner argument to Mill's discovery runner (R-072a; `architecture-running-tests.md` "The plugin runs a module's test discovery itself…").

**Reasoning** Without R-040, R-097a and R-044, the plugin adds a consolidated report beside the console output it was meant to replace. On the JVM with the module unchanged (R-092), the plugin drives Mill's test queue itself (`architecture-running-tests.md` "The plugin runs a module's test discovery itself…"), so none of Mill's code that draws the runner's progress runs (R-044).

**Costs**

- The plugin needs Mill API marked `@experimental` and, on the JVM, `@internal` API and reflection.
- On Scala.js and Native, the plugin evaluates Mill's test task under a `TaskCtx` that Mill did not build.
- The plugin compiles a launcher for each Native module (`architecture-running-tests.md` "Every Native test binary starts through a launcher…").
- A new Mill release may break these routes without a compile error, and the fix then needs a code change and a release of the fork.

**Settled by**

- [May the Mill plugin run a module's tests in place of Mill's test task?](https://github.com/jamesgorman2/scalatest/issues/38).
- [Can the plugin take a JVM worker's stdout and stderr when Mill runs a module's tests in parallel workers?](https://github.com/jamesgorman2/scalatest/issues/42).
- [Can the test command hold R-044 on the JVM when the module mixes in no plugin trait?](https://github.com/jamesgorman2/scalatest/issues/48).

**See**

- `../research/mill-worker-channels.md` § 2, § 5.
- `../research/emitter-plugin-spike.md` § 6.
- `../research/mill-parallel-worker-capture.md` § 3–6, § 8.
- `../research/js-native-channels.md` § 5, § 6.
- `../research/native-stdio-wrapper.md` § 3, § 5.
- `../research/mill-test-without-module-trait.md` § 5–6.
- `../research/mill-runner-progress-without-trait.md` § 3–7.

---

## Test output and worker output are told apart by their source, not by the route or thread of the write that captures them.

**Alternatives** Defining test output by write route and thread makes a test's `println` test output, but not the same line from a pool thread the test uses, or through a C `printf` on Native.

**Reasoning** A reader means by test output what the suite, scope or test wrote, however it was written. Routes and thread rules then decide only which node output is captured against (`../SPECIFICATION.md` R-097b).

**Costs** A C `printf` in a Native test, and the output of concurrent async tests on Scala.js, are test output yet land on a broader node than the one that wrote them.

**Settled by** [What do the capture requirements hold where a write cannot be caught, tied to one node, or kept off the console?](https://github.com/jamesgorman2/scalatest/issues/33).

**See** `../research/js-native-structure-and-capture.md` § 4.2.

---

## Progress output on the console is a line of counts in Mill's own prompt where Mill draws a live prompt, and whole lines of counts everywhere else (`../SPECIFICATION.md` R-089, R-090a, R-090c, R-091).

**Alternatives**

- `Task.log.ticker` alone needs only public API, but each nested evaluation ends by clearing every prompt line, and `scalatest/test` runs two nested evaluations: its checks, then the tests.
- `ticker` on the log of each module's test task needs only public API, but repeats the counts on the line of every running module and does not show any counts until a module's tests start.
- Putting the counts in Mill's header leaves them less room, because Mill's own text shares that line.
- A counts line rewritten with a carriage return while Mill's prompt is live is erased each time Mill redraws the prompt.
- A stream of single characters written while Mill's prompt is live is erased each time Mill redraws the prompt.
- A counts line rewritten with a carriage return while Mill's prompt is paused stays on the screen, but hides Mill's own progress for the whole evaluation.
- Requiring Mill's `--ticker false` makes the user pass it on every command, since the plugin cannot set it.
- Whole lines on every console do not give a live sense of a long run's progress.
- Leaving the line to Mill's prompt on every console shows nothing under `--ticker false` and, in a file, a pipe or a CI log, one copy of the prompt on stderr every 60 s.

**Reasoning** Mill redraws its prompt in place, and clears and redraws it around whole lines, so a line in the prompt neither erases Mill's output nor is erased by it. Keeping the line after Mill clears it needs a logger that overrides `private[mill]` prompt members, which the plugin's loggers already do, so the route does not add a new kind of dependency. Mill draws a live prompt only where its ticker is on and its client has a console of known width. Anywhere else nothing redraws in place cleanly, so whole counts lines are the only progress a reader can follow.

**Costs** Mill cuts the middle out of a line that is wider than the console, hides one of its task lines on a short terminal to make room for the line, and clears the line when an evaluation ends, so the final counts have to be written as a whole line to stay on the screen. The route rests on `private[mill]` members and on prompt behaviour in `mill.internal`, outside Mill's compatibility promise, and was not observed on every terminal (`../research/mill-1.3.1-progress-in-place.md` § 6).

**Settled by** per conversation

**See**

- `../research/mill-1.3.1-progress-in-place.md` § The matrix, § 3–5.
- `../research/nested-prompt-console.md` § 2.2.

---

## Mill's line `[error] <task> task failed` for a task that `scalatest/test` runs is dropped, neither shown on the console nor captured (`../SPECIFICATION.md` R-170).

**Alternatives**

- Capturing each line against the task's node repeats the failure that `scalatest/test` already attaches to the module. That failure names the same task and adds its error.
- Leaving each line on Mill's console puts it among Mill's progress lines and outside the consolidated output. This epic exists to keep output out of Mill's console.

**Reasoning** Each line reports only that a named task failed. `scalatest/test` attaches a failure to the module whose check or tests the failed task stopped. That failure names the task and holds its error. Dropping Mill's line therefore loses nothing that the consolidated output does not already hold.

**Costs** A task that writes the exact text of Mill's line itself loses that line. A reader of Mill's console no longer sees which task failed until the consolidated output is written.

**Settled by** [Mill's per-task failure lines in the nested evaluation](https://github.com/jamesgorman2/scalatest/issues/371).

**See** `../research/mill-task-failure-lines.md` § 2, § 3.

---

## While the consolidation is open, what Mill writes to standard output or standard error on `scalatest/test`'s own thread, or in work that the thread hands to Mill's task pool, is captured against the root (`../SPECIFICATION.md` R-050a).

**Alternatives**

- Leaving `scalatest/test`'s own writes on `scalatest/test`'s own thread and its pool work uncaptured keeps Mill's output on the console, but leaves `scalatest/test`'s own output outside the consolidated output (`../SPECIFICATION.md` R-097a).
- Telling Mill's writes apart from `scalatest/test`'s own is impossible: both reach the same `System.out`, `System.err` and `Console` on the same threads.

**Reasoning** Capturing `scalatest/test`'s own output on `scalatest/test`'s own thread and its pool work captures everything written there. The root is the only node that `scalatest/test`'s own output can be tied to.

**Costs** What Mill writes to standard output or standard error on `scalatest/test`'s own thread and its pool work leaves Mill's console and appears only under the root, once the consolidated output is written.

**Settled by** per conversation

**See** `OutputCapture.root` in `mill-plugin/plugin/src/org/scalatest/mill/output/OutputCapture.scala`. It runs the body of `scalatest/test` under Mill's `SystemStreamsUtils.withStreams`, which binds `System.out`, `System.err`, Scala `Console` and `os.Inherit` for the thread of `scalatest/test` and for the work that thread hands to Mill's task pool.

---
