# Failures that belong to no module

Scale: feature.

## Summary

Today, a root failure, such as the exception that Mill's evaluation of the selected modules' tests throws, escapes the test command. A test command that a root failure escapes writes no consolidated output, and Mill reports only that failure.

## Plan

[Plan: failures that belong to no module](https://github.com/jamesgorman2/scalatest/issues/288)

## Spec documents

- [../SPECIFICATION.md](../SPECIFICATION.md) — the epic's specification. The epic coverage table in § Acceptance criteria cites its requirements.
- [../ROADMAP.md](../ROADMAP.md) — the epic's roadmap. § Out of scope cites its feature 20.
- [SPECIFICATION-DECISIONS.md](SPECIFICATION-DECISIONS.md) — the decisions behind this specification.
- [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md) — how this feature is built and how its acceptance criteria are tested.

Terms are defined in `.docs/ubiquitous-language.md`.

## Scope

- Attaching each root failure, such as an exception thrown by Mill's evaluation of the selected modules' tests, to the root. The root's failure shows the thrown exception in the same form as a module's failure shows the error of a task that threw.
- Not starting any selected test module's tests once a root failure occurs.
- Reading and attaching each selected test module's own failure on its own. A module's own failure is the failure of a task of that module, such as resolving its dependencies, compiling it or running its tests. The test command can always read the failure of resolving a module's dependencies. The test command can read the failure of any other task that a module's tests depend on, such as its compile, only where Mill's evaluation of the selected modules' tests does not throw. A root failure, including one thrown as the test command reads or attaches one module's failure, does not stop the test command reading and attaching every other module's failure.
- After a root failure, waiting until the tests of each selected test module whose tests started have ended, then writing the consolidated output to each output that the output arguments name. The consolidated output holds:
  - the root with its failure;
  - each selected test module whose tests never started and for which the test command reads no failure of its own, because it cannot read one or the module has none, holding a failure saying that its tests did not run;
  - each selected test module whose tests never started and whose own failure the test command can read, such as the failure of resolving its dependencies, holding that failure and no failure saying that its tests did not run;
  - each selected test module whose tests started, holding the result of each of its tests and each failure attached to it, as when no root failure occurs. These failures include the error of the task that runs the module's tests, where that task throws after the root failure occurs.
- After a root failure, the root's end time is when the tests of every selected test module whose tests started have ended.
- After a root failure, the test command handles an `-fH` or `-fJ` file that cannot be written in the way that `mill-plugin/README.md` § Running the test command states.
- Failing the test command on a root failure. Unless an `-fH` or `-fJ` file cannot be written, Mill's report that the test command failed names the root as failed where a failure is attached to the root.
- Each run's outcome in the human-readable and JSON outputs is unchanged by this feature.
- `mill-plugin/JSON.md` § Root and `mill-plugin/README.md` § Running the test command state that the test command attaches each root failure to the root.
- A module's `contents` holds only run nodes: `mill-plugin/consolidated.schema.json` `$defs/module` no longer accepts test nodes there, and `mill-plugin/JSON.md` § Module no longer says it does.
- `mill-plugin/README.md` § Running the test command adds the failure saying that a module's tests did not run to the section's list of failures attached to a module.
- `mill-plugin/README.md` § Running the test command states that Mill's report of a failing test command names the root where a failure is attached to the root.
- `mill-plugin/README.md` § Running the test command states that no selected module's tests start once a root failure occurs, and lists a root failure among the causes of a failing test command.

### Out of scope

- A failure before the consolidation starts, such as the exception that Mill's evaluation of the selected modules' check tasks throws.
- A failure as the consolidation ends or after it has ended, such as an exception that a writer of the consolidated output throws.
- A root failure after which the tests of a started module end without returning control to the test command, such as when Mill stops a started module's tests as Mill's evaluation throws.
- Output captured against the root or a module outside a run: [../ROADMAP.md](../ROADMAP.md) § 20. Output that belongs to no run.
- Special handling of an interrupt, such as one from Ctrl-C.

## Limits

### A root failure is attached to the root

- R-002 The test command attaches to the root each root failure that is a non-fatal exception, as `scala.util.control.NonFatal` defines non-fatal, and that is thrown from just after the consolidation starts until the consolidation ends, just before the test command writes the consolidated output.

## Acceptance criteria

```gherkin
Feature: Failures attached to the root
  The root is the node of the consolidated output that stands for the test command as a whole and holds its modules.
  A root failure is a non-fatal exception, thrown from just after the consolidation starts until the consolidation ends just before the test command writes the consolidated output, that cannot be attributed to one selected test module, such as the exception that Mill's evaluation of the selected modules' tests throws.
  Every root failure in these scenarios lets the tests of each module whose tests started run to their end.

  Background:
    Given the build has the JVM test module `core.test`

  Rule: A root failure is attached to the root
    The root holds the exception that Mill's evaluation of the selected modules' tests throws.

    Scenario: AC-001 The root shows the exception that Mill's evaluation threw
      Given Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost`
      When Priya runs the tests of `core.test`
      Then the root of the JSON output should hold a failure that shows `evaluator lost`

  Rule: The root has an outcome only when a failure is attached to it

    Scenario: AC-002 A root failure aborts the root
      Given Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost`
      When Priya runs the tests of `core.test`
      Then the root should have the outcome aborted

    Scenario: AC-003 A failure of one module's compile leaves the root without an outcome
      Given `core.test` fails to compile
      When Priya runs the tests of `core.test`
      Then the root should have no outcome

  Rule: The human-readable output shows the root as aborted when a failure is attached to the root

    Scenario: AC-004 The human-readable output shows the root aborted by a root failure
      Given Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost`
      When Priya runs the tests of `core.test`
      Then the human-readable output should show the root as aborted

  Rule: A module whose tests started records every test's result after a root failure
    The module records every test's result whether its tests ended before the failure or were still running when the failure occurred.

    Scenario: AC-005 A test that is still running at the failure has its result recorded
      Given `core.test` holds the suite `StackSuite`, whose test `pushes` succeeds
      And `StackSuite` is still running when Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost`
      When Priya runs the tests of `core.test`
      Then the human-readable output should show `pushes` as succeeded

  Rule: A module whose tests started holds every failure attached to it, including one attached after a root failure

    Scenario: AC-017 A module whose tests started holds a failure of its discovery that came after a root failure
      Given the tests of `core.test` have started
      And Mill's evaluation of the selected modules' tests has then thrown an exception with the message `evaluator lost`
      And Mill's test discovery for `core.test` has then thrown an exception with the message `discovery broke`
      When Priya runs the tests of `core.test`
      Then the module `core.test` of the JSON output should hold a failure that shows `discovery broke`

  Rule: The root ends once the tests of every module whose tests started have ended

    Scenario: AC-016 The root's end time follows the end of a test that was still running at the failure
      Given `core.test` holds the suite `StackSuite`, whose test `pushes` succeeds
      And `StackSuite` is still running when Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost`
      When Priya runs the tests of `core.test`
      Then the root of the JSON output should have an end time no earlier than the end time of `pushes`

  Rule: No module's tests start after a root failure

    Scenario: AC-014 A module whose tests had not started at the failure runs none of them
      Given the build has the JVM test module `api.test`
      And `api.test` holds the suite `QueueSuite`, whose test `enqueues` succeeds
      And Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost` before the tests of `api.test` start
      When Priya runs the tests of `core.test` and `api.test`
      Then the module `api.test` of the JSON output should hold no run

  Rule: After a root failure, each module holds its own failure where the test command can read it
    The test command reads and attaches each module's failure on its own, so a root failure as it reads or attaches one module's failure does not stop it attaching the others.
    The failure of resolving a module's dependencies can always be read.
    The failure of a module's compile, or of any other task that its tests depend on, can be read only where Mill's evaluation of the selected modules' tests does not throw.

    Scenario: AC-012 A module whose dependencies failed to resolve holds the failure of resolving them after a root failure
      Given the build has the JVM test module `api.test`
      And `api.test` fails to resolve its dependencies
      And Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost`
      When Priya runs the tests of `core.test` and `api.test`
      Then the module `api.test` of the JSON output should hold a failure that shows the error of resolving its dependencies

  Rule: After a root failure, a selected test module holds a failure saying that its tests did not run only when its tests never started and its own failure cannot be read

    Scenario: AC-007 A module whose tests never started holds a failure saying its tests did not run
      Given the build has the JVM test module `api.test`
      And Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost` before the tests of `api.test` start
      When Priya runs the tests of `core.test` and `api.test`
      Then the module `api.test` of the JSON output should hold a failure saying that its tests did not run

    Scenario: AC-011 A module whose tests started holds no failure saying its tests did not run
      Given the tests of `core.test` have ended before Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost`
      When Priya runs the tests of `core.test`
      Then the module `core.test` of the JSON output should hold no failure saying that its tests did not run

  Rule: After a root failure, a module whose tests never started has the outcome aborted

    Scenario: AC-015 A module whose tests never started has the outcome aborted
      Given the build has the JVM test module `api.test`
      And Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost` before the tests of `api.test` start
      When Priya runs the tests of `core.test` and `api.test`
      Then the module `api.test` should have the outcome aborted

  Rule: Mill's report that the test command failed names the root only when a failure is attached to it

    Scenario: AC-008 Mill's report of the failed test command names the failed root
      Given Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost`
      When Priya runs the tests of `core.test`
      Then Mill's report that the test command failed should name the root as failed

    Scenario: AC-009 Mill's report of a failed module leaves out the root
      Given `core.test` fails to compile
      When Priya runs the tests of `core.test`
      Then Mill's report that the test command failed should not name the root
```

Each requirement of this specification, with the criteria that cover it:

| Requirement | Criteria |
|-------------|----------|
| R-002       | AC-001   |

Each epic requirement this feature addresses, with the criteria and requirements that address it:

| Epic requirement             | Criteria and requirements             |
|------------------------------|---------------------------------------|
| `../SPECIFICATION.md` R-072b | AC-001, AC-007, AC-012, AC-017, R-002 |
| `../SPECIFICATION.md` R-098a | AC-005                                |
| `../SPECIFICATION.md` R-098e | AC-015                                |
| `../SPECIFICATION.md` R-098f | AC-002, AC-003                        |
| `../SPECIFICATION.md` R-137  | AC-008                                |
| `../SPECIFICATION.md` R-143  | AC-004                                |
