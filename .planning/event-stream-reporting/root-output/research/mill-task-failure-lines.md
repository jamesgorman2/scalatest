# Mill's per-task failure lines in the nested evaluation

This note covers, at Mill `1.3.1`, the release the plugin supports (`mill-plugin/README.md` § What it supports; `mill-plugin/.mill-version`):

- which lines Mill prints when a task of the test command's nested evaluation fails;
- whether the failure the plugin attaches to the module carries what those lines report, stack trace included;
- whether the plugin can tell those lines apart from task output.

Question: [Mill's per-task failure lines in the nested evaluation](https://github.com/jamesgorman2/scalatest/issues/371). Facts only; no design is chosen.

What Mill prints for a test run is in `.planning/event-stream-reporting/research/mill-command-lifetime.md` § 4.3, cited as `MCL`. That note reads Mill `1.1.10`; this one reads `1.3.1` and does not repeat it.

## Short answer

- **In the nested evaluation, Mill prints one failure line per failed named task: `[error] <task> task failed`.** It prints it because the plugin turns `failFast` off, whatever `--keep-going` says (§ 1.1). It prints nothing for a failed anonymous task, such as the plugin's module run or check task.
- **Mill does not print a formatted failure, or any stack trace, for a task of the nested evaluation.** `execute` returns the formatted failure in its result and prints nothing (§ 1.2). Mill prints a formatted failure only for the top-level evaluation, whose one failing task is the test command; its text is the test command's own message, such as `The tests of app.test failed` (§ 1.3).
- **Question 1: yes, for the lines Mill prints.** The attached failure holds `<task> <error>` for each failed task at or upstream of the module's task, which carries everything `<task> task failed` says (§ 2). It holds no stack trace, but Mill prints none to lose. Against the formatted failure that Mill would print at top level, the attached failure lacks the stack frames, the outermost exception's class name, a positioned failure's source snippet, and chained failures (§ 3).
- **Question 2: by text only, not by channel.** The line reaches the same call as the task's own stderr and `Task.log.error` lines, with the same task key, and the plugin's logger sees neither through a public method (§ 4). Its text is exactly `[error] ` plus the task's label plus ` task failed`, with `error` in Mill's error colour, written after the task's body has ended. A task that writes that text itself is indistinguishable.

## Sources

| Tag | Source | Version |
|---|---|---|
| `[mill]` | <https://github.com/com-lihaoyi/mill> | tag `1.3.1` (`e5e91a4fac1edbfa1c8c96a3cf1c5f474579132f`) |
| `[plugin]` | `mill-plugin/plugin/src/org/scalatest/mill/` in this repository | branch `feature/event-stream-reporting--root-output` at `c49498d5c` |
| `MCL` | `.planning/event-stream-reporting/research/mill-command-lifetime.md` | as committed |
| `EPS` | `.planning/event-stream-reporting/research/emitter-plugin-spike.md` | as committed |
| `MNMR` | `.planning/event-stream-reporting/research/mill-nested-module-run.md` | as committed |

Permalink base for `[mill]`: `https://github.com/com-lihaoyi/mill/blob/e5e91a4fac1edbfa1c8c96a3cf1c5f474579132f/`. Abbreviations:

- `GE` is `core/exec/src/mill/exec/GroupExecution.scala`.
- `EX` is `core/exec/src/mill/exec/Execution.scala`.
- `EI` is `core/eval/src/mill/eval/EvaluatorImpl.scala`.
- `UT` is `core/internal/src/mill/internal/Util.scala`.
- `PFX` is `core/internal/src/mill/internal/PrefixLogger.scala`.
- `ML` is `core/internal/src/mill/internal/MultiLogger.scala`.
- `RES` is `core/api/daemon/src/mill/api/daemon/Result.scala`.
- `XR` is `core/api/daemon/src/mill/api/daemon/ExecResult.scala`.
- `FRL` is `integration/dedicated/full-run-logs/src/FullRunLogsFailureTests.scala`.

Plugin files are named by file name under `[plugin]`. Nothing was run for this note; observed runs are those of `EPS` and `MNMR`.

## 1. What Mill prints when a nested task fails

### 1.1 `<task> task failed`

- After a task group's body has run and its file logger is closed, Mill writes `logger.error(s"$taskLabel task failed")` if any task of the group failed and `failFast` is off (`GE` lines 733–738).
- `taskLabelOpt` is `Some(terminal.toString)` for a named terminal (`GE` line 456) and `None` for any other (`GE` line 623). A failed anonymous task gets no line.
- The plugin evaluates every nested `execute` on an evaluator over a copy of `Execution` with `failFast` off (`MillTestCommandBuild.scala` lines 16, 37–41; `FailFastOffEvaluator.scala` lines 6–29). The line is therefore printed with or without `--keep-going`. `MCL` § 4.3 gives it only under `--keep-going`, which holds for a top-level evaluation. `MNMR` § 3.1 observed `[error] broken.test.compile task failed` under the copy.
- The plugin's per-module tasks, the check task and the module run task, are `Task.Anon` (`MillTestCommandBuild.scala` lines 46–79), so their failures print no such line. The lines come from named upstream tasks, such as `app.test.compile`.
- `PrefixLogger.error` renders it as `"[" + prompt.errorColor("error") + "] " + s` (`PFX` lines 83–89). The line Mill printed in its own test is `[error] compile task failed` (`FRL` line 55).

### 1.2 No formatted failure for a nested task

- A task that throws becomes `ExecResult.Exception`, and one that returns or throws a `Result.Failure` becomes `ExecResult.Failure`; neither is printed (`GE` lines 712–725).
- `EvaluatorImpl.execute` puts `Util.formatFailing(evaluated)` into the returned `Evaluator.Result` and prints nothing (`EI` lines 395–410).
- `EPS` § 2 observed that, with and without `--keep-going`, Mill printed no task failure for the nested tasks beyond `<task> task failed`, and that the command's own failure message followed Mill's final status line.

### 1.3 The formatted failure Mill prints at top level

- The top-level runner formats the failure of the evaluation with `Util.formatError` (`runner/daemon/src/mill/daemon/MillBuildBootstrap.scala` lines 784–785) and prints it to stderr (`runner/daemon/src/mill/daemon/Watching.scala` lines 49–51, 68).
- For the test command, that failure is `Result.Failure(failure.message)` (`TestCommand.scala` line 31), whose text for failed nodes is, for example, `The tests of app.test failed` (`TestCommandFailure.scala` lines 71–74). No nested task's failure is part of it.
- For reference, the shape `formatFailing` gives a failed task (`UT` lines 412–449), and `formatError` prints (`UT` lines 73–131, 133–163):
  - **Exception:** a line `[error] <task>`, then for each exception of the cause chain, outermost first, `<class>: <message>` and one `  <class>.<method>(<file>:<line>)` line per frame, cut where the stack meets Mill's own (`RES` lines 110–145). `FRL` lines 183–195 show it.
  - **`Result.Failure`:** `[error] <task> <error>`, or a file position and source snippet where the failure has a `path`, then any exception frames it holds, then each chained `next` failure in the same way (`RES` lines 50–56, 165–176). `FRL` line 57 shows `[error] compile Compilation failed`.

## 2. What the plugin attaches to the module

- The plugin reads each task's result from `executionResults.transitiveResults`, not from the formatted failure (`MillEvaluatedTasks.scala` lines 16–23).
- A failed task's error is (`MillEvaluatedTasks.scala` lines 37–41):
  - for `ExecResult.Failure`, its `msg`, stripped. `msg` is the top `Result.Failure`'s `error` only (`GE` lines 715, 718; `XR` lines 85–92);
  - for `ExecResult.Exception`, `ThrownException.errorOf`: the outermost message, or its class name where it has none, then `caused by <class>: <message>` for each cause, joined by `, ` (`ThrownException.scala` lines 9–13, 19–31). No stack frame is kept.
- A module task that did not succeed gets one line `<task> <error>` per failed task at or upstream of it, sorted by task name, an anonymous task's line being the error alone (`EvaluatedTasks.scala` lines 12–22; `FailedTask.scala` lines 3–10). The test command attaches that text with `addModuleFailure`: from the check (`TestCommandRun.scala` lines 97–98) or from the run where the module run was never entered (`TestCommandRun.scala` lines 129–144, 169–171).
- Where the module run was entered and threw, the attached failure is `ThrownException.errorOf` of what it threw, without a task name (`TestCommandRun.scala` line 172; `ModuleRun.scala` lines 24–34). Mill prints no `task failed` line for it, as the task is anonymous (§ 1.1).
- `WorkerRun` attaches its own worded failures for a worker that failed to start, ran outside the capture, or whose event log could not be read (`WorkerRun.scala` lines 42–46). Mill prints no failure line for these: they do not fail a task.

## 3. Comparison

| Case | Mill prints in the nested evaluation | Plugin attaches | Formatted failure, not printed for a nested task |
|---|---|---|---|
| Named task throws `RuntimeException("boom")` caused by `IOException("disk")` | `[error] <task> task failed` | `<task> boom, caused by java.io.IOException: disk` | `[error] <task>`, `java.lang.RuntimeException: boom` and its frames, `java.io.IOException: disk` and its frames |
| Named task fails with `Result.Failure("Compilation failed")` | `[error] <task> task failed` | `<task> Compilation failed` | `[error] <task> Compilation failed` |
| `Result.Failure` with `path` and `index` | `[error] <task> task failed` | `<task> <error>` | position, source snippet and `<error>` |
| `Result.Failure` with chained `next` failures | `[error] <task> task failed` | `<task> <top error>` | each chained failure |
| Anonymous task fails | nothing | the error, without a task name | as above, keyed by the anonymous task |

- Every line Mill prints in the nested evaluation is matched by the attached failure, which names the same task and adds its error.
- The attached failure lacks, against the formatted failure Mill does not print here: stack frames, the outermost exception's class name where it has a message, a positioned failure's source snippet, and chained `next` failures and any exception frames a `Result.Failure` holds.
- Compiler diagnostics are not part of the failure. They are the compile task's own output, written while it runs (`FRL` lines 36–54; `EPS` § 2).

## 4. Telling the lines apart from task output

- `Execution` gives each task a `PrefixLogger(logger0 = logger, …)` over the logger the plugin passes to `execute` (`EX` lines 289–295, 322; `MillTestCommandBuild.scala` line 39, `logger = ctx.log`).
- That `PrefixLogger`'s `streams` write each line through `prompt.logPrefixedLine(logKey, line, logToOut)` (`PFX` lines 47–56), and its `error` writes through `prompt.logPrefixedLine(logKey, "[error] " + s, false)` (`PFX` lines 83–89). `prompt` is `logger0.prompt` (`PFX` line 93).
- The task body's `Task.log` is a `MultiLogger` over that same `PrefixLogger` and the task's `FileLogger` (`GE` lines 668, 798–810). A task's stderr and its `Task.log.error` therefore reach the same `logPrefixedLine` call, with the same key and `logToOut = false`, as Mill's `task failed` line.
- Differences, all from the source:
  - **Text.** The line is exactly `[error] <terminal.toString> task failed`, `error` wrapped in the prompt's error colour (`GE` line 737; `PFX` line 86).
  - **Time.** It is written after the group's body has returned and its file logger is closed (`GE` lines 733–738), so no output of that task follows it.
  - **Log file.** It goes to `logger`, not `multiLogger`, so it is not in the task's `.log` file (`GE` lines 668, 737).
- The plugin's own logger is never called with `error` for it: `PrefixLogger.error` calls `logger0.prompt.logPrefixedLine` directly. The only point where the plugin's code sees both it and task output is `Logger.prompt.logPrefixedLine`, and `Logger.prompt` is `private[mill]` (`MCL` § 4.2, § 7). Over `ctx.log`, `MultiLogger.prompt` passes the call to both its loggers' prompts (`ML` lines 42–69).
- *Inferred:* a task that writes `Task.log.error("<its own label> task failed")` produces the same bytes, at the same call, with the same key. Matching the text cannot tell that line from Mill's.

## 5. What is not known

- Whether a future Mill release keeps the `task failed` wording, or its condition on `failFast`. Neither is part of a documented API.
- Nothing was run against `1.3.1` for this note beyond what `MNMR` § 3.1 records.
