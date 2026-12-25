# Decisions of the `--halt-on-failure` technical design

The decisions behind [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md).

## The consolidation library tells the plugin of the first failure.

**Alternatives**

- Polling the consolidation's state on a timer delays the halt, and derives the whole state on every poll.
- Having the plugin watch each run's events for failures repeats the library's rule of what fails, and misses failures that no event reports.

**Reasoning** The library already owns the rule of what fails a node, and every failure passes through its recorder.

**Costs** The library's public builder gains a callback, which runs plugin code on whichever thread recorded the failure.

**Settled by** [Plan: `--halt-on-failure`](https://github.com/jamesgorman2/scalatest/issues/455).

---

## A queue is emptied by deleting its class files, without excluding a worker that claims one at the same moment.

**Alternatives**

- Deleting or renaming the queue folder ends workers that have not listed it yet, or fails on Windows while a worker reads it.
- Opening each file so that no other process can move it excludes workers on Windows, but only through a JDK-specific open option.

**Reasoning** The claim files, read once the workers have ended, already say which classes ran, so nothing depends on who won a race for a file.

**Costs** A class can very occasionally start just after the halt. The plugin also depends on the layout of Mill's claim files, which Mill does not document.

**Settled by** [Plan: `--halt-on-failure`](https://github.com/jamesgorman2/scalatest/issues/455).

---

## Mill's evaluation of the checks and the tests sits behind a port.

**Alternatives** Testing the halt through Mill's evaluator, as `SelectedModulesSpec` does, cannot fix the order in which modules start, and forks a JVM for each worker.

**Reasoning** The halt's rules are about ordering, so their tests must control the order.

**Costs** The in-memory evaluation can differ from Mill's, so the tests that cross the seam to Mill must stay.

**Settled by** [Plan: `--halt-on-failure`](https://github.com/jamesgorman2/scalatest/issues/455).

---
