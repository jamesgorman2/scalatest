# Architecture decisions: running a module's tests

Decisions behind `../ARCHITECTURE.md` on how `scalatest/test` runs each module's tests under Mill, which processes it starts them through, how it knows the test classes each took, and how a `ConsolidatedTest` module runs `scalatest/test`, oldest first.

## `scalatest/test` runs every selected module's tests in one nested evaluation of its own that sets fail-fast itself, rather than relying on Mill's `--keep-going`.

**Alternatives**

- Re-running the goals that fail-fast skipped, through public API only, starts their tests late and drops the console summary between rounds.
- Falling back to such rounds when reflection fails adds a code path that runs only after a Mill change has likely broken other internals too.
- Requiring `--keep-going` on the command line adds a flag to every run, and without it scheduling decides which modules report (`../SPECIFICATION.md` R-056a).
- Setting `--keep-going` in the build's `mill-opts` turns fail-fast off for every Mill command in the project.

**Reasoning** The nested evaluation is one `execute` call on a copy of `mill.exec.Execution`, made by reflection with `failFast` off unless `--halt-on-failure` is given, which meets `../SPECIFICATION.md` R-056a without `--keep-going`. On Mill 1.1.10 and on Mill 1.3.1, the nested evaluation gave the results and start times that `--keep-going` gives: it ran every module's tests after another module's compile had failed, and started each module's tests once that module's own compile had finished, without waiting for any other module's compile. R-044, R-089 and R-092 already rest on Mill internals that a Mill change can break at run time (`capture-and-console.md` "`../SPECIFICATION.md` R-040, R-097a and R-044 hold on every runtime…" and "Progress output is a summary of the number of suites and tests expected to run…"; `test-command.md` "A test module's definition does not need to change…"). Meeting R-056a through the copy adds one more such dependency, not a new kind of risk.

**Costs** The route reaches a `private val` of Mill's evaluator by reflection and copies `mill.exec.Execution`, both outside Mill's compatibility policy, so a Mill release that changes either breaks the route at run time. On Mill 1.3.1 the nested evaluation gives up the command's exclusive lease, so another launcher sharing the daemon can rewrite a task the nested evaluation depends on, and Mill then retries the whole nested evaluation, which would run each module's tests again.

**Settled by**

- [Does the test command hold R-056 through Mill internals, or does R-056 accept a later start for modules fail-fast skipped?](https://github.com/jamesgorman2/scalatest/issues/44).
- [Many modules in one test command - The fail-fast-off nested evaluation on Mill 1.3.1](https://github.com/jamesgorman2/scalatest/issues/242).

**See**

- `../research/mill-nested-keep-going.md` § 3, § 4.1, § 4.4, § 5.
- `../research/mill-nested-module-run.md` § 2, § 3.1, § 6.
- `../research/mill-runner-progress-without-trait.md` § 1, § 9.
- `../research/nested-prompt-console.md` § 4.

---

## The plugin runs a module's test discovery itself, without the runner argument, so Mill's discovery runner does not open a test event log.

**Alternatives**

- Every way of telling the discovery runner's file from a run's file fails in one case, and each leaves a discovery file that Windows cannot delete under the daemon.
- Mill's own JVM test task, with a logger compiled in package `mill`, keeps the runner's progress off the console, but passes discovery the runner argument.

**Reasoning** `../SPECIFICATION.md` R-072a does not give the discovery runner a node. With the argument withheld from discovery, no discovery file appeared, while the workers received it and ran the same classes with the same results.

**Costs** On the JVM the plugin must drive Mill's test queue itself, since evaluating the module's own test task passes discovery the same arguments as the workers. That route depends on the Mill internals for running a JVM module's discovery and test queue that `../ARCHITECTURE-EXTERNAL-SYSTEMS.md` lists, any of which a Mill release can break at run time, not compile time.

**Settled by** [Does a file per run carry a JVM worker's event stream to the Mill plugin live, and keep every byte written when the worker dies?](https://github.com/jamesgorman2/scalatest/issues/50).

**See**

- `../research/jvm-file-channel.md` § 6, where each way of telling the discovery runner's file from a run's file fails:
  - comparing the file's PID with Mill's own fails with `javaHome` set, where discovery runs in a JVM-worker subprocess, not Mill's own process;
  - the file's working directory depends on `testSandboxWorkingDir`, which the module may turn off;
  - a missing `done` also matches a run whose process dies.
- `../research/mill-runner-progress-without-trait.md` § Short answer, § 3, § 5, § 7.
- `../research/mill-test-worker-args.md` § 2.3.

---

## Every Scala.js VM starts through a launcher the plugin supplies, which writes the VM's stdout and stderr to files of its own.

**Alternatives**

- Reading the VM's stdout and stderr through Mill's pipes lost 64 417 bytes already handed to the operating system on Linux when the adapter's `destroyForcibly()` closed the pipe, and would have meant narrowing `../SPECIFICATION.md` R-097a.
- A Node `--require` preload that sends `process.stdout` and `process.stderr` to files misses Node's fatal-error report, which bypasses `process.stderr`.
- A `.cmd` or PowerShell launcher on Windows cannot place the VM in a job object without compiled code, so killing it would orphan the VM, as killing the C launcher without a job object did.

**Reasoning** Node writes to a file synchronously, so under `NodeJs` and `JsDom`, on Windows and Linux, it queued nothing at any exit, no byte reached a launcher's file after the VM's exit, and every byte the VM had handed to the operating system was read. Node behaved so whether the VM exited, died or was killed, and whether the reader kept up or paused. The launcher's header gives every VM's PID, which `JsDom` window code cannot learn. On Windows and Linux it also gives the VM's start time, which matched `ProcessHandle`'s for 112 of 112 VMs.

**Costs** The plugin ships a Windows launcher binary, which Windows on ARM64 runs under emulation, and it adds about 12 ms to each VM's start-up on Windows. The launcher has not run on macOS.

**Settled by** [Which channel carries a Scala.js run's event stream in the `JsDom` JS environment?](https://github.com/jamesgorman2/scalatest/issues/52).

**See**

- `../research/js-stdout-launcher.md` § 2.3, § 3, § 5, § 7.
- `../research/jsdom-channel.md` § 4.

---

## The plugin installs each launcher by replacing a task's value in its own evaluation of the module's test task: `jsEnvConfig`'s on Scala.js, `nativeLink`'s on Native.

**Alternatives**

- A plugin-built `TestAdapter` re-implements Mill's discovery and task loop, and puts adapter versions on the build's class path in place of the module's.
- Overriding `jsEnvConfig` or `testTask` in the module changes the module's definition, against `../SPECIFICATION.md` R-092.

**Reasoning** Both are named tasks upstream of the tasks the plugin evaluates, so the plugin can put its own value in their place while the module's definition stays unchanged (R-092). Mill's own test body then runs, producing its results and JUnit XML. Tests ran under the launcher in 112 of 112 Scala.js module runs, and on Native the exit status and JUnit XML test cases matched Mill's own task.

**Costs** The swap relies on Mill's test task using each value only as `../ARCHITECTURE-EXTERNAL-SYSTEMS.md` describes, so a Mill change there breaks it at run time, not compile time. Mill's own test body also writes the module's JUnit XML report into the task folder of that evaluation, which is the module directory, so the plugin must also replace `testReportXml`'s value with `None` there (`../SPECIFICATION.md` R-047).

**Settled by**

- [Can the test command run a module's tests without the module mixing in a plugin trait?](https://github.com/jamesgorman2/scalatest/issues/45).
- [Which channel carries a Scala.js run's event stream in the `JsDom` JS environment?](https://github.com/jamesgorman2/scalatest/issues/52).

**See**

- `../research/js-stdout-launcher.md` § 2.
- `../research/mill-test-without-module-trait.md` § 2.3, § 3.3, § 4, § 6.

---

## Every Native test binary starts through a launcher compiled with the module's toolchain, which writes the binary's stdout and stderr to files of its own.

**Alternatives**

- Leaving the binary on the stdio it inherits from Mill passes none of its output through Mill's JVM, so the output reaches the console or the Mill daemon's files, never the plugin.
- A script launcher fails wherever `CROSSCOMPILING_EMULATOR` names `qemu-user`, which cannot load a script.

**Reasoning** With a launcher in the binary's place, on Windows and Linux, nothing the binary wrote reached the console, whether written from Scala, through C `stdio`, by a child process sharing the binary's stdio, or before `abort()`. The plugin read that output from the files, each stream in order. A launcher compiled with the module's `nativeClang`, which starts `<emulator words> <binary> <port>` itself, did the same under `qemu-user`. Its header gives the PID and start time of a binary that dies before any run exists in it, which no test event log carries.

**Costs** `scalatest/test` compiles a launcher for every Native module it runs. The compiled launcher has run only on Linux, under `--no-daemon` and for the host's architecture, never on Windows or macOS, and none has yet run with a header or with its paths compiled in.

**Settled by**

- [Does a wrapper executable deliver a Native run's stdout and stderr to the plugin and keep them off the console?](https://github.com/jamesgorman2/scalatest/issues/41).
- [Can the test command run a module's tests without the module mixing in a plugin trait?](https://github.com/jamesgorman2/scalatest/issues/45).

**See**

- `../research/native-stdio-wrapper.md` § 2, § 3, § 4, § 5.
- `../research/js-native-channels.md` § 5.2.

---

## The test manifest is compiled from Mill's test queue and claim files on the JVM, and a manifest file is not written.

**Alternatives**

- Each run writing the classes it is given into its own test event log records nothing for a process that dies before its runner is constructed.
- A manifest file `scalatest/test` writes before any test process starts, with an entry per fork group, repeats what the queue already records and cannot say which worker of the group took a class.

**Reasoning** On the JVM `scalatest/test` lays out each fork group's queue before it starts any worker, and Mill records each worker's claims in files in the `processFolder` in which `scalatest/test` started the worker. Those files stay on disk even where the worker dies, so a class that no run reported is tied to each worker whose claim files name it, and a class that `scalatest/test` queued and that no claim file names counts as claimed by no worker. On Scala.js and Native, Mill's test task gives a module one run in one process, so the test classes `scalatest/test` knows are that process's.

**Costs** The manifest rests on Mill's `@internal` queue and claim layout, in which, on Windows, two workers can claim one class, and the claim files can lack a class that a worker took and did not log before it died (`../ARCHITECTURE-MODULES.md` § Mill plugin, Test manifest). On Scala.js and Native `scalatest/test` must learn the module's test classes itself, ahead of Mill's test task, which no prototype has tried.

**Settled by** per conversation

**See**

- `../research/mill-test-worker-args.md` § 1.2, § 2.2, § 2.3.
- `../research/mill-worker-channels.md` § 3.1, § 4.
- `../research/mill-parallel-worker-capture.md` § 5, § 6.
- `../research/emitter-plugin-spike.md` § 2.
- `../research/node-native-file-channel.md` § 5.2.

---

## Inside the nested evaluation, each selected JVM test module's tests run in an anonymous task `scalatest/test` builds for the module, downstream of only that module's inputs.

**Alternatives** Running each module's tests in the body of `scalatest/test` once the nested evaluation has evaluated every module's inputs holds every module's tests until the slowest module compiles, against `../SPECIFICATION.md` R-056b.

**Reasoning** On Mill 1.3.1, in four cold runs, each module's anonymous task started 0.01 s to 0.18 s after the module's own compile. The anonymous task of a module that compiled 15 s after another module's compile had failed still ran. No worker's output reached the console on any worker path: queue workers forked through `fork.async`, a queue worker on the anonymous task's own thread, and batch workers.

**Costs** An anonymous task does not have a `dest` and runs under Mill's filesystem checker, so the module run must turn the checker off to write the module directory. A module whose inputs fail never runs its anonymous task, so `scalatest/test` learns which module failed, and why, only from the nested evaluation's results, and learns neither where the nested evaluation throws.

**Settled by** [Many modules in one test command - The fail-fast-off nested evaluation on Mill 1.3.1](https://github.com/jamesgorman2/scalatest/issues/242).

**See** `../research/mill-nested-module-run.md` § 3, § 4, § 5.

---

## A `ConsolidatedTest` module runs `scalatest/test` through an exclusive evaluator command of its own.

**Alternatives**

- A command that is not exclusive gets an `Evaluator` that fails at the first use of it by `scalatest/test`.
- A command of the root module, named for the group of tests, is a command, not the module that `../SPECIFICATION.md` R-126 requires.
- An `ExternalModule` alias serves one fixed set of arguments that the plugin, not the build, defines.

**Reasoning** Where a `mill` command names only a module, Mill runs a task only through the module's default task, so the command that runs `scalatest/test` must be a command of the `ConsolidatedTest` module. `scalatest/test` needs Mill's `Evaluator`, which Mill gives only to an exclusive command.

**Costs** Mill documents evaluator commands as experimental and suspected to change, although the API they use is under its binary-compatibility policy. A Mill release that changes evaluator commands can make every `mill` command of a build that defines a `ConsolidatedTest` module fail, including Mill's own test tasks and IDE and BSP import.

**Settled by** [Can a build's module make mill <module> alone run the test command?](https://github.com/jamesgorman2/scalatest/issues/433).

**See**

- `../research/mill-module-default-command.md` § 2.1, § 2.3, § 3.2 and § 4.
- `../research/mill-command-lifetime.md` § 7.

---
