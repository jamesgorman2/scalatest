# Failures that belong to no module

Scale: feature.

## Summary

Today, a failure that belongs to no module escapes the test command. Such a failure is an exception thrown from when the test command starts the selected modules' tests until it writes the consolidated output, such as the exception that Mill's evaluation of the selected modules' tests throws. An exception that a task of a single selected test module throws is not one. The test command then writes no consolidated output, and Mill reports only the failure.

## Plan

[Plan: failures that belong to no module](https://github.com/jamesgorman2/scalatest/issues/288)

## Spec documents

- [../SPECIFICATION.md](../SPECIFICATION.md) — the epic's specification, whose requirements the last table of § Acceptance criteria cites.
- [../ROADMAP.md](../ROADMAP.md) — the epic's roadmap, whose feature 20 covers the output captured outside a run, which § Out of scope excludes.
- [SPECIFICATION-DECISIONS.md](SPECIFICATION-DECISIONS.md) — the decisions behind this specification.

Terms are defined in `.docs/ubiquitous-language.md`.

## Scope

- The *root*: the node of the consolidated output that stands for the test command as a whole and holds its modules.
- A *failure that belongs to no module*: a non-fatal exception, as `scala.util.control.NonFatal` defines one, thrown from when the test command starts the selected modules' tests until it writes the consolidated output. An exception that a task of a single selected test module throws is not one. Such failures include an exception thrown:
  - by Mill's evaluation of the selected modules' tests;
  - as the test command reads that evaluation's results;
  - as the test command attaches a module's failure.
- Attaching each failure that belongs to no module to the root. The root's failure shows the thrown exception in the same form as a module's failure shows the error of a task that threw (`mill-plugin/plugin/src/org/scalatest/mill/ThrownException.scala`, `ThrownException.error`).
- After a failure that belongs to no module, waiting until the tests of each selected test module whose tests started have ended, then writing the consolidated output to each output that the output arguments name. The output holds:
  - the root with its failure;
  - each selected test module that was due to run when the test command caught the failure that belongs to no module, and whose tests never started, holding a failure saying that its tests did not run as well as each failure that the module held when the test command caught the failure that belongs to no module;
  - each selected test module that failed before its tests could be due to run, such as one whose dependencies failed to resolve, holding exactly the failures it held when the test command caught the failure that belongs to no module, and no failure saying that its tests did not run;
  - each selected test module whose tests started, in the state it had once its tests ended.
- Failing the test command on a failure that belongs to no module. Where a failure is attached to the root, Mill's report that the test command failed names the root as failed.
- The test command handles an `-f` file that cannot be written, and sets the root's end time, as it does today.
- `mill-plugin/JSON.md` § Root and `mill-plugin/README.md` § Running the test command state that the test command attaches each failure that belongs to no module to the root. Each says today that the test command attaches no failure to the root.
- `mill-plugin/README.md` § Running the test command adds the failure saying that a module's tests did not run to its list of failures attached to a module. `mill-plugin/JSON.md` § Module cites that list.
- `mill-plugin/README.md` § Running the test command states that Mill's report of a failing test command names the root where a failure is attached to the root. It says today that this report names only the selected modules that failed.

The consolidation library already shows a root with a failure attached, in the human-readable output (`dotty/consolidation/src/main/scala/org/scalatest/consolidation/HumanReadableOutput.scala`, `HumanReadableOutput`) and in the JSON output (`mill-plugin/consolidated.schema.json` `$defs/root`).

### Out of scope

- A failure before the test command starts the selected modules' tests, such as the exception that Mill's evaluation of the selected modules' check tasks throws.
- A failure thrown while the test command writes the consolidated output, as it ends the consolidation.
- A failure that belongs to no module after which the test command could wait for a started module's tests to end only by non-trivial means. After such a failure, the test command writes no consolidated output, as it does today.
- Output captured against the root or a module outside a run: [../ROADMAP.md](../ROADMAP.md) § 20. Output that belongs to no run.
- Special handling of an interrupt, as by Ctrl-C.

## Constraints

- R-001 When an evaluation throws, Mill returns none of the results it recorded for that evaluation's tasks. When Mill's evaluation of the selected modules' tests throws, the test command does not attach to any selected test module a failure that Mill recorded in that evaluation for that module's compile or run task.

## Acceptance criteria

```gherkin
Feature: Failures attached to the root
  The root is the node of the consolidated output that stands for the test command as a whole and holds its modules.
  A failure that belongs to no module is an exception thrown from when the test command starts the selected modules' tests until it writes the consolidated output, such as the exception that Mill's evaluation of the selected modules' tests throws. An exception that a task of a single selected test module throws is not one.

  Background:
    Given a Mill 1.3.1 build that adds the Mill plugin at the release of this fork under test
    And the build's JVM test module `core.test` tests with `com.edc::scalatest` at that release
    And `core.test` holds the suite `StackSuite`, an `AnyFunSuite` whose test `pushes` succeeds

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
        | output               | arguments     |
        | stdout               | -oH           |
        | the file `tests.txt` | -fH tests.txt |

  Rule: The tests of a module whose tests started run to their end after a failure that belongs to no module

    Scenario Outline: AC-005 A test of a module whose tests started keeps its result
      Given `StackSuite` <timing> a failure that belongs to no module occurs
      When `mill scalatest/test core.test` is invoked
      Then the human-readable output on stdout should show `pushes` as succeeded

      Examples: When the test runs relative to the failure
        | timing                    |
        | has ended before          |
        | is still running when     |

  Rule: A selected test module holds a failure saying that its tests did not run only when it was due to run and its tests never started

    Scenario: AC-007 A module whose tests never started is aborted with a failure saying its tests did not run
      Given the build's JVM test module `api.test` tests with `com.edc::scalatest` at that release
      And a failure that belongs to no module occurs before the tests of `api.test` start
      When `mill scalatest/test core.test api.test -fJ report.json` is invoked
      Then the module `api.test` of the JSON output in the file `report.json` should hold a failure saying that its tests did not run
      And the module `api.test` of the JSON output in the file `report.json` should have the outcome aborted

    Scenario: AC-011 A module whose tests started holds no failure saying its tests did not run
      Given `StackSuite` has ended before a failure that belongs to no module occurs
      When `mill scalatest/test core.test -fJ report.json` is invoked
      Then the module `core.test` of the JSON output in the file `report.json` should hold no failure saying that its tests did not run

    Scenario: AC-012 A module whose dependencies failed to resolve holds no failure saying its tests did not run
      Given the build's JVM test module `api.test` fails to resolve its dependencies
      And a failure that belongs to no module occurs
      When `mill scalatest/test core.test api.test -fJ report.json` is invoked
      Then the module `api.test` of the JSON output in the file `report.json` should hold a failure that shows the error of resolving its dependencies
      But the module `api.test` of the JSON output in the file `report.json` should not hold a failure saying that its tests did not run

  Rule: When Mill's evaluation of the selected modules' tests throws, the test command attaches no failure that Mill recorded in that evaluation

    Scenario: AC-013 A module whose compile failed before Mill's evaluation threw holds no failure of its compile
      Given the build's JVM test module `api.test` tests with `com.edc::scalatest` at that release
      And `api.test` fails to compile
      And Mill's evaluation of the selected modules' tests throws after the compile of `api.test` has failed
      When `mill scalatest/test core.test api.test -fJ report.json` is invoked
      Then the module `api.test` of the JSON output in the file `report.json` should hold no failure that shows the error of its compile

  Rule: Mill's report that the test command failed names the root only when a failure is attached to it

    Scenario: AC-008 Mill's report of the failed test command names the failed root
      Given a failure that belongs to no module occurs
      When `mill scalatest/test core.test` is invoked
      Then Mill's report that the test command failed should name the root as failed

    Scenario: AC-009 Mill's report of a failed module leaves out the root
      Given `core.test` fails to compile
      When `mill scalatest/test core.test` is invoked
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
| `../SPECIFICATION.md` R-072b | AC-001, AC-003, AC-004 |
| `../SPECIFICATION.md` R-098a | AC-005                 |
| `../SPECIFICATION.md` R-098e | AC-007                 |
| `../SPECIFICATION.md` R-098f | AC-002, AC-003, AC-004 |
| `../SPECIFICATION.md` R-137  | AC-008                 |
| `../SPECIFICATION.md` R-143  | AC-004                 |
