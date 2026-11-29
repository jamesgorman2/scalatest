# Failures that belong to no module

Scale: feature.

## Summary

A failure that the test command meets while it runs the selected modules' tests, and that no one selected test module owns, escapes the test command. Mill's evaluation of the selected modules' tests failing as a whole is such a failure. The test command then writes no consolidated output to stdout or to any `-f` file, so every result of the run is lost, and Mill reports the failure on its own.

## Plan

[Plan: failures that belong to no module](https://github.com/jamesgorman2/scalatest/issues/288)

## Spec documents

- [../SPECIFICATION.md](../SPECIFICATION.md) — the epic's specification, whose requirements the table at the end of § Acceptance criteria cites.

Terms are defined in `.docs/ubiquitous-language.md`.

## Scope

- The *root*: the node of the consolidated output that stands for the test command as a whole and holds its modules.
- A *failure that belongs to no module*: a non-fatal exception, as `scala.util.control.NonFatal` defines one, that the test command throws from the root's start time until it writes the consolidated output, and that no task of one selected test module throws. Such failures include Mill's evaluation of the selected modules' tests throwing, and the test command failing as it reads that evaluation's results or as it attaches a module's failure.
- Attaching each failure that belongs to no module to the root. The root's failure is the thrown exception, shown in the form the test command gives every failure it attaches.
- Writing the consolidated output to stdout and to each file that an `-f` names after a failure that belongs to no module. The output holds:
  - the root with its failure;
  - each selected test module whose tests never started, with a failure attached whose message is `The tests of this module did not run`, so that the module has the outcome aborted. The test command already gives the outcome aborted to a selected test module whose run task Mill skipped, by attaching Mill's failure to that module (`mill-plugin/plugin/src/org/scalatest/mill/TestCommand.scala`, `TestCommand.runTests`). Such a module counts as a failure of the test command;
  - each selected test module whose tests started, in the state it had when the test command caught the failure.
- When Mill's evaluation of the selected modules' tests throws, the result Mill recorded for each task is unavailable. The test command then attaches no failure that Mill recorded for a selected test module's compile or run task that had already failed.
- Failing the test command on a failure that belongs to no module. Mill's report that the test command failed names a root with a failure attached as it names a module with a failure attached: as `the root`, ahead of the modules.
- An `-f` file that cannot be written, and the root's end time, follow the test command's existing behaviour.
- `mill-plugin/JSON.md` § Root and `mill-plugin/README.md` § Running the test command state that the test command attaches each failure that belongs to no module to the root. Each says today that the test command attaches no failure to the root.

The consolidation library already shows a root with a failure attached, in the human-readable output (`dotty/consolidation/src/main/scala/org/scalatest/consolidation/HumanReadableOutput.scala`, `HumanReadableOutput`) and in the JSON output (`mill-plugin/consolidated.schema.json` `$defs/root`).

### Out of scope

- A failure before the root's start time, such as the evaluation of the selected modules' check tasks failing as a whole.
- A failure thrown while the test command writes the consolidated output, as it ends the consolidation. Nothing can be attached to the root after that point.
- Output captured against the root or a module outside a run: [../ROADMAP.md](../ROADMAP.md) § 20. Output that belongs to no run.
- Special handling of an interrupt, as by Ctrl-C.

## Acceptance criteria

```gherkin
Feature: Failures attached to the root
  The root is the node of the consolidated output that stands for the test command as a whole and holds its modules.
  A failure that belongs to no module is one the test command meets while it runs the selected modules' tests, and that no one selected test module owns, such as Mill's evaluation of those tests failing as a whole.

  Background:
    Given a Mill 1.3.1 build that adds the Mill plugin, at the release of this fork under test, as the entry `com.edc::scalatest-mill` of its `build.mill` header's `mvnDeps`
    And the build's JVM test module `core.test` tests with `com.edc::scalatest` at that release and holds the suite `StackSuite`, an `AnyFunSuite` whose test `pushes` succeeds
    And each argument of a `mill` command line reaches `mill` exactly as written, with no shell expansion

  Rule: A failure that belongs to no module is attached to the root

    Scenario: AC-001 The JSON output's root holds the failure that belongs to no module
      Given a failure that belongs to no module occurs
      When `mill scalatest/test core.test -fJ report.json` is invoked
      Then the root of the JSON output in the file `report.json` should hold a failure that shows the message of the failure that belongs to no module

  Rule: The root has an outcome only when a failure is attached to it

    Scenario: AC-002 A failure that belongs to no module aborts the root
      Given a failure that belongs to no module occurs
      When `mill scalatest/test core.test -fJ report.json` is invoked
      Then the root of the JSON output in the file `report.json` should have the outcome aborted

    Scenario: AC-003 A failure of one module's compile leaves the root without an outcome
      Given `core.test` fails to compile
      When `mill scalatest/test core.test -fJ report.json` is invoked
      Then the root of the JSON output in the file `report.json` should have no outcome

  Rule: The test command writes each output it is given when a failure is attached to the root

    Scenario Outline: AC-004 The human-readable output in <output> shows the aborted root
      Given a failure that belongs to no module occurs
      When `mill scalatest/test core.test <arguments>` is invoked
      Then the human-readable output in <output> should show the root as aborted

      Examples: Places that receive the human-readable output
        | output               | arguments        |
        | stdout               | -oH              |
        | the file `tests.txt` | -o -fH tests.txt |

  Rule: A test that ended before a failure that belongs to no module keeps its result

    Scenario: AC-005 A test that ended before the failure keeps its result
      Given `StackSuite` has ended before a failure that belongs to no module occurs
      When `mill scalatest/test core.test` is invoked
      Then the human-readable output on stdout should show `pushes` as succeeded

  Rule: A selected test module whose tests never started holds a failure saying that its tests did not run

    Scenario: AC-007 A module whose tests never started is aborted with a failure saying its tests did not run
      Given the build's JVM test module `api.test` tests with `com.edc::scalatest` at that release
      And a failure that belongs to no module occurs before the tests of `api.test` start
      When `mill scalatest/test core.test api.test -fJ report.json` is invoked
      Then the module `api.test` of the JSON output in the file `report.json` should hold a failure that shows `The tests of this module did not run`
      And the module `api.test` of the JSON output in the file `report.json` should have the outcome aborted

  Rule: A failure attached to the root fails the test command

    Scenario: AC-006 A failure that belongs to no module fails the test command
      Given a failure that belongs to no module occurs
      When `mill scalatest/test core.test` is invoked
      Then Mill should report that the test command failed

    Scenario: AC-008 Mill's report of the failed test command names the failed root
      Given `StackSuite` has ended before a failure that belongs to no module occurs
      When `mill scalatest/test core.test` is invoked
      Then Mill's report that the test command failed should be `The tests of the root failed`

    Scenario: AC-010 Mill's report of the failed test command names the failed root ahead of a failed module
      Given the build's JVM test module `api.test` tests with `com.edc::scalatest` at that release
      And `StackSuite` has ended before a failure that belongs to no module occurs
      And the failure that belongs to no module occurs before the tests of `api.test` start
      When `mill scalatest/test core.test api.test` is invoked
      Then Mill's report that the test command failed should be `The tests of the root and api.test failed`

    Scenario: AC-009 Mill's report of a failed module leaves out the root
      Given `core.test` fails to compile
      When `mill scalatest/test core.test` is invoked
      Then Mill's report that the test command failed should name `core.test` as failed
      But Mill's report that the test command failed should not name the root
```

Each epic requirement this feature addresses, with the criteria that address it:

| Epic requirement             | Criteria                       |
|------------------------------|--------------------------------|
| `../SPECIFICATION.md` R-072b | AC-001, AC-003, AC-004         |
| `../SPECIFICATION.md` R-098a | AC-005                         |
| `../SPECIFICATION.md` R-098e | AC-007                         |
| `../SPECIFICATION.md` R-098f | AC-002, AC-003, AC-004         |
| `../SPECIFICATION.md` R-137  | AC-006, AC-008, AC-010         |
