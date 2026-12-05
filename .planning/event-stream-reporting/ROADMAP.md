# Roadmap - Event-stream test reporting for Mill

No feature is released before the epic is complete. Behaviour a feature leaves to a later one is undefined until that later feature, and a feature specifies it only where its own acceptance criteria need it.

## 18. Filtering characters on JSON output

The filtering characters on a `-fJ` argument omit nodes and messages from the JSON output that argument names. Builds on features 2 and 16.

- `c` omits succeeded tests, `x` ignored tests, `e` pending tests, `o` info, `m` markup and `r` pending scopes (R-127a).
- A scope whose children have all been omitted is itself omitted, applied recursively (R-127b).
- The characters apply only to the `-fJ` they are attached to: another `-f` or the `-o` of the same test command is unaffected (R-139)
- `-fJ` with no filtering characters writes all nodes.

Enables:

- `SPECIFICATION.md` R-127a and R-127b (on JSON output), R-138 and R-139 (filtering characters on a `-fJ`), R-028 (the tree less what filtering characters omit)
- `ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library (Write: the JSON writer)

Settles:

- Where a `-fJ`'s filtering characters are applied (`ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library, Write: the JSON writer does not take characters).
- Whether the JSON output records which filtering characters were applied, or that a node's `contents` had nodes or messages omitted (`../../mill-plugin/consolidated.schema.json` `$defs/testNode` and `$defs/message` are silent).
- Where the output captured against an omitted test or scope goes (R-127a and R-127b are silent; R-097b attaches output to the most specific identifiable node).
- Whether a scope is omitted when its tests and scopes are all omitted but a message remains in its `contents`, or output is captured against it (R-127b speaks of its children).
- Whether a suite, run node or module is omitted when everything beneath it is omitted (R-127b names scopes only).

Risks:

- `../../mill-plugin/consolidated.schema.json` `$defs/testNode` ("No node's outcome is rolled up from its children."): a reader rolling up a filtered tree counts only the nodes left.

## 19. Failed nodes

The consolidation decides, for every node, whether the node failed (R-046c). The test command's result, `--halt-on-failure` and the modules the test command's failure names all rest on that. A suite, scope or test that ran and has no closing event, other than a pseudo-suite, is reported as aborted, which fixes [A test with no recorded outcome in a completed run passes the test command](https://github.com/jamesgorman2/scalatest/issues/357).

- The JSON output shows, for each node, whether the node failed.
- The human-readable output marks each printed line of a failed node as failed, in red where it prints in colour.
- A run that reports that it completed while a suite, scope or test that ran in it, other than a pseudo-suite, has no closing event is aborted with reason *process failed*.

Epic requirements:

- R-046c A node fails if, and only if:
  - the node has a failing outcome;
  - an error, a compilation error included, is attached to the node; or
  - one of the node's children fails.
- R-095b A suite, scope or test that ran and has no closing event is reported as aborted, unless it is a pseudo-suite.
- R-102 A run is aborted with reason *process failed* where:
  - it does not finish;
  - it loses one of its processes; or
  - it reports that it completed while a suite, scope or test that ran in it, other than a pseudo-suite, has no closing event.
- R-148 The JSON output shows, for each node, whether the node failed.
- R-149 Human-readable output marks each printed line of a failed node as failed.
- R-127b Human-readable and JSON output omit a scope that has not failed when all its children have been omitted by filtering characters or by this rule.

Enables:

- `ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library (Add a process that ended before any run existed in it: its failure; Read the consolidation state; Read the modules that failed the test command; Read the root: whether the root and each module failed), `ARCHITECTURE-MODULES.md` § Consolidation library (Runs that do not complete; Consolidation: whether each node failed, and R-095a and R-095b on every run once its event stream has ended; Writers: whether each node failed)
- `../../mill-plugin/consolidated.schema.json` `$defs/testNode`, `outcome` (a node that ran with no closing event is aborted, whether or not it has a `SuiteStarting`, `ScopeOpened` or `TestStarting` event), and `$defs/run`, `reason` (*process failed* on a run that loses a process or reports that it completed while a node that ran in it has no closing event, not only on a run that does not finish)

Settles:

- How the human-readable output marks a failed node's line where the `w` formatting character is given (R-149).
- How `../../mill-plugin/consolidated.schema.json` and `../../mill-plugin/JSON.md` record whether a node failed (R-148).

## 17. A module that presets a test command's arguments

A build defines a module that presets a test command's arguments, such as module selectors and tags, so that a `mill` command naming only that module, such as `mill performanceTests` or `mill integrationTests`, runs that test command (R-126). The build, not the user, then knows which modules and tags make up a kind of test run. Builds on features 4 and 5.

Enables:

- `SPECIFICATION.md` R-126, R-055 (from a module that presets them), R-092 (modules a preset module selects), § Scope (a module that presets a test command's arguments)

Settles:

- How a build defines such a module (R-126 gives its effect only).
- How arguments given on its `mill` command combine with its presets.

Risks:

- `decisions/test-command.md` "Only an explicit test command produces consolidated output, leaving Mill's test tasks unchanged." (Costs: built on evaluator commands that Mill documents as experimental), which a preset module's command must reach

## 6. Supported Mill releases

Each release of the fork lists the Mill releases its integration tests passed on. On any other Mill release the test command warns, naming the running Mill version: on the console and in each progress file, before any test starts; and in each human-readable and JSON output (R-157). Any JSON root records that the release is unsupported. Beyond that warning, the test command's behaviour on such a release is undefined. Mill's test tasks and IDE launches behave as without the plugin on every Mill release it runs on. Builds on features 2 and 5. Every later feature delivers its behaviour on every supported release.

Enables:

- `SPECIFICATION.md` R-003 and R-060 (on unsupported Mill releases), R-157, R-158, § Scope (supported Mill releases)
- `../../mill-plugin/consolidated.schema.json` `$defs/root` (a key recording whether the running Mill release is supported, which the schema does not yet carry)
- `ARCHITECTURE-MODULES.md` § Mill plugin (integration tests under Mill's testkit; API confined to classes the test command alone loads), `ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library (Start: support status and warning)

Settles:

- Where a release records its supported Mill releases, and how CI runs the integration tests on each.
- The key and form in which the JSON root records whether the build tool's running version is a supported Mill release (R-157).

Risks:

- `decisions/test-command.md` "A release of the Mill plugin supports exactly the Mill releases its integration tests passed on, not a range." (Costs) and "On an unsupported Mill release, the test command warns on the console and in every file output…" (a linkage error below the built-against release)
- `decisions/event-log-contract.md` "Every release of the Mill plugin is a release of the fork." (Costs)
- `research/mill-command-lifetime.md` § 7

## 7. `--halt-on-failure`

Under `--halt-on-failure`, once any node has failed (R-046c), the test command does not start any further selected module's tests. Each such module's tests are shown as not run. Builds on feature 5.

Enables:

- `SPECIFICATION.md` R-055 (`--halt-on-failure`), R-056a (its exception under `--halt-on-failure`)
- `ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library (Add a module whose tests did not start: *not run*; Read the consolidation state: *open, failed* before each module starts), `ARCHITECTURE-DATA-FLOW.md` (`--halt-on-failure` withholds modules not yet started)

Settles:

- Whether a module whose tests `--halt-on-failure` withheld, or whose tests could not start, has an outcome reason such as *not run* or *could not start* (R-098e gives a module an outcome only where the module has an error).

Risks:

- `decisions/test-command.md` "`--halt-on-failure` stops the test command starting any further selected module's tests…" (Costs: timing decides which modules report) and "A selected test module whose tests cannot start counts as a failure…" (Costs)

## 8. JVM runs that do not complete

When a JVM worker dies, the consolidated output still contains everything the run handed to the operating system:

- the run aborted, and each suite, scope and test that ran in it and has no closing event aborted; every scope and test a constructed suite registered shown; the test that ended the process shown;
- the output captured from the streams of a worker that dies before its first task, or before any run exists in it, attached to the most specific node that can be identified (R-097b);
- the test command compiles each module's test manifest from Mill's queue and claim files and does not write a file of its own; with each run, and each process in which no run existed, it gives the library its worker's assigned test classes, tied to the worker by its `processFolder`: those the worker's `claim.log` records or, where the module sets `testBatchFrameworkTasks`, the class list the test command gave the worker;
- each test class assigned to a run that did not finish, or to a process in which no run existed, and not reported as a suite by any run, shown once by class name;
- test classes left in a fork group's queue when its last worker ended shown as not run;
- each test class a stopped run's worker claimed, and that no run reported as a suite, shown once by class name, as where the worker goes on claiming classes from Mill's test queue after its run was stopped.

Builds on features 2 and 3.

Enables:

- `SPECIFICATION.md` R-095b, R-102, R-095a (suites, scopes and tests of a run that does not finish; test classes no run reported; test classes a stopped run never ran), R-130c and R-105 (test classes aborted with reason *not run*), R-106c (on a run that does not finish), R-073, R-097b (a process that ended before any run existed in it), R-144 (a run whose worker died)
- `ARCHITECTURE-MODULES.md` § Consolidation library (Runs that do not complete; Consolidation: R-095a and R-095b on a run that does not finish), `ARCHITECTURE-MODULES.md` § Mill plugin (Test command: compiles each module's test manifest; Test manifest, on the JVM), `ARCHITECTURE-APIS.md` § The emitter and the Mill plugin (a `processFolder` without an event log file is a worker in which no run existed), `ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library (Add a run and Add a process that ended before any run existed in it: the test classes the process was assigned; Add a test class), `ARCHITECTURE-DATA-FLOW.md` (the module's test classes, on the JVM; failure path)

Settles:

- Whether a suite that has no events, and that a run was to execute, is written inside that run's node or as a child of its module (R-095a).
- Whether the `name` of a suite scheduled to run that has no events is its simple or its fully qualified class name (R-095a).
- Whether an assigned test class that a ScalaTest argument such as `-m` or `-w` keeps from running counts as scheduled to be run, and so is shown as not run (R-095a).
- How a module records a process that ended before any run existed in it, and the output captured from that process's stdout and stderr (R-097b).
- The reason, if any, that an unfinished run's suites, scopes and tests that ran and have no closing event carry (R-095b aborts them and does not state a reason; R-102 gives the run *process failed*, and R-095a gives registered suites, scopes and tests that have no events *not run*).

Risks:

- `decisions/architecture-running-tests.md` "The test manifest is compiled from Mill's test queue and claim files on the JVM…" (Costs: Mill's `@internal` queue and claim layout; on Windows one class in two workers' `claim.log`, `research/emitter-plugin-spike.md` § 2)
- `decisions/run-that-does-not-finish.md` "A suite's scopes and tests come from the run, one suite at a time…" (Costs) and "When a run's process dies, the consolidated output holds everything the run handed to the operating system before it died." (Costs)
- `research/emitter-plugin-spike.md` § 4 (Mill reports `out.json does not exist` for a dead worker)
- `research/jvm-file-channel.md` § 8 (a worker killed between tasks or with classes queued, not run)
- `research/mill-command-lifetime.md` § 5 (after Ctrl-C the command's body does not regain control)

## 9. Progress output on Mill's console

Progress output is written while the runs execute, as new data reaches it. It reports a summary of the number of suites and tests expected to run and how many of each have ended so far, by outcome, always with the most recent values. Progress output is written:

- on stdout, with no `-o` or with `P` on `-o`: through the test command's Mill logging, redrawn in place where it can be;
- in the file `-fP <path>` names.

Builds on features 5, 8 and 16.

Enables:

- `SPECIFICATION.md` R-048 (`P`), R-049a (`-fP`), R-090a–R-090e, R-089, R-091, R-153 (progress with JSON; progress on stdout and in a file), R-077, R-163, R-164, R-165, R-166 and R-147 (a progress file), R-050a (the nested tasks' prefix)
- `ARCHITECTURE-MODULES.md` § Consolidation library (Writers: progress), `ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library (Start: the summary's sink on stdout; a progress file's sink), `ARCHITECTURE-DATA-FLOW.md` (progress output on stdout through the test command's Mill logging; each output a `-f` names: progress)

Settles:

- The form of the progress summary (R-090a fixes what it reports, not its form), and whether it is debounced (R-090d). This feature may redefine the format of the summary line that feature 1 prints, and that summary line then follows this feature's (R-141). Feature 1's summary line, the unindented last line of the human-readable output, is:
  - text: `Suites: <completed> of <suites expected> completed, <aborted> aborted. Tests: <run> of <tests expected> run: succeeded <succeeded>, failed <failed>, canceled <canceled>, ignored <ignored>, pending <pending>`;
  - counts: each suite and test of the node tree, once per execution and once where it has none, leaving out attributed nodes. A suite not run counts only in `<suites expected>`; an ignored test only in `<ignored>`; an aborted or not-run test only in `<tests expected>`;
  - colours: each part, a word and its count, has the colour of a line of its kind whatever the count, 0 included: `<aborted> aborted` and `failed <failed>` red, `succeeded <succeeded>` green, `canceled <canceled>`, `ignored <ignored>` and `pending <pending>` yellow. Every other character is cyan.
- How progress output counts before a run's event stream ends, where attribution and the suites its end aborts are not yet decided. One function produces the summary line's counts, text and colours by counting over the assembled tree, so it needs every run's event stream to have ended. So that its last output equals the summary line (R-141), progress output counts events as they arrive, and keeps those counts separate from the changes that a run's end makes. A run's end removes the run's attributed suites and tests from the counts, and aborts each of the run's suites that is still open. This feature must show that, once every stream has ended, progress output's counts equal that function's.
- What a progress file contains, where nothing can be redrawn in place (R-089).
- Whether Mill's progress summary still shows under `--ticker true` while the test command runs. [Root output - Nested evaluations' logger](https://github.com/jamesgorman2/scalatest/issues/376), a task of [Root output](https://github.com/jamesgorman2/scalatest/issues/368), made the nested evaluations' logger (`CapturingLogger`) stop forwarding nested tasks' `logPrefixedLine` writes to Mill's prompt; the summary was not checked, since that needs a real terminal. This feature must confirm it and keep the summary showing.

Risks:

- `decisions/capture-and-console.md` "Progress output is a summary of the number of suites and tests expected to run…" (summary cut to width and gone when the evaluation returns; lost `Task.log` lines under Windows pseudo-consoles; `mill.internal` prompt ordering; `1-<n>]` prefix)
- `research/nested-prompt-console.md` § 2.2, § 3.3 (at most rows/3 − 1 task lines), § 4, § 6 (`execute(tasks, logger = Task.log)`)
- `research/mill-command-lifetime.md` § 4.2 (no prompt under `--ticker false`; plain lines where the width is unknown)

## 10. Test output captured against nodes on the JVM

Inside each JVM run, output that capture can tie to a suite, scope or test is captured against the narrowest such node, written to the test event log in its place among that node's events, and withheld from the process's stdout and stderr, so it appears once. Everything else still reaches the run through process capture. Builds on features 1 and 2.

Enables:

- `SPECIFICATION.md` R-097a and R-097b (output captured against a node), R-043, R-087, R-011 (captured output)
- `../../mill-plugin/consolidated.schema.json` `$defs/testNode`, `output` (output captured against a suite, scope or test, among its messages, which the schema carries and the JSON writer does not yet write; each piece of output a process wrote written at most once, even where it was captured both against a node and from the process's stdout or stderr)
- `ARCHITECTURE-MODULES.md` § ScalaTest core (Test output capture, on the JVM)

Settles:

- Which write routes and thread rules tie a JVM write to a node, and where output written during a suite's construction goes (`decisions/capture-and-console.md` "Test output and worker output are told apart by their source…").

Risks:

- `research/emitter-and-mill-channel.md` § 4 (ScalaTest captures nothing today; nothing records which node a thread is running)

## 11. Scala.js under `NodeJs`

The test command runs Scala.js modules whose JS environment is `NodeJs`, and fails before any test starts on any JS environment other than `NodeJs` and `JsDom` (`JsDom` until feature 12 too):

- core's structure wrapper, emitter and encoder on Scala.js; the `runStarted` event carries the VM's PID; the test event log is the module's one event log file, named by the runner argument and written with Node's synchronous `fs`;
- the plugin's Scala.js launcher (a C program in a job object on Windows, built by the plugin's Mill build and shipped in its jar; a `/bin/sh` script that `exec`s on Linux and macOS) swapped into `jsEnvConfig` in the plugin's own evaluation of the module's test task;
- the launcher's header gives each VM's PID and start time, ending the run's stream on the VM's exit and tying its stdout and stderr files to the run; a VM that dies before any run exists in it is shown as R-097b states;
- the module's test manifest: the test classes the test command learns before it evaluates the module's test task and keeps in memory, all assigned to the module's one process and shown as feature 8 shows a JVM worker's.

Builds on features 5 and 8.

Enables:

- `SPECIFICATION.md` R-167 to R-169 (JS environment), § Scope (Scala 3 on Scala.js), and on Scala.js under `NodeJs`: R-150 to R-152, R-002, R-051, R-063, R-011, R-074a, R-073, R-095a, R-040, R-106f, R-125a, R-125b, R-097a, R-097b, R-087, R-043 (order in the launcher's files), R-044, R-053a, R-053b, R-159, R-160, R-047
- `ARCHITECTURE-MODULES.md` § ScalaTest core (Structure wrapper, Emitter, Codec encoder, on Scala.js), `ARCHITECTURE-MODULES.md` § Mill plugin (Scala.js launcher; launcher written once per command and swapped in; Event log reading and Process capture from launchers' files; Test manifest, on Scala.js), `ARCHITECTURE-APIS.md` § The emitter and the Mill plugin (the runner argument and the `runStarted` event under `NodeJs`; the module's one event log file under `NodeJs`; launcher folder created afresh; end of the event stream from the launcher's header; each pair tied to its run by PID), `ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library (the test classes the process was assigned, on Scala.js), `ARCHITECTURE-DATA-FLOW.md` (Scala.js and Native bullet: `testOnly` or `testForked`, `jsEnvConfig` and `testReportXml`; the module's test classes, on Scala.js), `ARCHITECTURE-EXTERNAL-SYSTEMS.md` (Scala.js test adapter; `destroyForcibly()`)

Settles:

- How the test command meets R-044 under Mill's own test task run with the plugin's `TaskCtx`, on Scala.js and, in feature 13, Native (`ARCHITECTURE.md` is silent; `research/native-stdio-wrapper.md` § 4 records Mill's own results line).
- The C toolchain that cross-compiles the Windows launcher (`decisions/architecture-library-and-modules.md` "The Mill plugin is built by its own Mill build in this repo." Costs).
- The names of each launcher's file pair in the launcher folder.
- How the test command learns a Scala.js module's test classes before it evaluates Mill's test task, so that they are the classes that task runs (`ARCHITECTURE-DATA-FLOW.md`: "from test classes it learns itself"). Unproven: if no way is found, R-095a cannot be met on Scala.js, and `SPECIFICATION.md` § Scope needs that exception.
- Whether class globs that select no test fail the test command on Scala.js. Mill's own Scala.js `testOnly` does not check for a matching test and passes (`mill.scalajslib.ScalaJSModule`'s `testTask` in `com.lihaoyi:mill-libs-scalajslib_3:1.3.1`).

Risks:

- `decisions/architecture-running-tests.md` "The test manifest is compiled from Mill's test queue and claim files on the JVM…" (Costs: no prototype has learned a module's test classes ahead of Mill's test task)
- `decisions/architecture-running-tests.md` "Every Scala.js VM starts through a launcher the plugin supplies…" (Costs: shipped Windows binary; ARM64 emulation; start-up cost; not run on macOS)
- `decisions/architecture-running-tests.md` "The plugin installs each launcher by replacing a task's value…" (Costs: breaks at run time; `testReportXml` must also be replaced)
- `decisions/architecture-test-event-log.md` "The plugin learns that a run's stream has ended when the run's process exits." (Costs: one process hosting several runs)
- `decisions/architecture-test-event-log.md` "The Mill plugin turns the emitter on with a ScalaTest runner argument." (Alternatives: Scala.js runners ignore `-C` and do not build a `RunStarting`)
- `research/emission-gap-analysis.md` § Short answer (run-level events and a throwing constructor need new code on Scala.js and Native)
- `research/js-stdout-launcher.md` § 3.3 (without a job object the VM outlives a killed launcher), § 12 (not run: macOS, `--no-daemon`, a compiled launcher on Linux)
- Mill 1.3.1, which the plugin is built against, corrects a loss of data on stream close in Scala.js and Native test reporting. The launcher research ran on Mill 1.1.10 (`research/jsdom-channel.md` § 4: output Mill had not read is discarded); what the launcher is still needed for on 1.3.1 is unchecked.
- `jvm/core/src/main/scala/org/scalatest/tools/ArgsParser.scala`, `ArgsParser.parseArgs` (its `SKIP-SCALATESTJS,NATIVE` markers): on Scala.js and Native it appears to reject `-D`, `-P`, `-F`, `-T` and `-W`, which R-125a passes. Not checked against those builds.

## 12. Scala.js under `JsDom`

The test command also runs Scala.js modules whose JS environment is `JsDom`. Each run writes its test event log's events as framed lines with the window's `console.log`, each carrying the framing prefix, the test command's nonce from the runner argument and the run's own ID from the `runStarted` event; event log reading takes them from the launcher's stdout file, and every other line is the process's ordinary output, captured against the run whose events the file contains. Builds on feature 11.

Enables:

- `SPECIFICATION.md` R-167 to R-169 (`JsDom` accepted), and under `JsDom`: R-150 to R-152, R-002, R-051, R-063, R-011, R-074a, R-073, R-040, R-106f, R-125a, R-125b, R-097a, R-097b, R-087, R-043 (order in the launcher's files), R-044, R-053a, R-053b, R-159, R-160, R-047
- `ARCHITECTURE-MODULES.md` § Mill plugin (Event log reading of launchers' stdout files), `ARCHITECTURE-APIS.md` § The emitter and the Mill plugin (runner argument's prefix and nonce; the `runStarted` event under `JsDom`; framed lines; a pair tied to its run by its events), `ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library (Build the runner argument: prefix and nonce), `ARCHITECTURE-EXTERNAL-SYSTEMS.md` (`JsDom` window code does not have `require` or `process`)

Settles:

- The framing prefix, how the nonce is made, and the ID a `JsDom` run gives itself in the `runStarted` event.

Risks:

- `decisions/architecture-test-event-log.md` "Under `JsDom`, a run's test event log is framed lines…" (Costs: readable only while every event is one whole line)
- `research/jsdom-channel.md` § 3 (lines must be assembled per writing thread; one buffer corrupted events), § 11 (jsdom other than `27.4.0` not run)
- `decisions/architecture-running-tests.md` "The plugin installs each launcher by replacing a task's value…" (Costs: `testReportXml` must also be replaced)

## 13. Scala Native

The test command runs Native modules:

- core's structure wrapper, emitter and encoder on Native; the `runStarted` event carries the binary's PID and start time; the test event log is the module's one event log file, named by the runner argument and written through `FileOutputStream`;
- a Native launcher per module, compiled with the module's `nativeClang` with the launcher folder and real binary's path compiled in, swapped into `nativeLink`; it starts `<CROSSCOMPILING_EMULATOR words> <binary> <port>` and writes the binary's stdout and stderr to its own files, headed with the binary's PID and start time;
- the module's test manifest, as feature 11;
- a binary that crashes fails the test command, though Mill's own task passes it.

Builds on features 8 and 11.

Enables:

- `SPECIFICATION.md` § Scope (Scala 3 on Native), and on Native: R-150 to R-152, R-002, R-051, R-063, R-011, R-074a, R-073, R-095a, R-040, R-106f, R-125a, R-125b, R-097a, R-097b, R-087, R-043 (order in the launcher's files), R-044, R-046c, R-137, R-053a, R-053b, R-159, R-160, R-047
- `ARCHITECTURE-MODULES.md` § ScalaTest core (Structure wrapper, Emitter, Codec encoder, on Native), `ARCHITECTURE-MODULES.md` § Mill plugin (Native launcher; launcher written once per command and swapped in; Test manifest, on Native), `ARCHITECTURE-APIS.md` § The emitter and the Mill plugin (the runner argument and the `runStarted` event on Native; the module's one event log file on Native; header and the `runStarted` event carrying the same PID and start time), `ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library (the test classes the process was assigned, on Native), `ARCHITECTURE-DATA-FLOW.md` (Scala.js and Native bullet: `testOnly` or `testForked`, `nativeLink` and `testReportXml`; the module's test classes, on Native), `ARCHITECTURE-EXTERNAL-SYSTEMS.md` (Native test adapter; `inheritIO()`)

Settles:

- Whether a module's compiled launcher is reused across test commands (`decisions/architecture-running-tests.md` "Every Native test binary starts through a launcher…" Costs). Any reuse still writes the launcher into the module's launcher folder, which the test command creates afresh for each test command (`ARCHITECTURE-APIS.md` § The emitter and the Mill plugin).
  - How the test command learns a Native module's test classes before it evaluates Mill's test task, so that they are the classes that task runs (`ARCHITECTURE-DATA-FLOW.md`: "from test classes it learns itself"). Unproven: if no way is found, R-095a cannot be met on Native, and `SPECIFICATION.md` § Scope needs that exception.
- Whether class globs that select no test fail the test command on Native. Mill's own Native `testOnly` does not check for a matching test and passes (`mill.scalanativelib.ScalaNativeModule`'s `testTask` in `com.lihaoyi:mill-libs-scalanativelib_3:1.3.1`).

Risks:

- `decisions/architecture-running-tests.md` "The test manifest is compiled from Mill's test queue and claim files on the JVM…" (Costs: no prototype has learned a module's test classes ahead of Mill's test task)
- `decisions/architecture-running-tests.md` "Every Native test binary starts through a launcher compiled with the module's toolchain…" (Costs: compiled per module; run only on Linux, `--no-daemon`, host architecture)
- `decisions/test-command.md` "A run that did not complete fails the test command, even where Mill's test task passes it." (Costs)
- `decisions/architecture-running-tests.md` "The plugin installs each launcher by replacing a task's value…" (Costs: `testReportXml` must also be replaced)
- `research/native-stdio-wrapper.md` § 4 (Mill's results line; exit status after a crash), § 7 (another architecture under its emulator; Windows crash exit status)
- `research/mill-test-without-module-trait.md` § 8 (Native on Linux not run)
- Mill 1.3.1 corrects a loss of data on stream close in Scala.js and Native test reporting, as feature 11's risks note; the Native launcher research ran on Mill 1.1.10 and is unchecked on 1.3.1.
- `ArgsParser.parseArgs` on Native may reject `-D`, `-P`, `-F`, `-T` and `-W`, which R-125a passes, as feature 11's risks note.

## 14. Test output captured against nodes on Scala.js

As feature 10, on Scala.js under `NodeJs` and `JsDom`: writes through `console` and, on Node, `process.stdout` and `process.stderr` are captured against the narrowest node they can be tied to and withheld from the VM's streams. Under `JsDom`, the test event log's own framed lines are never captured. Builds on features 10 and 12.

Enables:

- `SPECIFICATION.md` R-011, R-097a, R-097b, R-043, R-087, and `../../mill-plugin/consolidated.schema.json` `$defs/testNode`, `output` (output captured against a node, as feature 10 adds it), on Scala.js
- `ARCHITECTURE-MODULES.md` § ScalaTest core (Test output capture, on Scala.js)

Risks:

- `decisions/capture-and-console.md` "Test output and worker output are told apart by their source…" (Costs: concurrent async tests land on a broader node)

## 15. Test output captured against nodes on Native

As feature 10, on Native: writes through `System.out` and `System.err` are captured against the narrowest node they can be tied to and withheld from the binary's streams; C writes reach the run through the launcher's files. Builds on features 10 and 13.

Enables:

- `SPECIFICATION.md` R-011, R-097a, R-097b, R-043, R-087, and `../../mill-plugin/consolidated.schema.json` `$defs/testNode`, `output` (output captured against a node, as feature 10 adds it), on Native
- `ARCHITECTURE-MODULES.md` § ScalaTest core (Test output capture, on Native)

Risks:

- `decisions/capture-and-console.md` "Test output and worker output are told apart by their source…" (Costs: a C `printf` lands on a broader node; `research/js-native-structure-and-capture.md` § 4.2)


## Deferred

- A marker trait that lets users declare their own pseudo-suites (`SPECIFICATION.md` § Outcomes and durations). Only the suites ScalaTest itself creates to run another suite's tests are pseudo-suites.
- Showing a test that ran more than once, such as one a retry wrapper reruns, as one line in the human-readable output. Each time it ran is shown as its own line.
- Mill retrying the test command's nested evaluation of the modules' tests, as where another launcher shares the daemon (`decisions/architecture-running-tests.md`). The retried tests run a second time into the same consolidation.
- Distinguishing suites that share a suite name but have different IDs, and relating runs of one suite ID under different suite names, in both the human-readable and JSON outputs. Siblings are ordered by suite name (R-105), so the former interleave indistinguishably by start order and the latter are not recognisable as the same suite.
