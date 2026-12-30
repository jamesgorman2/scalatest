# Decisions of the "JVM runs that do not complete" technical design

The decisions behind [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md).

## A stopped run stopped during the last test class that it started on.

**Alternatives**

- The order of the events alone cannot tell a suite that stopped its run from one that had ended before: ScalaTest writes `RunStopped` as the run ends, after the suite that stopped it has also reported that it completed.
- The message that ScalaTest sends as a suite returns because of a stop is text for the user, can be translated, and is not sent by every suite that overrides `run`.
- A new event for the stop request adds to the log a fact that the log already implies, and changes ScalaTest's `Stopper`.

**Reasoning** A Mill worker runs its test classes one at a time, and a run starts on no class after a stop. The stop therefore came during the last class that the run started on. Every earlier suite had ended before the stop, so a test that it did not run is one that it skipped.

**Costs** If the last suite skips one of its own tests and the run also stops, the skipped test is shown as *not run* and not as a failure. The rule does not hold for a build tool that runs the test classes of one run in parallel.

**Settled by** [Plan: JVM runs that do not complete](https://github.com/jamesgorman2/scalatest/issues/491).

**See** `SPECIFICATION-SCENARIOS.md` S-008, S-009.

---

## Where several tests share one text in a worker's result, every one of them that the log does not show running is incomplete, however many entries have that text.

**Alternatives**

- Matching the entries to the executions that the log shows, and marking a test as run only for an entry that is left over, can show a test that ran as *not run*. This happens where another test with the same text, which the log shows running, did not complete. *Not run* is not a failure, so nothing then tells the user to look at that test.
- Choosing the first such test in declared order gives a definite answer that can be wrong, and hides that it is a guess.
- Treating none of them as run shows a test that ran as *not run*.
- Splitting Mill's text into a `suiteId` and a test name does not help, because both can contain a full stop.

**Reasoning** Mill's text gives a test's name and, for a nested suite, its `suiteId`, but not its place in the structure, so two tests can share one text. A test that may have run and has no known end is safer shown as aborted, inside a run that is aborted anyway, than as something that a failure kept from starting.

**Costs** A test that never ran is shown as incomplete where another test with the same text reported an outcome, even if it reported that outcome before the log ended.

**Settled by** [Plan: JVM runs that do not complete](https://github.com/jamesgorman2/scalatest/issues/491).

**See** `../ARCHITECTURE-EXTERNAL-SYSTEMS.md`, on the entries of the worker's result.

---
