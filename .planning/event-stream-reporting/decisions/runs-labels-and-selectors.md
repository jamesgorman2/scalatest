# Decisions: the root, runs and modules in the output

Decisions behind `../SPECIFICATION.md` on which node an error or a discovery runner's output is attached to, and when the human-readable output shows a run, oldest first.

## Human-readable output shows a run only where the run has output attached, the run aborted or stopped, or the run was assigned test classes and ran none of them (`../SPECIFICATION.md` R-144).

**Alternatives**

- Showing every run puts a `Run <n>:` line over each worker's suites, so a module run in parallel reads as a list of workers though which worker ran a suite rarely matters.
- Showing a run whose tests failed moves a suite out of the module's list whenever one of its tests fails, though the failure is the test's and the run did nothing unusual.
- Hiding a run that was assigned test classes and ran none leaves nothing in the output to tie the missing classes to a worker.

**Reasoning** Runs are recorded so that a reader can see when suites may have run in parallel, and human-readable output hides a run unless the run itself matters: its own output, how it ended, or work it accepted and did not do. A worker that was started but did no work is not interesting; a worker that accepted work and did none is.

**Costs** The human-readable output does not show which suites shared a worker unless the run is shown; a reader who needs that reads the JSON output.

**Settled by** [Plan: every worker of a JVM module](https://github.com/jamesgorman2/scalatest/issues/159).

---

## An error that no run, suite, scope or test records, and that `scalatest/test` can attribute to one selected test module, is attached to the most specific node it can be attributed to, that module or one of its runs, not to the root (`../SPECIFICATION.md` R-155).

**Alternatives**

- Keeping such errors on the root, each naming its module in its message, leaves a tool parsing messages to learn which module failed.
- Moving to the module only two failures, its tests not starting and its tests not giving any test result, leaves the module's other failures, such as a worker failing to start, on the root.
- Attaching to the module a failure that belongs to one of its runs, such as the run's test event log not being readable, leaves a tool parsing the message to learn which run failed.

**Reasoning** This fork exists so that tools read test output without parsing its text. The tree already has a node for each module and each run, so that node is where a reader looks for the failures of that module or run.

**Costs** A reader collecting every failure must walk the modules and their runs as well as the root.

**Settled by**

- [Many modules in one test command - How a module's error is shown](https://github.com/jamesgorman2/scalatest/issues/241).
- per conversation

---

## The output of a runner that is not a run, such as Mill's discovery runner, is attached to the module the runner ran for (`../SPECIFICATION.md` R-097b).

**Alternatives**

- Attaching that output to the root mixes several modules' discovery output, unlabelled, on one node, and makes the human-readable output show the root (`../SPECIFICATION.md` R-143).
- Leaving a module's output to a later feature keeps discovery output on the root, and no feature in `../ROADMAP.md` is planned to move it.

**Reasoning** A discovery runner runs for one module, so that module is the most specific node its output can be attributed to. A module's output then sits beside the module's failures, where a reader looks for why that module's tests behaved as they did.

**Costs** A module gains an `output` key in the JSON output and output lines in the human-readable output, which leaves out a module in which no tests matched together with its output (`../SPECIFICATION.md` R-106c). `scalatest/test` must capture what Mill's discovery runner writes for each module.

**Settled by** [Many modules in one test command - How a module's error is shown](https://github.com/jamesgorman2/scalatest/issues/241).

---
