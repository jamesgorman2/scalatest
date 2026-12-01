# Fix the inverted test pyramid

Scale: feature.

## Summary

The behaviour that `main...HEAD` adds is proved mostly by tests that start Mill, fork JVMs, or launch `Runner` or `Framework` against real files. The Mill plugin's out-of-process tests record about 21,100 s, and its unit test module about 9 s. One rule is often asserted by several tests, so one defect fails many. Much of the plugin's and the launchers' logic has no seam that an in-process test can call.

## Plan

[Plan: fix the inverted test pyramid](https://github.com/jamesgorman2/scalatest/issues/299)

## Spec documents

- [../research/integration-test-redundancy.md](../research/integration-test-redundancy.md) - the first analysis: each out-of-process test and BDD scenario on the branch, classified by whether another test repeats it or an in-process test could replace it. It gives the contract seams (§ 5), the refactors R1-R10 (§ 6), the tests that stay out of process (§ 7), the repeated setup (§ 8) and the gaps (§ 10).
- [research/mill-plugin-test-levels.md](research/mill-plugin-test-levels.md) - the Mill plugin's tests by level, and the plugin units that no in-process test reaches.
- [research/consolidation-test-levels.md](research/consolidation-test-levels.md) - the consolidation library's tests by level, and the library units with no unit test of their own.
- [research/emitter-test-levels.md](research/emitter-test-levels.md) - the emitter's and the launchers' tests by level, and the units that only launches of `Runner` or `Framework` reach.
- [TEST-CHANGES.md](TEST-CHANGES.md) - the work list: each test or production unit to change, what is wrong with it, and its end state, in one part per area.
- [SPECIFICATION-DECISIONS.md](SPECIFICATION-DECISIONS.md) - the decisions behind the test-placement rules and behind entries of the work list.
- [../SPECIFICATION.md](../SPECIFICATION.md) - the epic's specification. Its R-060 names the Mill test tasks that each keep one out-of-process check.
- [../ARCHITECTURE.md](../ARCHITECTURE.md) - the epic's architecture. Its § APIs § The Mill plugin and the consolidation library states the consolidation library's API.

## Scope

This feature changes where and how the behaviour of `main...HEAD` is tested, and the production code that those tests reach, in three areas:

- the Mill plugin: `mill-plugin/plugin/`, with its unit test module `test/` and its integration test module `integration/`;
- the consolidation library: `dotty/consolidation/`;
- the emitter and the launchers `Runner` and `Framework`:
  - production code: `jvm/core`, the style traits' projects `jvm/*spec` and `jvm/funsuite`, `dotty/core`, `dotty/scalactic`, `jvm/scalactic`, `jvm/scalactic-macro`, `dotty/matchers-core`, `js/core` and `native/core`;
  - tests: `jvm/scalatest-test`, `jvm/scalactic-test`, `dotty/scalatest-test`, `dotty/common-test`, `scalatestTestDottyJS` and `scalatestTestDottyNative`.

Production code changes only for two purposes:

- to give an in-process test a seam;
- to change the consolidation library's public API, in `dotty/consolidation/src/main/scala/org/scalatest/consolidation/Consolidation.scala`, in these ways, each as [../ARCHITECTURE.md](../ARCHITECTURE.md) § APIs § The Mill plugin and the consolidation library states it:
  - the library reads the caller's clock for the root's times and each module's times, in place of times that the caller gives;
  - **Start** requires the build tool;
  - **Start a module** and **End a module** replace the one call that gave a module's times;
  - **End** returns the ended consolidation, the only value that offers **Write**;
  - **Write** takes the writers, which **Start** took before.

`Consolidation.scala` already makes all five changes that the list above names.

The fork and the Mill plugin give the same output at every outside surface after this feature as before it. The one outside surface that changes is `mill-plugin/consolidated.schema.json`, which now requires the root's `buildTool`, `startedAt`, `endedAt` and `duration`. The Mill plugin's JSON output already holds all four.

### Out of scope

- `dotty/compatibility-test`: its tests, the refactor R9, and the seams K:recorded-3.2.20-outcomes and K:runner-exit ([../research/integration-test-redundancy.md](../research/integration-test-redundancy.md) § 5.2, § 6).
- The parts of the consolidation library's API in [../ARCHITECTURE.md](../ARCHITECTURE.md) § APIs § The Mill plugin and the consolidation library that § Scope does not list.
- The epic's specification. Its R-060 is unchanged, so dropping the `testForked`, `testOnly` and `testCached` variants of the `MillOwnTestTasksSpec.scala` row of [../research/integration-test-redundancy.md](../research/integration-test-redundancy.md) § 1.6 is out of scope.

## Test placement rules

Terms:

- An **in-process test** runs in the test JVM, in memory. It may read a read-only checked-in resource, such as `consolidated.schema.json`. It never writes or reads any other file, starts a process, forks a JVM or opens a socket.
- An **out-of-process test** is any test that is not an in-process test. A test that writes to the file system is an out-of-process test.
- A **solitary unit test** replaces the unit's collaborators with test doubles. A **sociable unit test** runs the unit with its real collaborators. Both terms are from Fowler, [On the Diverse And Fantastical Shapes of Testing](https://martinfowler.com/articles/2021-test-shapes.html), which divides unit tests into these two kinds.
- A **BDD scenario** is a scenario of an `AnyFeatureSpec` with `GivenWhenThen`. Each existing BDD scenario is an acceptance criterion of an earlier feature.
- A BDD scenario **states** a rule only through its steps. A title that names a rule that no step states does not make the scenario state that rule.
- A **contract test** is an out-of-process test that shows that one seam behaves as the in-process tests assume.
- The **target set** is the out-of-process tests that may remain:
  - the kept test of each seam in [../research/integration-test-redundancy.md](../research/integration-test-redundancy.md) § 5.1, with the extension that § 5.1 gives it, less each check whose rule another test asserts;
  - the kept tests of § 5.2 of that document, with their extensions less each check whose rule another test asserts, except K:recorded-3.2.20-outcomes and K:runner-exit;
  - the rows of § 7 of that document, except the rows in `dotty/compatibility-test`;
  - one check through Mill of each Mill test task that [../SPECIFICATION.md](../SPECIFICATION.md) R-060 names;
  - each out-of-process test that an entry of [TEST-CHANGES.md](TEST-CHANGES.md), or a task that builds an entry, adds or keeps, where the entry or task names the external surface that the test needs and shows that no test double can stand in for that surface.

Rules:

1. A test is placed by whether it runs in process or out of process, and by what it makes clear. Whether it is a unit, module or integration test does not decide its place.
2. A test is in process unless it is a member of the target set.
3. An in-process test reaches production code that writes or reads a file through a test double.
4. A BDD scenario is automated at the narrowest in-memory location that reaches its rule: the class or seam that its automation drives.
5. An existing BDD scenario keeps its wording, whether or not its automation moves. Its wording changes only to correct an essential error (`edc-bestpractice/bdd/bdd.md` § Agreed Wording Stays Unchanged). A scenario that holds an essential error may keep its wording. Essential errors include:
   - a Feature name, scenario title or step that claims a check that the scenario does not make;
   - every break of a rule of `edc-bestpractice/bdd/gherkin.md`, such as:
     - a step that joins two facts, or two actions or events (§ Given, When and Then);
     - a When step that states context, so that no step states the event whose outcome the Then step checks (§ Given, When and Then);
     - one scenario that states two rules (§ One Rule per Scenario);
     - setup that takes a scenario past the limit of five steps, where a table in one step's text could hold that setup (§ Five Steps or Fewer).

   A member of the target set that an entry extends also gains a step for each check the extension adds, and changes each step the extension makes false.
6. Where two BDD scenarios state the same rule, one stays and the other is deleted. The scenario at the narrower location stays. Where both are at the same location, the scenario whose steps state every check of the other stays, and where neither does, either may stay.
7. Where a BDD scenario and a non-BDD test assert the same rule, the BDD scenario stays and the non-BDD test is deleted.
8. A BDD scenario that asserts internals no reader of its feature cares about becomes a non-BDD unit test. This rule applies before rules 6 and 7, which then treat the converted test as a non-BDD test. Where another non-BDD test asserts the converted test's rule, the converted test is deleted.
9. Non-BDD unit tests, solitary or sociable, cover gaps in the specifications, edge cases and complex logic.
10. A contract test runs only against the real implementation: real Mill, a real JVM, the real file system. It does not also run against the in-process test doubles.
11. Out-of-process tests that run Mill share a fixture build where they can. A scenario that changes a shared build restores it with `WorkspaceReset` (`mill-plugin/plugin/integration/src/org/scalatest/mill/WorkspaceReset.scala`). A command whose result several assertions read runs once, as a lazily shared result.
12. The feature has no numeric run-time target.
13. The automation of a BDD scenario asserts the rules that the scenario states. The automation removes every check of a rule that the scenario does not state, except in two cases:
    - A step of the scenario cannot be checked without the check. For example, a Then step that orders a test's two executions can tell them apart only by their outcomes, so its automation checks each execution's outcome. The scenario is then the one test of the check's rule, and rule 7 deletes any non-BDD test of that rule.
    - No other test asserts the check's rule.
14. A test asserts a test double's record of the calls made to it only where the record shows one of these, and nothing that the code under test returns or writes shows it:
    - an effect of the code under test on Mill, the file system or another external system that the double stands in for;
    - a cost of the code's own logic that only the number of calls shows.

## Success metrics

- R-001 Across the Mill plugin, the consolidation library, and the emitter and launchers, no rule is asserted by more than one of the tests that `main...HEAD` or this feature adds or changes.
- R-002 Every member of the target set exists, with the checks that the target set's definition in § Test placement rules gives it.
- R-003 In the Mill plugin, the consolidation library, and the emitter and launchers, every test that `main...HEAD` or this feature adds or changes, and that is not a member of the target set, runs in memory in the test JVM. It writes no file, reads no file other than a read-only checked-in resource, starts no process, forks no JVM and opens no socket.
- R-004 The full `test-all` run (`test-all.sh` or `test-all.ps1`, without `--compat`), timed on one machine at the commit before the feature's first change and at the feature's last change, takes less time at the last change.
- R-005 The two times of the full `test-all` run (`test-all.sh` or `test-all.ps1`, without `--compat`), at the commit before the feature's first change and at the feature's last change, are reported on [the feature issue](https://github.com/jamesgorman2/scalatest/issues/298), each with the commit it was measured at.
