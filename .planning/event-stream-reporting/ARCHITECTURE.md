# Event-stream test reporting for Mill: architecture

Decisions: [ARCHITECTURE-DECISIONS.md](ARCHITECTURE-DECISIONS.md).

## Summary

Every run a test command starts must get its events, test structure and captured output out of its process on the JVM, Scala.js and Native, while the build tool still receives ScalaTest's test-interface events for what runs (`SPECIFICATION.md` R-051). With the emitter off, every reporter and the build tool must receive exactly what ScalaTest 3.2.20 sends them (`SPECIFICATION.md` R-151, R-152). The test classes a process was assigned must be known even where it dies before it sends anything. One Mill command must consolidate what every run sends, while Mill's own test tasks behave as they do without the plugin.

## Modules

The epic has three deployable units. Every artifact of this fork, core's included, is published under Maven group `com.edc` (`decisions/architecture-library-and-modules.md` "Every artifact of this fork is published under Maven group `com.edc`…"). Every artifact of this fork is published only to the local Ivy repository (`~/.ivy2/local`), which Coursier, and so Mill, searches by default.

### ScalaTest core

Every artifact the fork's sbt build publishes, scalactic and the style artifacts included, keeps its upstream name and its runtime and Scala 3 suffixes, on every runtime `SPECIFICATION.md` § Scope covers. Each of these artifacts is built with Scala 3.3.8 (`decisions/architecture-library-and-modules.md` "The fork's sbt build compiles with Scala 3.3.8 on every runtime."), with Scala.js 1.20.2 on Scala.js and Scala Native 0.5.12 on Native. `scalatest-compatible`, which the JVM's `scalatest-core` depends on, is Java only and is the one artifact without a suffix. A test module tests with this fork by depending on the fork's artifacts as it would on upstream's, usually through `scalatest`. Every part below is in `scalatest-core`, which the other ScalaTest artifacts depend on, and is internal (`private[scalatest]`).

- **Structure wrapper** — an internal reporter handed to each suite, nested suite and test through `Args.reporter`. It hands the emitter each `Event` it receives that does not have an origin (Emitter, below). Events without an origin are those user code builds, those of an instance that is not registered, and a top-level suite's `SuiteStarting`, `SuiteCompleted` and `SuiteAborted`. The `SuiteStarting`, `SuiteCompleted` and `SuiteAborted` that core sends for a nested suite carry that suite's origin.
  - The wrapper recognises an event the emitter already has, handed off at its send site or by another wrapper, and does not hand that event off again. Only the innermost wrapper that an event without an origin reaches therefore hands that event off (`decisions/architecture-test-structure.md` "An event without an origin is assigned by the innermost structure wrapper it reaches…").
  - A top-level suite's wrapper is installed before the suite's `SuiteStarting` is reported. As the wrapper is installed, the wrapper reads the suite's structure (§ APIs § The emitter and the Mill plugin, the `structure` event) from the constructed suite, its nested suites and the run's filter, and hands that structure to the emitter.
  - The wrapper hands each event without an origin off with the wrapper's own node (Emitter, below).
  - The wrapper passes the bare `Event` on to the reporter it wraps. The wrapper neither adds nor removes an event, and does not change any field of an event, so the build tool still receives ScalaTest's test-interface events for what runs (`SPECIFICATION.md` R-051).
- **Test output capture** — inside the run's process, captures output it can tie to a suite, scope or test against that node, and hands it to the emitter.
  - Output it captures against a node is withheld from the process's stdout and stderr; everything else passes through to them. `SPECIFICATION.md` R-097a, which attaches each piece of output to one node, forces this, because what passes through is captured again off those streams (§ APIs § The emitter and the Mill plugin).
- **Emitter** — when the runner argument is given, writes every event the run reports, the run's test structure and the output the run captures to the run's one test event log, as § APIs § The emitter and the Mill plugin lists.
  - Events sent outside every structure wrapper, such as the runner's own run events, reach it by an explicit hand-off where they are sent, assigned to the run (`decisions/architecture-test-structure.md` "Events sent outside every structure wrapper reach the emitter by an explicit hand-off at each send site.").
  - The test event log identifies each place in the run's test structure by its node path: its parent's node path followed by the place under that parent (`decisions/architecture-test-structure.md` "The test event log identifies each place in a run's test structure by its node path…"):
    - a suite's place is its `suiteId` and its order among the suites with that `suiteId` under the parent. In a `structure`, that order is the suites' declared order. In the run, that order is the order in which the suites started within one execution of the parent. A top-level suite's parent is the run;
    - a scope's place is its registered text and its index among the scopes of that text under the same parent;
    - a test's place is its test name under its suite: a test's node path is its suite's node path followed by its test name, whichever scope the test sits in.

    Running a parent again runs the same places again. Each execution at a place is a node of its own, and every node at one place shares that place's node path. The execution path (§ APIs § The emitter and the Mill plugin, item 3) tells those nodes apart.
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
  - The emitter sends a further `structure` event (§ APIs § The emitter and the Mill plugin, the `structure` event) when the run learns more of a suite's structure:
    - a registered instance starts at a place a `structure` declared, and its scopes and tests differ from those of the latest `structure` that declares that place;
    - a registered instance starts at a place no `structure` declared. A suite that a test runs starts at such a place, as does a suite that starts beside more siblings sharing its `suiteId` than its parent's `structure` declared;
    - an event without an origin names a suite or test that no `structure` contains.
  - The emitter numbers the executions at each node path (§ APIs § The emitter and the Mill plugin, item 3).
  - The emitter is core's own reporter, not a `-C` reporter (`decisions/architecture-test-event-log.md` "The Mill plugin turns the emitter on with a ScalaTest runner argument.").
- **Codec** — the one implementation of the event log's format (§ APIs § The emitter and the Mill plugin). The encoder runs in every run with the emitter on; the decoder runs in Mill's JVM. Each side is tested on its own against the format (`decisions/architecture-test-event-log.md` "Each side of core's codec is tested on its own…").
  - The codec encodes and decodes the format by hand, since core builds for the JVM, Scala.js and Native and does not take a serialisation library.
  - The decoder yields each ScalaTest event as a member of the decoded event family, one class per `org.scalatest.events` class, containing what the event log carries of that event (`decisions/architecture-test-event-log.md` "Core's decoder yields each ScalaTest event as a member of a decoded event family…").
- **Runner argument definition** — the one definition of the runner argument's spelling and syntax (§ APIs § The emitter and the Mill plugin). Core's own argument parsing reads the argument through it.
- **Argument splitter** — `ArgumentSplitter`, in package `org.scalatest.tools`, beside `ArgsParser`. It runs in Mill's JVM, on a module's ScalaTest arguments, on the test command's arguments before its first `--`, and on its framework arguments (§ APIs § The Mill plugin and the consolidation library, **Split ScalaTest arguments**).
  - `split` takes ScalaTest arguments and returns them grouped by flag, each with its values. Any other argument is returned on its own.
  - `isShortOfValues` tells whether a flag returned by `split` holds fewer values than the runner needs with it, such as `-n` with no tag or `-W` with one value.
  - `split` and `isShortOfValues` both read one definition of the values each flag takes, which matches `ArgsParser.parseArgs`, so that a flag's values are never read as flags.

### Consolidation library

`scalatest-consolidation`, published as `scalatest-consolidation_3`: JVM and Scala 3 only, as the Mill plugin, its one caller outside the library's own tests, runs on Scala 3. It is in package `org.scalatest.consolidation`, depends on scalatest-core and meets `SPECIFICATION.md` R-023. It takes each event stream in the form core's decoder yields it. It sits inside core's package `org.scalatest` because it reuses `private[scalatest]` parts of core:

- its formatting of human-readable output;
- its decoder;
- its argument splitter;
- its definition of the runner argument;
- its JSON encoder;
- its test class name type.

The operation that adds a run's assigned test classes (§ APIs § The Mill plugin and the consolidation library, **Add a run**) takes that type, so it is also `private[scalatest]`.

Its own components are:

- **Assembly** — builds each run's test structure from its event stream as it arrives.
  - Assembly keeps each event against its node path and execution path, apart from the structure. The writers report each suite's latest structure, with those events.
  - Each node path takes the parent that the `structure` containing it declares. For a suite or scope, the format requires that parent to be the node path without its last place. A suite or scope takes its name from the `structure` that contains it. A test takes its parent scope, its name and its label from the latest `structure` that contains the test.
  - A node the latest structure lacks stays at the place it last had, whether or not it has events (§ APIs § The emitter and the Mill plugin, "What the run sends").
- **Runs that do not complete** — applies `SPECIFICATION.md` R-102 to each run that:
  - does not finish, which is a run whose event stream ends without its `runEnded` event (§ APIs § The emitter and the Mill plugin, "What the library takes");
  - loses one of its processes; or
  - has a `runEnded` event that records the run as completed while a suite, scope or test that ran in the run, other than a pseudo-suite, has no closing event.

  It gives each such run the outcome `Aborted`, even where the run's `runEnded` event records the run as completed.
- **Consolidation** — builds the one node tree every output uses (`SPECIFICATION.md` R-154, R-096a) from each run's event stream, each process's assigned test classes, and what the caller adds of the test command's own execution (§ APIs § The Mill plugin and the consolidation library). It builds the root, each module under the root, and each run under its module.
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
    - Among the test classes each process was assigned, Consolidation finds each class that no run reported as a suite, and adds that class as a suite node aborted with reason *not run* (`SPECIFICATION.md` R-095a; § Modules § Mill plugin, Test manifest). Such a class is one assigned to a process that died, or one a stopped run never ran, as where a worker whose run was stopped goes on claiming classes from Mill's test queue.
  - Consolidation decides whether each node failed (`SPECIFICATION.md` R-046c) as it builds the node, and the node carries whether it failed beside its outcome.
- **Writers** — write the progress, human-readable and JSON output (`SPECIFICATION.md` R-090c, R-027). The human-readable and JSON writers run at **Write** (§ APIs § The Mill plugin and the consolidation library).
  - The human-readable and JSON writers write each node's outcome, and whether the node failed, as the node carries them, and never derive either (`SPECIFICATION.md` R-148, R-149; `decisions/architecture-library-and-modules.md` "Consolidation decides each node's outcome, and whether the node failed, as it builds the node…").
  - The human-readable output ends with a summary line. Once every event stream has ended, progress output's summary equals that line, whether or not progress output is on (`SPECIFICATION.md` R-141).
- **Consolidation state** — records whether the consolidation has ended, whether anything has failed the test command, whether any test result has reached each module, and whether each module has ended abnormally (§ APIs § The Mill plugin and the consolidation library, **Read the consolidation state**, **Read whether a module has a test result**, **Read whether a module has ended abnormally**).

### Mill plugin

`scalatest-mill`, published as `scalatest-mill_mill1_3`, Mill 1.x's plugin form. The plugin is built by its own Mill build inside this repo, not the sbt build, against the locally published scalatest-core and consolidation library. It hosts the consolidation library and adds the test command.

- Mill fixes the plugin's Scala version: Mill `1.3.1`, the release the plugin is built against, is built on Scala 3.9.0, while core and the library are built with Scala 3.3.8 (§ ScalaTest core). The plugin loads both into Mill's JVM.
- The plugin's integration tests run under Mill's testkit.
- Mill API marked `@experimental` or `@internal`, or declared `private[mill]`, is used only from classes that the test command alone loads (`decisions/test-command.md` "On an unsupported Mill release, the test command warns on the console and in every file output…").
- **Test command** — resolves the module selectors, runs each selected JVM test module's check task before any test starts, runs the selected modules' tests (§ Data flow), compiles each module's test manifest, and gives the library each run's event stream and its other inputs. It does not derive a result from any event (§ APIs § The Mill plugin and the consolidation library, **Read the consolidation state**).
  - Every module's tests start through one gate that the test command holds. The gate closes when the test command's second nested evaluation (§ Data flow) returns or throws. The gate also closes when a root failure occurs (`.docs/ubiquitous-language.md` **Root failure**), before the test command attaches that failure to the root. Once the gate has closed, it refuses to start any module's tests, even where Mill's executor goes on to run the task that would run them. Under `--halt-on-failure`, the gate also refuses to start a module's tests while the consolidation state is failed (§ Data flow).
  - On the JVM, where class globs are given, the test command attaches to a selected module the failure Mill's `testOnly` fails with for want of a matching test in that module (`SPECIFICATION.md` R-053a; `decisions/architecture-library-and-modules.md` "The consolidation library, not Mill's per-worker results, tells the test command whether a test result reached a module."):
    - where the class globs do not keep any class, before it would start any worker of the module;
    - otherwise once every test process of the module has ended, where all of these hold:
      - no fork group of the module failed to lay out, and no worker of it failed to start or run;
      - no worker of the module ended its JVM without writing its result while **Read whether a module has ended abnormally** answers that the module has ended abnormally;
      - **Read whether a module has a test result** answers that the module does not have a test result.
- **Test manifest** — gives the library each of a module's processes' assigned test classes (`.docs/ubiquitous-language.md` **Assigned test classes**), and the classes left unclaimed in a fork group's queue. A class's nested suites, scopes and tests are known only from a suite the run constructed (§ APIs § The emitter and the Mill plugin, the `structure` event). The test command does not write a file for it (`decisions/architecture-running-tests.md` "The test manifest is compiled from Mill's test queue and claim files on the JVM…").
  - On the JVM, for a module that does not set `testBatchFrameworkTasks`, it is the files of Mill's own test queue, which the test command lays out before it starts any worker (`research/mill-test-worker-args.md` § 1.2): each fork group's `test-classes/` queue, with one file for each class the test command's class globs keep, and each worker's `claim/` folder and `claim.log` in its `processFolder`. A fork group is known by its queue folder.
    - A class is either unclaimed in its group's queue or recorded in a worker's `claim.log`; a worker claimed each class its `claim.log` records. The test command compiles the manifest from these files once a worker has ended (§ APIs § The emitter and the Mill plugin).
    - A worker's claims are tied to the worker by its `processFolder`, even where the worker dies before it writes an event log: the test command starts each worker in a folder it chose.
    - On Windows two workers' `claim.log` can record one class while its file is in one `claim/` folder (`research/emitter-plugin-spike.md` § 2). Such a class is claimed by both, and counts as reported if any run reported it.
    - The queue and claim layout is `@internal` to Mill. The test command already relies on it to drive the queue (`research/mill-test-worker-args.md` § 2.2; `research/mill-parallel-worker-capture.md` § 6).
    - The files last until a later test command that selects the module clears the module folder. It does so once the check before any test starts has passed, even where the module's own check task failed (§ APIs § The emitter and the Mill plugin).
  - On the JVM, for a module that sets `testBatchFrameworkTasks`, it is the class list the test command gives each fork group's one worker, as Mill 1.3.1 does (`research/mill-plugin-conventions.md` § 5). Such a module's classes are neither queued nor claimed: a batch worker was assigned every class in its list, and no class is left unclaimed. The test command keeps each list in memory.
  - Scala.js and Native have neither a queue nor claim files. The test command keeps the module's test classes in memory (§ Data flow), and the module's one process is assigned every test class the class globs keep (§ External systems).
- **Event log reading** — reads each run's test event log live and turns it into that run's event stream (§ APIs § The Mill plugin and the consolidation library, **Decode**). It reads the event log file in each JVM worker's `processFolder`, each Scala.js `NodeJs` or Native module's one event log file and, under `JsDom`, the launchers' stdout files, and ends each stream as § APIs § The emitter and the Mill plugin describes.
  - On the JVM it starts reading a worker's event log file as the worker starts: inside the async body that starts it or, where the worker runs on the calling thread, just before that call (§ Process capture).
    - The reader is told the worker has ended as soon as Mill's future for it completes, so it polls only while its worker runs. The readers polling at once are bounded by the workers running at once, not by the workers planned.
    - A worker whose body never runs, as where the task is cancelled first, has no reader and gives no run.
    - A worker that started a process without starting its reader ran with its output uncaptured, as where the test command mispredicts which workers Mill runs on the calling thread. The worker's event log is read once the worker has ended, and a failure naming the worker is attached to the worker's module.
- **Process capture** — captures each run's processes' stdout and stderr, against the run (`SPECIFICATION.md` R-097b).
  - On the JVM it takes each worker's streams inside the body that spawns the worker, so worker output never reaches the console. Mill's test queue spawns the worker or, in a module that sets `testBatchFrameworkTasks`, the test command's own call to `TestModuleUtil.callTestRunnerSubprocess` does.
    - The test command runs the module under a `TaskCtx` that delegates to the `TaskCtx` of the anonymous task the test command builds for the module (§ Data flow), except that its `dest` is the module folder. Anything Mill derives from `Task.dest` therefore also lands there. The test command places every worker path in the module folder itself. In Mill 1.3.1 only test discovery, which is not a worker, reads `dest`.
    - The test command gives each worker a `TaskCtx` that delegates to the module's `TaskCtx` in everything except `log` and `fork.async`. Its `log` is the anonymous task's own log with its ticker dropped. The lines Mill's test runner writes outside any run are therefore the anonymous task's output. Because the ticker is dropped, Mill's test queue cannot show a test class name on the anonymous task's prompt line where a worker runs on that task's thread. Its `fork.async` calls Mill's `fork.async` and sets `os.Inherit.out` and `os.Inherit.err` to the worker's capture inside the async body. Mill resets them around each async body, so setting them outside it has no effect. Where a worker runs on the calling thread, the test command sets them around that call (`research/mill-parallel-worker-capture.md` § Short answer, Route A).
    - The test command runs each worker at a `testLogLevel` of `Info` or above, raising the module's own `testLogLevel` where that level is lower, so Mill's test runner does not write a `Running Test Class <name>` line to the worker's streams (`SPECIFICATION.md` R-129).
  - On Scala.js and Native it takes them from launchers' files, each tied to its run by its header (§ APIs § The emitter and the Mill plugin), so that R-040 and R-097a are met there (`decisions/architecture-running-tests.md` "Every Scala.js VM starts through a launcher…" and "Every Native test binary starts through a launcher…"). Mill's test runner runs in Mill's JVM there, not in the run's process, so the lines it writes do not reach a launcher's files (R-129).
- **Test command output capture** — captures the output written in Mill's JVM outside any run while the test command runs (`SPECIFICATION.md` R-097a):
  - each line that a task of the test command's two nested evaluations writes, which reaches the capture through the prompt of the logger that the test command passes to those evaluations;
  - each write to the test command's own streams (`System.out`, `System.err`, Scala's `Console` and `os.Inherit`), which the test command binds for its own thread and for the work that thread hands to Mill's task pool.

  It attaches a nested task's output to the one selected module whose tests depend on the task, or to the root where no one module's tests do, and the test command's own output to the root (§ APIs § The Mill plugin and the consolidation library, **Attach output or a failure to a module** and **Attach output or a failure to the root**).
  - Before **Start**, it holds a nested task's output and sends the test command's own output to the console. From **Start** it adds the held output, then captures each write as it arrives and withholds it from the console. From the moment the test command ends the consolidation, every write reaches the console.
  - Locks are taken in this order: the locks of the streams that a write passes through before it reaches the capture, and Mill's prompt's `logLock`; the capture's lock; the consolidation's lock; then the locks that Mill's prompt takes inside `logPrefixedLine`, and the locks of the streams and files that output is written to. Mill's `PrefixLogger` holds `logLock` while it logs a nested task's line, so that line reaches the capture's lock under `logLock`.
  - Code that runs under the consolidation's lock, such as a progress sink or a writer's sink, therefore reaches the console only through Mill's prompt's `logPrefixedLine`, as the test command's own log streams do, or through a raw write to a stream or file. Such code never calls `logLock` or a `Logger` action, such as `info`, `warn`, `error`, `debug` or `ticker`, on a Mill logger. Such code never writes to `System.out`, `System.err`, Scala's `Console`, `SystemStreams.current` or a nested task's logger.
  - [`root-output/TECHNICAL-DESIGN.md`](root-output/TECHNICAL-DESIGN.md) § Components and § Critical code paths § Consolidation end give the capture's units and its full lock order.
- **Scala.js launcher** — starts every Scala.js VM, under `NodeJs` and `JsDom` alike, in place of the `executable` in the module's `jsEnvConfig`. It carries the module's launcher folder and the original `executable`, which it starts with the arguments and environment it receives: the config's `args` and `env`.
  - The Scala.js launcher writes the VM's stdout and stderr to its own pair of files in the module's launcher folder. The stdout file's first line is a header that carries the VM's PID and a start time that matches `ProcessHandle`'s.
  - On Windows it is a small C program that runs the executable in a job object, so killing the launcher kills the VM. The plugin's own Mill build compiles it for x86-64 and ships it as a resource in the plugin jar; Windows on ARM64 runs it under emulation.
  - On POSIX (Linux and macOS) it is a `/bin/sh` script that `exec`s the executable, so the launcher becomes the VM. On Linux the header's start time comes from `/proc`. macOS has no `/proc`, so there the header carries the PID only, and the plugin takes the start time from `ProcessHandle` when it first reads the header.
- **Native launcher** — stands in for every Native test binary. It starts `<CROSSCOMPILING_EMULATOR words> <binary> <port>` itself, and writes the binary's stdout and stderr to its own pair of files in the module's launcher folder.
  - The Native launcher is compiled with the module's `nativeClang`, because an emulator such as `qemu-user` cannot load a script. The launcher folder and the real binary's path are compiled into the launcher, not passed through the environment, so the binary's environment is unchanged (`SPECIFICATION.md` R-053a, R-053b).
  - The stdout file's first line is a header that carries the binary's PID and a start time that matches `ProcessHandle`'s.
- The test command writes each module's launcher into its launcher folder once per command, and swaps it into the module's test task (§ Data flow).

## APIs

### The emitter and the Mill plugin

- **The runner argument** — one ScalaTest runner argument, among those the test command adds to each run's arguments (`SPECIFICATION.md` R-053a, R-053b). It turns the emitter on, turns off the reporter ScalaTest uses when no reporter is configured (`SPECIFICATION.md` R-002), and makes the framework's `done` return an empty string in place of the end-of-run summary (`SPECIFICATION.md` R-044; `decisions/architecture-test-event-log.md` "Under the runner argument, `Framework.done` returns an empty string…"). It reaches the runner on every runtime and in every JS environment the epic covers. The test command gets each run's argument from **Build the runner argument** (§ APIs § The Mill plugin and the consolidation library).
  - Where the test event log is a file (below), the argument carries its path. On Scala.js under `NodeJs` and on Native that is the absolute path of the module's one event log file.
  - On the JVM each worker is given the absolute path of the file in its own `processFolder`, whether the module's test sandboxing (`testSandboxWorkingDir`) is on or off. A worker's ScalaTest arguments are those of the `TestModuleUtil` that spawns it, so the test command spawns each worker from a `TestModuleUtil` built with that worker's arguments (`research/jvm-per-worker-event-log-path.md` § 1, § 2, § 5).
  - Mill's discovery runner, which is not a run, is not given the runner argument and so does not open a test event log (`SPECIFICATION.md` R-072a; § Data flow). Scala.js and Native have no discovery runner (`research/mill-worker-channels.md` § 4).
- **The run's test event log** — carries exactly one run, in the codec's format. The test event log is the internal API between the emitter and the consolidation library. No consumer outside this fork may rely on it. Within one release of this fork, every consumer inside the fork may rely on it: the consolidation library reads every test event log that the release's emitter writes (`SPECIFICATION.md` § Scope; `decisions/event-log-contract.md` "The test event log's format is private to this fork." and "A test event log is read only by the release of this fork that wrote it."). Its events are the consolidator events, `runStarted`, `structure` and `runEnded`, and the ScalaTest events. In order:
  1. the `runStarted` event, written before the runner's construction returns, recording that the run exists, with:
     - on the JVM, under `NodeJs` and on Native, its process's PID;
     - on the JVM and Native, its process's start time;
     - under `JsDom`, the ID the run gives itself at construction;
  2. a `structure` event: when a top-level suite starts running, once ScalaTest's filter is known, that suite's structure after filtering:
     - the suite, with its node path, name, `suiteId` and class name;
     - its nested suites, scopes and tests, each with:
       - its node path, parent, declared position (its place among its siblings in declared order) and name;
       - for a nested suite, its `suiteId` and class name;
       - for a scope or test, its label;
       - for a test, whether ScalaTest's filter says the suite ignores it.

     The run sends a further `structure` event for one suite, top-level or nested, where a suite instance starts or an event names a node, in each case § Modules § ScalaTest core, Emitter lists. The run writes that `structure` before the first event that needs it. It contains that suite's node, with its parent where it is nested, and all its scopes and tests, which replace those the earlier events gave the suite. It contains none of the suite's nested suites, which keep the structure and place they have. A node path does not change between `structure` events, so a test that a further `structure` moves to another scope keeps its node path;
  3. ScalaTest events, captured output, and what the outputs need that events lack (`research/emission-gap-analysis.md` § Short answer):
     - each assigned to its place by its node path, and written after a `structure` event that contains that node path;
     - each written as it reaches the emitter: at its send site where it has an origin, else at the wrapper that hands it off. The event log can therefore be ahead of the run's reporters, as where a user's reporter drops an event or a sorter still withholds one when the process dies;
     - each one assigned to a suite, scope or test with its *execution path*: the number of the execution that the event ran in at each place, from the top-level suite down to the event's own place. Those places are the places of the event's node path, plus, for each test among them, the scopes between the test's suite and the test. The latest `structure` that contains that test gives those scopes. A scope can run more than once in one execution of its suite. A helper suite's events name the execution of the test that ran the helper suite;
     - events and messages attached to the run rather than to a suite, assigned to the run. Among them are the run events (`RunStarting`, `RunCompleted`, `RunStopped`, `RunAborted`, `DiscoveryStarting` and `DiscoveryCompleted`), which carry the run's own state: its expected test count, config map, discovery, times and summary and, where the run aborted, its message and throwable (`decisions/architecture-test-event-log.md` "The run's own state travels in the test event log as run events among the ScalaTest events.");
  4. the `runEnded` event, written once on every runtime, recording how the run ended (`SPECIFICATION.md` R-074a). The emitter derives it:
     - where the runner sends a closing run event, from that event alone, and writes it after that event: `RunCompleted` as completed, `RunStopped` as stopped and `RunAborted` as aborted. On the JVM, with the emitter on, the run's suites share one `Stopper`: `Framework`'s `done` sends `RunStopped` where a suite requested a stop through it, and `RunCompleted` otherwise (`decisions/architecture-test-event-log.md` "On the JVM, with the emitter on, a run's suites share one `Stopper`…"). With the emitter off, each suite has its own `Stopper` and `done` always sends `RunCompleted`, as in ScalaTest 3.2.20;
     - otherwise from the runner's `done`, as completed.

  What the run sends:

  - `structure` events and ScalaTest events repeat for each top-level suite. The nodes a run registers are the union of the nodes its `structure` events contain. No run sends a whole-run tree before it starts its first suite (`decisions/run-that-does-not-finish.md` "A suite's scopes and tests come from the run, one suite at a time…").
  - A run given no task does not send a `structure` event. Of the ScalaTest events, such a run sends only those assigned to the run. Such a run sends the `runEnded` event only if the run ends.
  - The event log carries only what the consolidated output shows or uses (`decisions/event-log-contract.md` "A test event log carries what the consolidated output shows or uses, not the whole event."). Event log reading receives everything the event log carries without loss or alteration, so that the consolidated output can meet `SPECIFICATION.md` R-011.
  - What a run sends does not depend on the run's reporter configuration, so that the consolidated output does not depend on it either (`SPECIFICATION.md` R-063).

  What the library takes:

  - The library takes how the run ended from the `runEnded` event alone. A run's event stream ends when the run's process exits (below), so a run whose event stream ends without the `runEnded` event is a run whose process ended before the run finished recording how it ended. That run does not finish (`.docs/ubiquitous-language.md` **Does not finish**), even where the run's closing run event arrived (`decisions/architecture-test-event-log.md` "The run's own state travels in the test event log as run events among the ScalaTest events."). The closing run event arrives without the `runEnded` event when the `runEnded` event is torn (only partly written) or when the process dies between the two writes.
  - The library takes the run's own state from whichever run events arrived (§ Modules § Consolidation library, Consolidation). A stream with the `runEnded` event but no run events, from a runner that sends none, is valid. That run has how it ended and none of the state the run events carry.

  How the event log carries events:

  - **Each event** is one line ending in `\n`, which the `JsDom` channel (below) forces on every runtime, since one codec serves them all. The line's first field names the event's kind.
    - The emitter writes each event as one write under one lock, so events written from different threads never interleave.
    - Event log reading decodes only whole lines, buffering unterminated bytes until more arrive.
    - A whole line that cannot be decoded ends the run's event stream there, so the library treats the run as one that does not finish. The plugin attaches to the run's module a failure naming the line and why it cannot be decoded.
  - **On the JVM, on Scala.js under `NodeJs` and on Native,** the event log is one file per run, at the path the runner argument gives. The run appends each event to the file unbuffered, and the plugin reads the file while the run appends (`decisions/architecture-test-event-log.md` "On the JVM, on Scala.js under `NodeJs` and on Native, a run's test event log is one file per run.").
    - On the JVM the file has one fixed name, which Mill does not use, in the worker's `processFolder`. It is not in the worker's `sandbox`, so nothing new appears in the tests' working directory (`SPECIFICATION.md` R-053a, R-053b). Mill writes a `processFolder`'s `testargs` with `CREATE_NEW`, so it starts at most one JVM there in one test command and the name cannot collide (`research/mill-test-worker-args.md` § 2.3). The plugin reads the file in each `processFolder` it starts a worker in.
      - Two fork groups share one `processFolder` where each runs only the same class or, on a case-insensitive filesystem, only classes whose names differ only in case. Mill's `testOnly` or `testForked` then fails.
      - Before it starts any worker, the test command compares the names of the module's fork-group folders (each holds its workers' `processFolder`s), ignoring case where the filesystem does. Where two match, or the case check fails, it does not start any worker of the module. The test command attaches to the module a failure naming either the shared folder and its fork groups, or what the check threw.
    - On Scala.js and Native the file is in the module folder (R-159). Mill's test task gives the module one run in one process (§ External systems), so the module has one event log file.
    - Once it has resolved its selected modules and the check before any test starts has passed (§ Data flow), each test command clears the module folder of each selected module and creates the module's launcher folder afresh. The module folder contains every `processFolder`. No earlier command's file is then read as a run, and Mill's `CREATE_NEW` write of `testargs` succeeds. The launcher folder contains the module's launcher and the file pairs it writes. Each task folder R-160 names is that task's Mill `Task.dest`. A test command that fails at that check leaves every module folder as it was.
    - The event log file never exists under its name without its complete `runStarted` event. On the JVM a `processFolder` that does not contain an event log file once its worker has ended is therefore a worker in which no run existed.
      - A worker in which no run existed does not give a PID to watch (below), so the worker has ended when its future completes: the future Mill's test queue gives for the worker or, for a module that sets `testBatchFrameworkTasks`, the future the test command makes for its `callTestRunnerSubprocess` call. The plugin takes the future's completion as the worker's end only where the worker's event log file did not appear. Once the future completes successfully, the worker's captured output is complete and the worker's claims are final.
        - A future that fails, as where the task is cancelled, does not show that the worker's process or its output pumps have stopped. The plugin therefore leaves the worker's output streams open, so a line the pump completes later is still captured.
        - Once every worker of the module has ended, the plugin stops capturing every worker's output. It drops any line still unterminated, and anything a still-running process writes after.
      - Where a worker other than its fork group's first finds the group's queue empty, Mill's test queue does not start a process for it. Such a worker is neither a run nor a process that ended before any run existed in it.
  - **Under `JsDom`,** the event log is framed lines in the launcher's stdout file (`decisions/architecture-test-event-log.md` "Under `JsDom`, a run's test event log is framed lines…"). The run writes each event as one line with the window's `console.log`, which jsdom forwards to Node's stdout.
    - A line is an event only if it begins with the frame: the framing prefix and this test command's nonce, both given by the runner argument, and the run's ID from the `runStarted` event. The event follows the frame. Every other line is ordinary output of the process (below).
    - An unterminated last line of the launcher's stdout file that begins with the framing prefix is a torn event. Any other unterminated last line is the process's last line of output (`SPECIFICATION.md` R-097a).
  - **The end of a run's event stream** is the exit of the run's process (`decisions/architecture-test-event-log.md` "The plugin learns that a run's stream has ended when the run's process exits.").
    - The plugin watches the process with `ProcessHandle`, given its PID and start time. On the JVM and Native these come from the `runStarted` event. On Scala.js they come from the header of the run's launcher (§ Modules § Mill plugin; below).
    - A PID counts as exited if it is already gone, has no start time, or its process's start time differs from the one given.
    - After the exit the plugin reads the event log to its end, since the exit can be signalled before the reader has caught up.
    - Bytes then left after the last `\n` are a torn event, and do not yield an event.
- **Each process's stdout and stderr** — carry everything the run's processes write that capture did not take against a node. The plugin captures them against the run. On Scala.js and Native they are the launcher's pair of files, without the header and, under `JsDom`, without the event log's events.
  - On the JVM a worker's stdout and stderr belong to the run whose event log file is in the worker's `processFolder`.
  - On Scala.js under `NodeJs` and on Native, a launcher's pair of files belongs to the run whose `runStarted` event carries the PID in the pair's header. Under `JsDom`, a pair belongs to the run whose events the pair's stdout file contains.
  - A pair is complete once the process its header names has exited, so the output of a process that ends before any run exists in it is captured whole (`SPECIFICATION.md` R-097a).
  - On Native the header and the `runStarted` event carry the same PID and start time. The plugin ends the run's event stream on the exit of the process the `runStarted` event names, and completes the pair on the exit of the process the header names.

### The Mill plugin and the consolidation library

The Mill plugin is the library's only caller outside the library's own tests (`decisions/event-log-contract.md` "The consolidation library's API is not promised to stay compatible…"). The library's operations:

- **Split ScalaTest arguments**: `ScalaTestArgument.split` returns ScalaTest arguments grouped by flag, each with its values, from core's argument splitter (§ Modules § ScalaTest core), which the plugin, outside core's package, cannot call. It returns each flag the runner recognises as a `ScalaTestArgument.Flagged`, and each other argument as a `ScalaTestArgument.Unrecognised`. The extensions of `Flagged` read what the flag holds:
  - `joinedValue`: the value joined to the flag, such as `colour=blue` for `-Dcolour=blue`;
  - `values`: the values that follow the flag, such as `Fast` for `-n Fast`;
  - `isShortOfValues`: whether the flag holds fewer values than the runner needs with it, from `ArgumentSplitter.isShortOfValues`.

  The test command calls `split`:
  - on its framework arguments, as it reads its own arguments and before it resolves the module. It accepts them only where `split` returns no `Unrecognised`, and where each `Flagged` has a flag `SPECIFICATION.md` R-125a lists, is not short of values, and has one of these forms:
    - `-D` with a config map entry joined to it, such as `-Dcolour=blue`;
    - `-P` with a thread count of 1 or more joined to it, such as `-P4`;
    - any other flag with nothing joined to it, followed by the values ScalaTest's runner takes after that flag;
  - on each argument before its first `--`, to find one of the ScalaTest flags `SPECIFICATION.md` R-125a lists, alone or with its value joined to it;
  - on the module's `testArgsDefault` arguments, once it has resolved the module and before it runs the module's test discovery or starts its tests. It fails where any is `Unrecognised` (`SPECIFICATION.md` R-162), and keeps each `Flagged` whose flag R-161 lists (§ Data flow).
- **Build the runner argument** (§ APIs § The emitter and the Mill plugin): given what the argument carries, returns the argument, from core's runner argument definition (§ Modules § ScalaTest core), which the plugin, outside core's package, cannot read. The argument carries the event log file's absolute path or, under `JsDom`, the framing prefix and this test command's nonce. The test command calls it for each run it starts.
- **Decode a line of a run's test event log**: given one whole line without its `\n`, and under `JsDom` without its frame, returns the event the line encodes, from core's decoder (§ Modules § ScalaTest core, Codec), which the plugin, outside core's package, cannot call. Where the line cannot be decoded, it throws an exception naming the line and why. Event log reading calls it for each line, then adds each event to the run's event stream (**Add a run**).
  - The plugin sees an event only as a handle exposing the `runStarted` event's PID and start time, which it watches the run's process by (§ APIs § The emitter and the Mill plugin, "The end of a run's event stream").
- **Start** a consolidation, given:
  - each module selector, with the test modules it resolved to;
  - the name and version of the build tool that started the runs and, where the caller gives them, whether that version is supported and a warning to show;
  - the caller's clock, which the library reads for the root's start time as **Start** runs. No test event log holds the root's or a module's times;
  - the sinks of progress output on stdout and in each file (`SPECIFICATION.md` R-048, R-049a, R-049b): any number of sinks, each with the formatting characters of the `-o` or `-f` that names its output (R-138, R-139). The library hands each sink the progress summary as events arrive (R-090a–R-090e). The caller redraws the summary on stdout in place on Mill's prompt where it can (R-089, R-091). The Mill plugin gives one sink for each progress output that R-048 and R-049a configure.
- **Add a run** under the module the caller names for it (§ Modules § Consolidation library, Consolidation), with its event stream, fed live as the test event log is decoded, and the output captured from the stdout and stderr of the run's processes (`SPECIFICATION.md` R-097a). The caller adds that output as one sequence of lines in the order the caller read them. Each line is tagged with its stream and keeps its line terminator where it has one.
  - The caller splits each stream into lines and decodes them to text before adding them, since a stream reaches it in chunks that can split a line or a character (`research/mill-worker-channels.md` § 1.3).
  - The caller adds a stream's unterminated last line once that stream ends, so a process that dies keeps its last line (R-097a).
  - The caller tells the library when the run's event stream has ended (§ APIs § The emitter and the Mill plugin, "Each event" and "The end of a run's event stream").
  - The caller may also give the run's worker: the position of its fork group among the groups the module's `testForkGrouping` gives, and its index within that fork group. The library numbers the module's runs from these two values (`../../mill-plugin/consolidated.schema.json` `$defs/run`, `number`).
  - The Mill plugin takes the position from its own enumeration of the module's `testForkGrouping`. It takes the worker index from the index under which it starts the worker, which Mill's folder name `worker-<i>` carries; a fork group's only worker has index 0.

  Once the run's process has ended, the caller adds the test classes that process was assigned, from the module's test manifest (§ Modules § Mill plugin).
- **Start a module** and **End a module**: given a module, each reads the clock for that module's start or end time. The human-readable output's durations (`d`) and the JSON output (`../../mill-plugin/consolidated.schema.json` `$defs/module`, `startedAt` and `endedAt`) show those times.
  - The test command starts a module just before it starts the module's test processes, and ends the module once the last of those processes has ended. The test command neither starts nor ends a module whose tests did not start, so that module has no times.
  - A module that has been started or ended appears in every output, even where it has no run.
- **Add a process that ended before any run existed in it**, with its module, the test classes it was assigned, and the output captured from its stdout and stderr, in the form **Add a run** takes it. The library attaches that output to the module, the most specific node the process identifies. It also attaches a failure saying that the process ended before any run existed in it. It attaches both as **Attach output or a failure to a module** does (`SPECIFICATION.md` R-097b, R-155).
- **Add a module whose tests did not start** (R-098e), naming the module and, where a failure stopped the module's tests, that failure. The library attaches that failure to the module as **Attach output or a failure to a module** does.
- **Add a test class** left in a fork group's queue when the group's last worker ended, with its module. The library adds the class as a suite node aborted with reason *not run* (R-095a).
- **Attach output or a failure to a module**: given a module and output or a failure, attaches it to the module, adding the module's node where the module has none yet (R-155, R-097b, R-098e). Output is in the form **Add a run** takes it.
  - The caller attaches each failure it can attribute to one selected module this way. Such failures include a fork group failing to lay out, a worker failing to start, and the failure of a runner that is not a run.
  - The caller attaches the output of a runner that is not a run, such as Mill's discovery runner, to the module the runner ran for. Such a runner does not add a node (R-072a).
- **Attach output or a failure to the root**: given output or a failure that the caller cannot attribute to one selected module, attaches it to the root (R-156, R-098e). Output is in the form **Add a run** takes it.
  - The test command attaches to the root each root failure (`.docs/ubiquitous-language.md` **Root failure**) that occurs after **Start** returns and before the test command calls **End**. The second nested evaluation (§ Data flow) throwing is one such root failure.
  - The test command attaches a root failure that is an exception only where `scala.util.control.NonFatal` matches the exception. Any other exception escapes the test command.
- **End**, which the caller calls once every run's event stream has ended. **End** reads the clock for the root's end time, hands each progress sink its last progress output, and does not write any other output. **End** returns the ended consolidation, the only value that offers **Write**, so nothing is written before **End**. The consolidation state is ended once **End** returns.
  - **End** fails where the consolidation has already ended, or where a run's event stream has not ended.
  - The test command calls **End** only once the tests of every module whose tests started have ended. Where a root failure occurs while Mill is still running some modules' tests, the test command waits for those tests to end before it calls **End**.
  - Once the consolidation has ended, every operation that adds to it, or starts or ends a module, fails.
- **Write**: given any number of writers, writes the ended consolidation to each writer once. **Write** holds the consolidation's lock while the writers write.
  - The caller builds each writer from one of the library's writers and a sink that takes the writer's text:
    - the human-readable writer, with the formatting and filtering characters of the `-o` or `-f` that names its output. It hands its sink one line per call, without a line terminator;
    - the JSON writer, which does not take any characters. It hands its sink the text in pieces of bounded length, so the consolidation never holds the whole text in memory. A piece can end anywhere in a line, but never inside a surrogate pair.
  - The Mill plugin gives one writer for each human-readable or JSON output that `SPECIFICATION.md` R-048 and R-049a configure on stdout and in each file. The progress sink and the human-readable writer of one `-fHP` write to the one file that `-fHP` names. That file receives its human-readable output only after **End** has handed the file its last progress output, so the file holds them in the order `SPECIFICATION.md` R-140 requires.
  - The library's writers pass on an exception that their sink throws, and **Write** stops at the first writer that throws. Each sink the caller gives therefore catches its own failure to write, so that every other output is still written. Each progress sink does the same, so that the library still hands every other progress sink its output. The Mill plugin's sinks record each file they could not write.
- **Read the consolidation state**: returns, at once and at any time from **Start**, one of *open*, *open, failed*, *ended* and *ended, failed* (`decisions/architecture-library-and-modules.md` "The consolidation library, not the Mill plugin, decides whether the test command has failed." and "The library gives the consolidation state as a synchronous read of four states…").
  - The state becomes failed, and stays failed, once any node has failed (`SPECIFICATION.md` R-046c, R-137).
  - The test command reads the state after **Write**. The test command fails where the state is *ended, failed* (`SPECIFICATION.md` R-137), or where its sinks recorded a file they could not write (R-165).
    - The test command's failure names every file its sinks recorded or, where they recorded none, the root where the test command attached a failure to it, and the modules that **Read the modules that failed the test command** returns.
    - The result of Mill's test-runner subprocess call does not affect whether the test command fails.
- **Read whether a module has a test result**: given a module, returns, at any time from **Start** and under the consolidation's lock, whether an event reporting a test as succeeded, failed, ignored, pending or canceled, or a suite as aborted, has been added to the event stream of any of the module's runs. The library's own aborting of a suite, such as with reason *not run* (`SPECIFICATION.md` R-095a), does not count. The test command reads it once every test process of the module has ended and before **End** (§ Modules § Mill plugin, Test command).
- **Read whether a module has ended abnormally**: given a module, returns, at any time from **Start** and under the consolidation's lock, whether:
  - a failure is attached to the module;
  - any of the module's runs has an outcome; or
  - a process of the module ended before any run existed in it.

  A failure attached to another module does not count. The test command reads it once every test process of the module has ended and before **End** (§ Modules § Mill plugin, Test command).
- **Read the modules that failed the test command**: returns, at any time from **Start** and under the consolidation's lock, the modules, ordered by name, whose node has failed (`SPECIFICATION.md` R-046c, R-137).

  **Read the modules that failed the test command** does not return a module for a failure attached to the root.
- **Read the root**: returns, at any time from **Start** and under the consolidation's lock, the root built from everything added up to then, with each module under it ordered by name. The library builds the root afresh on each call and does not keep a copy. **Read the root** gives a caller the outcome of the root and of each module, and whether each failed, without reading an output (`decisions/architecture-library-and-modules.md` "A caller reads the outcome of the root and of each module, and whether each failed, from **Read the root**."). The test command does not call **Read the root**.
  - The root gives its outcome, whether it failed, and its modules. Each module gives its name, its outcome and whether it failed. Each of these outcomes is an optional `NodeOutcome`, which is public (§ Modules § Consolidation library, **Consolidation**).
- **Read the version the library was built at**: returns the version of `com.edc:scalatest-core_3` the library was built at, which the JSON output writes as `scalaTestVersion` (`../../mill-plugin/consolidated.schema.json` `$defs/root`). The test command compares it with the version of `com.edc:scalatest-core_3` each selected module resolves (§ Data flow).

## Data flow

The test command runs each selected module's tests under a task context it supplies (`decisions/test-command.md` "A test module's definition does not need to change for the test command to run it."). It gives each run:

- the module's own ScalaTest arguments that `SPECIFICATION.md` R-161 lists, found with the argument splitter, except any `-P`, `-F`, `-T`, `-S` or `-W` that a framework argument also gives;
- the test command's framework arguments, in the order given (`SPECIFICATION.md` R-053a, R-053b);
- the arguments it adds, among them the runner argument.

A class glob keeps each test class whose fully qualified name it matches, as under Mill's `testOnly`. Where no class glob is given, every test class is kept.

The test command runs the tests:

- on the JVM:
  - For a module that does not set `testBatchFrameworkTasks`, it runs the module's test discovery itself without the runner argument (`decisions/architecture-running-tests.md` "The plugin runs a module's test discovery itself…"). Where class globs are given and keep no class the discovery finds, it does not start any worker of the module. Otherwise it lays out Mill's test queue, then starts each worker Mill 1.3.1's `testOnly` or `testForked` would start through `TestModuleUtil.runTestFuture`, and waits for every worker (`SPECIFICATION.md` R-053a, R-053b).
    - Where `testParallelism` is on, unless exactly one test class is queued, each worker is forked through its own task context, as `testForked` does, and the workers run in parallel on Mill's pool.
    - Otherwise each worker runs on the thread of the anonymous task the test command builds for the module, one after another.
  - For a module that sets `testBatchFrameworkTasks`, it does not run discovery, and neither does Mill 1.3.1. It gives each fork group's worker the group's class list as `testForkGrouping` gives it, less the classes the test command's class globs do not keep (`SPECIFICATION.md` R-053a, R-053b; `research/mill-plugin-conventions.md` § 5).
    - The test command starts one worker for each fork group that holds a class the class globs keep, through `TestModuleUtil.callTestRunnerSubprocess`, and waits for every worker.
    - Where class globs are not given and the module's fork groups do not hold any class, it runs fork group 0's worker on an empty queue. Where class globs are given and keep no class, it does not start any worker of the module.
    - Where more than one fork group holds a class the class globs keep, each worker is forked through its own task context, as `testForked` does, whatever the module's `testParallelism`.
    - Otherwise the one worker runs on the thread of the anonymous task the test command builds for the module;
- on Scala.js and Native, it evaluates the module's own Mill test task: `testOnly`, with the class globs as its selectors, where class globs are given, and `testForked` otherwise. In that evaluation only, it replaces two task values (`decisions/architecture-running-tests.md` "The plugin installs each launcher by replacing a task's value…"):
  - it swaps in the module's launcher: on Scala.js the value of `jsEnvConfig` becomes a copy whose `executable` is the launcher, and on Native the value of `nativeLink` becomes the launcher;
  - the value of `testReportXml` becomes `None`, so that Mill's test body does not write a JUnit XML report into the module folder (`SPECIFICATION.md` R-047).

Before it starts any of a module's test processes, the test command knows the module's test classes, from which it later compiles the test manifest (§ Modules § Mill plugin):

- on the JVM:
  - for a module that does not set `testBatchFrameworkTasks`, as the queue it lays out for each fork group from its own discovery, which does not start any test;
  - for a module that sets `testBatchFrameworkTasks`, as the class list it gives each fork group's worker;
- on Scala.js and Native, as the classes the class globs keep among the test classes it learns itself before it evaluates the test task, because Mill's test task discovers them only inside its own body (`research/mill-worker-channels.md` § 4).

Once its arguments parse, and before it resolves its module selectors, the test command deletes each existing file an `-f` names (`SPECIFICATION.md` R-077). Every later failure before **Start** therefore leaves each such file deleted (R-169). Where a folder is at such a path, or a file there cannot be deleted, the test command fails at once, naming the path (R-163).

Before any test starts, the test command checks each selected JVM test module. It does so in a first nested evaluation of its own, with fail-fast off, over one anonymous check task for each such module:

- A module's check task reads the module's `testArgsDefault` and resolves the module's runtime dependencies with the module's own Coursier resolver, fetching metadata only. It does not evaluate a compile, so each module's tests wait on every selected module's dependency resolution, but on no other module's compile (`SPECIFICATION.md` R-056b).
- A check task is anonymous because the plugin cannot add a named task to a module whose definition need not name the plugin. Mill therefore does not cache a check, and every test command resolves every selected module's dependencies again. Coursier caches the metadata, so a repeat check downloads nothing.
- A JVM test module tests with the release of this fork if its resolved runtime dependencies hold `com.edc:scalatest-core_3` at the version the library was built at (§ APIs § The Mill plugin and the consolidation library, **Read the version the library was built at**).
- The test command fails before **Start**, and so does not write consolidated output, where a selected module:
  - is one the test command cannot run (`SPECIFICATION.md` R-167); or
  - holds in its `testArgsDefault` an argument that **Split ScalaTest arguments** returns as `Unrecognised` (R-162).

  The failure names each such module and each rejected argument.
- Otherwise, once it has called **Start**, the test command adds each module whose check task failed with **Add a module whose tests did not start**, and runs none of that module's tests.

The test command then runs the tests in a second nested evaluation of its own, with fail-fast off, over every selected module except those whose check task failed (`decisions/architecture-running-tests.md` "The test command runs every selected module's tests in one nested evaluation of its own…"). On the JVM, each such module's tests run in an anonymous task the test command builds for the module, downstream of only that module's inputs (`decisions/architecture-running-tests.md` "Inside the nested evaluation, each selected JVM test module's tests run in an anonymous task…"). On Scala.js and Native, each selected module's tests run in the module's own Mill test task. On every runtime, where a task upstream of the task that runs a module's tests fails, the nested evaluation never runs the task that runs the module's tests. Where the task that runs a module's tests itself fails, the test command attaches that failure to the module with **Attach output or a failure to a module**.

A module's tests did not start through the gate (§ Modules § Mill plugin, Test command) where:

- the second nested evaluation never ran the task that runs them;
- Mill ran that task, but the gate refused to start the module's tests;
- the second nested evaluation threw before Mill ran that task.

The test command adds each module whose tests did not start with **Add a module whose tests did not start** (§ APIs § The Mill plugin and the consolidation library):

- with the module's own failure, such as the failure of a task upstream of the module's tests, where the second nested evaluation returned and its results hold that failure;
- otherwise, where a root failure has occurred, with a failure saying that the module's tests did not run because of a failure attached to the root;
- otherwise with no failure.

Under `--halt-on-failure`, the gate also refuses to start a module's tests where the consolidation state (§ APIs § The Mill plugin and the consolidation library, **Read the consolidation state**) is failed (`SPECIFICATION.md` R-055).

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
    CMD[Test command] -- "test classes on the JVM, a task context, runner argument, launcher in jsEnvConfig (Scala.js) or nativeLink (Native)" --> TASK["Mill's test queue or callTestRunnerSubprocess (JVM), or test task (Scala.js, Native)"]
    DEC["Event log reading (core's decoder, through the library)"]
    CAP[Process capture]
    LIB[Consolidation library]
    LOG["Test command's Mill logging"]
    NT["Tasks of the nested evaluations"]
    OCAP[Test command output capture]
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
  CMD -- "writes to the test command's own streams" --> OCAP
  OCAP -- "output for a module or the root, from Start until the consolidation ends" --> LIB
  OCAP -- "output not captured" --> CON
  CMD -- "each run's module, selectors, test classes each process was assigned, modules not started, test classes left in a queue, processes with no run, output and failures for each module and the root, Mill's name and version, a clock, when each module starts and ends" --> LIB
  LIB -- "ScalaTest arguments grouped by flag; runner argument; consolidation state; whether a module has a test result; whether a module has ended abnormally; the modules that failed the test command; the version the library was built at" --> CMD
  LIB -- "on stdout: progress summary, redrawn as events arrive; human-readable, once every stream has ended" --> LOG --> CON[Console]
  LIB -- "each output a -f names: progress as events arrive; human-readable and JSON once every stream has ended" --> OUT["Files the test command's arguments name"]
```

*A run never writes to the console: what it reports reaches the console only through the consolidation library.*

- Progress output and human-readable output reach the console through the test command's Mill logging, which shares the console with Mill's prompt (`decisions/capture-and-console.md` "Progress output is a summary of the number of suites and tests expected to run…").
- Failure path: a process that dies.
  - The run's test event log contains everything the emitter had handed to the operating system, and event log reading decodes every whole line of it into the run's event stream (`SPECIFICATION.md` R-073).
  - The run's event stream ends without its `runEnded` event, so the library treats the run as one that does not finish (§ APIs § The emitter and the Mill plugin, "What the library takes"; `SPECIFICATION.md` § An aborted run).
  - Each top-level suite's structure, its nested suites' structures included, arrives as the suite starts. When the process dies, the library therefore knows every scope and test that the first-constructed instance of each started suite, and of each suite that suite nests, registered (`SPECIFICATION.md` R-095a). The library does not know a scope or test that only a further `structure` event would have added. A top-level suite that the run never started sent nothing, so the library knows only that suite's class, from the module's test manifest.
  - What the process wrote to stdout and stderr still reaches the library through process capture.
  - A process that dies before any run exists in it writes nothing to a test event log; the plugin adds it to the library with the output captured from its streams (R-097b) and the test classes it was assigned.
  - On the JVM the library still reports each class the dead worker was assigned that no run reported, from the test manifest (§ Modules § Mill plugin, Test manifest):
    - a queue worker claims one class at a time, so its one such class is the last one it claimed before it died;
    - a batch worker was assigned the class list the test command gave it, so every class in that list that no run reported is such a class.
  - Each class that no worker claimed stays in its fork group's queue, and the test command adds it with **Add a test class** (`SPECIFICATION.md` R-095a). A module that sets `testBatchFrameworkTasks` does not leave any class in a queue.

## External systems

- **Mill** — hosts the plugin in its JVM. Its fork grouping, test parallelism, test queue and `testBatchFrameworkTasks` decide which processes run each module's tests. The test command must start the processes they decide, including on the JVM, where it drives the test queue itself or, for a module that sets `testBatchFrameworkTasks`, starts each fork group's worker through `TestModuleUtil.callTestRunnerSubprocess` (`SPECIFICATION.md` R-053a, R-053b). `ScalaJSModule.testFrameworkInstance` uses the module's `jsEnvConfig` only to build the JS environment, and `TestScalaNativeModule.testTask` uses `nativeLink` only as the test binary. That is what lets the test command swap in a launcher (`research/js-stdout-launcher.md` § 2.1; `research/mill-test-without-module-trait.md` § 3.3).
  - The test command depends on these Mill internals, which Mill's compatibility policy does not cover, so a Mill release can break them at run time without a compile error:
    - evaluator commands, which Mill documents as experimental, since the test command is an evaluator command (`decisions/test-command.md` "Only an explicit test command produces consolidated output…");
    - `@experimental` `TestModuleUtil`, through which the test command starts every JVM worker;
    - `@internal` `internalWorker`, `TestResult`, `TestRunnerUtils.globFilter` and `mill.javalib.api.internal.ZincOp`, reflection on a module's protected test-discovery member, and a copy of Mill's test-queue scheduling, with which the test command runs a JVM module's discovery and test queue itself (`decisions/architecture-running-tests.md` "The plugin runs a module's test discovery itself…");
    - Mill's `@internal` test queue and claim layout (§ Modules § Mill plugin, Test manifest);
    - reflection on a `private val` of Mill's evaluator, and a copy of `mill.exec.Execution`, for the nested evaluations with fail-fast off (`decisions/architecture-running-tests.md` "The test command runs every selected module's tests in one nested evaluation of its own…");
    - prompt ordering in `mill.internal`, which keeps the progress summary on Mill's prompt through the nested evaluation (`decisions/capture-and-console.md` "Progress output is a summary of the number of suites and tests expected to run…");
    - the `private[mill]` `Logger.prompt`, `Logger.Prompt` and `Logger.Upstream.unprefixedStreams`, which the test command's loggers in package `mill.scalatest` implement to capture its nested tasks' output;
    - these behaviours of Mill 1.3.1, on which capturing the nested tasks' output relies:
      - Mill calls `setPromptLine` for a task before that task's first `logPrefixedLine` (`core/exec/src/mill/exec/Execution.scala` lines 289–298 in Mill 1.3.1);
      - `PrefixLogger.debug` checks `debugEnabled` before it calls `logPrefixedLine` (`core/internal/src/mill/internal/PrefixLogger.scala` lines 95–101 in Mill 1.3.1);
      - Mill writes the line `[error] <task> task failed` for a failed named task (`core/exec/src/mill/exec/GroupExecution.scala` lines 733–738 in Mill 1.3.1);
    - Mill's own Scala.js and Native test body running under a `TaskCtx` the test command built, with the values of `jsEnvConfig`, `nativeLink` and `testReportXml` replaced (`decisions/architecture-running-tests.md` "The plugin installs each launcher by replacing a task's value…").
- **Scala.js and Native test adapters** — launch the Node VM or native binary that runs a Scala.js or Native run, in Mill's own working directory, and pass the run's arguments to its runner unchanged, including in `JsDom` window code (`research/js-environment-channels.md` § 2.2; `research/node-native-file-channel.md` § 7). Under Mill's test task each run executes in one Node VM or native binary, which carries that run alone and exits shortly after it (`research/js-native-structure-and-capture.md` § 1.3; `research/node-native-file-channel.md` § 4, § 5.2).
  - The Scala.js adapter runs the `jsEnvConfig`'s `executable` with its `args` and `env`. When it closes a run it calls `destroyForcibly()` on that process, which on Linux closes Mill's pipes to it and discards what Mill had not read (`research/jsdom-channel.md` § 4).
  - The Native adapter runs `<CROSSCOMPILING_EMULATOR words> <binaryFile> <port>` on Mill's own stdin, stdout and stderr (`inheritIO()`), so no byte the binary writes passes through Mill's JVM (`research/js-native-channels.md` § 1.2, § 5.2).
  - `JsDom` window code has neither `require` nor `process`, so a `JsDom` run cannot write a file or open a Node socket, and cannot learn its PID or its start time (`research/jsdom-channel.md` § 1).
- **Metals, Bloop and IntelliJ** — launch runs without the runner argument, so the emitter stays off (`SPECIFICATION.md` R-150 to R-152, R-003).
  - In IntelliJ's *forked* mode, its reporter writes TeamCity service messages (`##teamcity[…]`) to stdout, inferring each node's parent from `Ordinal` prefixes and `suiteId`. IntelliJ's reporter needs each `SuiteStarting` and `ScopeOpened` before the tests inside that suite or scope, and needs every suite and scope it opens to be closed. IntelliJ's reporter silently drops event types it does not know.
  - In *sbt shell* mode, IntelliJ parses the text ScalaTest prints with regular expressions.
