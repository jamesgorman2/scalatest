# Event-stream test reporting for Mill: architecture, modules

Part of [ARCHITECTURE.md](ARCHITECTURE.md).

The epic has three deployable units. Every artifact of this fork, core's included, is published under Maven group `com.edc` (`decisions/architecture-library-and-modules.md` "Every artifact of this fork is published under Maven group `com.edc`…"). Every artifact of this fork is published only to the local Ivy repository (`~/.ivy2/local`), which Coursier, and so Mill, searches by default.

## ScalaTest core

Every artifact the fork's sbt build publishes, scalactic and the style artifacts included, keeps its upstream name and its runtime and Scala 3 suffixes, on every runtime `SPECIFICATION.md` § Scope covers. Each of these artifacts is built with Scala 3.3.8 (`decisions/architecture-library-and-modules.md` "The fork's sbt build compiles with Scala 3.3.8 on every runtime."), with Scala.js 1.20.2 on Scala.js and Scala Native 0.5.12 on Native. `scalatest-compatible`, which the JVM's `scalatest-core` depends on, is Java only and is the one artifact without a suffix. A test module tests with this fork by depending on the fork's artifacts as it would on upstream's, usually through `scalatest`. Every part below is in `scalatest-core`, which the other ScalaTest artifacts depend on, and is internal (`private[scalatest]`).

- **Structure wrapper** — an internal reporter handed to each suite, nested suite and test through `Args.reporter`. It hands the emitter each `Event` it receives that does not have an origin (Emitter, below). Events without an origin are those user code builds, those of an instance that is not registered, and a top-level suite's `SuiteStarting`, `SuiteCompleted` and `SuiteAborted`. The `SuiteStarting`, `SuiteCompleted` and `SuiteAborted` that core sends for a nested suite carry that suite's origin.
  - The wrapper recognises an event the emitter already has, handed off at its send site or by another wrapper, and does not hand that event off again. Only the innermost wrapper that an event without an origin reaches therefore hands that event off (`decisions/architecture-test-structure.md` "An event without an origin is assigned by the innermost structure wrapper it reaches…").
  - A top-level suite's wrapper is installed before the suite's `SuiteStarting` is reported. As the wrapper is installed, the wrapper reads the suite's structure (`ARCHITECTURE-APIS.md` § The emitter and the Mill plugin, the `structure` event) from the constructed suite, its nested suites and the run's filter, and hands that structure to the emitter.
  - The wrapper hands each event without an origin off with the wrapper's own node (Emitter, below).
  - The wrapper passes the bare `Event` on to the reporter it wraps. The wrapper neither adds nor removes an event, and does not change any field of an event, so the build tool still receives ScalaTest's test-interface events for what runs (`SPECIFICATION.md` R-051).
- **Test output capture** — inside the run's process, captures output it can tie to a suite, scope or test against that node, and hands it to the emitter.
  - Output it captures against a node is withheld from the process's stdout and stderr; everything else passes through to them. `SPECIFICATION.md` R-097a, which attaches each piece of output to one node, forces this, because what passes through is captured again off those streams (`ARCHITECTURE-APIS.md` § The emitter and the Mill plugin).
- **Emitter** — when the runner argument is given, writes every event the run reports, the run's test structure and the output the run captures to the run's one test event log, as `ARCHITECTURE-APIS.md` § The emitter and the Mill plugin lists.
  - Events sent outside every structure wrapper, such as the runner's own run events, reach it by an explicit hand-off where they are sent, assigned to the run (`decisions/architecture-test-structure.md` "Events sent outside every structure wrapper reach the emitter by an explicit hand-off at each send site.").
  - The test event log identifies each place in the run's test structure by its node path: its parent's node path followed by the place under that parent (`decisions/architecture-test-structure.md` "The test event log identifies each place in a run's test structure by its node path…"):
    - a suite's place is its `suiteId` and its order among the suites with that `suiteId` under the parent. In a `structure`, that order is the suites' declared order. In the run, that order is the order in which the suites started within one execution of the parent. A top-level suite's parent is the run;
    - a scope's place is its registered text and its index among the scopes of that text under the same parent;
    - a test's place is its test name under its suite: a test's node path is its suite's node path followed by its test name, whichever scope the test sits in.

    Running a parent again runs the same places again. Each execution at a place is a node of its own, and every node at one place shares that place's node path. The execution path (`ARCHITECTURE-APIS.md` § The emitter and the Mill plugin, item 3) tells those nodes apart.
  - Only while the run's emitter is on, the engine sets the *invocation context*: the node the code on a thread runs in, as its node path and execution path. It sets the run's context around the first of these sites, and a node's context around each of the others:
    - each top-level suite's run;
    - a suite's run outside its tests;
    - each test body;
    - each distributor task;
    - each task on the engine's own async `ExecutionContext`.

    A suite instance whose run starts in a context is *registered*. Registration records the context's node and does not read the instance's `suiteId`. The instance builds its node path from that node and its own `suiteId`. A suite that a test runs is therefore a child of that test. A suite that another suite runs outside its tests, as a `runNestedSuites` override does, is a child of the running suite. An instance a suite runs outside its tests with the suite's own `suiteId`, as a per-test instance or the delegate of a `@WrapWith` wrapper, takes the suite's node path instead (`decisions/architecture-test-structure.md` "An instance a suite runs outside its tests that has the suite's `suiteId` is that suite's node…").
  - An instance whose run starts where no context is set, as on a thread or `ExecutionContext` user code supplies, is not registered and records nothing (`decisions/architecture-test-structure.md` "A suite instance run where no invocation context is set is not registered…"). A run without the runner argument does not set a context, so the run registers no instance and no instance records anything (`SPECIFICATION.md` R-150 to R-152).
  - Where core sends an event for a registered instance, core records the event's node path and execution path in the emitter, never on the event. That record is the event's *origin*. Core hands the event to the emitter there and then (`decisions/architecture-test-structure.md` "An event core sends for a registered instance is handed to the emitter where it is sent…"). An event without an origin is resolved from its own data, at or below the node of the wrapper that hands it off. Where such an event names a suite that no node at or below the wrapper's node has, the emitter adds that suite directly under the wrapper's node, at index 0 among the suites with its `suiteId`.
    - An event of a suite, scope or test is therefore assigned to its own node even where it bypasses that node's wrapper. Only a message whose node nothing identifies is assigned to the node of the wrapper that hands it off, which is an ancestor of the message's node (`SPECIFICATION.md` R-097b).
  - The emitter sends a further `structure` event (`ARCHITECTURE-APIS.md` § The emitter and the Mill plugin, the `structure` event) when the run learns more of a suite's structure:
    - a registered instance starts at a place a `structure` declared, and its scopes and tests differ from those of the latest `structure` that declares that place;
    - a registered instance starts at a place no `structure` declared. A suite that a test runs starts at such a place, as does a suite that starts beside more siblings sharing its `suiteId` than its parent's `structure` declared;
    - an event without an origin names a suite or test that no `structure` contains.
  - The emitter numbers the executions at each node path (`ARCHITECTURE-APIS.md` § The emitter and the Mill plugin, item 3).
  - The emitter is core's own reporter, not a `-C` reporter (`decisions/architecture-test-event-log.md` "The Mill plugin turns the emitter on with a ScalaTest runner argument.").
- **Codec** — the one implementation of the event log's format (`ARCHITECTURE-APIS.md` § The emitter and the Mill plugin). The encoder runs in every run with the emitter on; the decoder runs in Mill's JVM. Each side is tested on its own against the format (`decisions/architecture-test-event-log.md` "Each side of core's codec is tested on its own…").
  - The codec encodes and decodes the format by hand, since core builds for the JVM, Scala.js and Native and does not take a serialisation library.
  - The decoder yields each ScalaTest event as a member of the decoded event family, one class per `org.scalatest.events` class, containing what the event log carries of that event (`decisions/architecture-test-event-log.md` "Core's decoder yields each ScalaTest event as a member of a decoded event family…").
- **Runner argument definition** — the one definition of the runner argument's spelling and syntax (`ARCHITECTURE-APIS.md` § The emitter and the Mill plugin). Core's own argument parsing reads the argument through it.
- **Argument splitter** — `ArgumentSplitter`, in package `org.scalatest.tools`, beside `ArgsParser`. It runs in Mill's JVM, on a module's ScalaTest arguments, on the test command's arguments before its first `--`, and on its framework arguments (`ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library, **Split ScalaTest arguments**).
  - `split` takes ScalaTest arguments and returns them grouped by flag, each with its values. Any other argument is returned on its own.
  - `isShortOfValues` tells whether a flag returned by `split` holds fewer values than the runner needs with it, such as `-n` with no tag or `-W` with one value.
  - `split` and `isShortOfValues` both read one definition of the values each flag takes, which matches `ArgsParser.parseArgs`, so that a flag's values are never read as flags.

## Consolidation library

`scalatest-consolidation`, published as `scalatest-consolidation_3`: JVM and Scala 3 only, as the Mill plugin, its one caller outside the library's own tests, runs on Scala 3. It is in package `org.scalatest.consolidation`, depends on scalatest-core and meets `SPECIFICATION.md` R-023. It takes each event stream in the form core's decoder yields it. It sits inside core's package `org.scalatest` because it reuses `private[scalatest]` parts of core:

- its formatting of human-readable output;
- its decoder;
- its argument splitter;
- its definition of the runner argument;
- its JSON encoder;
- its test class name type.

The operation that adds a run's assigned test classes (`ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library, **Add a run**) takes that type, so it is also `private[scalatest]`.

Its own components are:

- **Assembly** — builds each run's test structure from its event stream as it arrives.
  - Assembly keeps each event against its node path and execution path, apart from the structure. The writers report each suite's latest structure, with those events.
  - Each node path takes the parent that the `structure` containing it declares. For a suite or scope, the format requires that parent to be the node path without its last place. A suite or scope takes its name from the `structure` that contains it. A test takes its parent scope, its name and its label from the latest `structure` that contains the test.
  - A node the latest structure lacks stays at the place it last had, whether or not it has events (`ARCHITECTURE-APIS.md` § The emitter and the Mill plugin, "What the run sends").
- **Runs that do not complete** — applies `SPECIFICATION.md` R-102 to each run that:
  - does not finish, which is a run whose event stream ends without its `runEnded` event (`ARCHITECTURE-APIS.md` § The emitter and the Mill plugin, "What the library takes");
  - loses one of its processes; or
  - has a `runEnded` event that records the run as completed while a suite, scope or test that ran in the run, other than a pseudo-suite, has no closing event.

  It gives each such run the outcome `Aborted`, even where the run's `runEnded` event records the run as completed.
- **Consolidation** — builds the one node tree every output uses (`SPECIFICATION.md` R-154, R-096a) from each run's event stream, each process's assigned test classes, and what the caller adds of the test command's own execution (`ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library). It builds the root, each module under the root, and each run under its module.
  - A run is one execution of `Runner`, so each module whose tests start has at least one run (`.docs/ubiquitous-language.md` **Run**).
  - Every run is a run node under its module, and the run's top-level suites sit under that run node (`SPECIFICATION.md` R-135). The run node carries the run's own state, its outcome and the output captured against the run.
  - The JSON writer writes the node tree as Consolidation builds it, so every run is a run node in the JSON output.
  - The human-readable writer leaves out the line of a run that carries nothing but other nodes, and writes that run's top-level suites directly under its module's line (`SPECIFICATION.md` R-144). A run carries something of its own where output is captured against it, where it has an outcome, or where it was assigned test classes and ran none of them.
  - The outcome of the root, a module, a run, a suite, a scope and a test is optional, and is a value of one enum, `NodeOutcome`. The values that a node may take depend on its type (`SPECIFICATION.md` R-098a to R-098e, R-095a):
    - a test: `Succeeded`, `Failed`, `Ignored`, `Pending`, `Canceled`, `Aborted` or `NotRun`, and always one of them once its run's event stream has ended;
    - an execution of a scope: `Pending`, `Aborted` or `NotRun`, or none;
    - an execution of a suite: `Aborted` or `NotRun`, or none;
    - a run: `Aborted` or `Stopped`, or none;
    - a module: `Aborted`, or none;
    - the root: `Aborted`, or none.

    A node whose outcome is `NotRun` is reported as aborted with reason *not run*.
  - Consolidation gives each run its outcome as Consolidation builds the run's node, from how the run's `runEnded` event records the run as ending: `Aborted` where the run aborted, `Stopped` where it stopped, and none where it completed (`SPECIFICATION.md` R-098d). A run that R-102 aborts takes its outcome from **Runs that do not complete** instead. Core's `RunOutcome` is the type in which the `runEnded` event records how the run ended, not the type of a run's outcome.
  - Consolidation gives the root and each module its outcome as Consolidation builds that node: `Aborted` where a failure is attached to that node, and none otherwise (`SPECIFICATION.md` R-098e).
  - Once a run's event stream has ended, Consolidation applies `SPECIFICATION.md` R-095a and R-095b to the run, whatever the run's outcome.
    - Consolidation recognises pseudo-suites (`SPECIFICATION.md` § Outcomes and durations) from a fixed list taken from ScalaTest's own code. Of them, only `org.scalatest.tools.DistributedTestRunnerSuite` sends events under a suite ID of its own. The per-test instances of `OneInstancePerTest`, `RandomTestOrder` and `ParallelTestExecution`, and the instance `ConfigMapWrapperSuite` wraps, send events under their outer suite's ID, so those events are assigned to the outer suite's node, which has its own `SuiteStarting` and closing event.
    - Among the test classes each process was assigned, Consolidation finds each class that no run reported as a suite, and adds that class as a suite node aborted with reason *not run* (`SPECIFICATION.md` R-095a; § Mill plugin, Test manifest). Such a class is one assigned to a process that died, or one a stopped run never ran, as where a worker whose run was stopped goes on claiming classes from Mill's test queue.
  - Consolidation decides whether each node failed (`SPECIFICATION.md` R-046c) as it builds the node, and the node carries whether it failed beside its outcome.
- **Writers** — write the progress, human-readable and JSON output (`SPECIFICATION.md` R-090c, R-027). The human-readable and JSON writers run at **Write** (`ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library).
  - The human-readable and JSON writers write each node's outcome, and whether the node failed, as the node carries them, and never derive either (`SPECIFICATION.md` R-148, R-149; `decisions/architecture-library-and-modules.md` "Consolidation decides each node's outcome, and whether the node failed, as it builds the node…").
  - The human-readable output ends with a summary line. Once every event stream has ended, progress output's summary equals that line, whether or not progress output is on (`SPECIFICATION.md` R-141).
- **Consolidation state** — records whether the consolidation has ended, whether anything has failed the test command, whether any test result has reached each module, and whether each module has ended abnormally (`ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library, **Read the consolidation state**, **Read whether a module has a test result**, **Read whether a module has ended abnormally**).

## Mill plugin

`scalatest-mill`, published as `scalatest-mill_mill1_3`, Mill 1.x's plugin form. The plugin is built by its own Mill build inside this repo, not the sbt build, against the locally published scalatest-core and consolidation library. It hosts the consolidation library and adds the test command.

- Mill fixes the plugin's Scala version: Mill `1.3.1`, the release the plugin is built against, is built on Scala 3.9.0, while core and the library are built with Scala 3.3.8 (§ ScalaTest core). The plugin loads both into Mill's JVM.
- The plugin's integration tests run under Mill's testkit.
- Mill API marked `@experimental` or `@internal`, or declared `private[mill]`, is used only from classes that the test command alone loads (`decisions/test-command.md` "On an unsupported Mill release, the test command warns on the console and in every file output…").
- **Test command** — resolves the module selectors, runs each selected JVM test module's check task before any test starts, runs the selected modules' tests (`ARCHITECTURE-DATA-FLOW.md`), compiles each module's test manifest, and gives the library each run's event stream and its other inputs. It does not derive a result from any event (`ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library, **Read the consolidation state**).
  - Every module's tests start through one gate that the test command holds. The gate closes when the test command's second nested evaluation (`ARCHITECTURE-DATA-FLOW.md`) returns or throws. The gate also closes when a root failure occurs (`.docs/ubiquitous-language.md` **Root failure**), before the test command attaches that failure to the root. Once the gate has closed, it refuses to start any module's tests, even where Mill's executor goes on to run the task that would run them. Under `--halt-on-failure`, the gate also refuses to start a module's tests while the consolidation state is failed (`ARCHITECTURE-DATA-FLOW.md`).
  - On the JVM, where class globs are given, the test command attaches to a selected module the failure Mill's `testOnly` fails with for want of a matching test in that module (`SPECIFICATION.md` R-053a; `decisions/architecture-library-and-modules.md` "The consolidation library, not Mill's per-worker results, tells the test command whether a test result reached a module."):
    - where the class globs do not keep any class, before it would start any worker of the module;
    - otherwise once every test process of the module has ended, where all of these hold:
      - no fork group of the module failed to lay out, and no worker of it failed to start or run;
      - no worker of the module ended its JVM without writing its result while **Read whether a module has ended abnormally** answers that the module has ended abnormally;
      - **Read whether a module has a test result** answers that the module does not have a test result.
- **Test manifest** — gives the library each of a module's processes' assigned test classes (`.docs/ubiquitous-language.md` **Assigned test classes**), and the classes left unclaimed in a fork group's queue. A class's nested suites, scopes and tests are known only from a suite the run constructed (`ARCHITECTURE-APIS.md` § The emitter and the Mill plugin, the `structure` event). The test command does not write a file for it (`decisions/architecture-running-tests.md` "The test manifest is compiled from Mill's test queue and claim files on the JVM…").
  - On the JVM, for a module that does not set `testBatchFrameworkTasks`, it is the files of Mill's own test queue, which the test command lays out before it starts any worker (`research/mill-test-worker-args.md` § 1.2): each fork group's `test-classes/` queue, with one file for each class the test command's class globs keep, and each worker's `claim/` folder and `claim.log` in its `processFolder`. A fork group is known by its queue folder.
    - A class is either unclaimed in its group's queue or recorded in a worker's `claim.log`; a worker claimed each class its `claim.log` records. The test command compiles the manifest from these files once a worker has ended (`ARCHITECTURE-APIS.md` § The emitter and the Mill plugin).
    - A worker's claims are tied to the worker by its `processFolder`, even where the worker dies before it writes an event log: the test command starts each worker in a folder it chose.
    - On Windows two workers' `claim.log` can record one class while its file is in one `claim/` folder (`research/emitter-plugin-spike.md` § 2). Such a class is claimed by both, and counts as reported if any run reported it.
    - The queue and claim layout is `@internal` to Mill. The test command already relies on it to drive the queue (`research/mill-test-worker-args.md` § 2.2; `research/mill-parallel-worker-capture.md` § 6).
    - The files last until a later test command that selects the module clears the module folder. It does so once the check before any test starts has passed, even where the module's own check task failed (`ARCHITECTURE-APIS.md` § The emitter and the Mill plugin).
  - On the JVM, for a module that sets `testBatchFrameworkTasks`, it is the class list the test command gives each fork group's one worker, as Mill 1.3.1 does (`research/mill-plugin-conventions.md` § 5). Such a module's classes are neither queued nor claimed: a batch worker was assigned every class in its list, and no class is left unclaimed. The test command keeps each list in memory.
  - Scala.js and Native have neither a queue nor claim files. The test command keeps the module's test classes in memory (`ARCHITECTURE-DATA-FLOW.md`), and the module's one process is assigned every test class the class globs keep (`ARCHITECTURE-EXTERNAL-SYSTEMS.md`).
- **Event log reading** — reads each run's test event log live and turns it into that run's event stream (`ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library, **Decode**). It reads the event log file in each JVM worker's `processFolder`, each Scala.js `NodeJs` or Native module's one event log file and, under `JsDom`, the launchers' stdout files, and ends each stream as `ARCHITECTURE-APIS.md` § The emitter and the Mill plugin describes.
  - On the JVM it starts reading a worker's event log file as the worker starts: inside the async body that starts it or, where the worker runs on the calling thread, just before that call (§ Process capture).
    - The reader is told the worker has ended as soon as Mill's future for it completes, so it polls only while its worker runs. The readers polling at once are bounded by the workers running at once, not by the workers planned.
    - A worker whose body never runs, as where the task is cancelled first, has no reader and gives no run.
    - A worker that started a process without starting its reader ran with its output uncaptured, as where the test command mispredicts which workers Mill runs on the calling thread. The worker's event log is read once the worker has ended, and a failure naming the worker is attached to the worker's module.
- **Process capture** — captures each run's processes' stdout and stderr, against the run (`SPECIFICATION.md` R-097b).
  - On the JVM it takes each worker's streams inside the body that spawns the worker, so worker output never reaches the console. Mill's test queue spawns the worker or, in a module that sets `testBatchFrameworkTasks`, the test command's own call to `TestModuleUtil.callTestRunnerSubprocess` does.
    - The test command runs the module under a `TaskCtx` that delegates to the `TaskCtx` of the anonymous task the test command builds for the module (`ARCHITECTURE-DATA-FLOW.md`), except that its `dest` is the module folder. Anything Mill derives from `Task.dest` therefore also lands there. The test command places every worker path in the module folder itself. In Mill 1.3.1 only test discovery, which is not a worker, reads `dest`.
    - The test command gives each worker a `TaskCtx` that delegates to the module's `TaskCtx` in everything except `log` and `fork.async`. Its `log` is the anonymous task's own log with its ticker dropped. The lines Mill's test runner writes outside any run are therefore the anonymous task's output. Because the ticker is dropped, Mill's test queue cannot show a test class name on the anonymous task's prompt line where a worker runs on that task's thread. Its `fork.async` calls Mill's `fork.async` and sets `os.Inherit.out` and `os.Inherit.err` to the worker's capture inside the async body. Mill resets them around each async body, so setting them outside it has no effect. Where a worker runs on the calling thread, the test command sets them around that call (`research/mill-parallel-worker-capture.md` § Short answer, Route A).
    - The test command runs each worker at a `testLogLevel` of `Info` or above, raising the module's own `testLogLevel` where that level is lower, so Mill's test runner does not write a `Running Test Class <name>` line to the worker's streams (`SPECIFICATION.md` R-129).
  - On Scala.js and Native it takes them from launchers' files, each tied to its run by its header (`ARCHITECTURE-APIS.md` § The emitter and the Mill plugin), so that R-040 and R-097a are met there (`decisions/architecture-running-tests.md` "Every Scala.js VM starts through a launcher…" and "Every Native test binary starts through a launcher…"). Mill's test runner runs in Mill's JVM there, not in the run's process, so the lines it writes do not reach a launcher's files (R-129).
- **Test command output capture** — captures the output written in Mill's JVM outside any run while the test command runs (`SPECIFICATION.md` R-097a). The capture has two inputs:
  - each line that a task of the test command's two nested evaluations writes, which reaches the capture through the prompt of the logger that the test command passes to those evaluations;
  - each write to the test command's own streams (`System.out`, `System.err`, Scala's `Console` and `os.Inherit`), which the test command binds for its own thread and for the work that thread hands to Mill's task pool.

  The capture attaches each line to a module with **Attach output or a failure to a module**, or to the root with **Attach output or a failure to the root** (`ARCHITECTURE-APIS.md` § The Mill plugin and the consolidation library), as `SPECIFICATION.md` R-097b requires.
  - Locks are taken in this order:
    1. the locks of the streams that a write passes through before it reaches the capture;
    2. the `logLock` of Mill's prompt (`ARCHITECTURE-EXTERNAL-SYSTEMS.md`);
    3. the capture's lock;
    4. the consolidation's lock;
    5. the locks that Mill's prompt takes inside `logPrefixedLine`, and the locks of the streams and files that the capture and the consolidation write output to.
  - Code that runs under the consolidation's lock, such as a progress sink or a writer's sink, reaches the console only through Mill's prompt's `logPrefixedLine`, as the test command's own log streams do, or through a raw write to a stream or file.
  - Code that runs under the consolidation's lock never takes `logLock`, and never calls a `Logger` action, such as `info`, `warn`, `error`, `debug` or `ticker`, on a Mill logger.
  - Code that runs under the consolidation's lock never writes to `System.out`, `System.err`, Scala's `Console`, `SystemStreams.current` or a nested task's logger.
- **Scala.js launcher** — starts every Scala.js VM, under `NodeJs` and `JsDom` alike, in place of the `executable` in the module's `jsEnvConfig`. It carries the module's launcher folder and the original `executable`, which it starts with the arguments and environment it receives: the config's `args` and `env`.
  - The Scala.js launcher writes the VM's stdout and stderr to its own pair of files in the module's launcher folder. The stdout file's first line is a header that carries the VM's PID and a start time that matches `ProcessHandle`'s.
  - On Windows it is a small C program that runs the executable in a job object, so killing the launcher kills the VM. The plugin's own Mill build compiles it for x86-64 and ships it as a resource in the plugin jar; Windows on ARM64 runs it under emulation.
  - On POSIX (Linux and macOS) it is a `/bin/sh` script that `exec`s the executable, so the launcher becomes the VM. On Linux the header's start time comes from `/proc`. macOS has no `/proc`, so there the header carries the PID only, and the plugin takes the start time from `ProcessHandle` when it first reads the header.
- **Native launcher** — stands in for every Native test binary. It starts `<CROSSCOMPILING_EMULATOR words> <binary> <port>` itself, and writes the binary's stdout and stderr to its own pair of files in the module's launcher folder.
  - The Native launcher is compiled with the module's `nativeClang`, because an emulator such as `qemu-user` cannot load a script. The launcher folder and the real binary's path are compiled into the launcher, not passed through the environment, so the binary's environment is unchanged (`SPECIFICATION.md` R-053a, R-053b).
  - The stdout file's first line is a header that carries the binary's PID and a start time that matches `ProcessHandle`'s.
- The test command writes each module's launcher into its launcher folder once per command, and swaps it into the module's test task (`ARCHITECTURE-DATA-FLOW.md`).
