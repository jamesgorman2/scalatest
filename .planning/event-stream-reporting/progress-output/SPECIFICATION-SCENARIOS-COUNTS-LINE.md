# Progress output on Mill's console: scenarios of the counts line

Part of [SPECIFICATION.md](SPECIFICATION.md), whose § Scope gives the terms and whose § Journeys holds each `J-nnn`. [SPECIFICATION-SCENARIOS-PROGRESS-OUTPUT.md](SPECIFICATION-SCENARIOS-PROGRESS-OUTPUT.md) holds the scenarios of when and where progress output is written. [SPECIFICATION-COVERAGE.md](SPECIFICATION-COVERAGE.md) gives what each scenario covers.

## Scenarios

```gherkin
# Test location: create dotty/consolidation/src/test/scala/org/scalatest/consolidation/CountsLineSpec.scala
Feature: Counts line

  Rule: The counts line groups what has ended by how it ended

    Scenario: S-001 A count of zero is left out
      Given `StackSuite` is the only test class
      And both tests of `StackSuite` have succeeded
      When `StackSuite` ends
      Then the counts line should be `Suites: 1/1: 1 succeeded. Tests: 2/2: 2 succeeded`

    Scenario: S-002 Every way of ending is shown with its count
      Given 3 suites have ended:
        | counted as | suites |
        | succeeded  | 1      |
        | failed     | 1      |
        | aborted    | 1      |
      And their tests have ended:
        | outcome   | tests |
        | succeeded | 5     |
        | failed    | 1     |
        | canceled  | 1     |
        | ignored   | 1     |
        | pending   | 1     |
      When the last module ends
      Then the counts line should be `Suites: 3/3: 1 succeeded, 1 failed, 1 aborted. Tests: 9/9: 5 succeeded, 1 failed, 1 canceled, 1 ignored, 1 pending`

    Scenario Outline: S-003 A suite is counted by what happened in it
      Given `LedgerSuite` is the only test class
      When `LedgerSuite` ends after <what happened>
      Then the counts line should count 1 suite as <counted as>

      Examples: What can happen in a suite
        | what happened                 | counted as |
        | all its tests succeeded       | succeeded  |
        | one of its tests is pending   | succeeded  |
        | one of its tests failed       | failed     |
        | one of its tests was canceled | failed     |
        | its constructor threw         | aborted    |

    Scenario: S-004 A failure in a nested suite counts for the suite around it too
      Given `LedgerSuite` contains the nested suite `AuditSuite`
      And the only test of `AuditSuite` has failed
      When `LedgerSuite` ends
      Then the counts line should be `Suites: 2/2: 2 failed. Tests: 1/1: 1 failed`

    Scenario: S-005 A test without a result counts only towards the tests expected
      Given `LedgerSuite` is the only test class
      And one of its 3 tests has succeeded
      And a second test of `LedgerSuite` is running
      When the test worker of `LedgerSuite` dies
      Then the counts line should be `Suites: 1/1: 1 aborted. Tests: 1/3: 1 succeeded`

    Scenario Outline: S-006 Each count has the colour of what it counts
      Given the counts line is written in colour
      When a <node> is counted as <counted as>
      Then `1 <counted as>` should be <colour> in the counts line
      And the text of the counts line outside these counts should be cyan

      Examples: How suites and tests are counted
        | node  | counted as | colour |
        | suite | succeeded  | green  |
        | suite | failed     | red    |
        | suite | aborted    | red    |
        | test  | succeeded  | green  |
        | test  | failed     | red    |
        | test  | canceled   | yellow |
        | test  | ignored    | yellow |
        | test  | pending    | yellow |

  Rule: A number expected is marked with a plus sign until every test class is known and no suite is still to start

    Scenario: S-007 The suites expected are marked while a module's test classes are unknown
      Given Priya is running the tests of `core.test` and `app.test`
      When the 2 test classes of `core.test` become known
      Then the counts line should be `Suites: 0/2+. Tests: 0/0+`

    Scenario Outline: S-008 The suites expected are not marked once no module can add any
      Given Priya is running the tests of `core.test` and `app.test`
      And the 2 test classes of `core.test` are known
      When `app.test` <event>
      Then the counts line should give the suites expected as `<expected>`

      Examples: What can settle the last module
        | event                             | expected |
        | has its 1 test class become known | 3        |
        | ends because it did not compile   | 2        |

    Scenario: S-009 The tests expected are marked while a suite has not started
      Given the only test classes are `StackSuite` and `QueueSuite`
      When `StackSuite`, which has 2 tests, starts
      Then the counts line should show the tests as `0/2+`

    Scenario: S-010 The tests expected are not marked once the last suite starts
      Given the only test classes are `StackSuite` and `QueueSuite`
      And `StackSuite`, which has 2 tests, has started
      When `QueueSuite`, which has 1 test, starts
      Then the counts line should show the tests as `0/3`

    Scenario Outline: S-011 The tests expected are not marked once the remaining suites cannot start
      Given the only test classes are `StackSuite` and `QueueSuite`
      And `StackSuite` has 2 tests, of which one has failed
      And `QueueSuite` is waiting for the only test worker
      When <event>
      Then the counts line should be `<counts line>`

      Examples: What can keep a waiting suite from starting
        | event                                                        | counts line                                  |
        | the test worker dies                                         | Suites: 1/2: 1 aborted. Tests: 1/2: 1 failed |
        | the module ends after `scalatest/test` halted on the failure | Suites: 1/2: 1 failed. Tests: 1/2: 1 failed  |

    Scenario: S-012 A test that a running suite adds raises the tests expected
      Given every suite has started
      And the counts line shows the tests as `0/3`
      When `StackSuite` adds a test
      Then the counts line should show the tests as `0/4`

  Rule: The counts leave out a module in which no test matched

    Scenario: S-051 The counts fall once a module turns out to have no test that matched
      Given the only suite of `core.test` has succeeded with 2 tests
      And the only suite of `app.test` has ended without a test that matches the filter
      And the counts line is `Suites: 2/2: 2 succeeded. Tests: 2/2: 2 succeeded`
      When `app.test` ends
      Then the counts line should be `Suites: 1/1: 1 succeeded. Tests: 2/2: 2 succeeded`
```

```gherkin
# Test location: add to dotty/consolidation/src/test/scala/org/scalatest/consolidation/HumanReadableSummaryLineSpec.scala
Feature: The human-readable output ends with one unindented summary line

  # Test location: replace in dotty/consolidation/src/test/scala/org/scalatest/consolidation/HumanReadableSummaryLineSpec.scala, The human-readable output ends with one unindented summary line, each part in the colour of a line of its kind and every other character cyan / A run with a test of every outcome, an aborted suite and a suite not run
  Scenario: S-013 The final counts end the human-readable output
    Given one test class has succeeded with 2 tests
    And one test class is not run
    When the human-readable output is written
    Then its last line should be `Suites: 1/2: 1 succeeded. Tests: 2/2: 2 succeeded`
    And its last line should not be indented
```
