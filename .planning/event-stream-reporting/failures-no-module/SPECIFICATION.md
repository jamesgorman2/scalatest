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
  The root is the node of the consolidated output that stands for the test command as a whole. It contains the test command's modules.
  A root failure is an exception, captured during the test command, that cannot be attributed to a module, a run or a test.
  One example is the exception that Mill's evaluation of the selected modules' tests throws.

  Background:
    Given the build has the JVM test module `core.test`

  Rule: A root failure is attached to the root

    Scenario: AC-001 The exception that Mill's evaluation throws is attached to the root
      Given Priya is running the tests of `core.test`
      When Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost`
      Then the root should have a failure attached that shows `evaluator lost`

  Rule: The root has an outcome only when a failure is attached to it

    Scenario: AC-002 A root failure aborts the root
      Given Priya is running the tests of `core.test`
      When Mill's evaluation of the selected modules' tests throws an exception
      Then the root should have the outcome aborted

    Scenario: AC-003 A failure of one module's compile leaves the root without an outcome
      Given `core.test` fails to compile
      When Priya runs the tests of `core.test`
      Then the root should have no outcome

  Rule: A run has an outcome only when it is aborted or stopped

    Scenario: AC-018 A stopped run has the outcome stopped
      Given `core.test` has the suite `StackSuite`, which stops the run when one of its tests fails
      And the test `pushes` of `StackSuite` fails
      When Priya runs the tests of `core.test`
      Then the run of `core.test` should have the outcome stopped

    Scenario: AC-019 A completed run has no outcome
      Given `core.test` has the suite `StackSuite`, whose test `pushes` succeeds
      When Priya runs the tests of `core.test`
      Then the run of `core.test` should have no outcome

  Rule: The human-readable output shows the root as aborted when a failure is attached to it

    Scenario: AC-004 The human-readable output shows the root aborted by a root failure
      Given Priya is running the tests of `core.test`
      When Mill's evaluation of the selected modules' tests throws an exception
      Then the human-readable output should show the root as aborted

  Rule: After a root failure, each test of a module whose tests started has an outcome
    This is so for a test that ended before the root failure and for a test that was still running when it occurred.

    Scenario: AC-005 A test still running at a root failure has an outcome
      Given `core.test` has the test `pushes`, which succeeds
      And Priya is running the tests of `core.test`
      And `pushes` is running
      When Mill's evaluation of the selected modules' tests throws an exception
      Then `pushes` should have the outcome succeeded

  Rule: A failure attached to a module after a root failure is kept

    Scenario: AC-017 A failure of discovery after a root failure is attached to the module
      Given Priya is running the tests of `core.test`
      And the tests of `core.test` have started
      And Mill's evaluation of the selected modules' tests has thrown an exception
      When Mill's test discovery for `core.test` throws an exception with the message `discovery broke`
      Then `core.test` should have a failure attached that shows `discovery broke`

  Rule: The root ends once the tests of every module whose tests started have ended

    Scenario: AC-016 The root ends after a test that was still running at a root failure
      Given Priya is running the tests of `core.test`
      And the test `pushes` of `core.test` is running
      When Mill's evaluation of the selected modules' tests throws an exception
      Then the root's end time should be no earlier than the end time of `pushes`

  Rule: No module's tests start after a root failure

    Scenario: AC-014 A module whose tests have not started at a root failure runs none of them
      Given the build has the JVM test module `api.test`
      And Priya is running the tests of `core.test` and `api.test`
      And the tests of `api.test` have not started
      When Mill's evaluation of the selected modules' tests throws an exception
      Then `api.test` should have no run

  Rule: After a root failure, each module has its own failure attached where the test command can read it
    The test command can always read the failure of resolving a module's dependencies.
    The test command can read the failure of a module's compile, or of any other task that the module's tests depend on, only where Mill's evaluation of the selected modules' tests does not throw.

    Scenario: AC-012 A module whose dependencies failed to resolve has that failure attached after a root failure
      Given the build has the JVM test module `api.test`
      And `api.test` fails to resolve its dependencies
      And Priya is running the tests of `core.test` and `api.test`
      When Mill's evaluation of the selected modules' tests throws an exception
      Then `api.test` should have a failure attached that shows the error of resolving its dependencies

  Rule: A root failure while the test command reads one module's failure does not stop it attaching the other modules' failures

    Scenario: AC-020 A module's compile failure is attached though reading another module's result throws
      Given the build has the JVM test module `api.test`
      And `core.test` fails to compile
      And Priya is running the tests of `core.test` and `api.test`
      When Mill throws an exception as the test command reads Mill's result for `api.test`
      Then `core.test` should have a failure attached that shows the error of compiling it

  Rule: After a root failure, a module whose tests never started has a failure saying that its tests did not run
    A module whose tests started has no such failure.
    A module whose own failure the test command can read has no such failure.

    Scenario: AC-007 A module whose tests have not started at a root failure has a failure saying they did not run
      Given the build has the JVM test module `api.test`
      And Priya is running the tests of `core.test` and `api.test`
      And the tests of `api.test` have not started
      When Mill's evaluation of the selected modules' tests throws an exception
      Then `api.test` should have a failure attached that says its tests did not run

    Scenario: AC-011 A module whose tests ended before a root failure has no failure saying they did not run
      Given Priya is running the tests of `core.test`
      And the tests of `core.test` have ended
      When Mill's evaluation of the selected modules' tests throws an exception
      Then `core.test` should have no failure attached that says its tests did not run

  Rule: After a root failure, a module whose tests never started has the outcome aborted

    Scenario: AC-015 A module whose tests have not started at a root failure has the outcome aborted
      Given the build has the JVM test module `api.test`
      And Priya is running the tests of `core.test` and `api.test`
      And the tests of `api.test` have not started
      When Mill's evaluation of the selected modules' tests throws an exception
      Then `api.test` should have the outcome aborted

  Rule: Mill's report that the test command failed names the root only when a failure is attached to it

    Scenario: AC-008 Mill's report of the failed test command names the failed root
      Given Priya is running the tests of `core.test`
      When Mill's evaluation of the selected modules' tests throws an exception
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

| Epic requirement             | Criteria and requirements                     |
|------------------------------|-----------------------------------------------|
| `../SPECIFICATION.md` R-072b | AC-001, AC-007, AC-012, AC-017, AC-020, R-002 |
| `../SPECIFICATION.md` R-098a | AC-005                                        |
| `../SPECIFICATION.md` R-098d | AC-018, AC-019                                |
| `../SPECIFICATION.md` R-098e | AC-015                                        |
| `../SPECIFICATION.md` R-098f | AC-002, AC-003                                |
| `../SPECIFICATION.md` R-137  | AC-008                                        |
| `../SPECIFICATION.md` R-143  | AC-004                                        |
