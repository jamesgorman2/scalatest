# Failures that belong to no module

Scale: feature.

## Summary

Today, a root failure, such as the exception that Mill's evaluation of the selected modules' tests throws, escapes the test command. A test command that a root failure escapes writes no consolidated output, and Mill reports only that failure.

## Plan

[Plan: failures that belong to no module](https://github.com/jamesgorman2/scalatest/issues/288)

## Spec documents

- [../SPECIFICATION.md](../SPECIFICATION.md) — the epic's specification. The epic coverage table in § Acceptance criteria cites its requirements.
- [../ROADMAP.md](../ROADMAP.md) — the epic's roadmap. § Out of scope cites its features 8 and 20.
- [SPECIFICATION-DECISIONS.md](SPECIFICATION-DECISIONS.md) — the decisions behind this specification.
- [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md) — how this feature is built and how its acceptance criteria are tested.

Terms are defined in `.docs/ubiquitous-language.md`.

## Scope

- Attaching to the root each root failure that is a non-fatal exception, such as an exception thrown by Mill's evaluation of the selected modules' tests. The root's failure shows the thrown exception in the same form as a module's failure shows the error of a task that threw.
- Attaching to the root a failure naming a module, where Mill's evaluation of the selected modules' tests returns while that module's tests are still running.
- Not starting any selected test module's tests once a root failure occurs.
- Checking each selected test module for its own failure, and attaching that failure, separately from every other module. A module's own failure is the failure of a task of that module, such as resolving its dependencies, compiling it or running its tests.
- After a root failure, waiting until the tests of each selected test module whose tests started have ended, then writing the consolidated output to each output that the output arguments name. The consolidated output holds:
  - the root with its failure;
  - each selected test module whose tests never started and for which the test command reads no failure of its own, because the test command cannot read one or the module has none, holding a failure saying that its tests did not run, where the root failure occurred before the test command began attaching the modules' failures;
  - each selected test module whose tests never started and whose own failure the test command can read, such as the failure of resolving its dependencies, holding that failure and no failure saying that its tests did not run;
  - each selected test module whose tests started, holding the result of each of its tests and each failure attached to it, as when no root failure occurs. These failures include the error of the task that runs the module's tests, where that task throws after the root failure occurs.
- Failing the test command on a root failure.
- Each run's outcome in the human-readable and JSON outputs is unchanged by this feature.
- `mill-plugin/JSON.md` § Root states that the test command attaches each root failure to the root.
- A module's `contents` holds only run nodes: `mill-plugin/consolidated.schema.json` `$defs/module` no longer accepts test nodes there, and `mill-plugin/JSON.md` § Module no longer says it does.
- `mill-plugin/README.md` § Running the test command states that:
  - the test command attaches each root failure to the root;
  - where Mill's evaluation of the selected modules' tests returns while a module's tests are still running, the test command attaches to the root a failure naming that module;
  - the section's list of failures attached to a module includes the failure saying that a module's tests did not run;
  - Mill's report of a failing test command names the root where a failure is attached to the root;
  - no selected module's tests start once a root failure occurs;
  - a root failure is among the causes of a failing test command.

### Out of scope

- A failure before the consolidation starts, such as the exception that Mill's evaluation of the selected modules' check tasks throws.
- A failure as the consolidation ends or after it has ended, such as an exception that a writer of the consolidated output throws.
- A root failure after which the tests of a started module end without returning control to the test command, such as when Mill stops a started module's tests as Mill's evaluation throws.
- The outcome of a run that does not finish, that loses one of its processes, or that reports that it completed while a suite, scope or test opened in it has no closing event: [../ROADMAP.md](../ROADMAP.md) § 8. JVM runs that do not complete.
- Output captured against the root or a module outside a run: [../ROADMAP.md](../ROADMAP.md) § 20. Output that belongs to no run.
- Special handling of an interrupt, such as one from Ctrl-C.

## Constraints

- R-003 Mill 1.3.1 gives the failure of a module's compile, and of each other task that the module's tests depend on apart from resolving its dependencies, only in the return value of Mill's evaluation of the selected modules' tests (`mill.api.Evaluator.execute`, `com.lihaoyi::mill-core-api:1.3.1`). Where that evaluation throws, the test command cannot read such a failure, and attaches no such failure to the module.

## Limits

### A root failure is attached to the root

- R-002 Where an exception is thrown between just after the consolidation starts and the consolidation's end, which comes just before the test command writes the consolidated output, and the exception cannot be attributed to a module, a run or a test:
  - where the exception is non-fatal, as `scala.util.control.NonFatal` defines non-fatal, and is not thrown as the test command attaches a failure to the root, the test command attaches the exception to the root;
  - otherwise, the exception escapes the test command, and the test command writes no consolidated output.

## Acceptance criteria

```gherkin
Feature: Failures attached to the root
  The root is the node of the consolidated output that stands for the test command as a whole. The root contains the test command's modules.
  A root failure is an exception that the test command captures while the consolidation is open, and that cannot be attributed to a module, a run or a test.
  Mill's evaluation of the selected modules' tests returning while a module's tests are still running is also a root failure.
  An example of a root failure is the exception that Mill's evaluation of the selected modules' tests throws.

  Background:
    Given the build has the JVM test module `core.test`

  Rule: A root failure is attached to the root

    Scenario: AC-001 The exception that Mill's evaluation throws is attached to the root
      Given Priya is running the test command on `core.test`
      When Mill's evaluation of the selected modules' tests throws an exception with the message `evaluator lost`
      Then the root should have a failure attached that shows `evaluator lost`

    Scenario: AC-022 A fatal error that Mill's evaluation throws leaves no consolidated output
      Given Priya is running the test command on `core.test`
      When Mill's evaluation of the selected modules' tests throws an out-of-memory error
      Then the test command should write no consolidated output

  Rule: Where Mill's evaluation returns while a module's tests are still running, a failure naming that module is attached to the root

    Scenario: AC-026 A module whose tests are still running when Mill's evaluation returns is named in the root's failure
      Given Priya is running the test command on `core.test`
      And the tests of `core.test` are running
      When Mill's evaluation of the selected modules' tests returns
      Then the root should have a failure attached that names `core.test`

  Rule: The root has the outcome aborted when a failure is attached to it, and no outcome otherwise

    Scenario: AC-002 The root with a failure attached has the outcome aborted
      Given the root has a failure attached
      When the test command ends
      Then the root should have the outcome aborted

    Scenario: AC-003 The root has no outcome when only a module has a failure attached
      Given `core.test` has a failure attached that shows the error of compiling it
      And the root has no failure attached
      When the test command ends
      Then the root should have no outcome

  Rule: The human-readable output shows the root as aborted when a failure is attached to it

    Scenario: AC-004 The human-readable output shows the root with a failure attached as aborted
      Given the root has a failure attached
      When the test command ends
      Then the human-readable output should show the root as aborted

  Rule: After a root failure, each test of a module whose tests started has an outcome
    A test of a module whose tests started has an outcome whether the test ended before the root failure or was still running when the root failure occurred.

    Scenario: AC-005 A test still running at a root failure has an outcome
      Given `core.test` has the test `pushes`, which succeeds
      And Priya is running the test command on `core.test`
      And `pushes` is running
      When Mill's evaluation of the selected modules' tests throws an exception
      Then `pushes` should have the outcome succeeded

  Rule: A failure attached to a module after a root failure is kept

    Scenario: AC-017 A failure of discovery after a root failure is attached to the module
      Given Priya is running the test command on `core.test`
      And the tests of `core.test` have started
      And Mill's evaluation of the selected modules' tests has thrown an exception
      When Mill's test discovery for `core.test` throws an exception with the message `discovery broke`
      Then `core.test` should have a failure attached that shows `discovery broke`

  Rule: The root ends once the tests of every module whose tests started have ended

    Scenario: AC-016 The root ends after a test that was still running at a root failure
      Given Priya is running the test command on `core.test`
      And the test `pushes` of `core.test` is running
      When Mill's evaluation of the selected modules' tests throws an exception
      Then the root's end time should be no earlier than the end time of `pushes`

  Rule: No module's tests start after a root failure

    Scenario: AC-014 A module whose tests have not started at a root failure runs none of them
      Given the build has the JVM test module `api.test`
      And Priya is running the test command on `core.test` and `api.test`
      And the tests of `api.test` have not started
      When Mill's evaluation of the selected modules' tests throws an exception
      Then `api.test` should have no run

  Rule: After a root failure, each module has its own failure attached where the test command can read it
    The test command can always read the failure of resolving a module's dependencies.

    Scenario: AC-012 A module whose dependencies failed to resolve has that failure attached after a root failure
      Given the build has the JVM test module `api.test`
      And `api.test` fails to resolve its dependencies
      And Priya is running the test command on `core.test` and `api.test`
      When Mill's evaluation of the selected modules' tests throws an exception
      Then `api.test` should have a failure attached that shows the error of resolving its dependencies

  Rule: A root failure while the test command checks one module for its own failure does not stop the test command attaching the other modules' failures

    Scenario: AC-020 A module's compile failure is attached though checking another module for its own failure throws
      Given the build has the JVM test module `api.test`
      And `core.test` fails to compile
      And Priya is running the test command on `core.test` and `api.test`
      When Mill throws an exception while the test command checks `api.test` for its own failure
      Then `core.test` should have a failure attached that shows the error of compiling it

  Rule: After a root failure, a module has a failure saying that its tests did not run only when its tests never started and it has no failure of its own attached
    A root failure that occurs while the test command attaches the modules' failures, once their tests have ended, gives no module a failure saying that its tests did not run.

    Scenario: AC-007 A module whose tests have not started at a root failure has a failure saying they did not run
      Given the build has the JVM test module `api.test`
      And Priya is running the test command on `core.test` and `api.test`
      And the tests of `api.test` have not started
      When Mill's evaluation of the selected modules' tests throws an exception
      Then `api.test` should have a failure attached that says its tests did not run

    Scenario: AC-011 A module whose tests ended before a root failure has no failure saying they did not run
      Given Priya is running the test command on `core.test`
      And the tests of `core.test` have ended
      When Mill's evaluation of the selected modules' tests throws an exception
      Then `core.test` should have no failure attached that says its tests did not run

    Scenario: AC-021 A module whose dependencies failed to resolve has no failure saying its tests did not run
      Given the build has the JVM test module `api.test`
      And `api.test` fails to resolve its dependencies
      And Priya is running the test command on `core.test` and `api.test`
      When Mill's evaluation of the selected modules' tests throws an exception
      Then `api.test` should have no failure attached that says its tests did not run

    Scenario: AC-027 A module that fails to compile has a failure saying its tests did not run when Mill's evaluation throws
      Given `core.test` fails to compile
      And Priya is running the test command on `core.test`
      When Mill's evaluation of the selected modules' tests throws an exception
      Then `core.test` should have a failure attached that says its tests did not run

  Rule: Mill's report that the test command failed names the root only when a failure is attached to it
    Where every `-fH` and `-fJ` file is written, Mill's report names the root whenever a failure is attached to the root.
    Where an `-fH` or `-fJ` file cannot be written, Mill's report names each file that cannot be written, and does not name the root.

    Scenario: AC-008 Mill's report of the failed test command names the failed root
      Given Priya is running the test command on `core.test`
      When Mill's evaluation of the selected modules' tests throws an exception
      Then Mill's report that the test command failed should name the root as failed

    Scenario: AC-009 Mill's report of a failed module leaves out the root
      Given `core.test` fails to compile
      When Priya runs the test command on `core.test`
      Then Mill's report that the test command failed should not name the root
```

```gherkin
Feature: The outcomes of modules and runs
  A module of the consolidated output stands for one selected test module, and contains the runs of that module's tests.
  A run is one ScalaTest execution of tests, such as the execution of the tests in one test-worker JVM.
  An outcome says how a node of the consolidated output ended.

  Background:
    Given the build has the JVM test module `core.test`

  Rule: A module has the outcome aborted when a failure is attached to it, and no outcome otherwise

    Scenario: AC-015 A module with a failure attached has the outcome aborted
      Given `core.test` has a failure attached that says its tests did not run
      When the test command ends
      Then `core.test` should have the outcome aborted

    Scenario: AC-025 A module has no outcome when only the root has a failure attached
      Given the root has a failure attached
      And `core.test` has no failure attached
      When the test command ends
      Then `core.test` should have no outcome

  Rule: A run has an outcome only when it aborted or stopped
    A run that aborted has the outcome aborted.
    A run that stopped has the outcome stopped.
    A run that completed has no outcome.

    Scenario: AC-023 A stopped run has the outcome stopped
      Given the run of `core.test` has stopped
      When the test command ends
      Then the run of `core.test` should have the outcome stopped

    Scenario: AC-024 A completed run has no outcome
      Given the run of `core.test` has completed
      When the test command ends
      Then the run of `core.test` should have no outcome
```

Each requirement of this specification, with the criteria that cover it:

| Requirement | Criteria       |
|-------------|----------------|
| R-002       | AC-001, AC-022 |
| R-003       | AC-020, AC-027 |

Each epic requirement this feature addresses, with the criteria and requirements that address it:

| Epic requirement             | Criteria and requirements                                     |
|------------------------------|---------------------------------------------------------------|
| `../SPECIFICATION.md` R-072b | AC-001, AC-007, AC-012, AC-017, AC-020, AC-026, AC-027, R-002 |
| `../SPECIFICATION.md` R-098a | AC-005                                                        |
| `../SPECIFICATION.md` R-098d | AC-023, AC-024                                                |
| `../SPECIFICATION.md` R-098e | AC-015, AC-025                                                |
| `../SPECIFICATION.md` R-098f | AC-002, AC-003                                                |
| `../SPECIFICATION.md` R-137  | AC-008                                                        |
| `../SPECIFICATION.md` R-143  | AC-004                                                        |
