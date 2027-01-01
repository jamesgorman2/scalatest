# Progress output on Mill's console

Scale: feature.

## Summary

While `scalatest/test` runs, neither the console nor any file shows how far the tests have got or what has failed so far. A developer, or a script that follows the run, learns this only when every run has ended. This feature writes the suite and test counts while the tests run, to the console and to files, and gives a file a terse form with one character for each result.

## Plan

[Plan: Progress output on Mill's console](https://github.com/jamesgorman2/scalatest/issues/514)

## Spec documents

- [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md) — how the consolidation library counts while runs are open, how the Mill plugin writes progress output, and the programmer tests of each kind of output.

## Scope

These terms are used throughout:

- The *counts line* is the line of suite and test counts that progress output writes and that human-readable output ends with. An example is `Suites: 12/40+: 9 succeeded, 2 failed, 1 aborted. Tests: 820/850+: 810 succeeded, 3 failed, 5 ignored, 2 pending`.
- The *summary line* is the counts line that ends human-readable output.
- *Terse progress* is progress output with the formatting character `t`.
- The *final counts* are the counts once every run and module has ended.
- A *console that can redraw* is one on which Mill draws its live prompt: Mill's ticker is on, and Mill knows the width of the user's terminal. Every other console is a *console that cannot redraw*, such as a CI log, output sent to a file or a pipe, any terminal under `--ticker false`, and Git Bash's MinTTY with `MSYS=disable_pcon`.
- The *progress line* is the one line that progress output updates in place on a console that can redraw.
- A *progress file* is the file of an `-f` argument that has the reporter `P` and not the formatting character `t`. A *terse file* is the file of an `-f` argument that has both.

This feature creates or changes:

- **The counts line.** It replaces today's summary line, so progress output and human-readable output use one format.
  - Each half gives the number that have ended, a `/`, the number expected, and then each outcome that has a count above zero. The outcomes of suites are in the order succeeded, failed, aborted. The outcomes of tests are in the order succeeded, failed, canceled, ignored, pending.
  - A suite counts as ended where it ended with any of its three outcomes, aborted included. It counts as aborted where it ran and aborted, as failed where it ended otherwise and is a failed node, and as succeeded where it ended and is not a failed node. *Failed node* is defined in `.docs/ubiquitous-language.md` § Consolidation.
  - A test counts as ended where it succeeded, failed, was canceled, was ignored or is pending. An ignored test is therefore in both numbers.
  - A suite or test that is expected and has none of these outcomes counts only towards the number expected, as it does today. Examples are a test class that is not run and a test that was running when its test worker died.
  - The number of suites expected has a `+` after it until the test classes of every selected module are known, or can no longer become known.
  - The number of tests expected has a `+` after it until then, and until every expected suite has started or can no longer start. The tests of a suite are known only once the suite starts.
- **Progress output on the console.** It is written with the reporter `P` on `-o`, and where no `-o` is given.
- **Progress files.** `-fP <path>` writes a progress file. `-fHP <path>` writes progress output and then human-readable output to one file.
- **Terse files.** `-fPt <path>` and `-fHPt <path>` write terse progress in place of counts lines. Terse progress is for files only.
- **The characters that progress output takes.** `P` alone takes `w`, and in an `-f` also `t`. `H` and `P` together take every character that `H` takes, and in an `-f` also `t`. A filtering character does not change what progress output writes.
- **The argument value that a build sets.** `Scalatest.Consolidation.P` has a method `t`, and so do its combinations with `H`. Only `.f` takes a reporter with `t`.
- **The documentation.** `mill-plugin/README.md` describes progress output, the character `t` and the counts line, and its examples of human-readable output end with the new summary line.

On a console that can redraw, Mill shortens the progress line to the width of the terminal by removing text from its middle, and limits how often the line is redrawn.

### Out of scope

- Terse progress on the console. Mill passes on only whole lines while its prompt is live.
- The number of expected tests before their suites start. Only a constructed suite knows its tests.
- Redrawing in place in a file.

## Journeys

### J-001 A developer watches a run at a terminal

Goal: Priya, a developer, sees how far a run has got, and what has failed so far, before it finishes.

Journey test: yes, complex: the totals grow and settle as modules and suites start, one line is redrawn in place, and the human-readable output then takes over.

Test location: create mill-plugin/plugin/millTest/src/org/scalatest/mill/ProgressOutputJourneySpec.scala

* Priya's build has the test modules `core.test` and `app.test`
* `core.test` has the test classes `CalculatorSuite`, with 3 tests, and `StackSuite`, with 2 tests
* `app.test` has the test class `OrderSuite`, with 1 test
* Priya runs `scalatest/test` on both modules at a terminal
* `core.test` is ready to run before `app.test`
* `CalculatorSuite` starts
* The progress line should show `Suites: 0/2+. Tests: 0/3+`
* A test of `CalculatorSuite` succeeds
* `app.test` is ready to run
* The same line should show `Suites: 0/3. Tests: 1/3+: 1 succeeded`
* A second test of `CalculatorSuite` succeeds
* The third test of `CalculatorSuite` fails
* `CalculatorSuite` ends
* The same line should show `Suites: 1/3: 1 failed. Tests: 3/3+: 2 succeeded, 1 failed`
* `StackSuite` and `OrderSuite` start
* The same line should show `Suites: 1/3: 1 failed. Tests: 3/6: 2 succeeded, 1 failed`
* The remaining tests succeed
* The run ends
* The progress line should be gone
* The human-readable output should end with `Suites: 3/3: 2 succeeded, 1 failed. Tests: 6/6: 5 succeeded, 1 failed`

### J-002 A script follows a run through a file

Goal: Priya's script reports how far a long run has got, and its final counts.

Journey test: no

* `progress.txt` holds the progress of the last run
* Priya runs `scalatest/test`, writing progress output alone to `progress.txt`
* `progress.txt` should not hold the progress of the last run when the first test starts
* Tests end over several seconds
* `progress.txt` should gain a line with the latest counts, at most once a second
* The lines already in `progress.txt` should be unchanged
* The run ends
* The last line of `progress.txt` should be the final counts, without a `+`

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
      Then the counts line should show the suites as `<suites>`

      Examples: What can settle the last module
        | event                           | suites |
        | has its 1 test class discovered | 0/3    |
        | fails to compile                | 0/2    |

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

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/HumanReadableSummaryLineSpec.scala, A part of the summary line keeps its colour where its count is 0 / A run whose tests succeed, are ignored or are pending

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
      Given the last line of <output> was written <interval> ago
      When a test succeeds
      Then <output> should gain a line with the latest counts
      And the earlier lines of <output> should be unchanged

      Examples: Outputs that cannot redraw
        | output                       | interval   |
        | a console that cannot redraw | 10 seconds |
        | a progress file              | 1 second   |

    Scenario Outline: S-018 A change within the interval waits for the interval to end
      Given the last line of <output> was written <elapsed> ago
      When a test succeeds
      Then <output> should not gain a line until <interval> after its last line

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

    Scenario Outline: S-025 With human-readable output, only the summary line gives the final counts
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
        | event                                        | character | colour |
        | a test succeeds                              | .         | green  |
        | a test fails                                 | F         | red    |
        | a test is canceled                           | C         | yellow |
        | a test is ignored                            | I         | yellow |
        | a test is pending                            | P         | yellow |
        | the constructor of a suite throws            | A         | red    |
        | a test worker dies while no suite is running | R         | red    |
        | a module fails to compile                    | M         | red    |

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
    Given `reports` is a file
    When Priya runs the tests, writing progress output to `reports/progress.txt`
    Then the test command should fail, naming `reports/progress.txt`
    And no test should start
    And no consolidated output should be written

  Scenario: S-039 The tests go on after a progress file can no longer be written
    Given 2 tests have not started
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

### Journey coverage

J-001:

- Priya runs `scalatest/test` on both modules at a terminal: S-015, S-021, S-027, S-028, S-029, S-043, S-044, S-045.
- `core.test` is ready to run before `app.test`, and `CalculatorSuite` starts; the progress line should show `Suites: 0/2+. Tests: 0/3+`: S-007, S-009, S-022.
- A test of `CalculatorSuite` succeeds, and `app.test` is ready to run; the same line should show the new counts: S-001, S-008, S-014.
- A second test succeeds, the third fails, and `CalculatorSuite` ends; the same line should show the new counts: S-002, S-003, S-004, S-005, S-006.
- `StackSuite` and `OrderSuite` start; the same line should show the new counts: S-010, S-011, S-012.
- The remaining tests succeed, and the run ends; the progress line should be gone, and the human-readable output should end with the final counts: S-013, S-026.

J-002:

- Priya runs `scalatest/test`, writing progress output alone to `progress.txt`, which should not hold the progress of the last run when the first test starts: S-021, S-034, S-037, S-038.
- Tests end over several seconds; `progress.txt` should gain a line with the latest counts, at most once a second, and its earlier lines should be unchanged: S-016, S-017, S-018, S-019, S-020, S-030, S-031, S-032, S-033, S-039.
- The run ends; the last line of `progress.txt` should be the final counts: S-023, S-024, S-025, S-035, S-036, S-040, S-041, S-042.

### Epic requirement coverage

| Epic requirement | Addressed by |
|---|---|
| R-153 | S-028 |
| R-050a | S-015 |
| R-048 | S-023, S-025, S-026, S-027, S-043 |
| R-049a | S-023, S-025, S-028, S-036 |
| R-077 | S-037 |
| R-163 | S-038 |
| R-164 | S-038 |
| R-165 | S-040 |
| R-166 | S-042 |
| R-147 | S-041 |
| R-140 | S-025, S-026, S-036 |
| R-141 | S-013, S-025 |
| R-090a | S-001, S-002, S-003, S-004, S-005 |
| R-090b | S-007, S-008, S-009, S-010, S-011, S-012, S-019 |
| R-090c | S-014, S-017, S-031 |
| R-090d | S-018, S-019, S-020, S-024 |
| R-090e | S-006, S-029, S-030 |
| R-089 | S-014, S-016, S-022 |
| R-091 | S-015 |
| R-198 | S-030, S-031, S-032, S-033, S-034, S-035 |
