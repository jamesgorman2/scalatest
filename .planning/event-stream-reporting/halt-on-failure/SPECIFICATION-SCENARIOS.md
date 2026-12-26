# `--halt-on-failure`: scenarios

Part of [SPECIFICATION.md](SPECIFICATION.md), whose § Scope defines the terms and whose § Journeys and § Requirements hold each `J-nnn` and `FR-nnn`.

## Scenarios

```gherkin
# Test location: create mill-plugin/plugin/millTest/src/org/scalatest/mill/HaltOnFailureSpec.scala
Feature: Halting on failure

  Rule: `scalatest/test` halts once it learns of a failure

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

  Rule: Once `scalatest/test` has halted, what is waiting does not start and what has not failed finishes

    Background:
      Given Priya is running `scalatest/test` on `core.test` and `api.test`, halting on failure

    Scenario Outline: S-003 A running test class that has not failed finishes
      Given `core.test` is running the test classes `core.LedgerSpec` and `core.InvoiceSpec`
      And `api.test` is running the test class `api.OrdersSpec`
      When a test of `core.LedgerSpec` fails
      Then <test class> should finish

      Examples: Another class of the failed test's module, and a class of another module
        | test class         |
        | `core.InvoiceSpec` |
        | `api.OrdersSpec`   |

    Scenario: S-004 A waiting test class of another running module does not start
      Given `api.test` is running the test class `api.OrdersSpec`
      And the test class `api.RefundsSpec` is waiting
      When a test of `core.test` fails
      Then `api.RefundsSpec` should not start

    Scenario: S-005 A waiting test class of the module that failed does not start
      Given `core.test` is running the test classes `core.LedgerSpec` and `core.InvoiceSpec`, each in a test worker of its own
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

  Rule: What `scalatest/test` reports once it has halted

    Background:
      Given Priya is running `scalatest/test` on `core.test`, `api.test` and `web.test`, halting on failure

    Scenario: S-008 A module that has not started when `scalatest/test` halts is shown as not run
      Given the tests of `web.test` have not started
      When a test of `core.test` fails
      Then the consolidated output should show `web.test` as not run, with the reason halt on failure
      But the consolidated output should not show `web.test` as failed

    Scenario: S-009 A test class that is waiting when `scalatest/test` halts is shown under its module as not run
      Given `api.test` is running the test class `api.OrdersSpec`
      And the test class `api.RefundsSpec` is waiting
      When a test of `core.test` fails
      Then the consolidated output should show `api.RefundsSpec` under `api.test` as not run, with the reason halt on failure

    Scenario Outline: S-031 A later test class of the test worker of a failed test class is shown once as not run
      Given the test worker that is running `core.LedgerSpec` <how it gets its test classes>
      And `core.StatementSpec` is the next test class of that test worker
      When a test of `core.LedgerSpec` fails
      Then the consolidated output should show `core.StatementSpec` once under `core.test` as not run, with the reason halt on failure

      Examples: Both ways a test worker gets its test classes
        | how it gets its test classes           |
        | takes its test classes one at a time   |
        | was given all its test classes at once |

    Scenario: S-010 The failure of `scalatest/test` leaves out the modules that did not fail
      Given the test class `api.RefundsSpec` of `api.test` is waiting
      And the tests of `web.test` have not started
      When a test of `core.test` fails
      Then `scalatest/test` should fail, naming only `core.test`

    Scenario: S-018 A started module whose test classes are all waiting when `scalatest/test` halts is not shown as failed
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

    Scenario: S-035 A nested suite that is not run counts only in the number of suites expected
      Given `core.test` is running its only test class, `core.LedgerSpec`
      And the only suite nested in `core.LedgerSpec`, `core.LedgerAuditSpec`, has not started
      And the tests of `api.test` and `web.test` have not started
      When a test of `core.LedgerSpec` fails
      Then the summary line should count 1 of 2 suites as completed

    Scenario Outline: S-027 What a failed test class has not started is shown as not run
      Given `core.test` is running the test class `core.LedgerSpec`
      And <node> of `core.LedgerSpec` has not started
      When a test of `core.LedgerSpec` fails
      Then the consolidated output should show <node> as not run, with the reason halt on failure
      But the consolidated output should not show <node> as failed

      Examples: What a test class can have left to start
        | node                                    |
        | the test `closes the ledger`            |
        | the scope `at the end of the year`      |
        | the nested suite `core.LedgerAuditSpec` |

    Scenario: S-028 A test that is not run counts only in the number of tests expected
      Given `core.test` is running the first of the 3 tests of its only test class, `core.LedgerSpec`
      And the tests of `api.test` and `web.test` have not started
      When that test of `core.LedgerSpec` fails
      Then the summary line should count 1 of 3 tests as run

    Scenario: S-029 A test left unrun in a test class that aborted is shown as aborted
      Given `core.test` is running the test class `core.LedgerSpec`
      And the test `closes the ledger` of `core.LedgerSpec` has not started
      When `core.LedgerSpec` aborts
      Then the consolidated output should show `closes the ledger` as aborted, with the reason not run

    Scenario: S-034 A test left unrun in a test class that ended before the failure is shown as aborted
      Given the test worker that is running `core.LedgerSpec` has finished `core.StatementSpec`
      And `core.StatementSpec` ended without running its test `prints a statement`
      When a test of `core.LedgerSpec` fails
      Then the consolidated output should show `prints a statement` as aborted, with the reason not run

    Scenario: S-030 The run of a failed test class is shown as stopped
      Given `core.test` is running the test class `core.LedgerSpec`
      When a test of `core.LedgerSpec` fails
      Then the consolidated output should show the run of `core.LedgerSpec` as stopped

  Rule: Halting on failure, `scalatest/test` checks no further module after a failure

    Background:
      Given Priya is running `scalatest/test` on `api.test` and `tool.test`, halting on failure
      And `tool.test` tests with a release of ScalaTest that `scalatest/test` cannot run

    Scenario: S-011 An unchecked module that `scalatest/test` cannot run is shown as not run
      Given `tool.test` has not been checked
      When the check of `api.test` fails
      Then the consolidated output should show `tool.test` as not run, with the reason halt on failure

    Scenario Outline: S-015 A check that gives a failure stops the remaining checks
      Given `api.test` has not been checked
      When the check of `tool.test` <failure>
      Then `api.test` should not be checked

      Examples: Both ways a check gives a failure
        | failure                                   |
        | finds that `scalatest/test` cannot run it |
        | ends in an error                          |

    Scenario: S-016 A checked module that `scalatest/test` cannot run is refused even where another check has failed
      Given the check of `tool.test` has found that `scalatest/test` cannot run it
      And the check of `api.test` is still running
      When the check of `api.test` fails
      Then `scalatest/test` should refuse `tool.test`, naming `api.test` as a module that cannot start
      But `scalatest/test` should not produce any consolidated output

    Scenario: S-033 A refusal leaves out an unchecked module that `scalatest/test` cannot run
      Given Priya has also selected `legacy.test`, which `scalatest/test` cannot run
      And `legacy.test` has not been checked
      When the check of `tool.test` finds that `scalatest/test` cannot run it
      Then `scalatest/test` should refuse `tool.test`
      But the refusal should not name `legacy.test`

  Rule: The user chooses whether `scalatest/test` halts on failure

    Scenario Outline: S-012 `scalatest/test` halts on failure however often the user asks for it
      Given Priya is running `scalatest/test` on `core.test` and `web.test`, having asked <times> for it to halt on failure
      And the tests of `web.test` have not started
      When a test of `core.test` fails
      Then the tests of `web.test` should not start

      Examples: Once, and more than once
        | times |
        | once  |
        | twice |

    Scenario: S-017 Not halting on failure, `scalatest/test` starts another module's tests after a failure
      Given Priya is running `scalatest/test` on `core.test` and `web.test` without halting on failure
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

    Scenario: S-036 A failed test fails a `ConsolidatedTest` module that halts on failure
      Given `integrationTests` selects `core.it` and `web.it`
      And `integrationTests` halts on failure
      When a test of `core.it` fails
      Then `integrationTests` should fail
```

```gherkin
# Test location: create dotty/scalatest-test/src/test/scala/org/scalatest/tools/WorkerHaltOnFailureSpec.scala
Feature: A test worker in which a test class fails

  Rule: Halting on failure, a test worker in which a test class has failed starts nothing more

    Background:
      Given Priya is running `scalatest/test` on `core.test`, halting on failure
      And `core.test` is running the test class `core.LedgerSpec`

    Scenario Outline: S-020 A test class that has failed starts no further tests
      Given the test `closes the ledger` of `core.LedgerSpec` has not started
      When <failure>
      Then `closes the ledger` should not start

      Examples: What makes a test class fail while it has tests left
        | failure                                    |
        | a test of `core.LedgerSpec` fails          |
        | a test of `core.LedgerSpec` is canceled    |
        | a suite nested in `core.LedgerSpec` aborts |

    Scenario: S-021 A pending test lets its test class start further tests
      Given the test `closes the ledger` of `core.LedgerSpec` has not started
      When a test of `core.LedgerSpec` is reported as pending
      Then `closes the ledger` should start

    Scenario Outline: S-022 A test that is running when its test class fails finishes
      Given `core.LedgerSpec` runs <tests> in parallel
      And the test `reads the ledger` of `core.LedgerSpec` is running
      When another test of `core.LedgerSpec` fails
      Then `reads the ledger` should finish

      Examples: Both ways of running a test class's tests in parallel
        | tests              |
        | its tests          |
        | asynchronous tests |

    Scenario: S-023 A test that is waiting for a thread when its test class fails does not start
      Given `core.LedgerSpec` runs its tests in parallel
      And the test `closes the ledger` of `core.LedgerSpec` is waiting for a thread
      When another test of `core.LedgerSpec` fails
      Then `closes the ledger` should not start

    Scenario Outline: S-026 A test worker in which a test class has failed starts no other test class
      Given the test worker that is running `core.LedgerSpec` <how it gets its test classes>
      And `core.StatementSpec` is the next test class of that test worker
      When a test of `core.LedgerSpec` fails
      Then `core.StatementSpec` should not start

      Examples: Both ways a test worker gets its test classes
        | how it gets its test classes           |
        | takes its test classes one at a time   |
        | was given all its test classes at once |

    Scenario: S-032 A test worker in which a test class has aborted starts no other test class
      Given `core.StatementSpec` is the next test class of the test worker that is running `core.LedgerSpec`
      When `core.LedgerSpec` aborts
      Then `core.StatementSpec` should not start

  Rule: Not halting on failure, a test class that has failed runs its remaining tests

    Scenario: S-025 Not halting on failure, a failed test lets its test class start further tests
      Given Priya is running `scalatest/test` on `core.test` without halting on failure
      And the test `closes the ledger` of `core.LedgerSpec` has not started
      When another test of `core.LedgerSpec` fails
      Then `closes the ledger` should start
```

### Journey coverage

| Journey | Step | Covered by |
|---|---|---|
| J-001 | Priya runs `scalatest/test`, halting on failure | S-012, S-017, S-025 |
| J-001 | A test in the running test class of `core.test` fails | S-001, S-002 |
| J-001 | The running test class of `core.test` should start no further tests | S-020, S-021, S-022, S-023 |
| J-001 | The running test class of `api.test` should finish | S-003, S-007 |
| J-001 | The waiting test classes should not start | S-004, S-005, S-006, S-026, S-032 |
| J-001 | The tests of `web.test` should not start | S-001 |
| J-001 | The results of the test classes that ran are shown | S-030; existing: `EveryModuleRunsSpec`, "A test of alpha.test fails and the JSON output cannot be written" |
| J-001 | The tests that the failed test class did not start are shown as not run | S-027, S-028, S-029, S-034, S-035 |
| J-001 | Each waiting test class is shown as not run | S-009, S-018, S-019, S-031 |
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
| J-003 | The check of `api.test` fails | S-001, S-015, S-016, S-033 |
| J-003 | `web.test` should not be checked | S-011, S-015 |
| J-003 | The tests of `core.test` and `web.test` should not start | S-001 |
| J-003 | The failure of `api.test` is shown | existing: `EveryModuleRunsSpec`, "broken.test's tests cannot start: whose mvnDeps holds com.example::absent:0.0.1, which no repository the build uses holds" |
| J-003 | `core.test` and `web.test` are shown as not run | S-008, S-011 |
| J-003 | `scalatest/test` should fail, naming only `api.test` | S-010 |
| J-004 | Tomasz defines `integrationTests`, which halts on failure | S-013, S-014 |
| J-004 | Priya runs `integrationTests` | S-013 |
| J-004 | A test of another selected module fails | S-013 |
| J-004 | The tests of the module that has not started should not start | S-013 |
| J-004 | `integrationTests` should fail | S-036 |

### Epic coverage

| Epic requirement | Covered by |
|---|---|
| R-055 | S-012, S-013, S-014 |
| R-056a | S-017 |
| R-126 | S-013, S-014, S-036 |
| R-185 | S-001, S-002, S-004, S-005, S-006, S-011, S-015, S-033, FR-001, FR-002 |
| R-186 | S-008, S-009, S-010, S-011, S-018, S-019, S-027, S-028, S-029, S-031, S-034, S-035, FR-002, FR-004, FR-007 |
| R-188 | S-009, S-031 |
| R-189 | S-030 |
| R-190 | S-003, S-007, S-016, S-022 |
| R-191 | S-020, S-021, S-023, S-025, S-026, S-032, FR-006 |
| R-192 | S-003, S-007 |
