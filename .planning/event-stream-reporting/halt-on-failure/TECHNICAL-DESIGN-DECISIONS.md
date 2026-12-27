# Decisions of the `--halt-on-failure` technical design

The decisions behind [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md).

## The consolidation library calls a function of the plugin at each failure recorded in it.

**Alternatives**

- Polling the consolidation's state on a timer learns of a failure late, and derives the whole state on every poll.
- Having the plugin watch each run's events for failures repeats the library's rule of what fails, and misses failures that no event reports.
- A library that calls the function only once must also handle a function given late, and must judge the whole consolidation at each write to know which failure is the first.
- A class in the plugin that owns whether `scalatest/test` has halted, and that other classes register with, adds a step between each failure and the class that acts on it.

**Reasoning** The library already owns the rule of what fails a node, and every failure of a run or a test worker is recorded in it as the failure happens. The class that starts the modules' tests ignores every call after the first, so the library does not have to count them.

**Costs** The library's public builder gains a callback, which runs plugin code on whichever thread recorded the failure.

**Settled by** per conversation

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
