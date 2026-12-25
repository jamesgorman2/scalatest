# `--halt-on-failure`

Scale: feature.

## Summary

`scalatest/test` runs the tests of every selected test module, even after one has failed. On a large build, a developer who only needs to know that something is broken waits for every other test. `--halt-on-failure` makes `scalatest/test` start no further check, module's tests, test worker or waiting test class once it knows of a failure. It also makes the consolidated output show which modules and test classes did not start.

## Plan

[Plan: `--halt-on-failure`](https://github.com/jamesgorman2/scalatest/issues/455)

## Spec documents

- [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md) — how each kind of failure begins the halt, what consults the halt before starting work, how a fork group's queue is emptied, how the consolidation library records and shows what did not start, and how the halting logic is tested in memory.
- [TECHNICAL-DESIGN-DECISIONS.md](TECHNICAL-DESIGN-DECISIONS.md) — why the library reports the first failure, why the queue's files are deleted without locking, why Mill's evaluation gets a port, and why the plugin learns of a failed task from Mill's progress header.

## Scope

These terms are used throughout:

- `scalatest/test` *halts on failure* where it is given `--halt-on-failure`, or where the `ConsolidatedTest` module that runs it sets `.haltOnFailure`.
- The *halt* is what the first failure begins where `scalatest/test` halts on failure: from then on, `scalatest/test` starts no further checks or tests, and waits for what is running. A failed test begins the halt when its run reports it, not when its module ends.
- A *failure* is either of these:
  - anything that makes a node of the consolidated output fail, such as a failed or canceled test, an aborted suite, a test worker that dies, a module that does not compile, or a check that fails;
  - a check that finds a module that `scalatest/test` cannot run.
- A *check* is what `scalatest/test` does for each selected test module before any test starts, to find whether it can run the module. A check *fails* where it ends in an error, such as a dependency that does not resolve.
- A test class *waits* where its module's tests have started and no test worker has taken the class.
- *Not run* is the outcome of a test module, or of a test class of a module whose tests started, that the halt kept from starting. *Not run* is never a failure. It has a reason, which is *halt on failure*.

This feature creates or changes:

- **The command line.** `--halt-on-failure` is an argument of `scalatest/test`. It takes no value and goes before the `--` that starts the test arguments.
- **The argument value of a `ConsolidatedTest` module.** The method `.haltOnFailure` takes no value.
- **What starts after the halt.** Except as § Requirements states, no further check, module's tests, test worker or waiting test class starts. `scalatest/test` waits for whatever is already running, and then ends as it does without a halt.
- **The refusal of a module that `scalatest/test` cannot run.** Where `scalatest/test` halts on failure, the refusal names only the modules that `scalatest/test` checked.
- **The consolidated output.** The human-readable and JSON outputs show each module and each test class that is not run, with the reason. A test class that is not run is shown under its module by its fully qualified class name. The summary line counts such a test class only in the number of suites expected. The test classes of a module that is not run are not known, so the summary line does not count them.
- **The documentation.** `mill-plugin/README.md` describes `--halt-on-failure`, `.haltOnFailure` and the outcome *not run*, and no longer says without qualification that every selected module runs. `mill-plugin/JSON.md` and `mill-plugin/consolidated.schema.json` describe the outcome *not run* and its reason.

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
* `core.test` and `api.test` are each running one test class
* `core.test` and `api.test` each have another test class waiting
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
* `core.test` is running one test class
* `core.test` has another test class waiting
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

Goal: Priya, a developer, learns before any test starts that the check of a module has failed.

Journey test: no

* Priya's build has the test modules `api.test`, `core.test` and `web.test`
* Priya runs `scalatest/test` on all three modules, halting on failure
* `web.test` has not been checked
* The check of `api.test` fails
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
* The tests of one selected module have not started
* A test of another selected module fails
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
      Then the tests of `web.test` should not start

      Examples: What can fail
        | failure                                                           |
        | the check of `core.test` fails                                    |
        | `core.test` fails to compile                                      |
        | a test of `core.test` fails while another of its tests is running |
        | a test worker of `core.test` dies                                 |

    Scenario Outline: S-002 An outcome that is not a failure lets another module's tests start
      When <outcome>
      Then the tests of `web.test` should start

      Examples: Outcomes that are not failures
        | outcome                                            |
        | a run of `core.test` reports a test as pending     |
        | `core.test` ends with the outcome no tests matched |

  Rule: What is running at the halt finishes, and what is waiting does not start

    Background:
      Given Priya is running `scalatest/test` on `core.test` and `api.test`, halting on failure

    Scenario Outline: S-003 A test class that is running at the halt finishes
      Given `core.test` is running the test class `core.LedgerSpec`
      And `api.test` is running the test class `api.OrdersSpec`
      When a test of `core.LedgerSpec` fails
      Then <test class> should finish

      Examples: The failed test's own class, and a class of another module
        | test class        |
        | `core.LedgerSpec` |
        | `api.OrdersSpec`  |

    Scenario: S-004 A waiting test class of another running module does not start
      Given `api.test` is running the test class `api.OrdersSpec`
      And the test class `api.RefundsSpec` is waiting
      When a test of `core.test` fails
      Then `api.RefundsSpec` should not start

    Scenario: S-005 A waiting test class of the module that failed does not start
      Given `core.test` is running the test class `core.LedgerSpec`
      And the test class `core.StatementSpec` is waiting
      When a test of `core.LedgerSpec` fails
      Then `core.StatementSpec` should not start

    Scenario: S-006 A fork group without a running test worker does not start
      Given `api.test` has two fork groups
      And only the first fork group has a running test worker
      When a test of `core.test` fails
      Then no test worker of the second fork group should start

    Scenario: S-007 A running test worker that was given all its test classes at once runs them all
      Given `api.test` sets `testBatchFrameworkTasks`
      And the test worker of `api.test` was given the test classes `api.OrdersSpec` and `api.RefundsSpec`
      And the test worker is running `api.OrdersSpec`
      When a test of `core.test` fails
      Then `api.RefundsSpec` should finish

  Rule: The consolidated output shows what a halt kept from starting as not run

    Background:
      Given Priya is running `scalatest/test` on `core.test`, `api.test` and `web.test`, halting on failure

    Scenario: S-008 A module that a halt kept from starting is shown as not run
      Given the tests of `web.test` have not started
      When a test of `core.test` fails
      Then the consolidated output should show `web.test` as not run, with the reason halt on failure
      But the consolidated output should not show `web.test` as failed

    Scenario: S-009 A test class that a halt kept from starting is shown under its module as not run
      Given `api.test` is running the test class `api.OrdersSpec`
      And the test class `api.RefundsSpec` is waiting
      When a test of `core.test` fails
      Then the consolidated output should show `api.RefundsSpec` under `api.test` as not run, with the reason halt on failure

    Scenario: S-010 The failure of `scalatest/test` leaves out the modules that did not fail
      Given the test class `api.RefundsSpec` of `api.test` is waiting
      And the tests of `web.test` have not started
      When a test of `core.test` fails
      Then `scalatest/test` should fail, naming only `core.test`

    Scenario: S-018 A started module whose test classes were all waiting at the halt is not shown as failed
      Given the tests of `api.test` have started
      And every test class of `api.test` is waiting
      When a test of `core.test` fails
      Then the consolidated output should show every test class of `api.test` as not run
      But the consolidated output should not show `api.test` as failed

    Scenario: S-019 A test class that is not run counts only in the number of suites expected
      Given `core.test` is running its only test class, `core.LedgerSpec`
      And `api.test` is running the test class `api.OrdersSpec`
      And 3 more test classes of `api.test` are waiting
      When a test of `core.LedgerSpec` fails
      Then the summary line should count 2 of 5 suites as completed

  Rule: Halting on failure, `scalatest/test` refuses only the modules that it has checked

    Background:
      Given Priya is running `scalatest/test` on `api.test` and `tool.test`, halting on failure
      And `tool.test` tests with a release of ScalaTest that `scalatest/test` cannot run

    Scenario: S-011 An unchecked module that `scalatest/test` cannot run is shown as not run
      Given `tool.test` has not been checked
      When the check of `api.test` fails
      Then the consolidated output should show `tool.test` as not run, with the reason halt on failure

    Scenario: S-015 A check that finds a module `scalatest/test` cannot run stops the remaining checks
      Given `api.test` has not been checked
      When the check of `tool.test` finds that `scalatest/test` cannot run it
      Then `api.test` should not be checked

    Scenario: S-016 A checked module that `scalatest/test` cannot run is refused even where another check has failed
      Given the check of `tool.test` has found that `scalatest/test` cannot run it
      And the check of `api.test` is still running
      When the check of `api.test` fails
      Then `scalatest/test` should refuse `tool.test`
      But `scalatest/test` should not produce any consolidated output

  Rule: The user asks for the halt on the command line

    Scenario Outline: S-012 `--halt-on-failure` halts `scalatest/test` however often it is given
      Given Priya is running `scalatest/test` on `core.test` and `web.test`, having given `--halt-on-failure` <times>
      And the tests of `web.test` have not started
      When a test of `core.test` fails
      Then the tests of `web.test` should not start

      Examples: Once, and more than once
        | times |
        | once  |
        | twice |

    Scenario: S-017 Without `--halt-on-failure`, a failure lets another module's tests start
      Given Priya is running `scalatest/test` on `core.test` and `web.test` without `--halt-on-failure`
      And the tests of `web.test` have not started
      When a test of `core.test` fails
      Then the tests of `web.test` should start
```

```gherkin
# Test location: add to mill-plugin/plugin/millTest/src/org/scalatest/mill/ArgumentsSetByAModuleSpec.scala
Feature: Arguments of `scalatest/test` set by a module

  Rule: A `ConsolidatedTest` module can halt on failure

    Background:
      Given Priya is running the `ConsolidatedTest` module `integrationTests`
      And the tests of the selected module `web.it` have not started

    Scenario: S-013 A `ConsolidatedTest` module that halts on failure keeps another module's tests from starting
      Given `integrationTests` selects `core.it` and `web.it`
      And `integrationTests` halts on failure
      When a test of `core.it` fails
      Then the tests of `web.it` should not start

    Scenario Outline: S-014 A `ConsolidatedTest` module halts on failure where the argument value it starts from does
      Given the argument value `shared` selects `core.it` and `web.it`
      And `shared` halts on failure
      And `integrationTests` starts from `shared`, adding <addition>
      When a test of `core.it` fails
      Then the tests of `web.it` should not start

      Examples: What the module adds
        | addition           |
        | nothing            |
        | halting on failure |
```

### Journey coverage

| Journey | Step | Covered by |
|---|---|---|
| J-001 | Priya runs `scalatest/test`, halting on failure | S-012, S-017 |
| J-001 | A test in the running test class of `core.test` fails | S-001, S-002 |
| J-001 | The running test classes should finish | S-003, S-007 |
| J-001 | The waiting test classes should not start | S-004, S-005, S-006 |
| J-001 | The tests of `web.test` should not start | S-001 |
| J-001 | The results of the test classes that ran are shown | existing: `EveryModuleRunsSpec`, "A test of alpha.test fails and the JSON output cannot be written" |
| J-001 | Each waiting test class is shown as not run | S-009, S-018, S-019 |
| J-001 | `web.test` is shown as not run | S-008 |
| J-001 | `scalatest/test` should fail, naming only `core.test` | S-010 |
| J-002 | Priya runs `scalatest/test`, halting on failure | S-012 |
| J-002 | `api.test` fails to compile | S-001 |
| J-002 | The running test class of `core.test` should finish | S-003 |
| J-002 | The waiting test class of `core.test` should not start | S-004 |
| J-002 | The tests of `web.test` should not start | S-001 |
| J-002 | The results of the test class that ran are shown | existing: `EveryModuleRunsSpec`, "A test of alpha.test fails and the JSON output cannot be written" |
| J-002 | The compile failure of `api.test` is shown | existing: `EveryModuleRunsSpec`, "broken.test does not compile, flags --keep-going" |
| J-002 | The waiting test class of `core.test` is shown as not run | S-009 |
| J-002 | `web.test` is shown as not run | S-008 |
| J-002 | `scalatest/test` should fail, naming only `api.test` | S-010 |
| J-003 | Priya runs `scalatest/test`, halting on failure | S-012 |
| J-003 | The check of `api.test` fails | S-001, S-015, S-016 |
| J-003 | `web.test` should not be checked | S-011, S-015 |
| J-003 | The tests of `core.test` and `web.test` should not start | S-001 |
| J-003 | The failure of `api.test` is shown | existing: `EveryModuleRunsSpec`, "broken.test's tests cannot start: whose mvnDeps holds com.example::absent:0.0.1, which no repository the build uses holds" |
| J-003 | `core.test` and `web.test` are shown as not run | S-008, S-011 |
| J-003 | `scalatest/test` should fail, naming only `api.test` | S-010 |
| J-004 | Tomasz defines `integrationTests`, which halts on failure | S-013, S-014 |
| J-004 | Priya runs `integrationTests` | S-013 |
| J-004 | A test of another selected module fails | S-013 |
| J-004 | The tests of the module that has not started should not start | S-013 |
| J-004 | `integrationTests` should fail | existing: `ArgumentsSetByAModuleSpec`, "A suite matcher set by a `ConsolidatedTest` module that matches no test class fails the module" |

### Epic coverage

| Epic requirement | Covered by |
|---|---|
| R-055 | S-012, S-013, S-014 |
| R-056a | S-017 |
| R-126 | S-013, S-014 |
| R-185 | S-001, S-002, S-004, S-005, S-006, S-011, S-015, FR-001, FR-002 |
| R-186 | S-008, S-009, S-010, S-011, S-018, S-019, FR-002 |
| R-187 | S-003, S-007 |
| R-188 | S-009 |

## Requirements

- FR-001 Where Mill starts to compile a selected module after the halt, as Mill can do until the task that failed has ended, `scalatest/test` must not start that module's tests.
- FR-002 Where a waiting test class starts after the halt, because a test worker takes the class at the moment of the halt or because Windows does not let the class's file be deleted from Mill's queue, the consolidated output must show the class with its results and not as not run.
