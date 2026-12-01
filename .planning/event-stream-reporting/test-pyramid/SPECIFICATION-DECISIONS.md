The decisions behind [SPECIFICATION.md](SPECIFICATION.md).

## Tests are placed by whether they run in process or out of process, not by unit, module and integration level.

**Alternatives**

- The unit, module, integration and contract levels that the four analyses use say which units a test calls, not whether it leaves the test JVM's memory: 67 testcases in the Mill plugin's unit test module write temp files (`research/mill-plugin-test-levels.md` § Short answer).
- Fowler's solitary and sociable unit tests alone say nothing about the process boundary, which is where these tests become slow and fail for reasons outside the code.

**Reasoning** Fowler's article states the aim as tests with clear boundaries that run quickly and reliably and fail only for useful reasons (https://martinfowler.com/articles/2021-test-shapes.html, quoting Justin Searls). Leaving the test JVM's memory is what costs speed and reliability here, and the article does not draw that line. Solitary and sociable stay as the second axis, for what a test makes clear.

**Costs** The analyses' level counts do not map onto the new axis, so each analysis row is reclassified in its work-list entry. A test's place no longer says how many units it covers.

**Settled by** [Fix the inverted test pyramid](https://github.com/jamesgorman2/scalatest/issues/298).

**See** `research/consolidation-test-levels.md` § Short answer, finding 1.

---

## A test that writes or reads a file is out of process, except one that reads a read-only checked-in resource.

**Alternatives**

- Counting temp-file tests as in process, as the analyses' unit and module levels do, keeps tests whose result depends on the operating system's file state, and keeps the real file in tests whose rule does not need it (`research/mill-plugin-test-levels.md` § 2.2).
- Forbidding every file read, including checked-in resources, would mean copying `consolidated.schema.json` into test code, where the copy can drift from the published schema.

**Reasoning** A file is state that the test JVM shares with the operating system and with other runs, so a test that writes one can fail for reasons the code under test does not decide. A read-only checked-in resource has no such state. The real file's behaviour is still shown, once, by the contract tests and the operating-system and JVM file-semantics tests of the target set.

**Costs** Production code that builds its own files needs a new seam before an in-process test can reach it, such as `ConsolidatedOutputFiles` and the launchers' event-log start (`../research/integration-test-redundancy.md` § 6, R7). Every in-process test of file-writing code trusts its test double, which only the contract tests check.

**Settled by** [Fix the inverted test pyramid](https://github.com/jamesgorman2/scalatest/issues/298).

**See** `../research/integration-test-redundancy.md` § 5.2, § 7.

---

## A contract test runs only against the real implementation, not also against the in-process test doubles.

**Alternatives** Running each contract test against both the real implementation and the test double that stands in for it checks the double as well, but needs one test harness that drives real Mill or a real JVM and the in-memory double alike.

**Reasoning** The doubles here are small stubs written for one test or one group of tests, not shared fakes with behaviour of their own, so a second run against them would mostly restate what the stub was written to return. The contract test's job is to show that the real seam behaves as the in-process tests assume.

**Costs** Nothing checks a test double against the real implementation directly. A double whose behaviour drifts from Mill's or the JVM's keeps its in-process tests passing until a contract test covers the difference.

**Settled by** [Fix the inverted test pyramid](https://github.com/jamesgorman2/scalatest/issues/298).

**See** `../research/integration-test-redundancy.md` § 5.

---

## An existing BDD scenario keeps its wording, apart from an essential error, wherever its automation moves.

**Alternatives**

- Converting the BDD scenarios to non-BDD tests such as `AnyWordSpec` would remove the earlier features' acceptance criteria, and would move no test to a narrower location, because style is not level (`research/consolidation-test-levels.md` § Short answer, finding 1).
- Rewording each scenario to fit its new location would change acceptance criteria that hold no error, only because their automation moved.
- Deleting a BDD scenario that a non-BDD test duplicates would leave that rule with no check in its feature's own words.

**Reasoning** Each existing BDD scenario is an acceptance criterion of an earlier feature, and a scenario's wording is the same at every level, with only its automation differing (`edc-bestpractice/bdd/automation.md` § Lowest Possible Level). Only a duplicate of another scenario, or a scenario that asserts internals, leaves the BDD set. Agreed wording changes only for a changed requirement or an essential error (`edc-bestpractice/bdd/bdd.md` § Agreed Wording Stays Unchanged). A title or step that claims a check the scenario does not make is such an error, such as a step that claims a comparison with ScalaTest 3.2.20 where the automation compares against a hand-written list.

**Costs** Where a BDD scenario and a non-BDD test assert the same rule, the non-BDD test is the one deleted. A scenario whose automation moves in memory must build its `Given` state in code, which needs test-data builders that some areas lack, such as an `AssembledNode` tree builder in the consolidation library.

**Settled by** [Fix the inverted test pyramid](https://github.com/jamesgorman2/scalatest/issues/298).

**See** `research/consolidation-test-levels.md` § 3.

---

## A break of a rule of `edc-bestpractice/bdd/gherkin.md` is an essential error that allows rewording an agreed scenario.

**Alternatives**

- Counting only a title or step that claims a check the scenario does not make as an essential error would keep scenarios that break `edc-bestpractice/bdd/gherkin.md`, such as a scenario that states two rules and so fails when either rule changes (§ One Rule per Scenario).
- A closed list of the breaks that allow a reword would keep a scenario that breaks a rule the list leaves out, such as a step that relies on context that no step of its scenario states (`edc-bestpractice/bdd/gherkin.md` § Independent Scenarios).

**Reasoning** `edc-bestpractice/bdd/bdd.md` § Agreed Wording Stays Unchanged allows agreed wording to change for an essential error, and does not say what an essential error is. A scenario that breaks a rule of `edc-bestpractice/bdd/gherkin.md` does not state its acceptance criterion in the form that document sets, so the break is an essential error. The breaks that [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 5, lists are examples, and a break of any other rule of `edc-bestpractice/bdd/gherkin.md` is also an essential error.

**Costs** Each reword changes an acceptance criterion that an earlier feature agreed. Rule 5 allows a reword of a break and does not require one, so a break that no entry of the work list rewords stays in its scenario.

**Settled by** [Fix the inverted test pyramid](https://github.com/jamesgorman2/scalatest/issues/298).

---

## The feature has no numeric run-time target.

**Alternatives**

- A target taken from the first analysis's estimated savings would rest on wall times recorded under contention, and on savings that are an upper bound (`../research/integration-test-redundancy.md` § 9).
- A target per area would push tasks to drop or merge tests for time rather than for one rule per test, and the emitter area could not meet one: moving every one of its out-of-process tests in memory saves under 30 s (`research/emitter-test-levels.md` § Short answer, finding 4).

**Reasoning** The feature's aim is that each rule has one test at its narrowest location. The time follows from that, and a before-and-after measurement on the same machine shows the result without guessing a number in advance.

**Costs** A feature that leaves `test-all` only slightly faster still meets its metrics. No task can fail for being too slow.

**Settled by** [Fix the inverted test pyramid](https://github.com/jamesgorman2/scalatest/issues/298).

---

## A scenario of a build tool's run whose rule belongs to the emitter is automated at the emitter seam through the Framework mock, except where only `Framework#ScalaTestRunner` shows what the scenario states.

**Alternatives** Driving every scenario whose rule belongs to the emitter through the real `Framework#ScalaTestRunner` is wider than the rule needs, and would rework every scenario that `TEST-CHANGES-EMITTER-SCENARIOS.md` EM-018, EM-019 and EM-021 to EM-025 run through the Framework mock.

**Reasoning** The rule of each scenario that this entry covers is how the emitter writes or assigns the events it is handed, so rule 4 of [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules places the scenario at the emitter seam. The Framework mock (`TEST-CHANGES-EMITTER-SEAMS.md` EM-003) hands the emitter the run events that `Framework` sends, in the same order around the suite's events, so each scenario's stated event log holds when the scenario runs through the Framework mock. Only `Framework#ScalaTestRunner` shows what a scenario states where `Framework` reports it differently from the Framework mock, as for a top-level suite whose run throws (`TEST-CHANGES-EMITTER-SCENARIOS.md` EM-021, EM-023). It is also the only one that shows it where the order the scenario states comes from wiring that the Framework mock copies from `Framework`, as for nested suites (EM-021).

**Costs** The Framework mock copies part of `Framework#ScalaTestRunner`'s wiring by hand, so it can drift from `Framework` while every scenario on it still passes. The tests that `TEST-CHANGES-EMITTER-SEAMS.md` EM-003 names check each part of that wiring through a real `Framework#ScalaTestRunner`, so they must keep running one.

**Settled by** [Fix the inverted test pyramid](https://github.com/jamesgorman2/scalatest/issues/298).

**See** `TEST-CHANGES-EMITTER-SEAMS.md` EM-003.

---

## The slowpoke-alert scenario waits on the real clock in every default run of the emitter's tests.

**Alternatives**

- Tagging the scenario `Slow` would drop it from every default run, because `project/BuildCommons.scala` `scalatestTestOptions` excludes `org.scalatest.tags.Slow`, and `-n` cannot override that exclusion.
- A timer seam in `DispatchReporter`, with `samples.SlowSuite` waiting on the seam's clock in place of `Thread.sleep(3000)`, would make the scenario fast, but would change production code for one test.

**Reasoning** `ScalaTestRunner` already reaches the slowpoke alert in process (`TEST-CHANGES-EMITTER-LAUNCHES.md` EM-031), so the scenario needs no new seam to move. [SPECIFICATION.md](SPECIFICATION.md) § Scope allows no production change whose only purpose is a test's speed. The alert's 1 s delay is 2 s shorter than the sample test's 3 s sleep. That 2 s margin leaves the timer room to fire late on a loaded machine, so a seam would add little determinism.

**Costs** Every default run of the emitter's tests waits about 3 s on this scenario. The scenario fails if a loaded machine delays the slowpoke timer by more than about 2 s.

**Settled by** [Fix the inverted test pyramid](https://github.com/jamesgorman2/scalatest/issues/298).

---
