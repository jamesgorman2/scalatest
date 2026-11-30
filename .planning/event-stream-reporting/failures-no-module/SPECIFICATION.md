# Failures that belong to no module

Scale: feature.

## Summary

Today, a failure that belongs to no module, such as the exception that Mill's evaluation of the selected modules' tests throws, escapes the test command. The test command then writes no consolidated output, and Mill reports only the failure.

## Plan

[Plan: failures that belong to no module](https://github.com/jamesgorman2/scalatest/issues/288)

## Spec documents

- [../SPECIFICATION.md](../SPECIFICATION.md) — the epic's specification. The last table of § Acceptance criteria cites its requirements.
- [../ROADMAP.md](../ROADMAP.md) — the epic's roadmap. § Out of scope excludes the roadmap's feature 20, which covers output captured outside a run.
- [SPECIFICATION-DECISIONS.md](SPECIFICATION-DECISIONS.md) — the decisions behind this specification.
- [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md) — how this feature is built and how its acceptance criteria are tested.

Terms are defined in `.docs/ubiquitous-language.md`.

## Scope

- Failures that belong to no module, each non-fatal as `scala.util.control.NonFatal` defines it, include an exception thrown:
  - by Mill's evaluation of the selected modules' tests;
  - as the test command reads that evaluation's results;
  - as the test command attaches a module's failure.
- Attaching each failure that belongs to no module to the root. The root's failure shows the thrown exception in the same form as a module's failure shows the error of a task that threw (`mill-plugin/plugin/src/org/scalatest/mill/ThrownException.scala`, `ThrownException.error`).
- Not starting any selected test module's tests once a failure that belongs to no module occurs.
- After a failure that belongs to no module, waiting until the tests of each selected test module whose tests started have ended, then writing the consolidated output to each output that the output arguments name. The consolidated output holds:
  - the root with its failure;
  - each selected test module whose dependencies resolved and whose tests had not started when the failure that belongs to no module occurred, holding a failure saying that its tests did not run;
  - each selected test module whose dependencies failed to resolve, holding the failure of resolving its dependencies and no failure saying that its tests did not run;
  - each selected test module whose tests started, holding the result of each of its tests and each failure attached to it, as when no failure that belongs to no module occurs. These failures include the error of the task that runs the module's tests, where that task throws after the failure that belongs to no module occurs.
- After a failure that belongs to no module, the root's end time is when the tests of every selected test module whose tests started have ended.
- After a failure that belongs to no module, the test command handles an `-fH` or `-fJ` file that cannot be written in the way that `mill-plugin/README.md` § Running the test command states.
- Failing the test command on a failure that belongs to no module. Unless an `-fH` or `-fJ` file cannot be written, Mill's report that the test command failed names the root as failed where a failure is attached to the root.
- `mill-plugin/JSON.md` § Root and `mill-plugin/README.md` § Running the test command state that the test command attaches each failure that belongs to no module to the root. Each of these sections says today that the test command attaches no failure to the root.
- `mill-plugin/README.md` § Running the test command adds the failure saying that a module's tests did not run to the section's list of failures attached to a module. `mill-plugin/JSON.md` § Module cites that list.
- `mill-plugin/README.md` § Running the test command states that Mill's report of a failing test command names the root where a failure is attached to the root. That section says today that this report names only the selected modules that failed.

The consolidation library already shows a root with a failure attached, in the human-readable output (`dotty/consolidation/src/main/scala/org/scalatest/consolidation/HumanReadableOutput.scala`, `HumanReadableOutput`) and in the JSON output (`mill-plugin/consolidated.schema.json` `$defs/root`).

### Out of scope

- A failure before the test command starts the selected modules' tests, such as the exception that Mill's evaluation of the selected modules' check tasks throws.
- A failure thrown while the test command writes the consolidated output, such as the exception `Consolidation.end` throws.
- A failure that belongs to no module after which a selected test module whose tests started ends its tests without returning control to the test command. One example is Mill stopping those tests as Mill's evaluation throws.
- Output captured against the root or a module outside a run: [../ROADMAP.md](../ROADMAP.md) § 20. Output that belongs to no run.
- Special handling of an interrupt, such as one from Ctrl-C.

## Constraints

- R-001 Mill 1.3.1 returns the results it recorded for an evaluation's tasks only as the value of `mill.api.Evaluator.execute` (`com.lihaoyi::mill-core-api:1.3.1`, `mill/api/Evaluator.scala`), so an evaluation that throws returns none of them. When Mill's evaluation of the selected modules' tests throws, the test command does not attach to a selected test module the failure of any task that this evaluation ran, such as the module's compile.

## Acceptance criteria

```gherkin
Feature: Failures attached to the root
  The root is the node of the consolidated output that stands for the test command as a whole and holds its modules.
  A failure that belongs to no module is an exception thrown from when the test command starts the selected modules' tests until the test command writes the consolidated output.
  One example is the exception that Mill's evaluation of the selected modules' tests throws.
  An exception that a task of a single selected test module throws is not a failure that belongs to no module.
  Every failure that belongs to no module in these scenarios lets the tests of each module whose tests started run to their end.

  Background:
    Given a Mill 1.3.1 build that adds the Mill plugin at the release of this fork under test
    And the build's JVM test module `core.test` tests with `com.edc::scalatest` at that release
    And `core.test` holds the suite `StackSuite`, an `AnyFunSuite` whose test `pushes` succeeds

  Rule: A failure that belongs to no module is attached to the root

    Scenario Outline: AC-001 The JSON output's root shows the exception that Mill's evaluation threw
      Given Mill's evaluation of the selected modules' tests throws <exception>
      When `mill scalatest/test core.test -fJ report.json` is invoked
      Then the root of the JSON output in the file `report.json` should hold a failure that shows `<shown>`

      Examples: Exceptions that Mill's evaluation throws
        | exception                                                                                                          | shown                              |
        | an exception with the message `evaluator lost`                                                                     | evaluator lost                     |
        | a `java.lang.IllegalStateException` with no message                                                                | java.lang.IllegalStateException    |
        | an exception with the message `evaluator lost`, caused by a `java.io.IOException` with the message `pipe closed`   | java.io.IOException: pipe closed   |

  Rule: The root has an outcome only when a failure is attached to it

    Scenario: AC-002 A failure that belongs to no module aborts the root
      Given Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost`
      When `mill scalatest/test core.test -fJ report.json` is invoked
      Then the root of the JSON output in the file `report.json` should have the outcome aborted

    Scenario: AC-003 A failure of one module's compile leaves the root without an outcome
      Given `core.test` fails to compile
      When `mill scalatest/test core.test -fJ report.json` is invoked
      Then the root of the JSON output in the file `report.json` should have no outcome

  Rule: The test command writes each output it is given when a failure is attached to the root

    Scenario Outline: AC-004 The human-readable output in <output> shows the aborted root
      Given Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost`
      When `mill scalatest/test core.test <arguments>` is invoked
      Then the human-readable output in <output> should show the root as aborted

      Examples: Places that receive the human-readable output
        | output               | arguments     |
        | stdout               | -oH           |
        | the file `tests.txt` | -fH tests.txt |

  Rule: A module whose tests started keeps every test's result after a failure that belongs to no module

    Scenario Outline: AC-005 A test of a module whose tests started keeps its result
      Given `StackSuite` <timing> Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost`
      When `mill scalatest/test core.test` is invoked
      Then the human-readable output on stdout should show `pushes` as succeeded

      Examples: When `StackSuite` runs relative to the failure
        | timing                |
        | has ended before      |
        | is still running when |

  Rule: A module whose tests started keeps every failure attached to it after a failure that belongs to no module

    Scenario: AC-017 A module whose tests started holds a failure of its discovery that came after the failure that belongs to no module
      Given the tests of `core.test` have started
      And Mill's evaluation of the selected modules' tests has then thrown an exception with the message `evaluator lost`
      And Mill's test discovery for `core.test` has then thrown an exception with the message `discovery broke`
      When `mill scalatest/test core.test -fJ report.json` is invoked
      Then the module `core.test` of the JSON output in the file `report.json` should hold a failure that shows `discovery broke`

  Rule: The root ends once the tests of every module whose tests started have ended

    Scenario: AC-016 The root's end time follows the end of a test that was still running at the failure
      Given `StackSuite` is still running when Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost`
      When `mill scalatest/test core.test -fJ report.json` is invoked
      Then the root of the JSON output in the file `report.json` should have an end time no earlier than the end time of `pushes`

  Rule: No module's tests start after a failure that belongs to no module

    Scenario: AC-014 A module whose tests had not started runs none of its tests
      Given the build's JVM test module `api.test` tests with `com.edc::scalatest` at that release
      And `api.test` holds the suite `QueueSuite`, an `AnyFunSuite` whose test `enqueues` succeeds
      And Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost` before the tests of `api.test` start
      When `mill scalatest/test core.test api.test -fJ report.json` is invoked
      Then the module `api.test` of the JSON output in the file `report.json` should hold no run

  Rule: A selected test module holds a failure saying that its tests did not run only after a failure that belongs to no module, when its dependencies resolved and its tests never started

    Scenario: AC-007 A module whose tests never started holds a failure saying its tests did not run
      Given the build's JVM test module `api.test` tests with `com.edc::scalatest` at that release
      And Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost` before the tests of `api.test` start
      When `mill scalatest/test core.test api.test -fJ report.json` is invoked
      Then the module `api.test` of the JSON output in the file `report.json` should hold a failure saying that its tests did not run

    Scenario: AC-011 A module whose tests started holds no failure saying its tests did not run
      Given `StackSuite` has ended before Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost`
      When `mill scalatest/test core.test -fJ report.json` is invoked
      Then the module `core.test` of the JSON output in the file `report.json` should hold no failure saying that its tests did not run

    Scenario: AC-012 A module whose dependencies failed to resolve holds no failure saying its tests did not run
      Given the build's JVM test module `api.test` fails to resolve its dependencies
      And Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost`
      When `mill scalatest/test core.test api.test -fJ report.json` is invoked
      Then the module `api.test` of the JSON output in the file `report.json` should hold a failure that shows the error of resolving its dependencies
      But the module `api.test` of the JSON output in the file `report.json` should not hold a failure saying that its tests did not run

    Scenario: AC-019 A module whose compile failed without a failure that belongs to no module holds no failure saying its tests did not run
      Given `core.test` fails to compile
      When `mill scalatest/test core.test -fJ report.json` is invoked
      Then the module `core.test` of the JSON output in the file `report.json` should hold no failure saying that its tests did not run

  Rule: A module whose tests did not run after a failure that belongs to no module is aborted

    Scenario: AC-015 A module whose tests never started has the outcome aborted
      Given the build's JVM test module `api.test` tests with `com.edc::scalatest` at that release
      And Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost` before the tests of `api.test` start
      When `mill scalatest/test core.test api.test -fJ report.json` is invoked
      Then the module `api.test` of the JSON output in the file `report.json` should have the outcome aborted

  Rule: When Mill's evaluation of the selected modules' tests throws, no module holds the failure of a task that the evaluation ran

    Scenario: AC-013 A module whose compile failed before Mill's evaluation threw holds no failure of its compile
      Given the build's JVM test module `api.test` tests with `com.edc::scalatest` at that release
      And `api.test` fails to compile
      And Mill's evaluation of the selected modules' tests throws after the compile of `api.test` has failed
      When `mill scalatest/test core.test api.test -fJ report.json` is invoked
      Then the module `api.test` of the JSON output in the file `report.json` should hold no failure that shows the error of its compile

  Rule: Mill's report that the test command failed names the root only when a failure is attached to it

    Scenario: AC-008 Mill's report of the failed test command names the failed root
      Given Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost`
      When `mill scalatest/test core.test` is invoked
      Then Mill's report that the test command failed should name the root as failed

    Scenario: AC-009 Mill's report of a failed module leaves out the root
      Given `core.test` fails to compile
      When `mill scalatest/test core.test` is invoked
      Then Mill's report that the test command failed should name `core.test` as failed
      But Mill's report that the test command failed should not name the root

  Rule: After a failure that belongs to no module, Mill's report names each output file that cannot be written

    Scenario: AC-018 After a failure that belongs to no module, Mill's report names an output file that a test put in place
      Given `pushes` puts a file at the path `tests.txt`
      And Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost`
      When `mill scalatest/test core.test -fH tests.txt -fJ report.json` is invoked
      Then Mill's report that the test command failed should name the file `tests.txt` as not written
```

Each requirement of this specification, with the criteria that cover it:

| Requirement | Criteria |
|-------------|----------|
| R-001       | AC-013   |

Each epic requirement this feature addresses, with the criteria that address it:

| Epic requirement             | Criteria                       |
|------------------------------|--------------------------------|
| `../SPECIFICATION.md` R-072b | AC-001, AC-007, AC-012, AC-017 |
| `../SPECIFICATION.md` R-098a | AC-005                         |
| `../SPECIFICATION.md` R-098e | AC-015                         |
| `../SPECIFICATION.md` R-098f | AC-002, AC-003, AC-004         |
| `../SPECIFICATION.md` R-137  | AC-008, AC-018                 |
| `../SPECIFICATION.md` R-143  | AC-004                         |
