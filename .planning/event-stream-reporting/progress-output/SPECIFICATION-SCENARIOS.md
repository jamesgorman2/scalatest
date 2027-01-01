# Progress output on Mill's console: scenarios

Part of [SPECIFICATION.md](SPECIFICATION.md), whose § Scope defines the terms and whose § Journeys holds each `J-nnn`. [SPECIFICATION-COVERAGE.md](SPECIFICATION-COVERAGE.md) gives what each scenario covers.

## Scenarios

```gherkin
# Test location: create dotty/consolidation/src/test/scala/org/scalatest/consolidation/CountsLineSpec.scala
Feature: Counts line

  Rule: The counts line gives each outcome that has occurred

    Scenario: S-001 An outcome with a count of zero is left out
      Given `StackSuite` is the only test class
      And both tests of `StackSuite` have succeeded
      When `StackSuite` ends
      Then the counts line should be `Suites: 1/1: 1 succeeded. Tests: 2/2: 2 succeeded`

    Scenario: S-002 Every outcome is shown with its count
      Given 3 suites have ended:
        | outcome   | suites |
        | succeeded | 1      |
        | failed    | 1      |
        | aborted   | 1      |
      And their tests have ended:
        | outcome   | tests |
        | succeeded | 5     |
        | failed    | 1     |
        | canceled  | 1     |
        | ignored   | 1     |
        | pending   | 1     |
      When the run ends
      Then the counts line should be `Suites: 3/3: 1 succeeded, 1 failed, 1 aborted. Tests: 9/9: 5 succeeded, 1 failed, 1 canceled, 1 ignored, 1 pending`

    Scenario Outline: S-003 A suite is counted by what happened in it
      Given `LedgerSuite` is the only test class
      When `LedgerSuite` ends after <what happened>
      Then the counts line should count 1 suite as <outcome>

      Examples: What can happen in a suite
        | what happened                 | outcome   |
        | all its tests succeeded       | succeeded |
        | one of its tests is pending   | succeeded |
        | one of its tests failed       | failed    |
        | one of its tests was canceled | failed    |
        | its constructor threw         | aborted   |

    Scenario: S-004 A failure in a nested suite counts for the suite around it too
      Given `LedgerSuite` contains the nested suite `AuditSuite`
      And the only test of `AuditSuite` has failed
      When `LedgerSuite` ends
      Then the counts line should be `Suites: 2/2: 2 failed. Tests: 1/1: 1 failed`

    # Test location: replace in dotty/consolidation/src/test/scala/org/scalatest/consolidation/HumanReadableSummaryLineSpec.scala, The human-readable output ends with one unindented summary line, each part in the colour of a line of its kind and every other character cyan / A run that aborts while a suite and a test are open
    Scenario: S-005 A test without a result counts only towards the tests expected
      Given `LedgerSuite` is the only test class
      And one of its 3 tests has succeeded
      And a second test of `LedgerSuite` is running
      When the test worker of `LedgerSuite` dies
      Then the counts line should be `Suites: 1/1: 1 aborted. Tests: 1/3: 1 succeeded`

    Scenario Outline: S-006 Each outcome has the colour of what it counts
      Given the counts line is written in colour
      When a <node> is counted as <outcome>
      Then `1 <outcome>` should be <colour> in the counts line
      And the text of the counts line outside its outcomes should be cyan

      Examples: Outcomes of suites and tests
        | node  | outcome   | colour |
        | suite | succeeded | green  |
        | suite | failed    | red    |
        | suite | aborted   | red    |
        | test  | succeeded | green  |
        | test  | failed    | red    |
        | test  | canceled  | yellow |
        | test  | ignored   | yellow |
        | test  | pending   | yellow |

  Rule: A number expected that can still grow is marked with a plus sign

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
        | event                           | expected |
        | has its 1 test class discovered | 3        |
        | ends because it did not compile | 2        |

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
        | event                                                     | counts line                                  |
        | the test worker dies                                      | Suites: 1/2: 1 aborted. Tests: 1/2: 1 failed |
        | the run ends after `scalatest/test` halted on the failure | Suites: 1/2: 1 failed. Tests: 1/2: 1 failed  |

    Scenario: S-012 A test that a running suite adds raises the tests expected
      Given every suite has started
      And the counts line shows the tests as `0/3`
      When `StackSuite` adds a test
      Then the counts line should show the tests as `0/4`
```

```gherkin
# Test location: add to dotty/consolidation/src/test/scala/org/scalatest/consolidation/HumanReadableSummaryLineSpec.scala
Feature: The human-readable output ends with one unindented summary line, each part in the colour of a line of its kind and every other character cyan

  # Test location: replace in dotty/consolidation/src/test/scala/org/scalatest/consolidation/HumanReadableSummaryLineSpec.scala, The human-readable output ends with one unindented summary line, each part in the colour of a line of its kind and every other character cyan / A run with a test of every outcome, an aborted suite and a suite not run
  Scenario: S-013 The final counts end the human-readable output
    Given one test class has succeeded with 2 tests
    And one test class is not run
    When the human-readable output is written
    Then its last line should be `Suites: 1/2: 1 succeeded. Tests: 2/2: 2 succeeded`
    And its last line should not be indented
```

```gherkin
# Test location: create mill-plugin/plugin/millTest/src/org/scalatest/mill/ProgressOutputSpec.scala
Feature: Progress output

  Rule: A console that can redraw shows the latest counts in one line

    Scenario: S-014 The progress line changes in place
      Given the progress line shows `Suites: 0/1. Tests: 0/2`
      When a test succeeds
      Then the same line should show `Suites: 0/1. Tests: 1/2: 1 succeeded`

    Scenario: S-015 Mill's own progress stays on the console
      Given Mill is showing its header
      And Mill is showing a line for each task that is running
      When the counts change
      Then the console should still show Mill's header
      And the console should still show Mill's line for each task that is running

  Rule: An output that cannot redraw gains a line when the counts change, at most once in each interval

    Scenario Outline: S-016 A console that Mill cannot redraw gains a new line
      Given Priya is running the tests with <setting>
      And no line of counts has been written for 10 seconds
      When the counts change
      Then the console should gain a line with the latest counts on standard output

      Examples: Why Mill cannot redraw the console
        | setting                         |
        | the console's output in a file  |
        | Mill's ticker off at a terminal |

    Scenario Outline: S-017 A change after the interval adds a line at once
      Given the last counts line of <output> was written <interval> ago
      When a test succeeds
      Then <output> should gain a line with the latest counts
      And the earlier lines of <output> should be unchanged

      Examples: Outputs that cannot redraw
        | output                       | interval   |
        | a console that cannot redraw | 10 seconds |
        | a progress file              | 1 second   |

    Scenario Outline: S-018 A change within the interval waits for the interval to end
      Given the last counts line of <output> was written <elapsed> ago
      When a test succeeds
      Then <output> should not gain a line until <interval> after that line

      Examples: Outputs that cannot redraw
        | output                       | elapsed          | interval   |
        | a console that cannot redraw | 9 seconds        | 10 seconds |
        | a progress file              | 900 milliseconds | 1 second   |

    Scenario Outline: S-019 Several changes within one interval add one line with the latest counts
      Given the last line of <output> is `Suites: 0/1. Tests: 1/9: 1 succeeded`
      And 3 more tests have succeeded since that line
      When <interval> has passed since that line
      Then <output> should gain only the line `Suites: 0/1. Tests: 4/9: 4 succeeded`

      Examples: Outputs that cannot redraw
        | output                       | interval   |
        | a console that cannot redraw | 10 seconds |
        | a progress file              | 1 second   |

    Scenario Outline: S-020 Unchanged counts do not add a line
      Given the last line of <output> shows the latest counts
      When <interval> has passed since that line
      Then <output> should not gain a line

      Examples: Outputs that cannot redraw
        | output                       | interval   |
        | a console that cannot redraw | 10 seconds |
        | a progress file              | 1 second   |

  Rule: Progress output says that suites are being discovered until the first module's test classes are known

    Scenario Outline: S-021 Progress output starts with the discovery message
      Given the test classes of every selected module are unknown
      When Priya runs the tests with progress output on <output>
      Then <output> should show `Discovering Suites to run...`

      Examples: Outputs that show counts
        | output                       |
        | a console that can redraw    |
        | a console that cannot redraw |
        | a progress file              |

    Scenario: S-022 The first counts replace the discovery message on a console that can redraw
      Given the progress line shows `Discovering Suites to run...`
      When the 12 test classes of the first of 2 modules become known
      Then the same line should show `Suites: 0/12+. Tests: 0/0+`

    Scenario Outline: S-046 The first counts follow the discovery message without waiting for the interval to end
      Given <output> gained the line `Discovering Suites to run...` <elapsed> ago
      When the 12 test classes of the first of 2 modules become known
      Then <output> should gain the line `Suites: 0/12+. Tests: 0/0+`

      Examples: Outputs that cannot redraw
        | output                       | elapsed          |
        | a console that cannot redraw | 9 seconds        |
        | a progress file              | 900 milliseconds |

    Scenario Outline: S-047 Progress output that does not start leaves nothing behind
      Given Priya chose progress output for the console
      And Priya chose a progress file
      When Priya runs the tests with <mistake>
      Then the console should not show progress output
      And the progress file should not exist

      Examples: What is found before progress output starts
        | mistake                                         |
        | an argument that `scalatest/test` does not take |
        | a module selector that names no test module     |

  Rule: The final counts are written once

    Scenario Outline: S-023 Progress output alone ends with the final counts
      Given Priya is running the tests with progress output alone on <output>
      And both tests of the only suite have succeeded
      When the run ends
      Then the last line of <output> should be `Suites: 1/1: 1 succeeded. Tests: 2/2: 2 succeeded`

      Examples: Outputs that show counts
        | output                       |
        | a console that can redraw    |
        | a console that cannot redraw |
        | a progress file              |

    Scenario Outline: S-024 The final counts do not wait for the interval to end
      Given Priya is running the tests with progress output alone on <output>
      And the last line of <output> was written <elapsed> ago
      When the run ends with other counts
      Then <output> should gain a line with the final counts at once

      Examples: Outputs that cannot redraw
        | output                       | elapsed          |
        | a console that cannot redraw | 9 seconds        |
        | a progress file              | 900 milliseconds |

    Scenario Outline: S-025 The summary line alone gives the final counts when human-readable output follows
      Given Priya is running the tests with progress and human-readable output on <output>
      And the last line of <output> is `Suites: 0/1. Tests: 1/2: 1 succeeded`
      When the run ends before the next line is due
      Then the human-readable output should follow that line
      And the last line of <output> should be the only line with the final counts

      Examples: Outputs that cannot redraw
        | output                       |
        | a console that cannot redraw |
        | a progress file              |

    Scenario: S-026 The human-readable output takes the place of the progress line
      Given Priya is running the tests with progress and human-readable output at a terminal
      When the run ends
      Then the progress line should be gone
      And the console should show the human-readable output

  Rule: Progress output ends with counts of zero when no tests run at all

    Scenario Outline: S-048 Counts of zero end progress output when no tests run at all
      Given Priya is running the tests with <chosen> on <output>
      When `scalatest/test` ends because <reason>
      Then the last line of progress output on <output> should be `Suites: 0/0. Tests: 0/0`
      And no human-readable output should be written

      Examples: Outputs that show counts
        | chosen                             | output                       | reason                          |
        | progress output alone              | a console that can redraw    | no test matches the filter      |
        | progress and human-readable output | a console that can redraw    | a selected module cannot be run |
        | progress output alone              | a console that cannot redraw | a selected module cannot be run |
        | progress and human-readable output | a console that cannot redraw | no test matches the filter      |
        | progress output alone              | a progress file              | no test matches the filter      |
        | progress and human-readable output | a progress file              | a selected module cannot be run |

  Rule: The user chooses where progress output goes

    Scenario: S-027 The console shows progress and human-readable output by default
      Given Priya does not choose any output for the console
      When Priya runs the tests
      Then the console should show progress output while the tests run
      And the console should then show the human-readable output

    Scenario: S-028 Outputs of every kind can be written in one run
      Given Priya chose progress output alone for the console
      And Priya chose a progress file, a terse file and a file of JSON output
      When a run with 1 succeeded test ends
      Then the console and the progress file should each end with `Suites: 1/1: 1 succeeded. Tests: 1/1: 1 succeeded`
      And the terse file should hold `.`
      And the JSON output should show the test as succeeded

    Scenario Outline: S-029 Progress output has no colour where the user turns colour off
      Given Priya turned colour off for <output>
      When a test fails
      Then <output> should show the failure without colour

      Examples: Forms of progress output
        | output          |
        | the console     |
        | a progress file |
        | a terse file    |
```

```gherkin
# Test location: create mill-plugin/plugin/millTest/src/org/scalatest/mill/TerseProgressSpec.scala
Feature: Terse progress

  Rule: A terse file gains one character for each result

    Scenario Outline: S-030 A result adds its character
      Given Priya is running the tests with terse progress
      When <event>
      Then the terse file should gain only `<character>`
      And the character should be <colour>

      Examples: What has a character
        | event                                                | character | colour |
        | a test succeeds                                      | .         | green  |
        | a test fails                                         | F         | red    |
        | a test is canceled                                   | C         | yellow |
        | a test is ignored                                    | I         | yellow |
        | a test is pending                                    | P         | yellow |
        | the constructor of a suite throws                    | A         | red    |
        | a test worker dies while no suite is running         | R         | red    |
        | the last module ends after another failed to compile | M         | red    |

    Scenario: S-031 Characters do not wait for an interval
      Given Priya is running the tests with terse progress
      When 3 tests succeed within one second
      Then the terse file should gain `...` within that second

    Scenario: S-032 A test worker that dies adds a character for each running suite before that of its run
      Given a test worker is running `LedgerSuite`
      And the nested suite `AuditSuite` of `LedgerSuite` is running
      When the test worker dies
      Then the terse file should gain only `AAR`

    Scenario Outline: S-033 What is not a result of its own adds no character
      Given Priya is running the tests with terse progress
      When <event>
      Then the terse file should not gain a character

      Examples: What has no character
        | event                                                      |
        | a suite ends after one of its tests failed                 |
        | a module ends whose only failure is a failed test          |
        | a halt on failure keeps a waiting test class from starting |

    Scenario: S-034 A terse file does not hold the discovery message
      Given the test classes of every selected module are unknown
      When Priya runs the tests with terse progress
      Then the terse file should stay empty until the first result

  Rule: A terse file does not hold counts of its own

    Scenario: S-035 Terse progress alone ends with the last result
      Given the terse file holds `..F.`
      When the run ends
      Then the terse file should hold only `..F.`

    Scenario Outline: S-049 A terse file stays empty when no tests run at all
      Given Priya is running the tests with terse progress
      When `scalatest/test` ends because <reason>
      Then the terse file should be empty

      Examples: Why no tests run
        | reason                          |
        | no test matches the filter      |
        | a selected module cannot be run |

    Scenario: S-036 Human-readable output starts on a new line after the characters
      Given Priya is running the tests with terse progress and human-readable output in one file
      And the file holds `..F.`
      When the run ends
      Then the first line of the file should be `..F.`
      And the human-readable output should start on the second line
```

```gherkin
# Test location: add to mill-plugin/plugin/millTest/src/org/scalatest/mill/OutputFilesSpec.scala
Feature: Output files

  Scenario: S-037 The progress of the last run is gone before the first test starts
    Given `progress.txt` holds the progress of the last run
    When Priya runs the tests, writing progress output to `progress.txt`
    Then `progress.txt` should not hold the progress of the last run when the first test starts

  Scenario: S-038 A progress file that cannot be created fails the test command before any test starts
    Given `reports/progress.txt` cannot be created
    When Priya runs the tests, writing progress output to `reports/progress.txt`
    Then the test command should fail, naming `reports/progress.txt`
    And no test should start
    And no progress, human-readable or JSON output should be written

  Scenario: S-039 The tests go on after a progress file can no longer be written, even when halting on failure
    Given Priya is running the tests, halting on failure
    And 2 tests have not started
    When `progress.txt` can no longer be written
    Then both tests should run

  Scenario: S-040 A progress file that could not be written whole fails the test command
    Given a test failed
    And `progress.txt` could no longer be written during the run
    When the run ends
    Then the test command should fail, naming the module of the failed test
    And the failure should name `progress.txt`

  Scenario: S-041 A progress file that could not be written whole is deleted
    Given `progress.txt` could no longer be written during the run
    When the run ends
    Then `progress.txt` should not exist

  Scenario: S-042 Every other output is written after a progress file fails
    Given Priya also chose human-readable output for `tests.txt`
    And `progress.txt` could no longer be written during the run
    When the run ends
    Then `tests.txt` should hold the human-readable output
```

```gherkin
# Test location: add to mill-plugin/plugin/millTest/src/org/scalatest/mill/OutputArgumentsSpec.scala
Feature: Output arguments

  Scenario Outline: S-043 A character that the output does not take fails the test command before any test starts
    Given Priya's build has a module with tests
    When Priya gives `scalatest/test` the output argument `<argument>`
    Then the test command should fail, naming `<character>`
    And no test should start

    Examples: Characters that the output does not take
      | argument       | character |
      | -oPt           | t         |
      | -oHPt          | t         |
      | -fHt tests.txt | t         |
      | -fPc tests.txt | c         |
```

```gherkin
# Test location: add to mill-plugin/plugin/millTest/src/org/scalatest/mill/ArgumentsSetByAModuleSpec.scala
Feature: Arguments of `scalatest/test` set by a module

  Rule: A `ConsolidatedTest` module's output arguments choose the outputs of `scalatest/test`

    Scenario: S-044 A `ConsolidatedTest` module can choose a terse file
      Given the `ConsolidatedTest` module `fast` sets terse progress in `terse.txt`
      When Priya runs `fast`
      Then `terse.txt` should hold one character for each test

  Rule: A `ConsolidatedTest` module with an invalid definition or argument fails to compile, or fails before any test runs

    Scenario: S-045 A `ConsolidatedTest` module that sets terse progress on the console fails to compile
      Given the `ConsolidatedTest` module `fast` sets terse progress on the console
      When Priya runs `fast`
      Then Priya's build should fail to compile
```
