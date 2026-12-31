# JVM runs that do not complete: scenarios

Part of [SPECIFICATION.md](SPECIFICATION.md), whose § Scope defines the terms and whose § Journeys holds each `J-nnn`. [SPECIFICATION-COVERAGE.md](SPECIFICATION-COVERAGE.md) gives what each scenario covers.

## Scenarios

```gherkin
# Test location: create dotty/consolidation/src/test/scala/org/scalatest/consolidation/UnfinishedNodesSpec.scala
Feature: Outcomes of what a run did not finish

  Rule: What ran without a reported end is incomplete

    Scenario Outline: S-001 A test without a reported end is aborted with the reason incomplete
      Given the test "exits" of `LedgerSuite` is running
      When <event>
      Then the consolidated output should show "exits" as aborted, with the reason incomplete

      Examples: What can leave a test without a reported end
        | event                                |
        | the process of its run dies          |
        | `LedgerSuite` aborts                 |
        | its run completes                    |
        | `scalatest/test` ends before its run |

    Scenario Outline: S-002 What contains a running test is incomplete after the process dies
      Given `LedgerSuite` is running a test in its scope "at the end of the year"
      When the process of its run dies
      Then the consolidated output should show <node> as aborted, with the reason incomplete

      Examples: What can contain a running test
        | node                               |
        | the scope "at the end of the year" |
        | the suite `LedgerSuite`            |

    Scenario: S-003 A suite whose `run` method was called directly is incomplete
      Given a test of `LedgerSuite` called the `run` method of the suite `AuditSuite` directly
      And a test of `AuditSuite` ran
      When the run completes
      Then the consolidated output should show `AuditSuite` as aborted, with the reason incomplete

    Scenario: S-005 A suite that reports that it aborted keeps its own error
      Given the test "overflows" of `LedgerSuite` is running
      When `LedgerSuite` aborts with a `StackOverflowError`
      Then the consolidated output should show `LedgerSuite` as aborted with the `StackOverflowError`
      But the consolidated output should not give `LedgerSuite` the reason incomplete

  Rule: What a failure or a stop kept from starting is not run

    Scenario Outline: S-006 What had not started when the process died is shown as not run
      Given the test "exits" of `LedgerSuite` is running
      And <node> of `LedgerSuite` has not started
      When the process of its run dies
      Then the consolidated output should show <node> as not run, with the reason could not start
      But the consolidated output should not show <node> as failed

      Examples: What a test class can have left to start
        | node                               |
        | the test "closes"                  |
        | the scope "at the end of the year" |
        | the nested suite `AuditSuite`      |

    Scenario Outline: S-007 A test that a failure kept from starting is shown with the reason could not start
      Given the test "closes" of `LedgerSuite` has not started
      When <failure>
      Then the consolidated output should show "closes" as not run, with the reason could not start

      Examples: What can keep a test from starting while its process is alive
        | failure                                               |
        | `LedgerSuite` aborts in `beforeAll`                   |
        | the run of `LedgerSuite` aborts                       |
        | `scalatest/test` ends before the run of `LedgerSuite` |

    Scenario: S-008 A test that a stopped run left is shown with the reason run stopped
      Given `LedgerSuite` has asked its run to stop after the test "opens"
      And the test "closes" of `LedgerSuite` has not started
      When the run stops
      Then the consolidated output should show "closes" as not run, with the reason run stopped
      But the consolidated output should not show "closes" as failed

  Rule: What a suite skipped is a failure

    Scenario Outline: S-009 A test that its own suite skipped is aborted, whatever happens to its run later
      Given `LedgerSuite` has completed without running its test "closes"
      When <event>
      Then the consolidated output should show "closes" as aborted, with the reason not run

      Examples: What can happen to the run after the suite has ended
        | event                                             |
        | the process of the run dies during `InvoiceSuite` |
        | `InvoiceSuite` stops the run                      |
        | the test worker dies after the run completes      |
```

```gherkin
# Test location: create mill-plugin/plugin/millTest/src/org/scalatest/mill/TestClassesInTheConsolidatedOutputSpec.scala
Feature: Test classes in the consolidated output

  Rule: A test class that a run started on is shown in that run

    Scenario: S-010 A test class that ends its process as its suite is built is shown as incomplete
      Given a run of `samples` has started on `LedgerSuite`
      And the run has not reported a suite of `LedgerSuite`
      When the test worker dies
      Then the consolidated output should show `LedgerSuite` in that run as aborted, with the reason incomplete

    Scenario: S-011 A test class without a reported suite is shown in order of name among the run's suites
      Given a run of `samples` has finished `LedgerSuite` and then `AuditSuite`
      And the run has started on `samples.InvoiceSuite`, without reporting a suite of it
      When the test worker dies
      Then the consolidated output should show `AuditSuite`, `LedgerSuite` and `samples.InvoiceSuite` in that run, in that order

    Scenario: S-012 A test class that runs in a wrapper suite is shown only as the wrapper suite
      Given a run of `samples` has started on `LedgerSuite`, which has the annotation `@WrapWith`
      And the run has reported the wrapper suite of `LedgerSuite`, `RetryingSuite`
      When the test worker dies
      Then the consolidated output should show `RetryingSuite` in that run
      But the consolidated output should not show `LedgerSuite`

  Rule: A test class that no run ran is shown directly under its module

    Scenario Outline: S-013 A test class that a failure kept from starting is shown with the reason could not start
      Given no run of `samples` has started on `InvoiceSuite`
      When <failure>
      Then the consolidated output should show `InvoiceSuite` directly under `samples` as not run, with the reason could not start
      But the consolidated output should not show `InvoiceSuite` as failed

      Examples: What can keep a test class from starting
        | failure                                                                                  |
        | the test worker that took `InvoiceSuite` from the queue dies                             |
        | the test worker that received every test class of `samples` at once dies                 |
        | the last test worker of `samples` dies, leaving `InvoiceSuite` in the queue              |
        | the process of the test worker that took `InvoiceSuite` ends before its run starts       |
        | Mill cannot start the test worker of `InvoiceSuite`                                      |
        | `samples` fails before it starts a test worker, as two of its fork groups share a folder |
        | the files of the fork group of `InvoiceSuite` cannot be written                          |
        | an error in Mill's process ends `samples` before the run of its test worker ends         |

    Scenario Outline: S-014 A test class that a stopped run did not start on is shown with the reason run stopped
      Given the test worker of `samples` <how it gets its test classes>
      And `InvoiceSuite` is the next test class of that test worker
      When `LedgerSuite` stops the run
      Then the consolidated output should show `InvoiceSuite` directly under `samples` as not run, with the reason run stopped
      But the consolidated output should not show `InvoiceSuite` as failed

      Examples: Both ways a test worker gets its test classes
        | how it gets its test classes          |
        | takes its test classes one at a time  |
        | received all its test classes at once |

    Scenario: S-015 A test class that a completed run did not start on is not shown
      Given the test worker of `samples` received `LedgerSuite` and `InvoiceSuite` at once
      And `InvoiceSuite` has the annotation `@DoNotDiscover`
      When the run completes, with every test of `LedgerSuite` succeeded
      Then the consolidated output should not show `InvoiceSuite`
      And the test command should succeed

  Rule: A test class that cannot be accounted for fails its module

    Scenario: S-034 A test class that cannot be accounted for is named in a failure of its module
      Given a test worker of `samples` has taken `InvoiceSuite`
      And the claim files of that test worker cannot be read
      When the test worker dies before its run starts on `InvoiceSuite`
      Then the consolidated output should show a failure of `samples` that names `InvoiceSuite`
      But the consolidated output should not show `InvoiceSuite` as not run

  Rule: A test class that could not start fails its module where nothing else has failed

    Scenario: S-038 A test class that no test worker took is named in a failure of its module
      Given every test of `samples` that has run has succeeded
      When the last test worker of `samples` ends normally, leaving `InvoiceSuite` in the queue
      Then the consolidated output should show a failure of `samples` that names `InvoiceSuite`
      And the consolidated output should show `InvoiceSuite` directly under `samples` as not run, with the reason could not start

    Scenario: S-039 A test class that no test worker took is not named in a failure of a module that has already failed
      Given a test of `LedgerSuite` in `samples` has failed
      When the last test worker of `samples` ends normally, leaving `InvoiceSuite` in the queue
      Then the consolidated output should show `InvoiceSuite` directly under `samples` as not run, with the reason could not start
      But the consolidated output should not show a failure of `samples` that names `InvoiceSuite`

  Rule: A run that ran none of its test classes is shown

    Scenario: S-035 A run that completed without running any of its test classes is shown
      Given a test worker of `samples` received only `InvoiceSuite`
      And `InvoiceSuite` has the annotation `@DoNotDiscover`
      When the run of that test worker completes
      Then the human-readable output should show the line of that run

  Rule: A test class is shown once

    Scenario: S-016 A test class that ran as a nested suite is not shown again under its module
      Given a run of `samples` has run `InvoiceSuite` as a nested suite of `LedgerSuite`
      And the run has not started on `InvoiceSuite`
      When the test worker dies
      Then the consolidated output should show `InvoiceSuite` in `LedgerSuite`
      But the consolidated output should not show `InvoiceSuite` directly under `samples`

    Scenario: S-017 A test class that two test workers took is shown only in the run that ran it
      Given two test workers of `samples` have both taken `InvoiceSuite`
      And the run of the first test worker has finished `InvoiceSuite`
      When the second test worker dies before its run starts on `InvoiceSuite`
      Then the consolidated output should show `InvoiceSuite` once, in the run of the first test worker

    Scenario: S-018 A test class that two test workers took is shown once if neither ran it
      Given two test workers of `samples` have both taken `InvoiceSuite`
      And the run of the first test worker has stopped without starting on `InvoiceSuite`
      When the second test worker dies before its run starts on `InvoiceSuite`
      Then the consolidated output should show `InvoiceSuite` once, directly under `samples`
      And the consolidated output should show `InvoiceSuite` as not run, with the reason could not start

  Rule: Where a run's test event log is lost, the worker's result decides what ran

    Background:
      Given the test event log of a run of `samples` ended early, while `LedgerSuite` was running

    Scenario Outline: S-019 What the worker's result names is shown in the run as incomplete
      Given the test event log does not show <node> running
      When the test worker gives Mill a result that names <node>
      Then the consolidated output should show <node> in that run as aborted, with the reason incomplete

      Examples: What a worker's result can name
        | node                               |
        | the test class `InvoiceSuite`      |
        | the test "closes" of `LedgerSuite` |

    Scenario Outline: S-020 What the worker's result does not name is shown as not run
      Given the test event log does not show <node> running
      When the test worker gives Mill a result that does not name <node>
      Then the consolidated output should show <node> as not run, with the reason could not start

      Examples: What a worker's result can leave out
        | node                               |
        | the test class `InvoiceSuite`      |
        | the test "closes" of `LedgerSuite` |

  Rule: A test worker that dies affects only its own run

    Scenario: S-021 A run in another test worker keeps its results
      Given one test worker of `samples` is running `LedgerSuite`
      And another test worker of `samples` has run every test of `InvoiceSuite`, which succeeded
      When the test worker that is running `LedgerSuite` dies
      Then the consolidated output should show the run of `LedgerSuite` as aborted, with the reason process failed
      But the consolidated output should show every test of `InvoiceSuite` as succeeded, in the other run

  Rule: What a test worker printed before it died is shown on its run

    Scenario: S-022 What a test worker printed as it built a suite is shown on the run
      Given the run of a test worker of `samples` is building the suite of `LedgerSuite`
      And the test worker has printed `loading the ledger`
      When the test worker dies
      Then the consolidated output should show `loading the ledger` on the run
      But the consolidated output should not show `loading the ledger` on `LedgerSuite`
```

```gherkin
# Test location: add to mill-plugin/plugin/millTest/src/org/scalatest/mill/HaltOnFailureSpec.scala
Feature: Halting on failure

  Rule: What `scalatest/test` reports after it halts

    Background:
      Given Priya is running `scalatest/test` on `core.test`, `api.test` and `web.test`, halting on failure

    # Test location: replace in mill-plugin/plugin/millTest/src/org/scalatest/mill/HaltOnFailureSpec.scala, Halting on failure / What `scalatest/test` reports after it halts / In a test class that aborted, a test that did not run is shown as aborted
    Scenario Outline: S-023 In a test class that aborted, a test that did not run is shown with the reason could not start
      Given `core.test` is running the test class `core.LedgerSpec`
      And the test `closes the ledger` of `core.LedgerSpec` has not started
      When `core.LedgerSpec` aborts <moment>
      Then the consolidated output should show `closes the ledger` as not run, with the reason could not start

      Examples: An abort that halts the run, and an abort after the run has halted
        | moment                             |
        | before any of its tests has failed |
        | after one of its tests has failed  |

    Scenario Outline: S-024 A test class that its own test worker's failure kept from starting is shown with the reason could not start
      Given the test worker of `core.test` has taken the test class `core.StatementSpec`
      When <failure>
      Then the consolidated output should show `core.StatementSpec` directly under `core.test` as not run, with the reason could not start

      Examples: Failures of the test worker that took the test class
        | failure                                                                                                   |
        | the test worker dies before its run starts on `core.StatementSpec`                                        |
        | the run does not start on `core.StatementSpec`, as its test event log ends early during `core.LedgerSpec` |
```

```gherkin
# Test location: add to dotty/scalatest-test/src/test/scala/org/scalatest/tools/TestEventLogRunSpec.scala
Feature: The run in its test event log

  Rule: A run reports each test class that it starts on

    Scenario: S-025 A run reports a test class before it builds the class's suite
      Given `LedgerSuite` is the next test class of a run
      When the run builds the suite of `LedgerSuite`
      Then the run's test event log should already report that the run starts on `LedgerSuite`

    Scenario: S-026 A run reports a test class that runs in a wrapper suite by the class's own name
      Given `LedgerSuite` has the annotation `@WrapWith`, which names the wrapper suite `RetryingSuite`
      When the run builds the suite of `LedgerSuite`
      Then the run's test event log should report that the run starts on `LedgerSuite`
      But the run's test event log should not report that the run starts on `RetryingSuite`

    Scenario Outline: S-027 A run does not report a test class that it does not start on
      Given <state>
      When the run is given `InvoiceSuite`
      Then the run's test event log should not report that the run starts on `InvoiceSuite`

      Examples: Why a run does not start on a test class
        | state                                              |
        | `LedgerSuite` has stopped the run                  |
        | `InvoiceSuite` has the annotation `@DoNotDiscover` |

  Rule: A suite that aborts does not end its run

    Scenario: S-028 The next test class runs after a suite aborts with a `StackOverflowError`
      Given a run was given `LedgerSuite` and then `InvoiceSuite`
      When the test "overflows" of `LedgerSuite` throws a `StackOverflowError`
      Then every test of `InvoiceSuite` should succeed
```

```gherkin
# Test location: add to dotty/consolidation/src/test/scala/org/scalatest/consolidation/HumanReadableOutcomeSpec.scala
Feature: What did not complete in the human-readable output

  # Test location: replace in dotty/consolidation/src/test/scala/org/scalatest/consolidation/HumanReadableOutcomeSpec.scala, Nodes without an outcome of their own when their suite aborts / A test that had not started when its suite aborted shows `*** NOT RUN ***`, in red
  Scenario Outline: S-029 A test that a failure or a stop kept from starting is orange
    Given the test "exits" of `LedgerSuite` is aborted, with the reason incomplete
    And the test "closes" of `LedgerSuite` is not run, with the reason <reason>
    When the consolidation writes the human-readable output in colour
    Then the line of "closes" should be orange
    But the line of "exits" should be red

    Examples: Each reason other than halt on failure
      | reason          |
      | could not start |
      | run stopped     |

  Scenario Outline: S-030 Everything that could not start is orange
    Given <node> is not run, with the reason could not start
    When the consolidation writes the human-readable output in colour
    Then the line of <node> should be orange

    Examples: What can be not run, other than a test
      | node                               |
      | the test class `InvoiceSuite`      |
      | the nested suite `AuditSuite`      |
      | the scope "at the end of the year" |

  Scenario: S-037 The count of the tests in a scope that could not start is orange
    Given the scope "at the end of the year" is not run, with the reason could not start
    When the consolidation writes the human-readable output in colour
    Then the line that counts the tests in the scope should be orange

  Scenario Outline: S-033 The human-readable output gives the reason of what did not complete
    Given the test "closes" of `LedgerSuite` is <outcome>, with the reason <reason>
    When the consolidation writes the human-readable output
    Then the line of "closes" should give the outcome <outcome>
    And the line of "closes" should give the reason <reason>

    Examples: Each reason that a test can have
      | outcome | reason          |
      | aborted | incomplete      |
      | not run | could not start |
      | not run | run stopped     |
```

```gherkin
# Test location: add to dotty/consolidation/src/test/scala/org/scalatest/consolidation/HumanReadableModuleRunsSpec.scala
Feature: Runs in the human-readable output

  Scenario: S-031 A run that ended before it reported a suite is shown with the test class that it started on
    Given a run of `samples` started on `LedgerSuite`, without reporting a suite of it
    And the process of the run died
    When the consolidation writes the human-readable output
    Then the human-readable output should show the run as aborted
    And the human-readable output should show `LedgerSuite` inside the run as aborted

  Scenario: S-036 A completed run whose only test class ran in a wrapper suite does not show its line
    Given a run of `samples` was assigned only `LedgerSuite`, which has the annotation `@WrapWith`
    And the run completed the wrapper suite of `LedgerSuite`, `RetryingSuite`
    When the consolidation writes the human-readable output
    Then the human-readable output should show `RetryingSuite` directly under `samples`
    But the human-readable output should not show the line of the run
```

```gherkin
# Test location: add to dotty/consolidation/src/test/scala/org/scalatest/consolidation/JsonOutputNodesSpec.scala
Feature: Suites, scopes and tests in the JSON output

  # Test location: replace in dotty/consolidation/src/test/scala/org/scalatest/consolidation/JsonOutputNodesSpec.scala, Suites, scopes and tests in the JSON output / A suite that aborts before its tests run is aborted, and its test is aborted with reason notRun
  Scenario Outline: S-032 The JSON output gives the reason of what did not complete
    Given <node> is <outcome>, with the reason <reason>
    When the consolidation writes the JSON output
    Then the JSON output should give <node> the outcome <outcome>
    And the JSON output should give <node> the reason <reason>
    And the JSON output should be valid against its published schema

    Examples: Each reason, on each kind of node that can have it
      | node                               | outcome | reason          |
      | the test "exits" of `LedgerSuite`  | aborted | incomplete      |
      | the test "closes" of `LedgerSuite` | not run | could not start |
      | the test "closes" of `LedgerSuite` | not run | run stopped     |
      | the test class `InvoiceSuite`      | not run | could not start |
      | the test class `InvoiceSuite`      | not run | run stopped     |
      | the run of `LedgerSuite`           | aborted | not ended       |
      | the module `samples`               | aborted | not ended       |
```
