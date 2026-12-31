# Architecture decisions: the test event log

Decisions behind `../ARCHITECTURE.md` on the test event log's format and codec, what carries it on each runtime, how it is turned on and how its end is known, oldest first.

## The Mill plugin turns the emitter on with a ScalaTest runner argument.

**Alternatives**

- A JVM system property works on the JVM only, and needs the module's `forkArgs`, which the plugin cannot change without a trait (`../SPECIFICATION.md` R-092).
- An environment variable set by the plugin's task-context fork cannot be read by `JsDom` window code, which does not have `process`.
- The emitter as a `-C` reporter opened on `RunStarting` cannot send the `runStarted` event before the runner's construction returns: on the JVM such a reporter can open later (`../research/jvm-file-channel.md` § 5), and ScalaTest's Scala.js and Native runners ignore `-C` reporters and do not build a `RunStarting` (`../research/node-native-file-channel.md` § 1).

**Reasoning** Framework arguments are the only route into `JsDom` window code (`../research/js-environment-channels.md` § 2.2), and they reach the runner alike on every runtime.

**Costs** The argument is visible among the ScalaTest arguments each run receives, and Mill's own JVM test task passes it to Mill's discovery runner as well, so the plugin runs discovery itself (`architecture-running-tests.md` "The plugin runs a module's test discovery itself…").

**Settled by** [What are the epic's components, and how does data flow between them?](https://github.com/jamesgorman2/scalatest/issues/31).

---

## The plugin learns that a run's stream has ended when the run's process exits.

**Alternatives**

- A lock the run takes beyond end of file, which the operating system releases on death, worked on the JVM, but needs the emitter to keep an exclusive lock for its process's life and the plugin to try it on every file at every poll.
- Taking the return of `callTestRunnerSubprocess`, the `@experimental` Mill call by which the plugin starts each JVM worker, as the end of every JVM run ties the signal to Mill API, whereas `ProcessHandle` is plain JDK, and still leaves Scala.js and Native on `ProcessHandle`.
- The end of a Scala.js or Native module's Mill test task comes before its process has exited, while lines are still to come, and marks a module, not a run.
- The exit of a Scala.js VM's launcher on Windows was signalled up to 16 ms before the VM's.
- The run's own last line ends only a run that finishes.

**Reasoning** `ProcessHandle.onExit` signalled the end of every JVM worker, Node VM and native binary on Windows and on Linux, under `NodeJs` and `JsDom`, whether the process exited normally, halted, killed itself or was force-killed. It needs only the process's PID and start time, not how the run ended. The launcher's header, written before the VM or binary runs, gives the PID and start time on Scala.js and for a Native binary that dies before any run exists in it. On Scala.js and Native, Mill's test task gives each process one run (`../ARCHITECTURE-EXTERNAL-SYSTEMS.md`), so its exit is that run's end.

**Costs** It relies on every run's process running on the same machine as Mill's process, and on the start time to tell the run's process from a later one that reuses its PID. A JVM worker that dies before the `runStarted` event does not give a PID, so the plugin takes that worker's end from the return of `callTestRunnerSubprocess`, a second signal on the JVM.

**Settled by**

- [Does a file per run carry a JVM worker's event stream to the Mill plugin live, and keep every byte written when the worker dies?](https://github.com/jamesgorman2/scalatest/issues/50).
- [Does a file per run carry a Node or Native run's event stream to the Mill plugin live, and keep every byte written when its process dies?](https://github.com/jamesgorman2/scalatest/issues/51).
- [Which channel carries a Scala.js run's event stream in the `JsDom` JS environment?](https://github.com/jamesgorman2/scalatest/issues/52).

**See**

- `../research/jvm-file-channel.md` § 4.
- `../research/mill-runner-progress-without-trait.md` § 7.
- `../research/node-native-file-channel.md` § 5.
- `../research/js-stdout-launcher.md` § 7.

---

## On the JVM, on Scala.js under `NodeJs` and on Native, a run's test event log is one file per run.

**Alternatives**

- A socket lost every byte not yet read on Windows when the JVM worker died (`../research/emitter-plugin-spike.md` § 4), against `../SPECIFICATION.md` R-073.
- A JVM worker's stdout shares one pipe with test output, Mill's own runner lines and the `done()` string, so a write to file descriptor 1 from native code or a child process can land inside one of the event log's events (`../research/mill-worker-channels.md` § 3.3).
- Under `NodeJs`, framed lines in the launcher's stdout file, as under `JsDom`, share the stream with test output and stay readable only while every event is one whole framed line.
- On the JVM, a folder per module containing every run's file, each named by its run, leaves `scalatest/test` unable to tie a file, or the lack of one, to the worker it started.

**Reasoning** Every byte a JVM worker, Node VM or native binary had written to its file before it halted, killed itself or was force-killed reached the plugin, on Windows and on Linux, whether or not the reader had fallen behind. Wherever a process outlived the plugin's first read, Mill's process read its file while it appended, without a sharing error on Windows, and with a median per-file maximum delay of 10–28 ms at a 10 ms poll. A run that was not given a task, or whose process died as its runner was constructed, left at least its first event. On the JVM the file has one fixed name in the worker's `processFolder`, which `scalatest/test` chose and in which Mill starts at most one JVM, so the folder ties the file to its worker, and a folder without one is a worker in which no run existed.

**Costs** A file's end is not the end of the run's stream, so the plugin needs a separate end signal, and it sees new bytes only by reading each file again. Each worker needs its own argument, so the arguments of a module's workers differ from each other by the event log path.

**Settled by**

- [Does a file per run carry a JVM worker's event stream to the Mill plugin live, and keep every byte written when the worker dies?](https://github.com/jamesgorman2/scalatest/issues/50).
- [Does a file per run carry a Node or Native run's event stream to the Mill plugin live, and keep every byte written when its process dies?](https://github.com/jamesgorman2/scalatest/issues/51).
- [Which channel carries a Scala.js run's event stream in the `JsDom` JS environment?](https://github.com/jamesgorman2/scalatest/issues/52).

**See**

- `../research/jvm-file-channel.md` § 2, § 3, § 5.
- `../research/node-native-file-channel.md` § 2, § 3, § 4, § 5.2, § 6, § 7.
- `../research/mill-test-worker-args.md` § 2.3.
- `../research/mill-worker-channels.md` § 3.1.

---

## Under `JsDom`, a run's test event log is framed lines the run writes with the window's `console.log`, read from the launcher's stdout file.

**Alternatives**

- jsdom's `WebSocket` lost the `runStarted` event whenever the VM died before the socket opened, and sent events only when window code yielded, up to 850 ms late.
- A synchronous `XMLHttpRequest` costs a `spawnSync` child Node process per request, plus a CORS preflight.
- The test-interface `Logger` is owned by Mill's test task and usable only during `execute`.

**Reasoning** jsdom forwards the window's `console.log` synchronously to Node's stdout, which the launcher sends to a file, so each event leaves the VM as it is written. The `runStarted` event arrived for every run that died at its runner's construction, and no event was lost or corrupted. Lines forged with the prefix and a wrong nonce passed through as ordinary output, never taken as events, and no event appeared among the passed-through lines. Events reached the plugin with a median delay of 5–6 ms.

**Costs** The event log shares the VM's stdout with test output, so it stays readable only while every event is one whole framed line.

**Settled by** [Which channel carries a Scala.js run's event stream in the `JsDom` JS environment?](https://github.com/jamesgorman2/scalatest/issues/52).

**See**

- `../research/jsdom-channel.md` § 2, § 3, § 4, § 7.
- `../research/js-stdout-launcher.md` § 5, § 6, § 8, § 9.

---

## Core's decoder yields each ScalaTest event as a member of a decoded event family, one class per `org.scalatest.events` class.

**Alternatives**

- A generic record of a kind and a field map makes every reader cast, and fails only at run time on a field the emitter stops sending.
- Real `org.scalatest.events` instances need default ordinals and formatters that read as real data, and a stand-in `Throwable`, which cannot pass `StringReporter`'s `StackDepth` and `PropertyCheckFailedException` tests.

**Reasoning** A class per event gives each reader the event log's fields by name, checked at compile time, so a field the emitter stops sending breaks the reader's build rather than a run.

**Costs** A second family of about 30 classes runs parallel to `org.scalatest.events`, and changes whenever the event log gains a field.

**Settled by** [What is the test event log's format: its framing, its encoding, and how it carries the run's own state, throwables and the events of item 3?](https://github.com/jamesgorman2/scalatest/issues/67).

---

## The run's own state travels in the test event log as run events among the ScalaTest events.

**Alternatives** Folding the run events into the `runStarted` and `runEnded` events needs a new kind of consolidator event for `RunStarting`, which, where a runner sends it, follows the `runStarted` event.

**Reasoning** The run events already reach the emitter by the hand-off for events sent outside every structure wrapper (`architecture-test-structure.md` "Events sent outside every structure wrapper reach the emitter…"), so the emitter writes them like any other ScalaTest event assigned to the run. The `runEnded` event does not need a run event, so a run whose runner sends none still ends (`../ARCHITECTURE-APIS.md` § The emitter and the Mill plugin).

**Costs** Two events can say how a run ended: its closing run event and its `runEnded` event. The library takes the first closing run event and, only where none arrived, the `runEnded` event (`../ARCHITECTURE-APIS.md` § The emitter and the Mill plugin, "What the library takes"). A run whose process dies between the two writes, or whose `runEnded` event is torn, therefore has the ending that its closing run event reported.

**Settled by** [What is the test event log's format: its framing, its encoding, and how it carries the run's own state, throwables and the events of item 3?](https://github.com/jamesgorman2/scalatest/issues/67).

---

## Each side of core's codec is tested on its own against the test event log's written format, not by round trip.

**Alternatives**

- Round-trip tests in one build pass even where the builds of core that write and read an event log disagree, and never feed the decoder a torn last line.
- End-to-end tests alone cannot produce a torn last line on demand, and a failure does not say which side drifted.

**Reasoning** The encoder runs in the run's process, on core's build for the module's runtime, and the decoder in Mill's JVM on core's JVM build (`../ARCHITECTURE-MODULES.md` § Mill plugin), so within one release they are separate components whose only interface is the format. Testing each side against expected text in that format covers every pairing of those builds, and lets the decoder's tests feed it what a dying run leaves.

**Costs** The format must be written down, and every change to it updates the expected text of both sides' tests.

**Settled by** [What is the test event log's format: its framing, its encoding, and how it carries the run's own state, throwables and the events of item 3?](https://github.com/jamesgorman2/scalatest/issues/67).

---

## Under the runner argument, `Framework.done` returns an empty string in place of ScalaTest's end-of-run summary.

**Alternatives**

- The plugin dropping the summary lines from a worker's captured stdout needs captured lines matched by text, which would also drop a test's own line of the same text.
- Leaving the summary in the captured stdout puts it in the output attached to the run, against `../SPECIFICATION.md` R-044.

**Reasoning** Mill's worker prints what `done()` returns to its stdout, and `scalatest/test` captures that stdout as the run's output. Not returning the summary is the only way to keep it out of that output without text matching. Mill 1.3.1 prints nothing for an empty result, so `""` does not add a blank line. A run without the runner argument returns 3.2.20's summary unchanged, so the legacy outputs keep it.

**Costs** Each runtime's runner must repeat the change to `done`: `Framework.done` on the JVM, `MasterRunner.done` on Scala.js and Native.

**Settled by** [Consolidated human-readable output for one JVM module - Process capture and the console](https://github.com/jamesgorman2/scalatest/issues/94).

---

## On the JVM, with the emitter on, a run's suites share one `Stopper`, so a stop one suite requests stops the run.

**Alternatives** A `Stopper` per suite, as in ScalaTest 3.2.20, stops only the suite that requested the stop. `Framework.done` then always sends `RunCompleted`, so no run under Mill could end stopped (`../SPECIFICATION.md` R-074a).

**Reasoning** A shared `Stopper` keeps the suites not yet started from starting, as `Runner` does, and lets `done` send `RunStopped`, which the emitter writes as a stopped run. The shared `Stopper` also gives `--worker-halt-on-failure` one place to stop the whole run after its first failure (`../SPECIFICATION.md` R-191). `../SPECIFICATION.md` R-051 requires only that the build tool still receives test-interface events with the emitter on, not that they are the events it receives with the emitter off. With the emitter off each suite keeps its own `Stopper`, so `../SPECIFICATION.md` R-150 to R-152 hold.

**Costs** After a stop, the build tool does not receive test-interface events for the run's suites that had not started. A JVM worker whose run was stopped goes on claiming classes from Mill's test queue and runs none of them, so the library must report each such class as *not run* (`../SPECIFICATION.md` R-186; `../ARCHITECTURE-MODULES.md` § Consolidation library, Consolidated test result state).

**Settled by** [Formatting, filtering and human-readable output to a file](https://github.com/jamesgorman2/scalatest/issues/269).

---

## On the JVM, the plugin compares a live process's start time with the run's only once the worker's future has completed.

**Alternatives**

- Comparing the start times at every poll takes a live worker for one that has exited, on Linux after a step of the system clock.
- Allowing the start times to differ by a fixed number of seconds fails once Mill's daemon has run for long enough. Under WSL 2 the boot time moved by 4 s in 3 minutes, always the same way.

**Reasoning** On Linux a JVM works out start times from the boot time in `/proc/stat`, which it reads once, when it first uses `ProcessHandle`. Each step of the system clock changes that boot time, so Mill's daemon and a worker can read start times for one process that differ with no limit. A worker's future completes successfully only after the worker's process has exited, so a live process with that PID is then a later one.

**Costs** Where the future fails while the worker still runs, and the clock has been stepped, the plugin stops reading the worker's event log early. Where the worker's PID is reused before the future completes, the plugin goes on reading until the future completes.

**Settled by** [scalatest/test can show a live test worker as aborted on Linux when the system clock is stepped](https://github.com/jamesgorman2/scalatest/issues/479).

---
