# On Mill 1.3.1, where and by which route can `scalatest/test` redraw a line of progress output in place?

This note covers which platforms, terminals and settings let the exclusive command `scalatest/test` rewrite one line of progress output while the modules' tests run in an evaluation nested inside it. The line must not erase Mill's own output or be erased by it. It holds observations and options only; no design is chosen. It serves [Progress output on Mill's console](https://github.com/jamesgorman2/scalatest/issues/513).

Earlier notes, all observed on Mill 1.1.10:

- `.planning/event-stream-reporting/research/nested-prompt-console.md`, cited as `NPC`.
- `.planning/event-stream-reporting/research/mill-command-lifetime.md` § 4, cited as `MCL`.
- `.planning/event-stream-reporting/research/emitter-plugin-spike.md` § 8, cited as `EPS`.

## Short answer

- **A line in Mill's own prompt works wherever Mill draws its prompt.** That is where the ticker is on and Mill's client process has a console of known size. It was observed on Linux and on Windows, under the daemon and `--no-daemon`. macOS was not observed; its code path in Mill is the same as Linux's.
- **`Task.log.ticker` alone does not work with the plugin as built.** The command does have a prompt line, and `ticker` draws on it. The end of the first nested evaluation removes the line, and the plugin runs two: its module checks, then the tests (§ 3.1).
- **Three prompt routes held through both evaluations** (§ 3.2). Each wraps the logger that the plugin already passes to `Evaluator.execute`, and each needs `private[mill]` members:
  - add the command's own line again each time Mill clears the prompt;
  - add a separate line that belongs to no task;
  - put the progress in Mill's header line.
- **One route needs no `private[mill]` member:** `ticker` on the log of each module's test task. It shows only while such a task runs, once for each module that is running (§ 3.3).
- **`\r` works cleanly only on a terminal where Mill's prompt could be live but is kept paused.** Pausing it hides Mill's own progress for the whole evaluation. With the prompt live, Mill erases a raw `\r` line at each redraw (§ 4).
- **Nothing redraws in place under `--ticker false` except `\r`.** There, any whole line that Mill writes leaves the tail of the longer progress line behind it (§ 4.4).
- **Nothing redraws in place in a file, a pipe or a CI log.** Mill prints its whole prompt once every 60 s instead. A progress line in the prompt is printed with it (§ 5).
- **As built, Mill's header and task lines still show** while `scalatest/test` runs under a terminal (§ 2).

## The matrix

Cells: **works**, **partly** (drawn in place, but erased for part of the run, or its tail stays behind other output), **no**, or **not determined**. The letter gives the basis: **O** observed, **S** read from source, **I** inferred.

The routes:

- **Ticker:** `Task.log.ticker` alone.
- **Prompt:** the command's line added again, a separate line, or the header (§ 3.2). They gave the same result in every cell where more than one was run.
- **Module ticker:** `ticker` on each module's test task (§ 3.3).
- **Log `\r`:** `\r` through `Task.log.streams.out`.
- **Raw `\r`, live:** `\r` written to the command's raw stream while Mill's prompt is live.
- **Raw `\r`, paused:** the same, with Mill's prompt kept paused.

| Platform and setting | Ticker | Prompt | Module ticker | Log `\r` | Raw `\r`, live | Raw `\r`, paused |
|---|---|---|---|---|---|---|
| Linux terminal | no, O | works, O | works, O | partly, O | partly, O | works, O |
| macOS terminal | no, I | works, I | works, I | partly, I | partly, I | works, I |
| Windows pseudo-console: cmd, PowerShell, Git Bash | no, O | works, O | works, O | partly, O | partly, O | works, O |
| Git Bash MinTTY, default | no, O | works, O | works, O | partly, O | partly, O | works, O |
| Git Bash MinTTY, `MSYS=disable_pcon` | no, O | no, O | no, I | partly, O | partly, O | partly, O |
| VS Code terminal | no, I | works, I | works, I | partly, I | partly, I | works, I |
| IntelliJ terminal tool window | not determined | not determined | not determined | not determined | not determined | not determined |
| CI log, file or pipe | no, O | no, O | no, I | no, O | no, O | no, I |
| Any terminal, `--ticker false` | no, O | no, O | no, S | partly, O | partly, O | same as live, S |
| Terminal reporting a size of 0 by 0 (Linux) | no, I | no, O | no, I | not determined | partly, O | works, O |

- `--ticker true` gave the same result as the default, which is on (§ 1.2).
- The daemon and `--no-daemon` gave the same result in every cell where both were run. `MSYS=disable_pcon` was run under `--no-daemon` for raw `\r`, paused, only.
- PowerShell and Git Bash under a pseudo-console were run for the command's line and the header only. Their other cells follow from cmd.
- **Works** under a raw `\r` route holds only for text no wider than the terminal (§ 4.5).
- **Where nothing works in place**, § 5 says what the console shows.

## Sources

| Tag | Source | Version |
|---|---|---|
| `[mill]` | <https://github.com/com-lihaoyi/mill> | tag `1.3.1` (`e5e91a4fac1edbfa1c8c96a3cf1c5f474579132f`) |
| `[nt]` | `io.github.alexarchambault.native-terminal:native-terminal-no-ffm`, sources jar, the version `[mill]` uses (`mill-build/src/millbuild/Deps.scala` line 229) | `0.0.9.1` |
| `[jdk]` | <https://docs.oracle.com/en/java/javase/22/docs/api/java.base/java/io/Console.html> | 22 |
| `[vscode]` | <https://code.visualstudio.com/docs/terminal/advanced> | as read on 2027-01-01 |

Permalink base: `https://github.com/com-lihaoyi/mill/blob/e5e91a4fac1edbfa1c8c96a3cf1c5f474579132f/`. Paths are relative to the `[mill]` root:

- `EX` is `core/exec/src/mill/exec/Execution.scala`.
- `GE` is `core/exec/src/mill/exec/GroupExecution.scala`.
- `PL` is `core/internal/src/mill/internal/PromptLogger.scala`.
- `PLU` is `core/internal/src/mill/internal/PromptLoggerUtil.scala`.
- `PFX` is `core/internal/src/mill/internal/PrefixLogger.scala`.
- `LBO` is `core/internal/src/mill/internal/LineBufferingOutputStream.scala`.
- `LOG` is `core/api/daemon/src/mill/api/daemon/Logger.scala`.
- `MAIN` is `runner/daemon/src/mill/daemon/MillMain0.scala`.
- `MPL` is `runner/launcher/src/mill/launcher/MillProcessLauncher.scala`.
- `RPC` is `runner/launcher/src/mill/launcher/DaemonRpc.scala`.
- `UTIL` is `core/constants/src/mill/constants/Util.java`.

## 1. How Mill decides what to draw

### 1.1 What was run

The prototype is on branch `prototype/progress-in-place`, in `.planning/event-stream-reporting/prototype-progress-in-place/`. Its `results/summary.txt` has one line per run.

- **It is the real plugin.** A copy of `mill-plugin/plugin/src/` at `e5de58fd8` is compiled into the build and patched at three points. `scalatest/test` runs three modules of two suites, each suite of twelve 500 ms tests, in real test workers.
- **The progress is a counter, not the plugin's counts.** A thread in the command shows a new value every 200 ms by the route under test. Most runs also write a whole line through `Task.log` every second, to stand for other output.
- **Terminals:**
  - Linux: `script` on Ubuntu 24.04 under WSL 2.
  - Windows pseudo-console (ConPTY): through `pywinpty`, on Windows 11.
  - MinTTY 3.8.1: a hidden window with `--log`.
- **Measure.** Each recording was replayed through `pyte`, and the screen was read every 250 ms while the command's evaluations ran. A snapshot is **current** if it shows a value at least as new as the one set 350 ms earlier.
- **No whole line was lost.** Every `Task.log` line written in the 161 runs was found in the final rendering, except the 14 of the two runs whose stdout was redirected to a file.

### 1.2 The conditions for a live prompt

- **The ticker is on.** `--ticker` sets it, and the default is on (`MAIN` lines 222–227).
- **The console width is known.** `isInteractive()` is `termDimensions._1.nonEmpty` (`PL` line 47). Mill redraws every 100 ms if it is, and otherwise prints the prompt every 60 s (`PL` lines 87–95; `PLU` lines 16, 26).
- **The prompt is not paused** (`PL` line 93). Mill pauses it for an exclusive command's body (`GE` lines 1007–1009). Each nested `executeTasks` unpauses it for its duration, through the logger passed to it (`EX` line 137).

### 1.3 How the width is found

- **The client finds it, not the daemon.** The daemon asks the client over RPC (`MAIN` lines 733–744; `RPC` lines 48–51, 91–92, 149–153). Under `--no-daemon` the one process asks itself.
- **There must be a console.** `getTerminalDims` returns no size if `Util.hasConsole()` is false (`MPL` line 308). `hasConsole` is `System.console()`, and its `isTerminal` where the JVM has that method (`UTIL` lines 52–66). `[jdk]` gives `isTerminal` as "the value equivalent to calling `isatty(stdin/stdout)` on POSIX platforms, or whether standard in/out file descriptors are character devices or not on Windows".
- **The size comes from standard output.** `[nt]` uses `TIOCGWINSZ` on file descriptor 1 on Linux and macOS (`UnixTerm.getSize`), and `GetConsoleScreenBufferInfo` on Windows (`WindowsTerm.getSize`). If that throws, Mill runs `tput`; if `tput` does not work, it assumes 78 by 24 (`MPL` lines 309–319).

Observed with one stream redirected inside a terminal:

| Redirected | Linux | Windows pseudo-console |
|---|---|---|
| stdout | not interactive | not interactive |
| stdin, from `/dev/null` or `NUL` | not interactive | interactive |
| stderr | interactive | interactive |

With stderr redirected, Mill writes its live prompt, escape sequences included, into the file, because the prompt goes to stderr (`PL` lines 434, 443).

### 1.4 How code in the Mill process can tell

- **The daemon's own console says nothing.** `System.console()` was null and `mill.constants.Util.hasConsole()` was false in the daemon in every run. Under `--no-daemon` they describe the user's console.
- **`PromptLogger` holds the answer.** The prototype followed `Task.log` through `MultiLogger.logger1` and `PrefixLogger.logger0` to the `mill.internal.PromptLogger`. It then read these by reflection:
  - `isInteractive()`, a public method (`PL` line 47);
  - `termDimensions`, a private field holding the width and height (`PL` line 43).
- **They were right in every run**, under the daemon and `--no-daemon`. They are also set under `--ticker false`, because the constructor asks once (`PL` line 45). The thread that asks again every 100 ms does not run there (`PL` lines 75, 84), so a later resize is not seen (S).
- **`Task.log.prompt.colored` is not a reliable sign.** It is true for a console, but `--color` and `FORCE_COLOR` also set it, and `NO_COLOR` clears it (`MAIN` lines 174–179).
- **`Task.log.prompt.enableTicker` gives the ticker setting** (`LOG` line 203). It was true for redirected output too.
- **Not tried:** `mill.api.daemon.LauncherSubprocess` runs a command on the client with inherited streams and returns its exit code (`RPC` lines 105–128). A command that tests for a terminal could report through it (I).

## 2. What the console shows today

With the plugin as built, under a terminal, Mill's header and its task lines show throughout the nested evaluations. They were missing only at the start, between the two evaluations and at the end. From a Windows pseudo-console, 160 by 40, the header's path shortened here:

```
409/412+, 3+ left] C:\...\mill.bat scalatest/test a.test b.test c.test 9s
1-410] Task.Anon@4c2549b8(org.scalatest.mill.modules.SelectedModule.Impl#Runnable#testRun) 5s
1-410-0] 4s
1-410-1] 4s
```

- The module's line names an anonymous task, not the module. The lines under it are its test workers, without a class name, because `TickerDroppingLogger` drops that.
- The header showed in 135 of 139 snapshots on ConPTY, 127 of 134 on MinTTY and 59 of 67 on Linux.
- `CapturingLogger` stops nested tasks' output but forwards the rest of the prompt's calls, so it does not hide the prompt (`mill-plugin/plugin/src/mill/scalatest/CapturingLogger.scala` lines 26–42).
- Mill also prints the command's name once, as `1] org.scalatest.mill.ConsolidatedScalatestModule/test` (`GE` line 1006).

## 3. Routes through Mill's prompt

Current snapshots, at 160 by 40 with the ticker on. Each cell also gives the number of runs.

| Route | Linux | ConPTY | MinTTY |
|---|---|---|---|
| `Task.log.ticker` alone | 5%, 2 | 6%, 2 | 4%, 2 |
| Command's line added again | 86%, 6 | 92%, 9 | 94%, 3 |
| Separate line | 87%, 5 | 93%, 5 | 92%, 2 |
| Header | 89%, 6 | 94%, 9 | 94%, 3 |
| Module's test task ticker | 78%, 2 | 87%, 2 | 87%, 2 |

The snapshots that were not current fell mainly at the start, between the two evaluations and at the end, when the prompt is paused. A new prompt line also stays blank for its first 250 ms (`PLU` lines 34, 117–119). The Linux runs were about half as long, so the same gaps weigh more. No run left a progress line or a stale header on the screen or in the scrollback.

### 3.1 `Task.log.ticker` alone

- **The command has a prompt line.** Every task's logger is wrapped in `withPromptLine`, exclusive or not (`EX` lines 289–298). For an exclusive command, `noPrefix` only affects the prefix (`PFX` lines 26–29, 40–42).
- **`ticker` sets that line's detail** (`PFX` line 91).
- **Each nested evaluation ends by clearing every prompt line** (`EX` line 452; `PL` lines 145–147, 576). A later `ticker` call then does nothing, because it only updates a line that exists (`PL` lines 579–581).
- **Observed:** the value showed from about 0.5 s to 1.5 s, during the module checks, and never while the tests ran. In a run on MinTTY it never showed.

### 3.2 The three routes that held

Each uses a logger that wraps `Task.log` and overrides members of its prompt. `CapturingLogger` was built over that wrapper, as it now is over `Task.log`.

| Route | What it does | Members it needs |
|---|---|---|
| Command's line added again | After `clearPromptStatuses`, sets the command's line again. Shows progress with `Task.log.ticker`. | overrides `clearPromptStatuses`; calls `setPromptLine`, `setPromptDetail`; reads `logKey`, `message` |
| Separate line | The same, for a line with the empty key and no message. Shows progress with `setPromptDetail`. | overrides `clearPromptStatuses`; calls `setPromptLine`, `setPromptDetail` |
| Header | Puts the progress before Mill's text in each header, and sets the header again at each new value. | overrides and calls `setPromptHeaderPrefix` |

All are `private[mill]` (`LOG` lines 43–89, 182–190). The plugin already overrides each of these prompt members in `mill.scalatest.DelegatingPrompt`.

What each looks like at 160 columns:

```
1] org.scalatest.mill.ConsolidatedScalatestModule/test 14s NTS#0077 Suites: 2 of 6 completed. Tests: 77 of 72 run: succeeded 77, failed 0
 6s NTS#0037 Suites: 2 of 6 completed. Tests: 37 of 72 run: succeeded 37, failed 0
NTS#0037 Suites: 2 of 6 completed. Tests: 37 of 72 run: succeeded 37, failed 0 | 409/412+, 3+ left] C:\Users\james\AppData\Loc.../test a.test b.test c.test 10s
```

**Width.** Mill cuts each line to the console width less one, and removes text from the middle (`PLU` lines 96, 122–124, 159–186). At 80 columns the 80-character progress text became:

| Route | At 80 columns |
|---|---|
| Command's line | `1] org.scalatest.mill.ConsolidatedScalatestModule/test 5s NTS#0030 ... failed 0` |
| Separate line | ` 5s NTS#0030 Suites: 2 of 6 completed. T...30 of 72 run: succeeded 30, failed 0` |
| Header | `NTS#0030 Suites: 2 of 6 completed. Tes... 30, failed 0 \| 409/412+, 3+ left]  7s` |

**Height.** Mill draws at most a third of the height, less one, in task lines (`PLU` lines 98, 139–144). Lines are sorted by key (`PL` lines 531–532; `PLU` lines 198–209). The empty key sorts first and the command's `1` sorts before `1-<n>`, so both stayed the first task line at 24 rows. The header is outside the limit.

**Seconds.** Mill puts the line's age before the detail (`PLU` lines 121–126), so the separate line starts with a space and the seconds.

**After the evaluation.** The prompt is paused and erased, so the last progress value does not stay on the screen.

### 3.3 `ticker` on each module's test task

- The module's test task is not exclusive and has its own line (`1-410]` in § 2). `Task.ctx().log.ticker` in its body shows there. `ticker` is public (`LOG` line 162).
- It did not show during the module checks, or before a module's test task started.
- With three modules running, the same progress showed on three lines. Showing it on one line needs a choice of module, and that module can end first (I).
- The task's name leaves little room: at 160 columns the progress text was already cut.
- Its key is not the first, so on a short terminal the height limit can hide it (I).

## 4. Routes that write `\r`

Current snapshots at 160 by 40, in two runs each unless the cell says otherwise. In these runs a whole line was written every second. It replaces the progress until the next value, up to 200 ms later.

| Route | Linux | ConPTY | MinTTY |
|---|---|---|---|
| Log `\r`, prompt live | 66% | 53% | 44% |
| Raw `\r`, prompt live | 76% | 58% | 58% |
| Raw `\r`, prompt paused | 77%, 5 runs | 78%, 5 runs | 75% |
| Raw `\r`, prompt paused, no whole lines written | 34 of 35, 1 run | 32 of 33, 1 run | not run |
| Log `\r`, `--ticker false` | 87% | 80% | not measurable |
| Raw `\r`, `--ticker false` | 78% | 77% | 76% |

MinTTY's `--log` held output back until an escape sequence arrived: the same text was logged on time with `ESC[K` and in 999-byte blocks without it. So the log cannot time `\r` output that has no escape sequence.

### 4.1 Through `Task.log.streams.out`

- A lone `\r` ends a line (`LBO` lines 45–54), so each value is written at once, prefixed `1] `. `ESC[K` is stripped, because only colour sequences are kept (`PL` lines 237–246).
- **It hides Mill's header.** Mill erases its prompt before writing the text, and draws it again only after text that ends in `\n` (`PL` lines 470–478, 484–495). The next timed redraw then covers the progress. The screen alternated between Mill's header and the progress: on Linux the header showed in 18 of 66 snapshots.

### 4.2 Raw, with the prompt live

- The raw stream is `SystemStreams.current` when the command's body starts (`GE` lines 977–978). It does not pass through the prompt's pipe or its lock.
- The text sits on the empty line under the prompt. Each redraw moves up from there and ends by clearing to the end of the screen (`PL` lines 419–444), so it erases the text until the next write.
- Mill's prompt was not damaged while the text fitted the width and had no line feed. `EPS` § 8.2 saw damage from raw lines that ended in a line feed.

### 4.3 Raw, with the prompt paused

- The wrapper's `withPromptUnpaused` runs its body without unpausing, so the prompt stays paused through the nested evaluation. That member is `private[mill]` (`LOG` line 193).
- **Mill's header and task lines do not show at all:** 0 snapshots in every run.
- Whole lines through `Task.log` stayed clean, because Mill clears to the end of each line it writes (`PL` line 495).

### 4.4 Under `--ticker false`, or where Mill sees no terminal

- Mill writes whole lines without clearing the rest of the row (`PL` lines 273, 496–498). A whole line shorter than the progress leaves its tail, on every platform and by every `\r` route. The same happens under `MSYS=disable_pcon` with the ticker on:

  ```
  NTL 0001 a whole line through Task.logts: 6 of 72 run: succeeded 6, failed 0
  ```

- The plugin captures its nested tasks' output, so such lines come only from elsewhere: Mill itself, or a write through `Task.log`.
- Under `--ticker false`, `withPromptPaused` and `withPromptUnpaused` do nothing to the prompt (`PL` line 375), so pausing makes no difference.

### 4.5 Text wider than the terminal

Mill does not cut `\r` text. At 60 columns the 80-character text wrapped, and `\r` returned only to the start of its last row:

- with the prompt paused, 77 progress rows were left behind in one run;
- with the prompt live, 46 stale copies of Mill's header were left behind as well.

A `\r` route therefore needs the width (§ 1.4) and must cut its own text.

## 5. Where nothing works in place

| Setting | What the console shows |
|---|---|
| CI log, file or pipe, ticker on | Mill's title and the command's name at the start. Then, on stderr, the whole prompt as plain lines each 60 s. Then the final header. |
| The same, with `\r` text | Every value, one after another, in the same line of the file. |
| MinTTY with `MSYS=disable_pcon` | As for a file: Mill sees a pipe. `\r` still redraws, because MinTTY is a terminal, with the tails of § 4.4. Mill's own state is the same as for a file: no known width. |
| `--ticker false` | No prompt, no prefix, and only the lines that tasks write. |
| Terminal reporting 0 by 0 | Mill treats 0 as a known width, so it draws a live prompt of empty lines (S: `MPL` line 310; `PLU` lines 96, 173–175). No header, task line or progress showed. |

- **The 60 s print holds the progress line** by each of the three routes in § 3.2. Observed in Linux runs of 67 s with stdout and stderr sent to files:

  ```
  409/412+, 3+ left] ./mill.sh scalatest/test a.test b.test c.test 60s
   57s NTS#0304 Suites: 2 of 6 completed. Tests: 304 of 72 run: succeeded 304, failed 0
  ```

- A run shorter than 60 s prints none.
- With no known width, Mill assumes 99 columns by 25 rows (`PLU` lines 8–9), so it still cuts the text.

## 6. Platforms not observed

- **macOS (S, I).** The prompt code has no branch for the operating system (`PL`, `PLU`). Console detection and size take the same path as Linux (§ 1.3).
- **VS Code (I).** `[vscode]` says "VS Code uses ConPTY on supported Windows versions", which is the pseudo-console observed here. For macOS and Linux it says only that the terminal uses a "pseudoterminal". What its window draws was not observed.
- **IntelliJ.** JetBrains' terminal page (<https://www.jetbrains.com/help/idea/terminal-emulator.html>) does not say how the shell is attached. If it is a pseudo-terminal, the results for that platform apply (I). A quick check is any Mill command there: a prompt that redraws means the prompt routes work. The Run tool window was not determined either.
- **Windows Terminal and the classic console window.** The bytes sent through a pseudo-console were observed; the windows' own drawing was not.
- **CI services.** Redirected output stood for them. A CI step that is given a pseudo-terminal would behave as a terminal (I).

## 7. Against the existing decision and learnings

- **`.planning/event-stream-reporting/decisions/capture-and-console.md`, "Progress output is a summary of the number of suites and tests expected to run…":**
  - It says the summary survives when the nested evaluation logs through the command's `Task.log`. On 1.3.1 the plugin's logger does so, and the summary still goes, because the plugin runs two evaluations. `NPC` observed one.
  - It gives lost `Task.log` lines under Windows pseudo-consoles as a cost. None was lost here (§ 1.1).
  - It gives the prefix `1-<n>]` on nested tasks' console lines as a cost. `CapturingLogger` now stops those lines; the keys still show in the prompt's task lines.
  - It rejects pausing the prompt because `withPromptPaused` is `private[mill]`. The paused route here needs `withPromptUnpaused`, which the plugin already overrides.
- **`.docs/learnings/mill-build-tooling.md`, 2026-11-26:** "An exclusive command gets no prompt line. A `ticker` call on its logger prints nothing, even inside a nested `Evaluator.execute`" is wrong. The line exists and `ticker` draws on it, until the first nested evaluation ends (§ 3.1). With no terminal the first print is at 60 s, by when the line has normally gone. That explains what the learning saw (I).
- **The same file, 2026-11-18:** "without a terminal, Mill prints no prompt" holds only for a run shorter than 60 s (§ 5).
- **`NPC` § 2.2 and § 4, and `MCL` § 4.2,** on sorting, the height limit, the 250 ms delay and the clearing at the end of `execute`, hold on 1.3.1.

## 8. Not determined

- macOS, and the windows of Windows Terminal, VS Code and IntelliJ (§ 6).
- When MinTTY shows `\r` text that has no escape sequence (§ 4).
- A terminal whose size changes during the run.
- `--watch`, BSP, other goals on the same command line, and several Mill clients sharing one daemon.
- Rates faster than one value each 200 ms, and progress drawn from the plugin's real counts.
- Any width that Mill cannot find while a console exists, other than 0 by 0.
- Seven Linux daemon runs failed because the daemon ended or did not start, for example with "Mill daemon terminated unexpectedly". Four passed when run again after a 3 s wait, and the three 67 s runs passed under `--no-daemon`. The daemon probably ended with the previous run's pseudo-terminal, which would be a fault of the harness (I).
- Mill versions other than 1.3.1. The routes in § 3.2 and § 4.3 rest on `private[mill]` members and on `mill.internal` behaviour.
