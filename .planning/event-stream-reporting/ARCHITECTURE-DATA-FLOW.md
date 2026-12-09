# Event-stream test reporting for Mill: architecture, data flow

Part of [ARCHITECTURE.md](ARCHITECTURE.md).

`scalatest/test` runs each selected module's tests under a task context it supplies (`decisions/test-command.md` "A test module's definition does not need to change for `scalatest/test` to run it."). It gives each run:

- the module's own ScalaTest arguments that `SPECIFICATION.md` R-161 lists, found with the argument splitter, except any `-P`, `-F`, `-T`, `-S` or `-W` that a framework argument also gives;
- the framework arguments of `scalatest/test`, in the order given (`SPECIFICATION.md` R-053a, R-053b);
- the arguments it adds, among them the runner argument.

A class glob keeps each test class whose fully qualified name it matches, as under Mill's `testOnly`. Where no class glob is given, every test class is kept.

`scalatest/test` runs the tests:

- on the JVM:
  - For a module that does not set `testBatchFrameworkTasks`, it runs the module's test discovery itself without the runner argument (`decisions/architecture-running-tests.md` "The plugin runs a module's test discovery itself…"). Where class globs are given and keep no class the discovery finds, it does not start any worker of the module. Otherwise it lays out Mill's test queue, then starts each worker Mill 1.3.1's `testOnly` or `testForked` would start through `TestModuleUtil.runTestFuture`, and waits for every worker (`SPECIFICATION.md` R-053a, R-053b).
    - Where `testParallelism` is on, unless exactly one test class is queued, each worker is forked through its own task context, as `testForked` does, and the workers run in parallel on Mill's pool.
    - Otherwise each worker runs on the thread of the anonymous task `scalatest/test` builds for the module, one after another.
  - For a module that sets `testBatchFrameworkTasks`, it does not run discovery, and neither does Mill 1.3.1. It gives each fork group's worker the group's class list as `testForkGrouping` gives it, less the classes the class globs of `scalatest/test` do not keep (`SPECIFICATION.md` R-053a, R-053b; `research/mill-plugin-conventions.md` § 5).
    - `scalatest/test` starts one worker for each fork group that holds a class the class globs keep, through `TestModuleUtil.callTestRunnerSubprocess`, and waits for every worker.
    - Where class globs are not given and the module's fork groups do not hold any class, it runs fork group 0's worker on an empty queue. Where class globs are given and keep no class, it does not start any worker of the module.
    - Where more than one fork group holds a class the class globs keep, each worker is forked through its own task context, as `testForked` does, whatever the module's `testParallelism`.
    - Otherwise the one worker runs on the thread of the anonymous task `scalatest/test` builds for the module;
- on Scala.js and Native, it evaluates the module's own Mill test task: `testOnly`, with the class globs as its selectors, where class globs are given, and `testForked` otherwise. In that evaluation only, it replaces two task values (`decisions/architecture-running-tests.md` "The plugin installs each launcher by replacing a task's value…"):
  - it swaps in the module's launcher: on Scala.js the value of `jsEnvConfig` becomes a copy whose `executable` is the launcher, and on Native the value of `nativeLink` becomes the launcher;
  - the value of `testReportXml` becomes `None`, so that Mill's test body does not write a JUnit XML report into the module folder (`SPECIFICATION.md` R-047).

Before it starts any of a module's test processes, `scalatest/test` knows the module's test classes, from which it later compiles the test manifest (`ARCHITECTURE-MODULES.md` § Mill plugin):

- on the JVM:
  - for a module that does not set `testBatchFrameworkTasks`, as the queue it lays out for each fork group from its own discovery, which does not start any test;
  - for a module that sets `testBatchFrameworkTasks`, as the class list it gives each fork group's worker;
- on Scala.js and Native, as the classes the class globs keep among the test classes it learns itself before it evaluates the test task, because Mill's test task discovers them only inside its own body (`research/mill-worker-channels.md` § 4).

Once its arguments parse, and before it resolves its module selectors, `scalatest/test` deletes each existing file an `-f` names (`SPECIFICATION.md` R-077). Every later failure before **Start** therefore leaves each such file deleted (R-169). Where a folder is at such a path, or a file there cannot be deleted, `scalatest/test` fails at once, naming the path (R-163).

Before any test starts, `scalatest/test` checks each selected JVM test module. It does so in a first nested evaluation of its own, with fail-fast off, over one anonymous check task for each such module:

- A module's check task reads the module's `testArgsDefault` and resolves the module's runtime dependencies with the module's own Coursier resolver, fetching metadata only. It does not evaluate a compile, so each module's tests wait on every selected module's dependency resolution, but on no other module's compile (`SPECIFICATION.md` R-056b).
- A check task is anonymous because the plugin cannot add a named task to a module whose definition need not name the plugin. Mill therefore does not cache a check, and `scalatest/test` resolves every selected module's dependencies again each time it is evaluated. Coursier caches the metadata, so a repeat check downloads nothing.
- A JVM test module tests with the release of this fork if its resolved runtime dependencies hold `com.edc:scalatest-core_3` at the version the library was built at (`ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library, **Read the version the library was built at**).
- `scalatest/test` fails before **Start**, and so does not write consolidated output, where a selected module:
  - is one `scalatest/test` cannot run (`SPECIFICATION.md` R-167); or
  - holds in its `testArgsDefault` an argument that **Split ScalaTest arguments** returns as `Unrecognised` (R-162).

  The failure names each such module and each rejected argument.
- Otherwise, once it has called **Start**, `scalatest/test` adds each module whose check task failed with **Add a module whose tests did not start**, and runs none of that module's tests.

`scalatest/test` then runs the tests in a second nested evaluation of its own, with fail-fast off, over every selected module except those whose check task failed (`decisions/architecture-running-tests.md` "`scalatest/test` runs every selected module's tests in one nested evaluation of its own…"). On the JVM, each such module's tests run in an anonymous task `scalatest/test` builds for the module, downstream of only that module's inputs (`decisions/architecture-running-tests.md` "Inside the nested evaluation, each selected JVM test module's tests run in an anonymous task…"). On Scala.js and Native, each selected module's tests run in the module's own Mill test task. On every runtime, where a task upstream of the task that runs a module's tests fails, the nested evaluation never runs the task that runs the module's tests. Where the task that runs a module's tests itself fails, `scalatest/test` attaches that failure to the module with **Attach output or a failure to a module**.

A module's tests did not start through the gate (`ARCHITECTURE-MODULES.md` § Mill plugin, `scalatest/test`) where:

- the second nested evaluation never ran the task that runs them;
- Mill ran that task, but the gate refused to start the module's tests;
- the second nested evaluation threw before Mill ran that task.

`scalatest/test` adds each module whose tests did not start with **Add a module whose tests did not start** (`ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library):

- with the module's own failure, such as the failure of a task upstream of the module's tests, where the second nested evaluation returned and its results hold that failure;
- otherwise, where a root failure has occurred, with a failure saying that the module's tests did not run because of a failure attached to the root;
- otherwise with no failure.

Under `--halt-on-failure`, the gate also refuses to start a module's tests where the consolidation state (`ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library, **Read the consolidation state**) is failed (`SPECIFICATION.md` R-055).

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
    CMD["scalatest/test"] -- "test classes on the JVM, a task context, runner argument, launcher in jsEnvConfig (Scala.js) or nativeLink (Native)" --> TASK["Mill's test queue or callTestRunnerSubprocess (JVM), or test task (Scala.js, Native)"]
    DEC["Event log reading (core's decoder, through the library)"]
    CAP[Process capture]
    LIB[Consolidation library]
    LOG["Mill logging of scalatest/test"]
    NT["Tasks of the nested evaluations"]
    OCAP["scalatest/test output capture"]
  end
  PROC -- "claims, in the worker's processFolder (JVM)" --> CMD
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
  OCAP -- "output not captured" --> CON
  CMD -- "each run's module, selectors, test classes each process was assigned, modules not started, test classes left in a queue, processes with no run, output and failures for each module, failures for the root, Mill's name and version, a clock, when each module starts and ends" --> LIB
  LIB -- "ScalaTest arguments grouped by flag; runner argument; consolidation state; whether a module has a test result; whether a module has ended abnormally; the modules that failed scalatest/test; the version the library was built at" --> CMD
  LIB -- "on stdout: progress summary, redrawn as events arrive; human-readable, once every stream has ended" --> LOG --> CON[Console]
  LIB -- "each output a -f names: progress as events arrive; human-readable and JSON once every stream has ended" --> OUT["Files the arguments of scalatest/test name"]
```

*A run never writes to the console: what it reports reaches the console only through the consolidation library.*

- Progress output and human-readable output reach the console through the Mill logging of `scalatest/test`, which shares the console with Mill's prompt (`decisions/capture-and-console.md` "Progress output is a summary of the number of suites and tests expected to run…").
- Failure path: a process that dies.
  - The run's test event log contains everything the emitter had handed to the operating system, and event log reading decodes every whole line of it into the run's event stream (`SPECIFICATION.md` R-073).
  - The run's event stream ends without its `runEnded` event, so the library treats the run as one that does not finish (`ARCHITECTURE-APIS.md` § The emitter and the Mill plugin, "What the library takes"; `SPECIFICATION.md` § An aborted run).
  - Each top-level suite's structure, its nested suites' structures included, arrives as the suite starts. When the process dies, the library therefore knows every scope and test that the first-constructed instance of each started suite, and of each suite that suite nests, registered (`SPECIFICATION.md` R-095a). The library does not know a scope or test that only a further `structure` event would have added. A top-level suite that the run never started sent nothing, so the library knows only that suite's class, from the module's test manifest.
  - What the process wrote to stdout and stderr still reaches the library through process capture.
  - A process that dies before any run exists in it writes nothing to a test event log; the plugin adds it to the library with the output captured from its streams (R-097b) and the test classes it was assigned.
  - On the JVM the library still reports each class the dead worker was assigned that no run reported, from the test manifest (`ARCHITECTURE-MODULES.md` § Mill plugin, Test manifest):
    - a queue worker claims one class at a time, so its one such class is the last one it claimed before it died;
    - a batch worker was assigned the class list `scalatest/test` gave it, so every class in that list that no run reported is such a class.
  - Each class that no worker claimed stays in its fork group's queue, and `scalatest/test` adds it with **Add a test class** (`SPECIFICATION.md` R-095a). A module that sets `testBatchFrameworkTasks` does not leave any class in a queue.
