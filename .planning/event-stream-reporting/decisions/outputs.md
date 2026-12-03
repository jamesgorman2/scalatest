# Decisions: outputs

Decisions behind `../SPECIFICATION.md`, oldest first, on:

- which outputs the consolidation produces;
- how it times nodes;
- how it shows a node that ran more than once;
- what its JSON output records.

The JSON output's layout has its own decisions, in `../JSON-LAYOUT-DECISIONS.md`.

## The human-readable output shows each execution of a suite, scope or test with what that execution alone produced.

**Alternatives**

- Showing only the last execution hides a failure where a later execution of the same test succeeded (`../SPECIFICATION.md` R-130e).
- One line with a rolled-up outcome gives a node an outcome no event carries. R-098a–R-098f leave rolling up outcomes to readers, and such a line is deferred (`../ROADMAP.md` § Deferred).

**Reasoning** ScalaTest 3.2.20 prints every execution of a test with its own outcome, failure and messages, so showing each execution keeps that output's content (R-130e).

**Costs** A test run many times prints as many lines.

**Settled by** [What does the human-readable output show for an event assigned to an ancestor of the node that emitted it?](https://github.com/jamesgorman2/scalatest/issues/71).

---

## A node's duration is measured from that node's own start and end, never derived from its children's (`../SPECIFICATION.md` R-103).

**Alternatives** Falling back to the sum of a node's children's durations overstates the time of a node whose children ran concurrently, such as a module with parallel runs, and gives the node a value nothing measured.

**Reasoning** A duration that nothing measured is a guess a reader cannot tell from a measurement.

**Costs** A node whose start or end was not measured, such as an ignored test, does not have a duration.

**Settled by** [Plan: consolidated JSON output](https://github.com/jamesgorman2/scalatest/issues/140).

---

## The test command times the root and each module.

**Alternatives** Leaving the root and modules untimed does not give a reader a time for the test command or for a module, though only the test command can observe either.

**Reasoning** No run's events record when the test command or a module's tests start and end. Only the test command observes those times, so only it can give the root and each module a measured time.

**Costs** The root and modules do not have times when the consolidation library's caller does not give them.

**Settled by** [Plan: consolidated JSON output](https://github.com/jamesgorman2/scalatest/issues/140).

---

## The JSON output records the release of this fork that wrote it, and does not have a format version of its own (`../SPECIFICATION.md` R-084).

**Alternatives** A format version of its own beside the release version records nothing the release version does not, since only a release changes the format.

**Reasoning** The release version tells a reader which release's documentation describes the layout, so a second version adds nothing a reader can act on.

**Costs** A reader that wants to know whether the layout changed between two releases must compare those releases' documentation.

**Settled by** [Plan: consolidated JSON output](https://github.com/jamesgorman2/scalatest/issues/140).

---

## The JSON output's format is not promised to stay compatible across releases of this fork (`../SPECIFICATION.md` § Scope).

**Alternatives** Semantic versioning of the format, under which a patch release never changes it and a minor release only adds to it, binds every later release to additive change for third-party readers the goal does not name.

**Reasoning** The JSON output's readers are agents that started the test command. Each agent reads the output against the documentation of the release that wrote it, so a change between releases costs it nothing.

**Costs** A tool that parses the JSON output across releases may break on any release.

**Settled by** [Plan: consolidated JSON output](https://github.com/jamesgorman2/scalatest/issues/140).

---

## The test command does not write a JUnit XML report: neither one consolidated report nor Mill's report for each module (`../SPECIFICATION.md` R-047).

**Alternatives**

- Consolidated JUnit XML gives CI tools that read only JUnit XML one report for the whole test command, but loses failures outside tests.
- Keeping Mill's report for each module in the module folder gives CI tools that read only JUnit XML one report per module, but it holds only test-case results, so it loses failures outside tests.
- CTRF (Common Test Report Format) is a more plausible standard for CI readers, but loses failures outside tests.

**Reasoning** No JUnit XML or CTRF report can hold a failure outside a test, so any of them would report a run as cleaner than the human-readable and JSON output show it (`../SPECIFICATION.md` R-106d, R-028).

**Costs** CI tools that read JUnit XML do not find a report from the test command, at Mill's usual path or in the module folder.

**Settled by**

- [Class globs and framework arguments - Whether the test command writes JUnit XML](https://github.com/jamesgorman2/scalatest/issues/217).
- [Is consolidated JUnit XML in scope?](https://github.com/jamesgorman2/scalatest/issues/34).

---
