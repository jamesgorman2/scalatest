# Failures that belong to no module

Scale: feature.

## Summary

Today, a failure that belongs to no module, such as the exception that Mill's evaluation of the selected modules' tests throws, escapes the test command. A test command that such a failure escapes writes no consolidated output, and Mill reports only that failure.

## Plan

[Plan: failures that belong to no module](https://github.com/jamesgorman2/scalatest/issues/288)

## Spec documents

- [../SPECIFICATION.md](../SPECIFICATION.md) — the epic's specification. The last table of § Acceptance criteria cites its requirements.
- [../ROADMAP.md](../ROADMAP.md) — the epic's roadmap. § Out of scope cites its feature 20.
- [SPECIFICATION-DECISIONS.md](SPECIFICATION-DECISIONS.md) — the decisions behind this specification.
- [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md) — how this feature is built and how its acceptance criteria are tested.
- [TECHNICAL-DESIGN-DECISIONS.md](TECHNICAL-DESIGN-DECISIONS.md) — the decisions behind the technical design.

Terms are defined in `.docs/ubiquitous-language.md`.

## Scope

- Failures that belong to no module, each non-fatal as `scala.util.control.NonFatal` defines it, include an exception thrown:
  - by Mill's evaluation of the selected modules' tests;
  - as the test command reads that evaluation's results;
  - as the test command attaches a module's failure.
- Attaching each failure that belongs to no module to the root. The root's failure shows the thrown exception in the same form as a module's failure shows the error of a task that threw (`mill-plugin/plugin/src/org/scalatest/mill/ThrownException.scala`, `ThrownException.errorOf`).
- Not starting any selected test module's tests once a failure that belongs to no module occurs.
- After a failure that belongs to no module, waiting until the tests of each selected test module whose tests started have ended, then writing the consolidated output to each output that the output arguments name. The consolidated output holds:
  - the root with its failure;
  - each selected test module whose dependencies resolved and whose tests had not started when the failure that belongs to no module occurred, holding a failure saying that its tests did not run;
  - each selected test module whose dependencies failed to resolve, holding the failure of resolving its dependencies and no failure saying that its tests did not run;
  - each selected test module whose tests started, holding the result of each of its tests and each failure attached to it, as when no failure that belongs to no module occurs. These failures include the error of the task that runs the module's tests, where that task throws after the failure that belongs to no module occurs.
- After a failure that belongs to no module, the root's end time is when the tests of every selected test module whose tests started have ended.
- After a failure that belongs to no module, the test command handles an `-fH` or `-fJ` file that cannot be written in the way that `mill-plugin/README.md` § Running the test command states.
- Failing the test command on a failure that belongs to no module. Unless an `-fH` or `-fJ` file cannot be written, Mill's report that the test command failed names the root as failed where a failure is attached to the root.
- `mill-plugin/JSON.md` § Root and `mill-plugin/README.md` § Running the test command state that the test command attaches each failure that belongs to no module to the root.
- `mill-plugin/README.md` § Running the test command adds the failure saying that a module's tests did not run to the section's list of failures attached to a module.
- `mill-plugin/README.md` § Running the test command states that Mill's report of a failing test command names the root where a failure is attached to the root.

### Out of scope

- A failure before the test command starts the selected modules' tests, such as the exception that Mill's evaluation of the selected modules' check tasks throws.
- A failure thrown while the test command writes the consolidated output, such as an exception that a writer throws.
- A fatal exception, as `scala.util.control.NonFatal` defines it, such as a `java.lang.OutOfMemoryError`, thrown from when the test command starts the selected modules' tests until the test command writes the consolidated output.
- A failure that belongs to no module after which the tests of a started module end without returning control to the test command, such as when Mill stops a started module's tests as Mill's evaluation throws.
- Output captured against the root or a module outside a run: [../ROADMAP.md](../ROADMAP.md) § 20. Output that belongs to no run.
- Special handling of an interrupt, such as one from Ctrl-C.

## Constraints

- R-001 Mill 1.3.1 returns the results it recorded for an evaluation's tasks only as the value of `mill.api.Evaluator.execute` (`com.lihaoyi::mill-core-api:1.3.1`, `mill/api/Evaluator.scala`), so an evaluation that throws returns none of them. When Mill's evaluation of the selected modules' tests throws, the test command does not attach to a selected test module the failure of any task that the module's tests depend on, such as the module's compile.

## Acceptance criteria

```gherkin
Feature: Failures attached to the root
  The root is the node of the consolidated output that stands for the test command as a whole and holds its modules.
  A failure that belongs to no module is a non-fatal exception thrown from when the test command starts the selected modules' tests until the test command writes the consolidated output, such as the exception that Mill's evaluation of the selected modules' tests throws, but not an exception that a task of a single selected test module throws.
  Every failure that belongs to no module in these scenarios lets the tests of each module whose tests started run to their end.

  Background:
    Given the build has the JVM test module `core.test`

  Rule: A failure that belongs to no module is attached to the root

    Scenario: AC-001 The root shows the exception that Mill's evaluation threw
      Given Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost`
      When Priya runs the tests of `core.test`
      Then the root of the JSON output should hold a failure that shows `evaluator lost`

  Rule: The root has an outcome only when a failure is attached to it

    Scenario: AC-002 A failure that belongs to no module aborts the root
      Given Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost`
      When Priya runs the tests of `core.test`
      Then the root should have the outcome aborted

    Scenario: AC-003 A failure of one module's compile leaves the root without an outcome
      Given `core.test` fails to compile
      When Priya runs the tests of `core.test`
      Then the root should have no outcome

  Rule: The human-readable output shows the root as aborted when a failure is attached to the root

    Scenario: AC-004 The human-readable output shows the root aborted by a failure that belongs to no module
      Given Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost`
      When Priya runs the tests of `core.test`
      Then the human-readable output should show the root as aborted

  Rule: A module whose tests started keeps every test's result after a failure that belongs to no module
    The module keeps every test's result whether its tests ended before the failure or were still running when the failure occurred.

    Scenario: AC-005 A test that is still running at the failure keeps its result
      Given `core.test` holds the suite `StackSuite`, whose test `pushes` succeeds
      And `StackSuite` is still running when Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost`
      When Priya runs the tests of `core.test`
      Then the human-readable output should show `pushes` as succeeded

  Rule: A module whose tests started keeps every failure attached to it after a failure that belongs to no module

    Scenario: AC-017 A module whose tests started holds a failure of its discovery that came after the failure that belongs to no module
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

  Rule: No module's tests start after a failure that belongs to no module

    Scenario: AC-014 A module whose tests had not started runs none of its tests
      Given the build has the JVM test module `api.test`
      And `api.test` holds the suite `QueueSuite`, whose test `enqueues` succeeds
      And Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost` before the tests of `api.test` start
      When Priya runs the tests of `core.test` and `api.test`
      Then the module `api.test` of the JSON output should hold no run

  Rule: After a failure that belongs to no module, a selected test module holds a failure saying that its tests did not run only when its dependencies resolved and its tests never started

    Scenario: AC-007 A module whose tests never started holds a failure saying its tests did not run
      Given the build has the JVM test module `api.test`
      And Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost` before the tests of `api.test` start
      When Priya runs the tests of `core.test` and `api.test`
      Then the module `api.test` of the JSON output should hold a failure saying that its tests did not run

    Scenario: AC-011 A module whose tests started holds no failure saying its tests did not run
      Given the tests of `core.test` have ended before Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost`
      When Priya runs the tests of `core.test`
      Then the module `core.test` of the JSON output should hold no failure saying that its tests did not run

  Rule: A module whose tests did not run after a failure that belongs to no module has the outcome aborted

    Scenario: AC-015 A module whose tests never started has the outcome aborted
      Given the build has the JVM test module `api.test`
      And Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost` before the tests of `api.test` start
      When Priya runs the tests of `core.test` and `api.test`
      Then the module `api.test` should have the outcome aborted

  Rule: When Mill's evaluation of the selected modules' tests throws, a module holds no failure of its compile or of any other task that its tests depend on

    Scenario: AC-013 A module whose compile failed before Mill's evaluation threw holds no failure of its compile
      Given the build has the JVM test module `api.test`
      And `api.test` fails to compile
      And Mill's evaluation of the selected modules' tests throws after the compile of `api.test` has failed
      When Priya runs the tests of `core.test` and `api.test`
      Then the module `api.test` of the JSON output should hold no failure that shows the error of its compile

  Rule: Mill's report that the test command failed names the root only when a failure is attached to it

    Scenario: AC-008 Mill's report of the failed test command names the failed root
      Given Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost`
      When Priya runs the tests of `core.test`
      Then Mill's report that the test command failed should name the root as failed

    Scenario: AC-009 Mill's report of a failed module leaves out the root
      Given `core.test` fails to compile
      When Priya runs the tests of `core.test`
      Then Mill's report that the test command failed should name `core.test` as failed
      But Mill's report that the test command failed should not name the root
```

Each requirement of this specification, with the criteria that cover it:

| Requirement | Criteria |
|-------------|----------|
| R-001       | AC-013   |

Each epic requirement this feature addresses, with the criteria that address it:

| Epic requirement             | Criteria               |
|------------------------------|------------------------|
| `../SPECIFICATION.md` R-072b | AC-001, AC-007, AC-017 |
| `../SPECIFICATION.md` R-098a | AC-005                 |
| `../SPECIFICATION.md` R-098e | AC-015                 |
| `../SPECIFICATION.md` R-098f | AC-002, AC-003         |
| `../SPECIFICATION.md` R-137  | AC-008                 |
| `../SPECIFICATION.md` R-143  | AC-004                 |
