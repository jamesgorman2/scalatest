# Event-stream test reporting for Mill: architecture, data flow

Part of [ARCHITECTURE.md](ARCHITECTURE.md).

`scalatest/test` runs each selected module's tests under a task context it supplies (`decisions/test-command.md` "A test module's definition does not need to change for `scalatest/test` to run it."). It gives each run:

- the module's own ScalaTest arguments that `SPECIFICATION.md` R-161 lists, found with core's argument parser, except:
  - its suite matchers and the test matchers attached to them, where a test argument is a suite matcher (R-181);
  - every test matcher, where a test argument is a test matcher (R-182);
  - any `-n`, `-P`, `-F`, `-T`, `-S` or `-W` that a test argument also gives;
- the test arguments of `scalatest/test` (`SPECIFICATION.md` R-053a, R-053b);
- the arguments it adds, among them the runner argument.

On the JVM, the suite matchers that remain, and the test matchers attached to them, do not reach a run as the user wrote them:

- `scalatest/test` applies the suite matchers itself, to choose the test classes that the module's workers run.
- Where a suite has test matchers of its own, and no other suite matcher selects every test of it, `scalatest/test` gives them to each worker as suite test arguments (`ARCHITECTURE-APIS.md` § The emitter and the Mill plugin), so that each suite runs the tests that `SPECIFICATION.md` R-179 and R-180 state.

Where a module has no test class to run, `scalatest/test` does not start any test process of the module on any runtime (`SPECIFICATION.md` R-174). Where a module gives no test result (`SPECIFICATION.md` § Running the tests) and has not failed for another reason, `scalatest/test`:

- records this with `ModuleResultStateBuilder.noTestsMatched` (`ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library, Record), where it was given a filter argument (`.docs/ubiquitous-language.md` **Filter argument**; R-098e);
- otherwise attaches a failure to the module with `ModuleResultStateBuilder.addFailure` (R-178).

Where a test class of the module is *not run* with the reason *could not start*, and the module has not failed for another reason, `scalatest/test` attaches a failure that names each such class to the module (R-197).

`scalatest/test` then ends the module. It decides this for each module on its own, once it knows that the module has no test class to run or once the module's last test process has ended, so no module waits for another (R-056b).

Once the consolidation has ended, where every selected module has the outcome `NoTestsMatched` and no failure is attached to the root, `scalatest/test` fails, naming the filter arguments. It then does not write human-readable or JSON output, and writes what it has captured, including its runs' output, to Mill's console (R-175 to R-177).

`scalatest/test` runs the tests as follows, except for what it does not start once it has halted (below):

- on the JVM:
  - For a module that does not set `testBatchFrameworkTasks`, it runs the module's test discovery itself without the runner argument (`decisions/architecture-running-tests.md` "The plugin runs a module's test discovery itself…"). Where the module has no test class to run, it does not start any worker (above). Otherwise it lays out Mill's test queue, then starts each worker Mill 1.3.1's `testOnly` or `testForked` would start through `TestModuleUtil.runTestFuture`, and waits for every worker (`SPECIFICATION.md` R-053a, R-053b).
    - Where `testParallelism` is on, unless exactly one test class is queued, each worker is forked through its own task context, as `testForked` does, and the workers run in parallel on Mill's pool.
    - Otherwise each worker runs on the thread of the anonymous task `scalatest/test` builds for the module, one after another.
  - For a module that sets `testBatchFrameworkTasks`, it does not run discovery, and neither does Mill 1.3.1. It gives each fork group's worker the group's class list as `testForkGrouping` gives it, less the classes the suite matchers do not keep (`SPECIFICATION.md` R-053a, R-053b; `research/mill-plugin-conventions.md` § 5).
    - `scalatest/test` starts one worker for each fork group that holds a class the suite matchers keep, through `TestModuleUtil.callTestRunnerSubprocess`, and waits for every worker.
    - Where the module's fork groups do not have any class to run, it does not start any worker (above). Mill's `testForked` instead runs fork group 0's worker on an empty queue.
    - Where more than one fork group holds a class the suite matchers keep, each worker is forked through its own task context, as `testForked` does, whatever the module's `testParallelism`.
    - Otherwise the one worker runs on the thread of the anonymous task `scalatest/test` builds for the module;
- on Scala.js and Native, which are not built yet (`ROADMAP.md` features 11 to 13), it evaluates the module's own Mill test task: `testOnly`, with the class globs as its selectors, where class globs are given, and `testForked` otherwise. In that evaluation only, it replaces two task values (`decisions/architecture-running-tests.md` "The plugin installs each launcher by replacing a task's value…"):
  - it swaps in the module's launcher: on Scala.js the value of `jsEnvConfig` becomes a copy whose `executable` is the launcher, and on Native the value of `nativeLink` becomes the launcher;
  - the value of `testReportXml` becomes `None`, so that Mill's test body does not write a JUnit XML report into the module directory (`SPECIFICATION.md` R-047).

Before it starts any of a module's test processes, `scalatest/test` knows the module's test classes, and gives them to the library as the module's planned test classes (`ARCHITECTURE-MODULES.md` § Mill plugin, Test manifest):

- on the JVM:
  - for a module that does not set `testBatchFrameworkTasks`, as the classes it chooses for each fork group's queue from its own discovery, which does not start any test;
  - for a module that sets `testBatchFrameworkTasks`, as the class list it gives each fork group's worker;
- on Scala.js and Native, which are not built yet (`ROADMAP.md` features 11 to 13), as the classes the class globs keep among the test classes it learns itself before it evaluates the test task, because Mill's test task discovers them only inside its own body (`research/mill-worker-channels.md` § 4).

Once its arguments parse, and before it resolves its module selectors, `scalatest/test` deletes each existing file an `-f` names (`SPECIFICATION.md` R-077). Where `scalatest/test` then fails because a module selector does not resolve to a test module, or because it cannot run a selected module, it does not write human-readable or JSON output, so a file that was to hold only that output stays deleted (R-169). Where a folder is at such a path, a file there cannot be deleted, or a parent folder of the path is a file, `scalatest/test` fails at once, naming the path (R-163).

Before any test starts, `scalatest/test` checks each selected JVM test module. It does so in a first nested evaluation of its own, with fail-fast off whether or not `--halt-on-failure` is given, over one anonymous check task for each such module:

- A module's check task reads the module's `testArgsDefault` and resolves the module's runtime dependencies with the module's own Coursier resolver, fetching metadata only. It does not evaluate a compile, so each module's tests wait on every selected module's dependency resolution, but on no other module's compile (`SPECIFICATION.md` R-056b).
- A module's check fails where its check task, or a task upstream of its check task, fails.
- A check task is anonymous because the plugin cannot add a named task to a module whose definition need not name the plugin. Mill therefore does not cache a check, and `scalatest/test` resolves every selected module's dependencies again each time it is evaluated. Coursier caches the metadata, so a repeat check downloads nothing.
- A JVM test module tests with the release of this fork if its resolved runtime dependencies hold `com.edc:scalatest-core_3` at the version the library was built at (`ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library, Version).
- `scalatest/test` fails where a module selector does not resolve to a test module, or where it cannot run a selected module (`SPECIFICATION.md` R-167). `scalatest/test` then does not write human-readable or JSON output, and writes what it has captured to Mill's console. Once progress output is built ([Progress output on Mill's console](https://github.com/jamesgorman2/scalatest/issues/513)), it ends with zero counts where a selected module cannot be run, and writes nothing where a module selector does not resolve.
  - A `testArgsDefault` argument that core's argument parser rejects counts as one that ScalaTest does not recognise (R-162; `ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library).
  - The failure names each module that `scalatest/test` cannot run, and the first argument in the module's `testArgsDefault` that the parser does not recognise or rejects.
  - `scalatest/test` fails for a module that it cannot run even where another module's check failed, and the failure then names that other module too.
- Otherwise, `scalatest/test` gives each module whose check failed that failure with `ModuleResultStateBuilder.failedToStart`, which ends the module, and runs none of that module's tests.

Unless it has halted (below), `scalatest/test` then runs the tests in a second nested evaluation of its own, with fail-fast off unless `--halt-on-failure` is given (below), over every selected module except those whose check failed (`decisions/architecture-running-tests.md` "`scalatest/test` runs every selected module's tests in one nested evaluation of its own…"). On the JVM, each such module's tests run in an anonymous task `scalatest/test` builds for the module, downstream of only that module's inputs (`decisions/architecture-running-tests.md` "Inside the nested evaluation, each selected JVM test module's tests run in an anonymous task…"). On Scala.js and Native, each selected module's tests are to run in the module's own Mill test task (`ROADMAP.md` features 11 to 13). On every runtime, where a task upstream of the task that runs a module's tests fails, the nested evaluation never runs the task that runs the module's tests.

Where the task that runs a module's tests itself fails, what `scalatest/test` does depends on the module's state (`SPECIFICATION.md` R-184):

- where the module has not ended, it gives the module the failure with `ModuleResultStateBuilder.failedToStart`;
- where the module has ended without failing, it attaches the failure to the root, naming the module, and the module keeps its outcome;
- where the module has ended and has failed, it attaches nothing, because the task fails wherever its module has failed.

A module's tests did not start where:

- the first nested evaluation, of the check tasks, threw, so the second did not run;
- the second nested evaluation never ran the task that runs them, whether it returned or threw;
- the module has no test class to run;
- `scalatest/test` had halted (below).

Where the second nested evaluation throws, the other modules' tests still run, except those that have not started when `scalatest/test` halts (below): `mill.exec.Execution` in Mill 1.3.1 waits for every other task to finish, and only then rethrows.

`scalatest/test` calls `ModuleResultStateBuilder.failedToStart` (`ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library, Record) to end each module that it has neither started nor ended, except where a nested evaluation returned and the module's tests did not start because `scalatest/test` had halted (below). It gives the call:

- the module's own failure, such as the failure of a task upstream of the module's tests, where the second nested evaluation returned and its results contain that failure;
- where either nested evaluation threw, the failure `the tests did not run, because of a failure attached to the root`. Mill does not give any results where its evaluation throws, so a module whose own compile failed gets this failure too.

Where `--halt-on-failure` is given, `scalatest/test` halts (`SPECIFICATION.md` R-185) at the first of these, and a later one changes nothing:

- The plugin records something that fails a module, such as an event that reports a failed test, or the end of a test worker that died. The plugin reads from the consolidation library that the module has failed (`ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library, Read). If the files of a fork group cannot be written, the plugin does not need that read, because it has attached a failure to the module, which always fails the module. `scalatest/test` therefore halts when a run reports a failed test, not when the module's task ends.
- The first nested evaluation has returned, at least one module's check failed, and no check found a module that `scalatest/test` cannot run (above).
- A task of the second nested evaluation fails, such as a compile upstream of a module's tests. The plugin learns of the failure as the task ends, through Mill's prompt (`ARCHITECTURE-EXTERNAL-SYSTEMS.md`), but does not learn which task failed. It still records the module's own failure from the nested evaluation's results.

Except on the thread that reads a run's test event log, a fatal error in Mill's JVM does not halt `scalatest/test`, although the module whose task threw the error gets a failure. `scalatest/test` still halts for an ordinary failure after such an error. A fatal error on the thread that reads a run's test event log stops the reading. The plugin records that as a failure when the run's test worker ends, and `scalatest/test` then halts. A fatal error is one that `scala.util.control.NonFatal` does not match, other than a `LinkageError`. Mill treats a `LinkageError` as an ordinary failure of its task, so `scalatest/test` halts for one.

Once `scalatest/test` has halted, it stops work at three levels.

No new module-level work starts:

- The plugin does not start any further module's tests or test worker.
- Mill can still start another module's compile until the task of the module that failed has ended and Mill's fail-fast takes effect. The tests of the module being compiled do not start.

The queue of each active module is drained:

- The plugin deletes the unclaimed class files from every fork group's queue. A worker that has had no failure of its own then finishes the test class it is on and ends normally (R-192).
- The worker of a fork group in a module that sets `testBatchFrameworkTasks` has no queue. Unless such a worker has had a failure of its own, it runs its whole class list (R-192).
- A queued test class can very occasionally still start, because a worker that has had no failure of its own claims it before the plugin deletes its file, or because Windows does not let the file be deleted. Such a class is reported with its real results, not as *not run*.

A worker that has had a failure stops:

- Each test worker stops its own run, because `scalatest/test` gave it the argument `--worker-halt-on-failure` (`ARCHITECTURE-APIS.md` § The emitter and the Mill plugin).
- A worker that has had a failure goes on claiming classes from its queue until the queue is empty. The worker does not run those classes, and its run records each one as not run while its test event log is open. A batch worker goes through the rest of its class list in the same way.
- A worker whose failure is that its run's test event log ended first finishes the test class that it is on. `scalatest/test` learns of that failure only as the worker ends. Unless `scalatest/test` has halted by then for another failure, it has not drained the queue, so the worker can claim every class that is left there. The run records none of them.

What did not start is recorded:

- Each module whose tests did not start because `scalatest/test` had halted is ended as *not run*, with no start time and no failure (R-186), except where the nested evaluation threw before Mill started the module's task. Mill then gives no results, so the plugin cannot tell a module that did not start for that reason from a module whose own upstream task failed. Such a module gets the failure above that names the root.
- Once the workers of a module that started have ended, the plugin tells the library that `scalatest/test` had halted, with `ModuleResultStateBuilder.workersEnded` (`ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library, Record). The plugin does not tell the library which files it deleted, because on Windows a worker's claim files can name a class whose file the plugin deleted.
- Each suite, scope and test of a failed test class that neither started nor ran is *not run* too, where the run recorded that it halted on that failure (R-186). The consolidation library finds these suites, scopes and tests from the run's event stream. A nested suite whose tests ran before the suite could start is shown with their results (`ARCHITECTURE-APIS.md` § The emitter and the Mill plugin, item 3).

```mermaid
flowchart LR
  subgraph PROC["Each process running a run"]
    N[Suites, scopes, tests] --> W[Structure wrapper]
    N -- "event with its origin: node path, execution path; a starting instance's scopes and tests" --> EM[Emitter]
    W -- bare Event --> X["Sorting and existing reporters, test-interface"]
    W -- "a top-level suite's structure; event without an origin, with the wrapper's node" --> EM
    RS[Senders outside every wrapper] -- bare Event --> X
    RS -- "event, as the run's" --> EM
    TC[Test output capture] -- "output captured against a node" --> EM
    EM --> ENC[Codec: encoder]
  end
  subgraph MILL["Mill's JVM"]
    CMD["scalatest/test"] -- "test classes and suite test arguments on the JVM, a task context, runner argument, launcher in jsEnvConfig (Scala.js) or nativeLink (Native)" --> TASK["Mill's test queue or callTestRunnerSubprocess (JVM), or test task (Scala.js, Native)"]
    DEC["Event log reading (core's decoder, through the library)"]
    CAP[Process capture]
    LIB[Consolidation library]
    WR["The plugin's writers, over the library's human-readable and JSON writers"]
    LOG["Mill logging of scalatest/test"]
    NT["Tasks of the nested evaluations"]
    OCAP["scalatest/test output capture"]
  end
  PROC -- "claims, in the worker's processFolder, and the worker's result, through Mill (JVM)" --> CMD
  CMD -- "writes (Scala.js, Native)" --> LCH["Launcher"]
  TASK -- "starts (JVM)" --> PROC
  TASK -- "starts (Scala.js, Native)" --> LCH -- starts --> PROC
  LCH -- "header: PID, start time" --> LF["Launcher's stdout and stderr files"]
  ENC -- "the run's test event log: a file in the worker's processFolder (JVM), the module's one file (NodeJs, Native)" --> DEC
  ENC -- "the run's test event log, framed lines on stdout (JsDom)" --> LF
  PROC -- "stdout and stderr (Scala.js, Native), less output captured against a node" --> LF
  LF -- "header (Scala.js); events (JsDom)" --> DEC
  LF -- "header; other lines" --> CAP
  PROC -.->|process exit| DEC
  PROC -- "stdout and stderr (JVM), less output captured against a node" --> CAP
  DEC -- "event stream, live" --> LIB
  CAP -- "output captured against the run" --> LIB
  NT -- "lines, through Mill's prompt of the nested evaluations' logger" --> OCAP
  CMD -- "writes to its own streams" --> OCAP
  OCAP -- "output for a module or the root, from Start until the consolidation ends" --> LIB
  OCAP -- "output neither captured nor dropped" --> CON
  CMD -- "module selectors, each run's module and worker, whether each worker wrote its result, failures for each run, output and failures for each module, modules not started, modules in which no tests matched, failures for the root, Mill's name and version, a clock, when each module and the consolidation start and end" --> LIB
  CMD -- "each module's planned test classes, the test classes assigned to each worker, what each worker's result names, if scalatest/test had halted when a module's last worker ended" --> LIB
  LIB -- "halt on failure: which events can fail a node, and that a module has failed" --> CMD
  NT -- "halt on failure: that a task of the second nested evaluation failed, through Mill's prompt" --> CMD
  CMD -- "halt on failure: deletes the unclaimed class files; the argument that makes a worker halt" --> TASK
  CMD -- "halt on failure: modules not run" --> LIB
  LIB -- "runner argument; consolidated test result state; the version the library was built at" --> CMD
  CMD -- "consolidated test result state, once the consolidation has ended" --> WR
  WR -- "human-readable" --> LOG --> CON[Console]
  WR -- "human-readable and JSON" --> OUT["Files the arguments of scalatest/test name"]
  CMD -. "not built yet: consolidated test result state, while the runs execute" .-> PR["The plugin's progress writers"]
  PR -. "counts, redrawn in place or as whole lines" .-> LOG
  PR -. "progress" .-> OUT
```

*A run never writes to the console: what it reports reaches the console only through the consolidation library. A dotted line labelled "not built yet" is a part that is still to be built. A line labelled "halt on failure" applies only where `--halt-on-failure` is given.*

- Human-readable output reaches the console through the Mill logging of `scalatest/test`, which shares the console with Mill's prompt. Progress output is to reach the console as a line of that prompt where Mill redraws the prompt in place, and as whole lines through the same logging everywhere else ([Progress output on Mill's console](https://github.com/jamesgorman2/scalatest/issues/513); `decisions/capture-and-console.md` "Progress output on the console is a line of counts in Mill's own prompt…").
- Failure path: a process that dies.
  - The run's test event log contains everything the emitter had handed to the operating system, and event log reading decodes every whole line of it into the run's event stream (`SPECIFICATION.md` R-073).
  - Where the run's event stream ends with neither a closing run event nor a `runEnded` event, the run does not finish. Where it ends after one that says the run completed, the run is aborted because its worker wrote no result for Mill (`ARCHITECTURE-APIS.md` § The emitter and the Mill plugin, "What the library takes"; `SPECIFICATION.md` § An aborted run).
  - Each top-level suite's structure, its nested suites' structures included, arrives as the suite starts. When the process dies, the library therefore knows every scope and test that the first-constructed instance of each started suite, and of each suite that suite nests, registered (`SPECIFICATION.md` R-095a). The library does not know a scope or test that only a further `structure` event would have added. A suite that the process died while building sent no structure, so the library knows only its test class, from the run's `testClassStarting` event. A test class that the run never started on sent nothing, so the library knows it only from the module's test manifest.
  - What the process wrote to stdout and stderr still reaches the library through process capture.
  - A process that dies before any run exists in it writes nothing to a test event log; the plugin attaches to the process's module a failure that holds the output captured from its streams (R-097b).
  - As the worker ends, `scalatest/test` gives the library the worker's assigned test classes, from its claim files or its class list (`ARCHITECTURE-MODULES.md` § Mill plugin, Test manifest). On the JVM:
    - Like Mill, `scalatest/test` does not replace a queue worker that died. The classes that no worker had claimed therefore stay in the fork group's queue once the group's last worker has ended, except where `scalatest/test` has halted and the plugin has deleted their files (above). A module that sets `testBatchFrameworkTasks` does not leave any class in a queue.
    - A batch worker that died was assigned its whole class list. The list can contain a class that the run would not have started on anyway, such as a `@DoNotDiscover` class, because nothing tells `scalatest/test` that the run would not have started on it.
- Failure path: a run whose test event log is lost.
  - The run's event stream ends without saying how the run ended, but its worker goes on: it runs further test classes, or passes over them under `--halt-on-failure`, and writes its result for Mill. The run does not finish, so it is aborted.
  - `scalatest/test` gives the library the worker's result and assigned test classes, as it does for every worker. `ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library, Record, states how the library uses the result.
