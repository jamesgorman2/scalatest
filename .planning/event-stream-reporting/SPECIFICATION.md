# Event-stream test reporting for Mill

Scale: epic.

## Summary

Testing a Mill build can start many runs: several modules, parallel runs within a module, and the same suites on several runtimes. Each run prints for itself, so the output interleaves, loses the test structure, and cannot be read as one whole by people or by tools. This epic has each run send what the consolidated output needs in one test event log, and adds a Mill plugin whose command `scalatest/test` consolidates the event logs of every run it started into one set of output.

## Plan

[Plan: event-stream test reporting for Mill](https://github.com/jamesgorman2/scalatest/issues/21)

## Spec documents

- [SPECIFICATION-DECISIONS.md](SPECIFICATION-DECISIONS.md) — the decisions behind this document, indexed by topic.
- [ARCHITECTURE.md](ARCHITECTURE.md) — the deployable units, the boundaries between the emitter, the Mill plugin and the consolidation library, and how each run's events reach the consolidated output.
- [ARCHITECTURE-DECISIONS.md](ARCHITECTURE-DECISIONS.md) — the decisions behind the architecture.
- [../../mill-plugin/consolidated.schema.json](../../mill-plugin/consolidated.schema.json) — the JSON schema of the JSON output, with the decisions behind its layout in [JSON-LAYOUT-DECISIONS.md](JSON-LAYOUT-DECISIONS.md).

Terms are defined in `.docs/ubiquitous-language.md`.

## Scope

- An emitter in ScalaTest that sends one run's events, test structure and the output it captures in a single test event log.
- A consolidation library that produces the consolidated output from many runs.
- A Mill plugin that hosts the consolidation library, reads the test event log of each run it starts, and adds the command `scalatest/test`. `scalatest/test` runs the tests of every test module its module selectors name, with the emitter on.
- The output arguments of `scalatest/test`:
  - progress and human-readable output on its stdout or in files;
  - JSON output in files;
  - any number of files;
  - the *formatting characters*, which change how human-readable and progress output is written;
  - the *filtering characters*, which omit nodes and messages from human-readable and JSON output.
- A `ConsolidatedTest` module: a module that a build defines by extending the Mill plugin's trait `ConsolidatedTest`.

The emitter, the consolidation library and the Mill plugin cover runs on the JVM, Scala.js and Native, in test modules on Scala 3.3 or later. On Scala.js, they cover only test modules on Scala.js 1.20.2 or later. The fork does not publish Scala 2 artifacts. On Scala.js, the fork meets § Constraints in every JS environment, but the emitter, the consolidated output and `scalatest/test` cover only runs in the `NodeJs` and `JsDom` JS environments. The fork meets every requirement below on each runtime, and in each JS environment that the requirement covers.

The Mill plugin runs on Mill 1.x releases no older than the one it is built against; older releases and other Mill major versions are out of scope. Every release of the Mill plugin is a release of this fork. Each release of the Mill plugin lists the Mill releases on which its integration tests passed. Each release of the Mill plugin supports exactly the Mill releases it lists, its *supported Mill releases*.

A test event log's format, the consolidation library's API, the runner arguments that only the Mill plugin gives to the runs it starts, and the JSON output's format are not promised to stay compatible across releases of this fork: any release may change them. No caller outside this fork may rely on the test event log's format, the consolidation library's API or those runner arguments. The JSON output's format does not have a version of its own. Within one release of this fork, the consolidation library reads every test event log that the release's emitter writes.

### Out of scope

- sbt and command-line front ends for the consolidation library.
- A supported way to turn the emitter on outside Mill.
- Carrying an event's payload, or any other part of an event or throwable that the consolidated output neither shows nor uses.
- Changing any existing ScalaTest reporter.
- New or changed ScalaTest runner arguments, beyond those that only the Mill plugin gives to the runs it starts. The `-o` and `-f` arguments of `scalatest/test`, and their characters, belong to `scalatest/test`, not to ScalaTest's runner.
- A consolidated HTML report; a follow-up epic.
- A consolidated CTRF (Common Test Report Format) report; a possible later feature.
- Build tools other than Mill.
- Consolidated output for Scala.js runs in a JS environment other than `NodeJs` and `JsDom`: `ExoegoJsDomNodeJs`, `Phantom`, and the browsers that `Selenium` and `Playwright` drive; browsers are a possible later feature.
- A `--local` option on `scalatest/test`, running each module as `testLocal` does, in Mill's JVM.
- A `--cached` option on `scalatest/test`, returning cached test results, each flagged as cached (newer than the last edit) or missing.
- Any effect of `--halt-on-failure` on a fatal error in Mill's own JVM that does not stop the reading of a run's test event log, such as an `OutOfMemoryError` in a compile. Such an error behaves as it does without `--halt-on-failure`.
- A dry-run option on `scalatest/test`, listing each module selector's test structure without running tests; a possible later feature.

## Constraints

### Compatibility with ScalaTest 3.2.x

This fork follows upstream ScalaTest's 3.2 line and is based on its release 3.2.20, which every comparison below is made with. *3.2.20* means `org.scalatest:scalatest` 3.2.20 run with the same arguments over the same compiled suites. A reporter *receives what 3.2.20 sends* when it receives the events 3.2.20 sends it, with the same field values apart from timestamps, durations and thread names, in this order:

- in a sequential run, the same sequence;
- in a concurrent run, an order 3.2.20 could deliver them, with each suite's events in the order 3.2.20 delivers that suite's.

A throwable is compared on its class, its message and its chain of causes, and, where it records the file and line of the code that failed, on that file name and line number. A throwable's stack frames, and where among those frames the failed code lies, are not compared.

- R-150 A run with the emitter off uses the reporters ScalaTest 3.2.20 uses.
- R-151 With the emitter off, each reporter that a run uses receives what 3.2.20 sends.
- R-152 With the emitter off, the build tool receives the test-interface events 3.2.20 sends.
- R-002 With the emitter on, ScalaTest prints only output that cannot reach the consolidated output if captured, such as an error in the arguments that capture depends on.
- R-051 With the emitter on, the build tool still receives the test-interface events 3.2.20 sends.
- R-004 Each artefact of the fork that ScalaTest 3.2.20 also publishes stays binary compatible with ScalaTest 3.2.x, checked by MiMa against 3.2.20's.

### Compatibility with IDEs and Mill's test tasks

- R-003 Test runs launched by Metals, Bloop and IntelliJ behave as they do against ScalaTest 3.2.20, including in a build that uses the Mill plugin on a supported Mill release. IntelliJ's test runs behave so in each mode in which IntelliJ's Scala plugin runs ScalaTest:
  - *forked*: the IDE calls `Runner.run` with only its own `-C` reporter, compiled against ScalaTest 3.2.20;
  - *sbt shell*: the IDE forces `-oDU` and parses the text ScalaTest prints;
  - *BSP*: the build server runs `Framework` and forwards its test-interface events.
- R-060 In a build that uses the Mill plugin, on every supported Mill release, Mill's test tasks (`testForked`, `testOnly`, `testCached` and `testLocal`), including when run as `mill __.test`, behave as they do without the plugin.

## What each run reports

- R-063 Neither the emitter nor the Mill plugin changes its output based on any ScalaTest reporter configuration.
- R-011 The test event log and the consolidated output carry each captured value verbatim.
- R-194 Each run that `scalatest/test` starts reports each test class in its test event log just before it builds the class's suite.

## Test structure

### Nodes

- R-096a A node is one of:
  - root - the consolidation as a whole
  - module
  - run
  - suite
  - scope
  - test
- R-135 Every run is a run node under its module.
- R-130c The node tree contains each selected test module, each node that was registered and/or executed, and a suite for each test class that a run ran or that is *not run* (§ Outcomes and durations).
- R-130d The node tree is organised by the registration and execution hierarchy.
- R-188 The suite of a test class that is *not run* (§ Outcomes and durations) is directly under its module.
- R-195 The suite of a test class that a run ran (§ Outcomes and durations) is directly under that run.
- R-130e A suite, scope or test that is executed more than once appears once for each execution, in the structure of that execution.
- R-104 All nodes are identified by their position in the node tree
- R-105 The node tree is ordered by declaration order, when known, otherwise alphanumeric by label, then execution order where two siblings have identical labels
- R-097a All output, other than what `scalatest/test` drops (R-170, R-172), is captured and attached to a node. Output is stdio, and `info`, `alert`, `note` and `markup` messages.
- R-097b All output is attached to the most specific identifiable node, except as R-173 states.
- R-043 All captured output keeps its order within a node, whatever its source.
- R-072a A runner that is not a run, such as Mill's discovery runner, does not create a node.
- R-155 A failure that no run, suite, scope or test records, and that can be attributed to one selected test module, is attached to the most specific node it can be attributed to: that module, as where the module's discovery runner failed, or one of the module's runs, as where the run's test event log cannot be read. R-184 states the exception.
- R-156 A failure that no run, suite, scope or test records, and that cannot be attributed to one selected test module, is attached to the root.
- R-184 A failure of the task that runs a selected test module's tests, that comes after the module has ended, is attached to the root where the module has not failed, and does not change the module's outcome. Where the module has failed, that failure is not attached to any node.

### Outcomes and durations

The requirements below use these terms:

- A run *starts on* a test class where its test event log reports that the run is about to build the class's suite.
- A run's test event log is *lost* where the run's worker gives Mill its result, but no event read from the log says how the run ended.
- Nothing is read from a run's test event log after the first error in reading it, as where the log cannot be opened or one of its lines cannot be decoded. To decide what the consolidated output shows, an event that is not read counts as one that the run did not send.
- A run *ran* a test class where the run started on the class, or where the run's test event log is lost and the worker's result for Mill names the class.
- A suite, scope or test *ran* where any of these hold, except that only the next item applies to a suite that did not start because its run had halted on a failure:
  - an event that ScalaTest sends to its reporters, the emitter included, reports it;
  - it is the suite of a test class that its run ran;
  - it is a test that is not ignored and that the worker's result for Mill names, and its run's test event log is lost;
  - a node below it ran.
- A suite that did not start because its run had halted on a failure *ran* only where one of its own tests ran. A test of a suite nested in it does not count. ScalaTest can run a suite's tests before the suite starts, as it does for its path traits.
- A run *has had a failure* once it has reported a failed or canceled test, or an aborted suite, or once its test event log has ended although the run has not.
- A run *halts on a failure* where `--halt-on-failure` is given and the run's test event log records that the run stopped at its first failure. A run that a suite had stopped before then does not halt on a failure.
- Where a suite asked its run to stop, the run *stopped* during that suite's test class, even where the test class then ended.
- A test is *ignored* where its suite marks it as ignored, whether or not the run reaches the test. An ignored test has the outcome ignored.
- A run *passes over* a test class where the class's turn to start in the run comes and the run does not start on it.
- A module is *not run*, with reason *halt on failure*, where it did not start because of `--halt-on-failure`.
- A test class that a module was to run, where the module is not itself *not run*, and that no run ran or reported as a suite, is *not run* where one of these reasons applies. Its reason is the first that applies:
  - *halt on failure*, where the class did not start because of `--halt-on-failure`, other than where a run passed over it and no event read from the run's test event log says so;
  - *could not start*, where the class was not assigned to any process, or was assigned to a process that died, that did not have a run, or whose run either has not ended or ended without reporting that it completed or stopped;
  - *run stopped*, where the class was assigned to a process whose run stopped.
- The suite of a test class that is *not run* is *not run* too, with the same reason.
- A suite, scope or test that is recorded in its run's test structure, never ran, and is neither attributed nor ignored is *not run* with the first of these reasons that applies:
  - *halt on failure*, where its run halted on a failure before its test class ended, and no suite above it reported that it aborted;
  - *could not start*, where a suite above it reported that it aborted, or where its test class had not ended and its run either has not ended or ended without reporting that it completed or stopped;
  - *run stopped*, where its run stopped during its test class or before its test class ended.
- The outcome *not run* is not the reason *not run*, which is a reason for the outcome aborted.
- A node's *closing event* is the event that reports how that node ended.
- A suite, scope or test is *opened* where an event that ScalaTest sends to its reporters reports that the node started. A suite whose `run` is called directly, such as a suite that a test runs or a suite nested in a `DocSpec`, is never opened.
- Within a run whose execution hierarchy does not match its registration hierarchy, a registered test that never ran is *attributed* where a test that ran in the same run has the same ScalaTest test name and belongs to a suite with the same `suiteId`. A registered suite or scope that never ran is *attributed* where it has registered tests below it and all of them are attributed.

Requirements:

- R-098a Every test has a recorded outcome. 
- R-098b A scope has an outcome only when an execution of it is pending or aborted, or when the scope is *not run*.
- R-098c A suite has an outcome only when an execution of it is aborted, or when the suite is *not run*.
- R-098d A run has an outcome only when the run is aborted or stopped. 
- R-098e The root or a module has an outcome only when:
  - a failure is attached to it;
  - it is a module that has not ended when the consolidation ends;
  - it is a module that is *not run*; or
  - it is a module that has the outcome *no tests matched*, because the module gives no test result (§ Running the tests), a filter argument is given and the module has not failed for another reason.
- R-095a A suite, scope or test that is recorded in its run's test structure, never ran, and is neither attributed, ignored nor *not run* is reported as aborted with reason *not run*.
- R-186 A module, test class, suite, scope or test that is *not run* has the outcome *not run*, with the reason that applies to it.
- R-095b A suite, scope or test that ran and has no closing event is reported as aborted with reason *incomplete*.
- R-183 A module that has not ended when the consolidation ends, or a run that has not ended when its module or the consolidation ends, is aborted with reason *not ended*, whatever outcome it reported and whatever failures are attached to it.
- R-103 A node's duration is measured from that node's own start and end. A node has an end time only where its own end was reported, and a duration only where both its own start and its own end were.

### Failed nodes

A *failing outcome* is any outcome other than succeeded, ignored, pending, no tests matched or not run.

- R-046c A node fails if, and only if:
  - the node has a failing outcome;
  - a failure, a compilation error included, is attached to the node; or
  - one of the node's children fails.

## The consolidation library

- R-023 The consolidation library is published and does not depend on any Mill artefact.
- R-113 Given the same runs and inputs, the consolidation library produces the same human-readable and JSON output when called without Mill as when the Mill plugin calls it.

## The `scalatest/test` command

- R-054 In a Mill build, only `scalatest/test` produces consolidated output.

### Arguments of `scalatest/test`

- R-055 The arguments of `scalatest/test` let the user, or a `ConsolidatedTest` module, specify:
  - one or more module selectors, each a separate argument; `+` cannot join them, because Mill consumes it before `scalatest/test` runs;
  - optional test arguments, applying alike to every selected test module;
  - whether `scalatest/test` halts on the first failure (`--halt-on-failure`) or runs every selected test module.
- R-126 A build can define a `ConsolidatedTest` module that sets the arguments of `scalatest/test`, such as module selectors and tags, so that a `mill` command naming only that module runs `scalatest/test` with those arguments.
- R-125a `scalatest/test` accepts the following ScalaTest arguments with their values, and applies them to the runs it starts: `-D`, `-n`, `-l`, `-P`, `-m`, `-w`, `-s`, `-F`, `-T`, `-t`, `-z`, `-S` and `-W`.
- R-125b `scalatest/test` fails on any unknown arguments
- R-056a Unless `--halt-on-failure` is given, `scalatest/test` runs the tests of every selected test module whatever happens to other modules' runs, whether or not Mill's `--keep-going` is given.

### ScalaTest Arguments

The requirements below use these terms:

- A *suite matcher* is a `-w`, `-m` or `-s` argument. It matches suites by package or class name.
- A *test matcher* is a `-t` or `-z` argument. It matches tests by name. A test matcher is *attached* to the latest `-s` before it among the arguments it is given with. A test matcher with no `-s` before it is *unattached*. No test matcher is attached to a `-w` or `-m`.

Requirements:

- R-161 A test module's `testArgsDefault` arguments outside `-D`, `-n`, `-l`, `-P`, `-m`, `-w`, `-s`, `-F`, `-T`, `-t`, `-z`, `-S` and `-W` are suppressed and not passed to ScalaTest.
- R-162 IF the check (§ Running the tests) of a selected test module finds in the module's `testArgsDefault` an argument that ScalaTest does not recognise, THEN `scalatest/test` fails before any test starts, naming the argument.
- R-179 A test matcher that is attached to a `-s` applies only to the suite that the `-s` matches. An unattached test matcher applies to every suite that runs.
- R-180 Where several suite matchers match one suite, the suite runs each test that any of them selects. In a suite that it matches, a suite matcher selects the tests that an unattached test matcher, or a test matcher attached to that suite matcher, matches. Where there is neither, it selects every test.
- R-181 Where the user or a `ConsolidatedTest` module gives `scalatest/test` a suite matcher, `scalatest/test` drops the suite matchers in each selected test module's `testArgsDefault`, and the test matchers attached to them.
- R-182 Where the user or a `ConsolidatedTest` module gives `scalatest/test` a test matcher, `scalatest/test` drops every test matcher in each selected test module's `testArgsDefault`, attached and unattached.

### Running the tests

The requirements below use these terms:

- To *check* a selected test module is to find whether `scalatest/test` can run the module's tests. A check *fails*, and so reports a failure, only where it ends in an error without finding whether `scalatest/test` can run the module's tests, such as where a dependency of the module does not resolve.
- A task's *task folder* is the folder Mill gives that task to write its files in.
- A *filter argument* is a `-w`, `-m`, `-s`, `-t`, `-z`, `-n` or `-l` argument that the user or a `ConsolidatedTest` module gives `scalatest/test`. An argument in a test module's `testArgsDefault` is not a filter argument.
- A selected test module has *no test class to run* where `scalatest/test` has found the module's test classes, and the module either does not have any, or has none that the suite matchers given to `scalatest/test` or, where none is given, those in the module's own `testArgsDefault` match. A module that does not compile, or whose test discovery fails, is not such a module.
- A selected test module *gives no test result* where it has no test class to run, or where its tests ran, none of its runs reported a test result (`.docs/ubiquitous-language.md` **Test result**) and none of its test classes is *not run* (§ Outcomes and durations).

Requirements:

- R-053a Where suite matchers match a test class of a selected test module, `scalatest/test` runs the matching test classes that it starts in the same way as Mill's `testOnly` runs the test classes that its selectors match.
- R-053b Where neither the arguments of `scalatest/test` nor a selected test module's `testArgsDefault` include a suite matcher, `scalatest/test` runs the module's test classes that it starts in the same way as Mill's `testForked` runs a module's test classes.
- R-193 `scalatest/test` checks every selected test module before any test starts.
- R-185 Where `--halt-on-failure` is given, once any check, module or run has reported a failure, `scalatest/test` does not start any further module's tests or test worker, and attempts to keep every queued test class from starting.
- R-190 Where `--halt-on-failure` is given, once any check, module or run has reported a failure, `scalatest/test` waits for what is running to finish.
- R-191 Where `--halt-on-failure` is given, a run that has had a failure (§ Outcomes and durations) does not start any further test class or, where its first failure is a failed or canceled test or an aborted suite, any further test.
- R-192 Where `--halt-on-failure` is given, a running test worker whose run has not had a failure (§ Outcomes and durations) finishes the test class it is on or, in a module that sets `testBatchFrameworkTasks`, every test class it was given.
- R-174 `scalatest/test` does not start any process to run the tests of a selected test module that has no test class to run.
- R-056b A selected test module may compile and run without waiting for any other test module whose compilation it does not depend on
- R-159 `scalatest/test` gives each selected test module a module directory.
- R-160 Every file Mill's `testOnly` or `testForked` would write in a selected test module's task folder, other than its JUnit XML report, is written at the same relative path in that module's module directory instead.
- R-092 `scalatest/test` does not require any additional annotation of existing mill test modules. 

### Failure

- R-137 `scalatest/test` fails if any node has failed.
- R-178 Where a selected test module gives no test result, no filter argument is given and the module has not failed for another reason, a failure is attached to the module.
- R-197 Where a selected test module has not failed for another reason, and a test class of the module is *not run* with the reason *could not start*, a failure that names each such test class is attached to the module.
- R-175 Where every selected test module has the outcome *no tests matched* and no failure is attached to the root, `scalatest/test` fails, naming the filter arguments.
- R-176 Where every selected test module has the outcome *no tests matched* and no failure is attached to the root, `scalatest/test` does not write any human-readable or JSON output.
- R-177 Where every selected test module has the outcome *no tests matched* and no failure is attached to the root, `scalatest/test` writes the output it captured, including its runs' output, to Mill's console.

### Outputs of `scalatest/test`

- R-153 Any combination of outputs may be configured.
- R-154 All configured outputs use the same node tree.
- R-027 Human-readable and JSON output are written after the last run has ended.
- R-106h `scalatest/test` writes its output on stdout through Mill, with Mill's line prefix.
- R-047 `scalatest/test` does not write a JUnit XML report.
- R-040 Nothing written to stdout or stderr by a run that `scalatest/test` starts reaches the console except through the consolidated output or as R-177 states.
- R-129 No line that Mill's test runner writes for a test class it runs, such as `Running Test Class <name>`, is captured from the processes of a run that `scalatest/test` starts.
- R-050a `scalatest/test` neither captures nor changes:
  - the output of other tasks named on the same `mill` command line;
  - Mill's own output, except:
    - Mill's line `[error] <task> task failed` for a task that `scalatest/test` runs;
    - what Mill writes to standard output or standard error, rather than through its logger, while the consolidation is open, on `scalatest/test`'s own thread or in work that the thread hands to Mill's task pool.
- R-170 `scalatest/test` drops Mill's line `[error] <task> task failed` for each task that `scalatest/test` runs, from the console and from captured output.
- R-172 Once the consolidation has ended, `scalatest/test` drops whatever the tasks it runs go on writing, such as the output of a process that a task left running in the background: it is neither captured nor shown on the console. The task or process that writes it does not fail.
- R-173 A line that a task writes after the module it would be attached to has ended, while the consolidation is open, is attached to the root.
- R-050b when `scalatest/test` is run with other tasks, or run multiple times within a single invocation of `mill`, it may interleave output
- R-044 For each run that `scalatest/test` starts, the console does not show the following outside the consolidated output:
  - Mill's list of failed tests;
  - the progress Mill's test runner shows for the tests of the run's module, such as each worker's current test class and the count of classes completed;
  - ScalaTest's end-of-run summary for the run.
- R-048 Console output is set with the `-o[HP]` argument:
  - no `-o` argument and `-oHP` are equivalent, and produce progress and human-readable output
  - `-oH` human-readable output only
  - `-oP` progress output only
  - `-o` no console output
- R-049a File output is set with the `-f[JHP] <file>` argument, which takes at least one output letter, as below:
  - `-fJ` JSON output
  - `-fH` human-readable output only
  - `-fP` progress output only
  - `-fHP` progress and human-readable output
- R-049b more than one `-f` argument may be provided
- R-138 each `-o` and `-f` may be provided with filtering characters and the formatting characters that apply to its output. `t` applies only to progress output in a file
- R-139 filtering and formatting characters are local to the argument to which they are attached
- R-127a For each filtering character given, human-readable and JSON output omit what that character names: `c` succeeded tests, `x` ignored tests, `e` pending tests, `o` info, `m` markup and `r` pending scopes.
- R-127b Human-readable and JSON output omit a scope that has not failed when all its children have been omitted by filtering characters or by this rule.
- R-077 When `scalatest/test` starts, before any test starts, `scalatest/test` deletes or empties each existing file that it will write consolidated output to.
- R-163 IF a file an `-f` names cannot be deleted or emptied before any test starts, as where a folder is at its path, or a parent folder of its path is a file, THEN `scalatest/test` fails before any test starts, naming the path.
- R-164 IF a file an `-f` names cannot be deleted or emptied before any test starts, THEN `scalatest/test` does not produce any consolidated output.
- R-165 IF a file an `-f` names cannot be written once the tests have run, THEN `scalatest/test` fails, naming what failed in the tests, if anything did, and the file.
- R-166 IF a file an `-f` names cannot be written once the tests have run, THEN `scalatest/test` still writes every other output.
- R-147 `scalatest/test` attempts to delete each file an `-f` names whose output it could not write whole.
- R-087 Worker output is captured against a run, module or root.

### Human-readable output

- R-106a Human-readable output prints each node's label, or the node's name where the node has no label.
- R-106b Human-readable output prints the node tree with each child indented from its parent.
- R-106c Human-readable output prints every module, suite, scope and test of the node tree, except:
  - where a filtering character removes nodes
  - where a module has the outcome *no tests matched*, neither the module nor any node below it is printed
  - where a suite or scope is reported as aborted or *not run* and no node below it ran, no node below it is printed
- R-106d Human-readable output prints the outcome and outcome message of each node that it prints.
- R-106e Human-readable output prints the output attached to each node that it prints, less what the filtering characters given omit
- R-106f Human-readable output prints in colour, unless the `w` formatting character is given
- R-106g Human-readable output prints durations only when the `d` formatting character is given
- R-143 Human-readable output shows the root only where a failure or output is attached to the root.
- R-144 Human-readable output shows a run only where the run has output attached, the run aborted or stopped, or the run was assigned test classes and ran none of them.
- R-149 Where human-readable output prints in colour, it shows each failed node as failed.
- R-196 Where human-readable output prints in colour, a node that is *not run* and has not failed does not have the colour of a failed node.
- R-140 Human-readable output starts after the last progress output, if human-readable and progress output are enabled together
- R-141 Human-readable output ends with a summary line that gives the final counts in the form progress output uses, whether or not progress output is enabled.

### JSON output

- R-028 JSON output encodes the node tree, per the JSON schema `../../mill-plugin/consolidated.schema.json`.
- R-084 The JSON output records the release of this fork that wrote it.
- R-074a The JSON output shows whether each run completed, stopped or aborted.
- R-148 The JSON output shows, for each node, whether the node failed.

### Progress output

- R-090a Where the `t` formatting character is not given, progress output reports the number of suites and tests expected to run, and the number of each that has ended so far: suites as succeeded, failed or aborted, and tests by outcome.
- R-198 Where the `t` formatting character is given, progress output writes one character for each test result, each suite or run that aborts, and each module that fails for a reason other than a failed suite, scope, test or run in it, and writes nothing else.
- R-090b Each line of counts that progress output writes holds the most recent values, including the number of expected tests
- R-090c Progress output reports as new data is available to it
- R-090d Progress output *may* debounce output to reduce writes when numbers change rapidly
- R-090e Progress output uses colour, unless the `w` formatting character is given
- R-089 Progress output on the console attempts to redraw in-place
- R-091 Progress output's lines on stdout do not erase Mill's own console output

## Runs that do not complete

### A stopped run

- R-101 Where a run is stopped, no node other than the run has the outcome stopped.
- R-189 Where `--halt-on-failure` is given, a run that has had a failure (§ Outcomes and durations) and is not aborted is stopped.

### An aborted run

- R-102 A run that R-183 does not abort is aborted with reason *process failed* where:
  - it does not finish: its event stream ends without a `RunCompleted`, `RunStopped` or `RunAborted` event, or any other record of how the run ended;
  - it reports that it completed, and its worker then ends without writing the worker's result for Mill;
  - it loses one of its processes; or
  - it reports that it completed while a suite, scope or test that ran in it, other than a suite that was never opened, has no closing event and is not below a suite whose closing event reports that the suite aborted.
- R-171 A run that reports that it completed, and has a failure attached, is aborted.
- R-073 When a run's process dies, the consolidated output holds every event and all output that the run handed to the operating system before the process died.

### `scalatest/test` does not run

- R-061 If a non compile task Mill must complete before starting `scalatest/test` fails, then `scalatest/test` neither runs nor produces any consolidated output.
- R-062 If another goal on the same `mill` command line fails before `scalatest/test` starts and Mill's `--keep-going` is not given, then `scalatest/test` neither runs nor produces any consolidated output.

### A test module that `scalatest/test` cannot run

A *test module that `scalatest/test` cannot run* is one that its check (§ Running the tests) finds to be any of:

- a test module that does not test with the release of this fork that the Mill plugin belongs to, such as one that tests with MUnit, uTest, upstream ScalaTest 3.2.20 or another release of this fork;
- a Scala.js test module whose JS environment is not `NodeJs` or `JsDom`;
- a test module whose `testArgsDefault` has an argument that ScalaTest does not recognise.

Requirements:

- R-167 IF a selected test module is a test module that `scalatest/test` cannot run, THEN `scalatest/test` fails before any test starts, naming each such module.
- R-168 IF a selected test module is a test module that `scalatest/test` cannot run, THEN `scalatest/test` does not write any human-readable or JSON output.
- R-169 IF a selected test module is a test module that `scalatest/test` cannot run, THEN each file that `scalatest/test` was to write only human-readable or JSON output to is left deleted or emptied.

## Interrupting `scalatest/test`

- R-069 `scalatest/test` does not behave specially when interrupted, as by Ctrl-C.

## An unsupported Mill release

- R-157 When the running Mill release is not a supported Mill release, `scalatest/test` warns, naming the running Mill version: on the console and in each progress file, before any test starts; and in each human-readable and JSON output.
- R-158 When the running Mill release is not a supported Mill release, the behaviour of `scalatest/test`, other than its warning that the release is not supported, is undefined.
