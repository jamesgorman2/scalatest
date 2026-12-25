# Decisions of the `--halt-on-failure` technical design

The decisions behind [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md).

## The consolidation library tells the plugin of the first failure recorded in it.

**Alternatives**

- Polling the consolidation's state on a timer delays the halt, and derives the whole state on every poll.
- Having the plugin watch each run's events for failures repeats the library's rule of what fails, and misses failures that no event reports.

**Reasoning** The library already owns the rule of what fails a node, and every failure of a run or a test worker is recorded in it as the failure happens. Only the failure of a Mill task, and a check that finds a module that `scalatest/test` cannot run, begin the halt in another way.

**Costs** The library's public builder gains a callback, which runs plugin code on whichever thread recorded the failure.

**Settled by** [Plan: `--halt-on-failure`](https://github.com/jamesgorman2/scalatest/issues/455).

---

## A queue is emptied by deleting its class files, without excluding a worker that claims one at the same moment.

**Alternatives**

- Deleting or renaming the queue folder ends workers that have not listed it yet, or fails on Windows while a worker reads it.
- Opening each file so that no other process can move it excludes workers on Windows, but only through a JDK-specific open option.

**Reasoning** The claim files, read once the workers have ended, already say which classes ran, so it does not matter whether a worker or the plugin reached a file first.

**Costs** A class can very occasionally start just after the halt. The plugin also depends on the layout of Mill's claim files, which Mill does not document.

**Settled by** [Plan: `--halt-on-failure`](https://github.com/jamesgorman2/scalatest/issues/455).

---

## Mill's evaluation of the checks and the tests sits behind a port.

**Alternatives** Testing the halt through Mill's evaluator, as `SelectedModulesSpec` does, cannot fix the order in which modules start, and forks a JVM for each worker.

**Reasoning** The halt's rules are about ordering, so their tests must control the order, including the moment at which a task fails while another is still running.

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
