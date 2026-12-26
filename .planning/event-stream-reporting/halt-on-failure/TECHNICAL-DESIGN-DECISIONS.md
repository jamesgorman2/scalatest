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

**Reasoning** The claim files, read once the workers have ended, already say which classes ran, so it does not matter whether a worker or the plugin reached a file first.

**Costs** A class can still start after a failure, most often in the worker whose test class failed, because that worker asks for its next class before the plugin has read the failure. The plugin also depends on the layout of Mill's claim files, which Mill does not document.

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

## A suite that has failed is stopped inside its worker, by the emitter and a `Stopper` of the suite's own.

**Alternatives**

- A reporter around the suite's reporter, as `StopOnFailureReporter` is, gets the events of parallel tests only after ScalaTest has sorted them, so it can see a failure late.
- Asking the run's shared `Stopper` to stop also stops the worker's other suites, and ends the run as stopped.
- A message from the plugin to the worker arrives after further tests have started, and needs a channel that does not exist.

**Reasoning** The emitter takes each event as it is sent, before any sorting, and already knows the top-level suite of each event.

**Costs** The emitter, which otherwise only writes the event log, also affects which tests run. `SuiteRunner` and `AsyncEngine`, which are ScalaTest's own, must change so that a suite stopped between its tests ends.

**Settled by** per conversation

---
