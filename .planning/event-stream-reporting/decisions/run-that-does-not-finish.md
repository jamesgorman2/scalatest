# Decisions: a run that does not finish

Decisions behind `../SPECIFICATION.md`, oldest first, on what counts as a run, what the consolidated output holds when a run's process dies or `scalatest/test` is interrupted, and what aborts a run that reported that it completed.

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

## A suite's scopes and tests come from the run, one suite at a time as it constructs each, and the test manifest supplies only the test classes no run reported.

**Alternatives**

- Taking the test manifest as the only authority gives class names only, without scopes, tests or tags.
- Each run sending its whole intended tree before running anything is impossible under Mill's test queue, where no worker knows which suites it will claim.
- Showing nothing for a suite no run constructed leaves no record of the classes a process was to run when it dies before reporting them.

**Reasoning** Only a run knows a suite's scopes and tests, and only once it constructs the suite; `scalatest/test` knows every test class before any test starts. A test class no run reported is therefore shown by name, as not run (`../SPECIFICATION.md` R-095a). The user must rerun it anyway, so its structure would tell them little.

**Costs** A test class no run reported does not show nested suites, scopes or tests, so a reader cannot tell from the output how many tests were not run. `scalatest/test` must compile a test manifest to supply those classes (`architecture-running-tests.md` "The test manifest is compiled from Mill's test queue and claim files on the JVM…").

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

- Treating a run whose worker ends without writing the worker's result for Mill, after the run reported that it completed, as a run that loses one of its processes fails no node until [JVM runs that do not complete](https://github.com/jamesgorman2/scalatest/issues/490) is built. Until then, `scalatest/test` passes although the worker died.
- Failing `scalatest/test` directly for a worker that dies fails it where no node has failed, so the output shows nothing that failed.

**Reasoning** A worker that ends without writing its result for Mill has died. A run that reported that it completed before its worker died is therefore treated like a run that does not finish, and is aborted with reason *process failed*. The run's node then fails `scalatest/test`, as any failed node does.

**Costs** A run that reported that it completed, and whose every suite, scope and test has a closing event, is shown as aborted. The consolidation must learn from `scalatest/test` whether each worker wrote its result for Mill.

**Settled by** [Does a completed run whose test worker ends without writing its result fail?](https://github.com/jamesgorman2/scalatest/issues/404).

---
