# Decisions of the `--halt-on-failure` technical design

The decisions behind [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md).

## The plugin signals each failure itself, after its own write to the consolidation.

**Alternatives**

- A function that the library calls at each failure puts a halting policy, a separate write for fatal errors and the handling of the plugin's own exceptions into the library, all for its one caller.
- Wrapping the library's builders, so that every write signals, hides the signal inside a write and must forward every other operation.
- Polling the state on a timer learns of a failure late.
- Judging each run's events alone repeats the library's rule of what fails, and misses failures that no event reports.

**Reasoning** The plugin makes every write that can fail a node, so it already knows when to look for a failure: at an event that can fail a node, at a worker's end, at files that cannot be written and at the module's end. The library still decides whether an event, a worker's end or the module's end has failed the module, because the plugin reads that from the state. For files that cannot be written, the plugin signals without reading the state, because a failure that the plugin attaches to a module always fails the module.

**Costs** New plugin code that records a failure can omit the signal. The read as the module ends, or the failure of the module's Mill task, then halts `scalatest/test` late.

**Settled by** [`--halt-on-failure` - Halt from the plugin, not from the library's callback](https://github.com/jamesgorman2/scalatest/issues/484).

---

## A queue is emptied by deleting its class files, without excluding a worker that claims one at the same moment.

**Alternatives**

- Deleting or renaming the queue folder ends workers that have not listed it yet, or fails on Windows while a worker reads it.
- Opening each file so that no other process can move it excludes workers on Windows, but only through a JDK-specific open option.

**Reasoning** The workers' claim files and the classes that each run recorded as not run, read once the workers have ended, say which classes ran. A class that ran is therefore never shown as not run, whether a worker or the plugin reached its file first.

**Costs** A class can very occasionally still start just after a failure, in a worker that has had no failure of its own, or, on Windows, be shown as not run where its file was deleted as a worker took it and the worker died before it logged the class. The plugin also depends on the layout of Mill's claim files, which Mill does not document.

**Settled by** [Plan: `--halt-on-failure`](https://github.com/jamesgorman2/scalatest/issues/455).

---

## Mill's evaluation of the checks and the tests sits behind a port.

**Alternatives** Testing `--halt-on-failure` through Mill's evaluator, as `SelectedModulesSpec` does, cannot fix the order in which modules start, and forks a JVM for each worker.

**Reasoning** The rules of `--halt-on-failure` are about ordering, so their tests must control the order, including the moment at which a task fails while another is still running.

**Costs** The in-memory evaluation can differ from Mill's, so the tests that cross the seam to Mill must stay.

**Settled by** [Plan: `--halt-on-failure`](https://github.com/jamesgorman2/scalatest/issues/455).

---

## The plugin learns that a Mill task has failed, while other tasks still run, from the text of Mill's progress header.

**Alternatives**

- A subclass of Mill's `Execution` also names the failed task, but depends on constructor and method signatures that have changed between Mill releases, and needs `mill-core-exec` to compile against.
- Mill's log line for a failed task is written only with fail-fast off, and only for a named task.
- Evaluating each module separately runs a shared task once for each module that shares it, and fails under Mill's daemon.

**Reasoning** Mill gives an evaluation's results only once every task has ended, and until then workers would go on taking classes from the queues of the running modules. The header is the one place where Mill 1.3.1 counts failures as they happen, and the plugin already wraps the logger that receives it.

**Costs** The header's text is not documented. If a Mill release changes it, a failed compile no longer empties the queues of running modules, and only a test shows the change. The header also does not say which task failed.

**Settled by** [Plan: `--halt-on-failure`](https://github.com/jamesgorman2/scalatest/issues/455).

---

## A worker stops its own run at its first failure, through the run's shared `Stopper`.

**Alternatives**

- Stopping only the suite that failed, with a `Stopper` of its own, lets the worker take and run another test class before the plugin has read the failure.
- Ending Mill's loop from inside the worker is possible only with an exception, which leaves the worker's result unwritten, so the worker looks dead.
- A reporter around the suite's reporter, as `StopOnFailureReporter` is, gets the events of parallel tests only after ScalaTest has sorted them, so it can see a failure late.

**Reasoning** The emitter takes each event as it is sent, before any sorting. ScalaTest already reads the shared `Stopper` before each test class and before each test that it has yet to come to, so a stopped run lets Mill's loop end normally without running anything more.

**Costs** A run in which a suite has failed, and whose event log records the run's end, is reported as stopped even where nothing was left to run. The emitter, which otherwise only writes the event log, also affects which tests run: ScalaTest must read the `Stopper` again for tests that it distributes, chains or defers, and the path traits' engine must not read the `Stopper` while that engine reports tests that have already run.

**Settled by** per conversation

---

## The run records in its event log that it halted on a failure, at the point where it did.

**Alternatives**

- Taking every test that never ran in a stopped run as not run because of `--halt-on-failure` is wrong where a suite itself requested the stop.
- Recording it only as the run ends cannot tell a test left over from a suite that had already ended, which never ran for another reason, from one that the failure kept from starting.
- Having the library find the first failure among the run's events repeats the emitter's rule, and needs the library to know that the run was to halt on failure.

**Reasoning** Only the emitter knows why the run stopped. The place of the event among the others says which suites were still running.

**Costs** The event log's format gains a consolidator event that most runs never write.

**Settled by** [`--halt-on-failure`](https://github.com/jamesgorman2/scalatest/issues/454).

---

## A run that halted on a failure records in its event log each test class that it then did not run.

**Alternatives** Inferring those classes, from the classes that a worker took and the suites that its run reported, wrongly shows some as not run: a class that ran under a wrapper suite of the user's, whose reported class name is the wrapper's, and a class that ScalaTest leaves out of a run.

**Reasoning** ScalaTest already returns early for exactly those classes, and knows their names. The plugin then has one rule for every class, which needs neither how a worker ended nor which suites its run reported.

**Costs** The event log's format gains a second consolidator event that most runs never write.

**Settled by** [`--halt-on-failure`](https://github.com/jamesgorman2/scalatest/issues/454).

---

## The results of a nested path-trait suite that has not started by the time its top-level suite ends are recorded as the top-level suite ends.

**Alternatives**

- Starting such suites in spite of the stop misses each one that a user's `runNestedSuites` override runs, and can run the tests of new instances after the failure.
- Recording the results as the structure is read lets a failed one halt the run before the top-level suite has started.
- Recording the results as the run halts races with the tests that are still running on other threads.

**Reasoning** ScalaTest has run these tests before the top-level suite starts, so their results are part of what happened, whatever keeps the suite from starting. Until the top-level suite ends, a nested suite can still start and report the results itself.

**Costs** The results are lost where the worker dies, or the event log ends, before the top-level suite ends. They come from the instance whose structure was read, which for a suite that takes a config map is one built with an empty config map.

**Settled by** [`--halt-on-failure` - Record the tests that ran in a nested path-trait suite](https://github.com/jamesgorman2/scalatest/issues/486).

---
