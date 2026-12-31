# Decisions: a run that does not finish

Decisions behind `../SPECIFICATION.md`, oldest first, on what counts as a run, what the consolidated output holds when a run's process dies, its test event log is lost or `scalatest/test` is interrupted, how the output shows what never ran, and what aborts a run that reported that it completed.

## When a run's process dies, the consolidated output holds everything the run handed to the operating system before it died.

**Alternatives** Best effort on death, showing only what the reader received, would on Windows often show the dying test as not run instead of aborted.

**Reasoning** A single worker's death more often comes from a test (`System.exit`, running out of memory, a native crash) than from the harness, and that test is the fact the reader needs, so the output shows it (`../SPECIFICATION.md` R-073). Bytes still buffered inside the dying process are lost whatever the channel.

**Costs** This narrows every run's test event log, and the capture of every Scala.js VM's stdout and stderr, to routes that keep what their reader has not yet received (`architecture-test-event-log.md` "…a run's test event log is one file per run." and `architecture-running-tests.md` "Every Scala.js VM starts through a launcher…").

**Settled by** [What does the consolidated output show when a run does not finish?](https://github.com/jamesgorman2/scalatest/issues/26).

**See**

- `../research/emitter-plugin-spike.md` § 4.
- `../research/mill-worker-channels.md` § 3.

---

## Every runner constructed to execute tests is a run, whether or not it is given a task.

**Alternatives**

- Starting a run at its first task drops from the output a worker that dies before its first task.
- Counting every runner constructed while `scalatest/test` executes tests also counts another module's discovery runner, against `../SPECIFICATION.md` R-072a.

**Reasoning** A worker that dies before its first task is still a failure the reader must see (`../SPECIFICATION.md` R-102), and defining a run by its purpose leaves out every discovery runner, whenever it is constructed.

**Costs** The Mill plugin must keep Mill's JVM discovery runner from opening a test event log by running discovery itself without the runner argument (`architecture-running-tests.md` "The plugin runs a module's test discovery itself…").

**Settled by** [What does the consolidated output show when a run does not finish?](https://github.com/jamesgorman2/scalatest/issues/26).

**See**

- `../research/mill-test-worker-args.md` § 1.4.
- `../research/mill-worker-channels.md` § 3.2.
- `../research/emitter-plugin-spike.md` § 3.

---

## `scalatest/test` does not behave specially when interrupted (`../SPECIFICATION.md` R-069).

**Alternatives**

- A placeholder JSON file written when `scalatest/test` starts tells a reader nothing, since nothing but `scalatest/test` consolidates its runs.
- A JVM shutdown hook writing partial results would tell a user who pressed Ctrl-C only what they already know: they killed the tests.

**Reasoning** After Ctrl-C, Mill does not give the body of `scalatest/test` control again (`../research/mill-command-lifetime.md` § 5.1, § 5.2).

**Costs** A CI timeout that sends SIGTERM does not get partial results.

**Settled by** [What does the consolidated output show when a run does not finish?](https://github.com/jamesgorman2/scalatest/issues/26).

**See**

- `../research/mill-command-lifetime.md` § 6.
- `../research/emitter-plugin-spike.md` § 8.3.

---

## A suite's scopes and tests come from the run, one suite at a time as it constructs each, and the test manifest supplies only the test classes that no run ran.

**Alternatives**

- Taking the test manifest as the only authority gives class names only, without scopes, tests or tags.
- Each run sending its whole intended tree before running anything is impossible under Mill's test queue, where no worker knows which suites it will claim.
- Showing nothing for a suite no run constructed leaves no record of the classes a process was to run when it dies before reporting them.

**Reasoning** Only a run knows a suite's scopes and tests, and only once it constructs the suite; `scalatest/test` knows every test class before any test starts. A test class that is *not run* is therefore shown by name (`../SPECIFICATION.md` R-186), and the user must rerun it anyway, so its structure would tell them little. A test class that a completed run did not start on is not shown, because ScalaTest chose not to run it, as it does a `@DoNotDiscover` class, and no failure or stop kept it from running.

**Costs** A test class that is *not run* does not show nested suites, scopes or tests, so a reader cannot tell from the output how many tests were not run. `scalatest/test` must compile a test manifest to supply those classes (`architecture-running-tests.md` "The test manifest is compiled from Mill's test queue and claim files on the JVM…").

**Settled by**

- [What does the consolidated output show when a run does not finish?](https://github.com/jamesgorman2/scalatest/issues/26).
- per conversation

**See** `../research/mill-test-worker-args.md` § 1.2.

---

## A run that reported that it completed is not aborted with reason *process failed* for a suite that ran and was never opened (`../SPECIFICATION.md` R-102).

**Alternatives** Aborting the run with reason *process failed* for a suite that was never opened reports a lost process where none was lost, in every module where a test runs a suite with the run's `Args`, or where a suite, such as a `DocSpec`, runs its nested suites directly.

**Reasoning** ScalaTest sends no `SuiteStarting` or `SuiteCompleted` for a suite whose `run` is called directly, so that suite's missing closing event is ordinary ScalaTest behaviour, not a lost process. A run whose process dies while a suite that was never opened is running is still aborted with reason *process failed*, because the run does not finish or loses that process. In a run that reported that it completed, the test or suite that runs a suite that was never opened has a closing event of its own. The absence of that closing event still aborts the run.

**Costs** `../SPECIFICATION.md` R-102 exempts a suite that was never opened from aborting a run that reported that it completed, so the consolidation must tell whether each suite with no closing event was opened. A suite that was never opened and has no closing event is still reported as aborted (`../SPECIFICATION.md` R-095b), so it still fails its module and `scalatest/test`.

**Settled by** [Does a suite that a test ran abort its completed run with reason process failed?](https://github.com/jamesgorman2/scalatest/issues/403).

**See** `../../../jvm/core/src/main/scala/org/scalatest/DocSpecLike.scala`, `DocSpecLike.runNestedSuites`.

---

## A run that reported that it completed is aborted with reason *process failed* where its worker then ends without writing the worker's result for Mill (`../SPECIFICATION.md` R-102).

**Alternatives**

- If the run is not aborted, the worker's death does not fail any node where every suite, scope and test that ran in the run has a closing event, so `scalatest/test` can pass although the worker died.
- Failing `scalatest/test` directly for a worker that dies fails it where no node has failed, so the output shows nothing that failed.

**Reasoning** A worker that ends without writing its result for Mill has died. A run that reported that it completed before its worker died is therefore treated like a run that does not finish, and is aborted with reason *process failed*. The run's node then fails `scalatest/test`, as any failed node does.

**Costs** A run that reported that it completed, and whose every suite, scope and test has a closing event, is shown as aborted. The consolidation must learn from `scalatest/test` whether each worker wrote its result for Mill.

**Settled by** [Does a completed run whose test worker ends without writing its result fail?](https://github.com/jamesgorman2/scalatest/issues/404).

---

## What a failed module, a dead worker, an aborted suite or a stopped run kept from running is *not run*, and is not a failure (`../SPECIFICATION.md` R-186).

**Alternatives**

- Reporting it as aborted with reason *not run*, which is how a registered test that its own suite skipped is reported, repeats one failure for every test class, suite, scope and test that the failure kept from running.
- Reporting everything that never ran as *not run* lets `scalatest/test` pass where a suite ended without running one of its registered tests.

**Reasoning** A module, run or suite above each such node already fails because of what stopped it, so `scalatest/test` fails without the node failing too (`../SPECIFICATION.md` R-046c, R-137). Nothing above a registered test has failed for it where its suite ended without running it, so that test stays aborted with reason *not run* (R-095a).

**Costs** A reader that looks only at which nodes failed does not see that coverage is incomplete.

**Settled by** [Plan: JVM runs that do not complete](https://github.com/jamesgorman2/scalatest/issues/491).

---

## A test class that no run reported as a suite is under the run that ran it or, where it is *not run*, directly under its module (`../SPECIFICATION.md` R-188, R-195).

**Alternatives**

- Placing every test class that was assigned to a dead worker under that worker's run does not tell the class that the process died on from those still waiting, and does not give a place to a class that no worker took.
- Placing every such class directly under its module separates the class that a process died on from the run that died.

**Reasoning** A process can die while it builds a suite, before ScalaTest reports the suite. Each run therefore reports each test class before it builds the class's suite (`../SPECIFICATION.md` R-194), so the output shows the class that the process died on as aborted, inside the aborted run, and the classes that it never reached as *not run*.

**Costs** The output does not show which worker a test class that is *not run* was assigned to. Every run reports each test class that it starts on, though the report matters only where the run does not then report the suite.

**Settled by** [Plan: JVM runs that do not complete](https://github.com/jamesgorman2/scalatest/issues/491).

---

## Where a run's test event log is lost, the worker's result for Mill decides what ran, but not how it ended (`../SPECIFICATION.md` R-095b).

**Alternatives**

- Deciding what ran from the test event log alone reports as *not run* each test class and test that the worker ran after the last event read from the log.
- Rebuilding the tests' outcomes from the worker's result gives outcomes without the scopes, messages and captured output that only the test event log holds, in a run that is aborted anyway.

**Reasoning** The worker's result is the only record that the library can read of what ran after the last event read from the log. Anything that the result names, other than an ignored test, and whose end no event read from the log reports, is aborted with reason *incomplete*. Anything that neither the events read from the log nor the result shows to have run is *not run* with reason *could not start*.

**Costs** A test that succeeded after the last event read from the log is shown as aborted. A test class that ran after that event, and in which no test reported an outcome and no suite aborted, is shown as *not run*, because the worker's result does not name it.

**Settled by** [Plan: JVM runs that do not complete](https://github.com/jamesgorman2/scalatest/issues/491).

---

## A test class that could not start fails its module where nothing else has failed (`../SPECIFICATION.md` R-197).

**Alternatives**

- Showing the class as *not run*, without a failure, lets `scalatest/test` succeed although a test class that it was to run never ran.
- Making *could not start* a failing outcome counts one failure many times: every class and test that a dead worker left would fail beside the worker.

**Reasoning** Mill 1.3.1 ignores an error in moving a file of its test queue, and its worker lists the queue only once. A class whose file could not be moved can therefore be left in the queue, although every worker ends normally. No other failure explains the class. With this failure, `scalatest/test` fails wherever a test class is *not run*.

**Costs** The failure does not say why the class was left, because Mill does not report it.

**Settled by** the review of [JVM runs that do not complete](https://github.com/jamesgorman2/scalatest/pull/504).

---
