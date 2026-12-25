# `--halt-on-failure`

Scale: feature.

## Summary

`scalatest/test` runs the tests of every selected test module, even after one has failed. On a large build, a developer who only needs to know that something is broken waits for every other test. `--halt-on-failure` makes `scalatest/test` start nothing more once it knows of a failure, and makes the consolidated output show what it therefore did not run.

## Plan

[Plan: `--halt-on-failure`](https://github.com/jamesgorman2/scalatest/issues/455)

## Spec documents

- [SPECIFICATION-DECISIONS.md](SPECIFICATION-DECISIONS.md) — why a halt reaches the test classes of running modules, why what a halt keeps from starting is not a failure, and why a halt can leave a module unchecked.
- [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md) — how the first failure is noticed, what consults it before starting work, how a fork group's queue is emptied, how the consolidation library records what did not run, and how the halting logic is tested in memory.
- [TECHNICAL-DESIGN-DECISIONS.md](TECHNICAL-DESIGN-DECISIONS.md) — why the library reports the first failure, why the queue's files are deleted without locking, and why Mill's evaluation gets a port.

## Scope

These terms are used throughout:

- `scalatest/test` *halts on failure* where it is given `--halt-on-failure`, or where the `ConsolidatedTest` module that runs it sets the same.
- The *halt* is the moment at which `scalatest/test`, halting on failure, is first told of a failure. A failure is anything that makes a node of the consolidated output fail, such as a failed or canceled test, an aborted suite, a test worker that dies, a module that does not compile, or a check that fails. A failed test causes the halt when its run reports it, not when its module ends.
- A *check* is what `scalatest/test` does for each selected test module before any test starts, to find whether it can run the module.
- A test class *waits* where its module's tests have started and no test worker has taken the class.
- *Not run* is the outcome of a test module or test class that was never started. *Not run* is never a failure. It has a reason, and *halt on failure* is the reason this feature adds.

This feature creates or changes:

- **The command line.** `--halt-on-failure` is an argument of `scalatest/test`. It takes no value and goes before the `--` that starts the test arguments.
- **The argument value of a `ConsolidatedTest` module.** The method `.haltOnFailure` takes no value. It has no one-letter form, and no method undoes it.
- **What starts after the halt.** No further check, module's tests, test worker or waiting test class starts. `scalatest/test` waits for whatever is already running, and then ends as it does without a halt.
- **The consolidated output.** The human-readable and JSON outputs show each module and each waiting test class that the halt kept from starting as not run, with the reason. A waiting test class is shown under its module by its fully qualified class name.
- **The documentation.** `mill-plugin/README.md` describes `--halt-on-failure`, `.haltOnFailure` and the outcome *not run*, and no longer says without qualification that every selected module runs. `mill-plugin/JSON.md` and `mill-plugin/consolidated.schema.json` describe the outcome *not run* and its reason.

Two limits come from Mill:

- Mill may start compiling another selected module after the halt, until the task that failed has ended. That module's tests do not start.
- A test worker of a module that sets `testBatchFrameworkTasks` is given all its test classes when it starts, so a worker that is running at the halt runs every one of them.

### Out of scope

- A fatal error in Mill's own JVM, such as an `OutOfMemoryError` in a compile. It ends `scalatest/test` as it does without `--halt-on-failure`.
- Nodes that did not start for any reason other than the halt, and nodes that started and did not finish. How the consolidated output shows them does not change.
- Stopping a test class that is already running.
- Adding `--halt-on-failure` to a `mill` command that names a `ConsolidatedTest` module. Such a command takes no further argument.

## Journeys

### J-001 A failed test halts the rest of `scalatest/test`

Goal: Priya, a developer, learns of a failure without waiting for the tests that have not started.

Journey test: yes, complex: the outcome depends on what several modules and their test workers are doing when the test fails.

Test location: create mill-plugin/plugin/millTest/src/org/scalatest/mill/HaltOnFailureJourneySpec.scala

* Priya's build has the test modules `core.test`, `api.test` and `web.test`
* Priya runs `scalatest/test` on all three modules, halting on failure
* `core.test` and `api.test` are each running one test class and have another waiting
* `web.test` has not started
* A test in the running test class of `core.test` fails
* The running test classes of `core.test` and `api.test` should finish
* The waiting test classes should not start
* The tests of `web.test` should not start
* The consolidated output should show the results of the test classes that ran
* The consolidated output should show each waiting test class as not run
* The consolidated output should show `web.test` as not run
* `scalatest/test` should fail, naming only `core.test`

### J-002 A module that does not compile halts the rest of `scalatest/test`

Goal: Priya, a developer, learns that a module does not compile without waiting for the tests that have not started.

Journey test: yes, complex: the failure comes from a module whose tests never start, while another module's test workers are running.

Test location: create mill-plugin/plugin/millTest/src/org/scalatest/mill/HaltOnFailureJourneySpec.scala

* Priya's build has the test modules `core.test`, `api.test` and `web.test`
* Priya runs `scalatest/test` on all three modules, halting on failure
* `core.test` is running one test class and has another waiting
* `web.test` has not started
* `api.test` fails to compile
* The running test class of `core.test` should finish
* The waiting test class of `core.test` should not start
* The tests of `web.test` should not start
* The consolidated output should show the results of the test class that ran
* The consolidated output should show the compile failure of `api.test`
* The consolidated output should show the waiting test class of `core.test` as not run
* The consolidated output should show `web.test` as not run
* `scalatest/test` should fail, naming only `api.test`

### J-003 A failed check stops every module's tests

Goal: Priya, a developer, learns that a module cannot be checked before any test has started.

Journey test: no

* Priya's build has the test modules `api.test`, `core.test` and `web.test`
* Priya runs `scalatest/test` on all three modules, halting on failure
* The check of `api.test` fails before `web.test` has been checked
* `web.test` should not be checked
* The tests of `core.test` and `web.test` should not start
* The consolidated output should show the failure of `api.test`
* The consolidated output should show `core.test` and `web.test` as not run
* `scalatest/test` should fail, naming only `api.test`

### J-004 A build author makes a kind of test run halt on failure

Goal: Tomasz, a build author, makes the integration tests halt on failure for everyone who runs them.

Journey test: no

* Tomasz defines the `ConsolidatedTest` module `integrationTests`, which halts on failure
* Priya runs `integrationTests`
* A test of one selected module fails before another selected module has started
* The tests of the module that has not started should not start
* `integrationTests` should fail

## Scenarios

```gherkin
# Test location: create mill-plugin/plugin/millTest/src/org/scalatest/mill/HaltOnFailureSpec.scala
Feature: Halting on failure

  Rule: The first failure that `scalatest/test` is told of halts it

    Background:
      Given Priya is running `scalatest/test` on `core.test` and `web.test`, halting on failure
      And the tests of `web.test` have not started

    Scenario Outline: S-001 A failure of any kind keeps another module's tests from starting
      When <failure>
      Then the tests of `web.test` should not run

      Examples: What can fail
        | failure                                                           |
        | the check of `core.test` fails                                    |
        | `core.test` fails to compile                                      |
        | a test of `core.test` fails while another of its tests is running |
        | a test worker of `core.test` dies                                 |

    Scenario Outline: S-002 An outcome that is not a failure lets another module's tests start
      When <outcome>
      Then the tests of `web.test` should run

      Examples: Outcomes that are not failures
        | outcome                                         |
        | a test of `core.test` is reported as pending    |
        | `core.test` ends with the outcome no tests matched |

  Rule: What is running at the halt finishes, and what is waiting does not start

    Background:
      Given Priya is running `scalatest/test` on `core.test` and `api.test`, halting on failure

    Scenario: S-003 A test class that is running at the halt finishes
      Given `api.test` is running the test class `api.OrdersSpec`
      When a test of `core.test` fails
      Then every test of `api.OrdersSpec` should run

    Scenario: S-004 A waiting test class of another running module does not start
      Given `api.test` is running the test class `api.OrdersSpec`
      And the test class `api.RefundsSpec` is waiting
      When a test of `core.test` fails
      Then the tests of `api.RefundsSpec` should not run

    Scenario: S-005 A waiting test class of the module that failed does not start
      Given `core.test` is running the test class `core.LedgerSpec`
      And the test class `core.StatementSpec` is waiting
      When a test of `core.LedgerSpec` fails
      Then the tests of `core.StatementSpec` should not run

    Scenario: S-006 A fork group without a running test worker does not start
      Given `api.test` has two fork groups
      And only the first fork group has a running test worker
      When a test of `core.test` fails
      Then no test worker of the second fork group should start

    Scenario: S-007 A running test worker that was given all its test classes at once runs them all
      Given `api.test` sets `testBatchFrameworkTasks`
      And its test worker is running `api.OrdersSpec`, the first of the test classes `api.OrdersSpec` and `api.RefundsSpec`
      When a test of `core.test` fails
      Then every test of `api.RefundsSpec` should run

  Rule: The consolidated output shows what a halt kept from starting as not run

    Background:
      Given Priya is running `scalatest/test` on `core.test`, `api.test` and `web.test`, halting on failure
      And `api.test` is running the test class `api.OrdersSpec`
      And the test class `api.RefundsSpec` is waiting
      And the tests of `web.test` have not started

    Scenario: S-008 A module that a halt kept from starting is shown as not run
      When a test of `core.test` fails
      Then the consolidated output should show `web.test` as not run, with the reason halt on failure
      But the consolidated output should not show `web.test` as failed

    Scenario: S-009 A test class that a halt kept from starting is shown under its module as not run
      When a test of `core.test` fails
      Then the consolidated output should show `api.RefundsSpec` under `api.test` as not run, with the reason halt on failure
      But the consolidated output should not show `api.test` as failed

    Scenario: S-010 The failure of `scalatest/test` leaves out the modules that did not fail
      When a test of `core.test` fails
      Then `scalatest/test` should fail, naming `core.test`
      But the failure should not name `api.test`
      And the failure should not name `web.test`

  Rule: A module that a halt left unchecked is not refused

    Scenario: S-011 An unchecked module that `scalatest/test` cannot run is shown as not run
      Given Priya is running `scalatest/test` on `api.test` and `tool.test`, halting on failure
      And `tool.test` tests with a release of ScalaTest that `scalatest/test` cannot run
      And `tool.test` has not been checked
      When the check of `api.test` fails
      Then the consolidated output should show `tool.test` as not run, with the reason halt on failure

  Rule: The user asks for the halt on the command line

    Scenario Outline: S-012 `--halt-on-failure` halts `scalatest/test` however often it is given
      Given the build has the test modules `core.test` and `web.test`
      And a test of `core.test` fails before the tests of `web.test` start
      When Priya runs `scalatest/test` on both modules, giving `--halt-on-failure` <times>
      Then the tests of `web.test` should not run

      Examples: Once, and more than once
        | times |
        | once  |
        | twice |
```

```gherkin
# Test location: add to mill-plugin/plugin/millTest/src/org/scalatest/mill/ArgumentsSetByAModuleSpec.scala
Feature: Arguments of `scalatest/test` set by a module

  Rule: A `ConsolidatedTest` module can halt on failure

    Background:
      Given the build has the test modules `core.it` and `web.it`
      And a test of `core.it` fails before the tests of `web.it` start

    Scenario: S-013 A `ConsolidatedTest` module that halts on failure keeps another module's tests from starting
      Given the `ConsolidatedTest` module `integrationTests` selects `core.it` and `web.it`
      And `integrationTests` halts on failure
      When Priya runs the `ConsolidatedTest` module `integrationTests`
      Then the tests of `web.it` should not run

    Scenario: S-014 A `ConsolidatedTest` module halts on failure where the argument value it starts from does
      Given the argument value `shared` selects `core.it` and `web.it`
      And `shared` halts on failure
      And the `ConsolidatedTest` module `integrationTests` starts from `shared`
      When Priya runs the `ConsolidatedTest` module `integrationTests`
      Then the tests of `web.it` should not run
```

### Journey coverage

| Journey | Step | Covered by |
|---|---|---|
| J-001 | Priya runs `scalatest/test`, halting on failure | S-012 |
| J-001 | A test in the running test class of `core.test` fails | S-001 |
| J-001 | The running test classes should finish | S-003, S-007 |
| J-001 | The waiting test classes should not start | S-004, S-005, S-006 |
| J-001 | The tests of `web.test` should not start | S-001, S-002 |
| J-001 | The results of the test classes that ran are shown | existing: `EveryModuleRunsSpec`, "A test of alpha.test fails and the JSON output cannot be written" |
| J-001 | Each waiting test class is shown as not run | S-009 |
| J-001 | `web.test` is shown as not run | S-008 |
| J-001 | `scalatest/test` should fail, naming only `core.test` | S-010 |
| J-002 | `api.test` fails to compile | S-001 |
| J-002 | The running test class should finish, and the waiting one should not start | S-003, S-004 |
| J-002 | The compile failure is shown | existing: `EveryModuleRunsSpec`, "broken.test does not compile, flags --keep-going" |
| J-002 | What did not start is shown as not run | S-008, S-009 |
| J-002 | `scalatest/test` should fail, naming only `api.test` | S-010 |
| J-003 | The check of `api.test` fails before `web.test` has been checked | S-001, S-011 |
| J-003 | No module's tests should start | S-001 |
| J-003 | The failure of `api.test` is shown | existing: `EveryModuleRunsSpec`, "broken.test's tests cannot start: …" |
| J-003 | `core.test` and `web.test` are shown as not run | S-008, S-011 |
| J-003 | `scalatest/test` should fail, naming only `api.test` | S-010 |
| J-004 | Tomasz defines `integrationTests`, which halts on failure | S-013, S-014 |
| J-004 | Priya runs `integrationTests`, and a test fails | S-013 |
| J-004 | The module that has not started should not start | S-013 |
| J-004 | `integrationTests` should fail | S-010 |

### Epic coverage

| Epic requirement | Covered by |
|---|---|
| R-055 | S-012, S-013, S-014 |
| R-056a | S-001, S-002 |
| R-126 | S-013, S-014 |
| R-185 | S-001, S-002, S-003, S-004, S-005, S-006, S-007, S-011 |
| R-186 | S-008, S-009, S-010, S-011 |
