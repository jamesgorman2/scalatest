# Progress output on Mill's console: scenarios of writing progress output

Part of [SPECIFICATION.md](SPECIFICATION.md), whose § Scope gives the terms and whose § Journeys holds each `J-nnn`. [SPECIFICATION-SCENARIOS-COUNTS-LINE.md](SPECIFICATION-SCENARIOS-COUNTS-LINE.md) holds the scenarios of what the counts line says. [SPECIFICATION-COVERAGE.md](SPECIFICATION-COVERAGE.md) gives what each scenario covers.

## Scenarios

```gherkin
# Test location: create mill-plugin/plugin/millTest/src/org/scalatest/mill/ProgressOutputSpec.scala
Feature: Progress output

  Rule: A console that can redraw shows the latest counts in one line

    Scenario: S-014 The progress line changes in place
      Given the progress line shows `Suites: 0/1. Tests: 0/2`
      When a test succeeds
      Then the same line should show `Suites: 0/1. Tests: 1/2: 1 succeeded`

    Scenario: S-015 Mill's own progress stays on the console
      Given the terminal has room for Mill's header, the progress line and a line for each task that is running
      And the progress line shows `Suites: 0/1. Tests: 0/2`
      When a test succeeds
      Then the console should still show Mill's header
      And the console should still show Mill's line for each task that is running

    Scenario: S-053 The progress line starts with a prefix that names ScalaTest
      Given the test classes of every selected module are unknown
      When Priya runs the tests on a console that can redraw
      Then the progress line should start with `scalatest]`

  Rule: An output that cannot redraw gains a line when the counts change, at most once in each interval

    Scenario Outline: S-016 A console that Mill cannot redraw gains a new line
      Given Priya is running the tests with <setting>
      And the console gained the line `Suites: 0/1. Tests: 1/9: 1 succeeded` 10 seconds ago
      When a test succeeds
      Then the console should gain the line `Suites: 0/1. Tests: 2/9: 2 succeeded`

      Examples: Why Mill cannot redraw the console
        | setting                                |
        | the console's output sent to a file    |
        | Mill's ticker turned off at a terminal |

    Scenario Outline: S-017 A change after the interval adds a line at once
      Given <output> gained the line `Suites: 0/1. Tests: 1/9: 1 succeeded` <interval> ago
      When a test succeeds
      Then <output> should gain the line `Suites: 0/1. Tests: 2/9: 2 succeeded` at once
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
      Then <output> should gain the line `Suites: 0/12+. Tests: 0/0+` at once

      Examples: Outputs that cannot redraw
        | output                       | elapsed          |
        | a console that cannot redraw | 9 seconds        |
        | a progress file              | 900 milliseconds |

  Rule: Progress output starts only once the command is accepted

    Scenario Outline: S-047 A command that is not accepted does not write progress output
      Given Priya chose progress output for the console
      And Priya chose a progress file at a path where no file exists
      When Priya runs `scalatest/test` with <mistake>
      Then the console should not show progress output
      And the progress file should not exist

      Examples: What is found before progress output starts
        | mistake                                         |
        | an argument that `scalatest/test` does not take |
        | a module selector that names no test module     |

  Rule: The end of the last module adds a counts line only where no human-readable output follows

    Scenario Outline: S-023 Progress output alone ends with the final counts
      Given Priya is running the tests with progress output alone on <output>
      And both tests of the only suite have succeeded
      When the last module ends
      Then the last line of <output> should be `Suites: 1/1: 1 succeeded. Tests: 2/2: 2 succeeded`
      And no other line of <output> should give the final counts

      Examples: Outputs that show counts
        | output                       |
        | a console that can redraw    |
        | a console that cannot redraw |
        | a progress file              |

    Scenario Outline: S-024 The final counts do not wait for the interval to end
      Given Priya is running the tests with progress output alone on <output>
      And <output> gained the line `Suites: 0/1. Tests: 2/2: 2 succeeded` <elapsed> ago
      When the last module ends
      Then <output> should gain the line `Suites: 1/1: 1 succeeded. Tests: 2/2: 2 succeeded` at once

      Examples: Outputs that cannot redraw
        | output                       | elapsed          |
        | a console that cannot redraw | 9 seconds        |
        | a progress file              | 900 milliseconds |

    Scenario Outline: S-025 The end does not add a counts line where human-readable output follows
      Given Priya is running the tests with progress and human-readable output on <output>
      And the last counts line of <output> is `Suites: 0/1. Tests: 2/2: 2 succeeded`
      When the last module ends before the interval has passed since that line
      Then the human-readable output should follow the last counts line
      And only the last line of <output> should be `Suites: 1/1: 1 succeeded. Tests: 2/2: 2 succeeded`

      Examples: Outputs that cannot redraw
        | output                       |
        | a console that cannot redraw |
        | a progress file              |

    Scenario: S-026 The human-readable output takes the place of the progress line
      Given Priya is running the tests with progress and human-readable output on a console that can redraw
      When the last module ends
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
        | progress output alone              | a console that can redraw    | no test in any module matches   |
        | progress and human-readable output | a console that can redraw    | a selected module cannot be run |
        | progress output alone              | a console that cannot redraw | a selected module cannot be run |
        | progress and human-readable output | a console that cannot redraw | no test in any module matches   |
        | progress output alone              | a progress file              | no test in any module matches   |
        | progress and human-readable output | a progress file              | a selected module cannot be run |

  Rule: The user chooses where progress output goes

    Scenario: S-027 The console shows progress and human-readable output by default
      Given Priya does not choose any output for the console
      When Priya runs the tests
      Then the console should show progress output while the tests run
      And the console should then show the human-readable output

    Scenario: S-028 Outputs of every kind can be written by one command
      Given Priya is running the only test with an output of each kind
      And the test has succeeded
      When the last module ends
      Then each output should hold its own content:
        | output                                 | content                                                           |
        | the console, with progress output only | the last line `Suites: 1/1: 1 succeeded. Tests: 1/1: 1 succeeded` |
        | a progress file                        | the last line `Suites: 1/1: 1 succeeded. Tests: 1/1: 1 succeeded` |
        | a terse file                           | `.`                                                               |
        | a file of human-readable output        | a line that names the test                                        |
        | a file of JSON output                  | a test that succeeded                                             |

  Rule: A formatting character can change progress output, and a filtering character does not

    Scenario: S-052 A filtering character does not change the counts
      Given Priya is running the tests with `-oHPc`, which omits succeeded tests
      And the progress line shows `Suites: 0/1. Tests: 0/2`
      When a test succeeds
      Then the same line should show `Suites: 0/1. Tests: 1/2: 1 succeeded`

    Scenario Outline: S-029 Progress output has no colour where the user turns colour off
      Given Priya turned colour off for <output> with the formatting character `w`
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

    Scenario: S-032 A test worker that dies adds a character for each running suite before the character of its run
      Given a test worker is running `LedgerSuite`
      And the nested suite `AuditSuite` of `LedgerSuite` is running
      When the test worker dies
      Then the terse file should gain only `AAR`

    Scenario Outline: S-033 An event that is not a result of its own does not add a character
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
      When the last module ends
      Then the terse file should hold only `..F.`

    Scenario Outline: S-049 A terse file stays empty when no tests run at all
      Given Priya is running the tests with terse progress
      When `scalatest/test` ends because <reason>
      Then the terse file should be empty

      Examples: Why no tests run
        | reason                          |
        | no test in any module matches   |
        | a selected module cannot be run |

    Scenario: S-036 Human-readable output starts on a new line after the characters
      Given Priya is running the tests with terse progress and human-readable output in one file
      And the file holds `..F.`
      When the last module ends
      Then the first line of the file should be `..F.`
      And the human-readable output should start on the second line
```

```gherkin
# Test location: add to mill-plugin/plugin/millTest/src/org/scalatest/mill/OutputFilesSpec.scala
Feature: Output files

  Scenario: S-037 The progress of an earlier evaluation is gone before the first test starts
    Given `progress.txt` holds the progress of an earlier evaluation of `scalatest/test`
    When Priya runs `scalatest/test`, writing progress output to `progress.txt`
    Then `progress.txt` should not hold the earlier progress when the first test starts

  Scenario: S-038 A progress file that cannot be created fails `scalatest/test` before any test starts
    Given `reports/progress.txt` cannot be created
    When Priya runs `scalatest/test` with an output of each kind, writing progress output to `reports/progress.txt`
    Then `scalatest/test` should fail, naming `reports/progress.txt`
    And no test should start
    And no progress, human-readable or JSON output should be written

  Scenario: S-039 The tests go on after a progress file can no longer be written, even when halting on failure
    Given Priya is running the tests, halting on failure
    And 2 tests have not started
    When `progress.txt` can no longer be written
    Then both tests should run

  Scenario: S-040 A failure names a failed module as well as a progress file that could not be written whole
    Given a test of `core.test` failed
    And `progress.txt` could no longer be written while the tests ran
    When the last module ends
    Then `scalatest/test` should fail, naming `core.test`
    And the failure should name `progress.txt`

  Scenario: S-050 A progress file that could not be written whole fails `scalatest/test` even if every test succeeded
    Given every test succeeded
    And `progress.txt` could no longer be written while the tests ran
    When the last module ends
    Then `scalatest/test` should fail, naming `progress.txt`

  Scenario: S-041 A progress file that could not be written whole is deleted
    Given `progress.txt` could no longer be written while the tests ran
    When the last module ends
    Then `progress.txt` should not exist

  Scenario: S-042 Every other output is written after a progress file fails
    Given Priya also chose human-readable output for `tests.txt`
    And `progress.txt` could no longer be written while the tests ran
    When the last module ends
    Then `tests.txt` should hold the human-readable output
```

```gherkin
# Test location: add to mill-plugin/plugin/millTest/src/org/scalatest/mill/OutputArgumentsSpec.scala
Feature: Output arguments

  Scenario Outline: S-043 A character that the output does not take fails `scalatest/test` before any test starts
    Given Priya's build has a module with tests
    When Priya gives `scalatest/test` the output argument `<argument>`
    Then `scalatest/test` should fail, naming `<character>`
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
      And `fast` runs 2 tests, which succeed
      When Priya runs `fast`
      Then `terse.txt` should hold only `..`

  Rule: A `ConsolidatedTest` module with an invalid definition or argument fails to compile, or fails before any test runs

    Scenario: S-045 A `ConsolidatedTest` module that sets terse progress on the console fails to compile
      Given the `ConsolidatedTest` module `fast` sets terse progress on the console
      When Priya compiles the build
      Then the build should fail to compile
```
