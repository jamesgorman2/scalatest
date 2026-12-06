# Event-stream test reporting for Mill

Scale: epic.

## Summary

Testing a Mill build can start many runs: several modules, parallel runs within a module, and the same suites on several runtimes. Each run prints for itself, so the output interleaves, loses the test structure, and cannot be read as one whole by people or by tools. This epic has each run send what the consolidated output needs in one test event log, and adds a Mill plugin whose test command consolidates the event logs of every run it started into one set of output.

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
- A Mill plugin that hosts the consolidation library, reads the test event log of each run it starts, and adds the test command. The test command runs the tests of every test module its module selectors name, with the emitter on.
- The test command's output arguments:
  - progress and human-readable output on its stdout or in files;
  - JSON output in files;
  - any number of files;
  - the *formatting characters*, which change how human-readable and progress output is written;
  - the *filtering characters*, which omit nodes and messages from human-readable and JSON output.
- A module a build defines to preset a test command's arguments.

The emitter, the consolidation library and the Mill plugin cover runs on the JVM, Scala.js and Native, in test modules on Scala 3.3 or later. On Scala.js, they cover only test modules on Scala.js 1.20.2 or later. The fork does not publish Scala 2 artifacts. On Scala.js, the fork meets § Constraints in every JS environment, but the emitter, the consolidated output and the test command cover only runs in the `NodeJs` and `JsDom` JS environments. The fork meets every requirement below on each runtime, and in each JS environment that the requirement covers.

The Mill plugin runs on Mill 1.x releases no older than the one it is built against; older releases and other Mill major versions are out of scope. Every release of the Mill plugin is a release of this fork. Each release of the Mill plugin lists the Mill releases on which its integration tests passed. Each release of the Mill plugin supports exactly the Mill releases it lists, its *supported Mill releases*.

A test event log's format, the consolidation library's API, the switch by which the Mill plugin turns the emitter on, and the JSON output's format are not promised to stay compatible across releases of this fork: any release may change them. No caller outside this fork may rely on the test event log's format, the consolidation library's API or that switch. The JSON output's format does not have a version of its own. Within one release of this fork, the consolidation library reads every test event log that the release's emitter writes.

### Out of scope

- sbt and command-line front ends for the consolidation library.
- A supported way to turn the emitter on outside Mill.
- Carrying an event's payload, or any other part of an event or throwable that the consolidated output neither shows nor uses.
- Changing any existing ScalaTest reporter.
- New or changed ScalaTest runner arguments, beyond the switch by which the Mill plugin turns the emitter on. The test command's `-o` and `-f` arguments and their characters belong to the test command, not to ScalaTest's runner.
- A consolidated HTML report; a follow-up epic.
- A consolidated CTRF (Common Test Report Format) report; a possible later feature.
- Build tools other than Mill.
- Consolidated output for Scala.js runs in a JS environment other than `NodeJs` and `JsDom`: `ExoegoJsDomNodeJs`, `Phantom`, and the browsers that `Selenium` and `Playwright` drive; browsers are a possible later feature.
- A `--local` option on the test command, running each module as `testLocal` does, in Mill's JVM.
- A `--cached` option on the test command, returning cached test results, each flagged as cached (newer than the last edit) or missing.
- A dry-run option on the test command, listing each module selector's test structure without running tests; a possible later feature.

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

- R-003 Test runs launched by Metals, Bloop and IntelliJ behave as they do against ScalaTest 3.2.20, including in a build that uses the Mill plugin, on every Mill release the plugin runs on, whether or not it is a supported Mill release. IntelliJ's test runs behave so in each mode in which IntelliJ's Scala plugin runs ScalaTest:
  - *forked*: the IDE calls `Runner.run` with only its own `-C` reporter, compiled against ScalaTest 3.2.20;
  - *sbt shell*: the IDE forces `-oDU` and parses the text ScalaTest prints;
  - *BSP*: the build server runs `Framework` and forwards its test-interface events.
- R-060 In a build that uses the Mill plugin, on every Mill release the plugin runs on, whether or not it is a supported Mill release, Mill's test tasks (`testForked`, `testOnly`, `testCached` and `testLocal`), including when run as `mill __.test`, behave as they do without the plugin.

## What each run reports

- R-063 Neither the emitter nor the Mill plugin changes its output based on any ScalaTest reporter configuration.
- R-011 The test event log and the consolidated output carry each captured value verbatim.

## Test structure

### Nodes

- R-096a A node is one of:
  - root - the test command itself
  - module
  - run
  - suite
  - scope
  - test
- R-135 Every run is a run node under its module.
- R-130c The node tree contains each node that was registered and/or executed.
- R-130d The node tree is organised by the registration and execution hierarchy.
- R-130e A suite, scope or test that is executed more than once appears once for each execution, in the structure of that execution.
- R-104 All nodes are identified by their position in the node tree
- R-105 The node tree is ordered by declaration order, when known, otherwise alphanumeric by label, then execution order where two siblings have identical labels
- R-097a All output, other than Mill's line `[error] <task> task failed` for a task that the test command runs, is captured and attached to a node. Output is stdio, and `info`, `alert`, `note` and `markup` messages.
- R-097b All output is attached to the most specific identifiable node.
- R-043 All captured output keeps its order within a node, whatever its source.
- R-072a A runner that is not a run, such as Mill's discovery runner, does not create a node.
- R-155 A failure that no run, suite, scope or test records, and that can be attributed to one selected test module, is attached to that module's node, as where the module's discovery runner failed.
- R-156 A failure that no run, suite, scope or test records, and that cannot be attributed to one selected test module, is attached to the root.

### Outcomes and durations

The requirements below use these terms:

- A suite, scope or test *ran* where an event that ScalaTest sends to its reporters reports it or a node below it.
- A node's *closing event* is the event that reports how that node ended.
- A suite, scope or test is *opened* where an event that ScalaTest sends to its reporters reports that the node started. A suite whose `run` is called directly, such as a suite that a test runs or a suite nested in a `DocSpec`, is never opened.
- A *pseudo-suite* is a suite that ScalaTest creates only to run another suite's tests, such as `DistributedTestRunnerSuite`, the instance that `ConfigMapWrapperSuite` wraps, or the per-test instance that `OneInstancePerTest`, `RandomTestOrder` or `ParallelTestExecution` creates. A suite that user code runs itself is not a pseudo-suite.
- Within a run whose execution hierarchy does not match its registration hierarchy, a registered test that never ran is *attributed* where a test that ran in the same run has the same ScalaTest test name and belongs to a suite with the same `suiteId`. A registered suite or scope that never ran is *attributed* where it has registered tests below it and all of them are attributed.

Requirements:

- R-098a Every test has a recorded outcome. 
- R-098b An execution of a scope has an outcome only when that execution is pending or aborted.
- R-098c An execution of a suite has an outcome only when that execution is aborted. 
- R-098d A run has an outcome only when the run is aborted or stopped. 
- R-098e A module or the root has an outcome only when a failure is attached to it.
- R-095a A suite, scope or test that never ran and is not attributed is reported as aborted with reason *not run* where it is:
  - the suite of an assigned test class that no run ran; or
  - recorded in its run's test structure.
- R-095b A suite, scope or test that ran and has no closing event is reported as aborted, unless it is a pseudo-suite.
- R-103 A node's duration is measured from that node's own start and end, and a node whose start or end was not measured does not have a duration.

### Failed nodes

A *failing outcome* is any outcome other than succeeded, ignored or pending.

- R-046c A node fails if, and only if:
  - the node has a failing outcome;
  - a failure, a compilation error included, is attached to the node; or
  - one of the node's children fails.

## The consolidation library

- R-023 The consolidation library is published and does not depend on any Mill artefact.
- R-113 Given the same runs and inputs, the consolidation library produces the same human-readable and JSON output when called without Mill as when the Mill plugin calls it.

## The test command

- R-054 In a Mill build, only a test command produces consolidated output.

### Test command arguments

- R-055 The test command's arguments let the user, or a module that presets them, specify:
  - one or more module selectors, each a separate argument; `+` cannot join them, because Mill consumes it before the test command runs;
  - optional class globs and framework arguments, as Mill's `testOnly` takes them, applying alike to every selected test module;
  - whether the test command halts on the first failure (`--halt-on-failure`) or runs every selected test module.
- R-126 A build can define a module that presets a test command's arguments, such as module selectors and tags, so that a `mill` command naming only that module runs that test command.
- R-125a The test command accepts and passes on the following ScalaTest arguments with their values: `-D`, `-n`, `-l`, `-P`, `-m`, `-w`, `-F`, `-T`, `-t`, `-z`, `-S` and `-W`.
- R-125b The test command fails on any unknown arguments
- R-056a Unless `--halt-on-failure` is given, the test command runs the tests of every selected test module whatever happens to other modules' runs, whether or not Mill's `--keep-going` is given.

### ScalaTest Arguments

- R-161 A test module's `testArgsDefault` arguments outside `-D`, `-n`, `-l`, `-P`, `-m`, `-w`, `-F`, `-T`, `-t`, `-z`, `-S` and `-W` are suppressed and not passed to ScalaTest.
- R-162 An argument in a test module's `testArgsDefault` that ScalaTest does not recognise fails the test command before any test starts, naming the argument.

### Running the tests

A task's *task folder* is the folder Mill gives that task to write its files in.

- R-053a When class globs are provided, the test command runs each selected test module's tests as Mill's `testOnly` with the provided globs
- R-053b When no class globs are provided, the test command runs each selected test module's tests as Mill's `testForked`
- R-056b A selected test module may compile and run without waiting for any other test module whose compilation it does not depend on
- R-159 The test command gives each selected test module a module folder.
- R-160 Every file Mill's `testOnly` or `testForked` would write in a selected test module's task folder, other than its JUnit XML report, is written at the same relative path in that module's module folder instead.
- R-092 The test command does not require any additional annotation of existing mill test modules. 

### Failure

- R-137 The test command fails if any node has failed.

### Test command outputs

- R-153 Any combination of outputs may be configured.
- R-154 All configured outputs use the same node tree.
- R-027 Human-readable and JSON output are written after the last run has ended.
- R-106h The test command writes its output on stdout through Mill, with Mill's line prefix.
- R-047 The test command does not write a JUnit XML report.
- R-040 Nothing written to stdout or stderr by a run that a test command starts reaches the console except through the consolidated output.
- R-129 No line that Mill's test runner writes for a test class it runs, such as `Running Test Class <name>`, is captured from the processes of a run a test command starts.
- R-050a The test command neither captures nor changes:
  - the output of other tasks named on the same `mill` command line;
  - Mill's own output, except:
    - Mill's line `[error] <task> task failed` for a task that the test command runs;
    - what Mill writes to standard output or standard error, rather than through its logger, while the consolidation is open, on the test command's own thread or in work that the thread hands to Mill's task pool.
- R-170 The test command drops Mill's line `[error] <task> task failed` for each task that the test command runs, from the console and from captured output.
- R-050b when the test command is run with other tasks, or run multiple times within a single invocation of `mill`, it may interleave output
- R-044 For each run a test command starts, the console does not show the following outside the consolidated output:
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
- R-138 each `-o` and `-f` may be provided with filtering and formatting characters
- R-139 filtering and formatting characters are local to the argument to which they are attached
- R-127a For each filtering character given, human-readable and JSON output omit what that character names: `c` succeeded tests, `x` ignored tests, `e` pending tests, `o` info, `m` markup and `r` pending scopes.
- R-127b Human-readable and JSON output omit a scope that has not failed when all its children have been omitted by filtering characters or by this rule.
- R-077 When the test command starts, before any test starts, the test command deletes or empties each existing file that it will write consolidated output to.
- R-163 IF a file an `-f` names cannot be deleted or emptied before any test starts, as where a folder is at its path, THEN the test command fails before any test starts, naming the path.
- R-164 IF a file an `-f` names cannot be deleted or emptied before any test starts, THEN the test command does not produce any consolidated output.
- R-165 IF a file an `-f` names cannot be written, THEN the test command fails, naming the file.
- R-166 IF a file an `-f` names cannot be written, THEN the test command still writes every other output.
- R-147 The test command attempts to delete each file an `-f` names whose output it could not write whole.
- R-087 Worker output is captured against a run, module or root.

### Human-readable output

- R-106a Human-readable output prints each node's label, or the node's name where the node has no label.
- R-106b Human-readable output prints the node tree with each child indented from its parent.
- R-106c Human-readable output prints every module, suite, scope and test of the node tree, except:
  - where a filtering character removes nodes
  - where a suite or scope is reported as aborted and none of its children ran, no node below it is printed
- R-106d Human-readable output prints each node's outcome and outcome message.
- R-106e Human-readable output prints the output attached to each node, less what the filtering characters given omit
- R-106f Human-readable output prints in colour, unless the `w` formatting character is given
- R-106g Human-readable output prints durations only when the `d` formatting character is given
- R-143 Human-readable output shows the root only where a failure or output is attached to the root.
- R-144 Human-readable output shows a run only where the run has output attached, the run aborted or stopped, or the run was assigned test classes and ran none of them.
- R-149 Where human-readable output prints in colour, it shows each failed node as failed.
- R-140 Human-readable output starts after the last progress output, if human-readable and progress output are enabled together
- R-141 Human-readable output ends with a summary line that is identical to the last progress output, regardless of whether progress output was enabled.

### JSON output

- R-028 JSON output encodes the node tree, per the JSON schema `../../mill-plugin/consolidated.schema.json`.
- R-084 The JSON output records the release of this fork that wrote it.
- R-074a The JSON output shows whether each run completed, stopped or aborted.
- R-148 The JSON output shows, for each node, whether the node failed.

### Progress output

- R-090a Progress output reports the number of suites and tests expected to run, and the number of each that has ended so far, by outcome.
- R-090b Progress output always reports the most recent values, including the number of expected tests
- R-090c Progress output reports as new data is available to it
- R-090d Progress output *may* debounce output to reduce writes when numbers change rapidly
- R-090e Progress output uses colour, unless the `w` formatting character is given
- R-089 Progress output attempts to redraw in-place
- R-091 Progress output's lines on stdout do not erase Mill's own console output

## Runs that do not complete

### A stopped run

- R-101 Where a run is stopped, no node other than the run has the outcome stopped.

### An aborted run

- R-102 A run is aborted with reason *process failed* where:
  - it does not finish;
  - it reports that it completed, and its worker then ends without writing the worker's result for Mill;
  - it loses one of its processes; or
  - it reports that it completed while a suite, scope or test that ran in it, other than a pseudo-suite or a suite that was never opened, has no closing event and is not below a suite whose closing event reports that the suite aborted.
- R-073 When a run's process dies, the consolidated output holds every event and all output that the run handed to the operating system before the process died.

### The test command does not run

- R-061 If a non compile task Mill must complete before starting the test command fails, then the test command neither runs nor produces any consolidated output.
- R-062 If another goal on the same `mill` command line fails before the test command starts and Mill's `--keep-going` is not given, then the test command neither runs nor produces any consolidated output.

### A test module the test command cannot run

A *test module the test command cannot run* is either of:

- a test module that does not test with the release of this fork that the Mill plugin belongs to, such as one that tests with MUnit, uTest, upstream ScalaTest 3.2.20 or another release of this fork;
- a Scala.js test module whose JS environment is not `NodeJs` or `JsDom`.

Requirements:

- R-167 IF a module selector resolves to a test module the test command cannot run, THEN the test command fails before any test starts, naming each such module.
- R-168 IF a module selector resolves to a test module the test command cannot run, THEN the test command does not produce any consolidated output.
- R-169 IF a module selector resolves to a test module the test command cannot run, THEN each file the test command was to write consolidated output to is left deleted or emptied.

## An interrupted test command

- R-069 The test command does not behave specially when interrupted, as by Ctrl-C.

## An unsupported Mill release

- R-157 When the running Mill release is not a supported Mill release, the test command warns, naming the running Mill version: on the console and in each progress file, before any test starts; and in each human-readable and JSON output.
- R-158 When the running Mill release is not a supported Mill release, the test command's behaviour, other than its warning that the release is not supported, is undefined.
