# Progress output on Mill's console

Scale: feature.

## Summary

While `scalatest/test` runs, neither the console nor any file shows how far the tests have got or how many have failed so far. A developer, or a script that follows the tests, learns this only when every run has ended. This feature writes the suite and test counts while the tests run, to the console and to files, and gives a file a terse form with one character for each result.

## Plan

[Plan: Progress output on Mill's console](https://github.com/jamesgorman2/scalatest/issues/514)

## Spec documents

- [SPECIFICATION-SCENARIOS-COUNTS-LINE.md](SPECIFICATION-SCENARIOS-COUNTS-LINE.md) — the scenarios of what the counts line says while tests run and once they have ended.
- [SPECIFICATION-SCENARIOS-PROGRESS-OUTPUT.md](SPECIFICATION-SCENARIOS-PROGRESS-OUTPUT.md) — the scenarios of when and where `scalatest/test` writes progress output, and of the arguments that choose it.
- [SPECIFICATION-COVERAGE.md](SPECIFICATION-COVERAGE.md) — the existing tests that this feature removes or renames, what covers each journey step, and what covers each epic requirement.
- [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md) — how the consolidation library counts while runs are open, how the Mill plugin writes progress output, and the programmer tests of each kind of output.

## Scope

`.docs/ubiquitous-language.md` § Output defines *counts line*, *summary line*, *progress line*, *terse progress*, and how a suite is *counted as succeeded, failed or aborted*. These terms are used as well:

- The *final counts* are the counts once every run and module has ended.
- A *console that can redraw* is one on which Mill draws its live prompt and lets `scalatest/test` find out that it does. Mill draws a live prompt where its ticker is on and it knows the width of the user's terminal. Every other console is a *console that cannot redraw*, such as a CI log, output sent to a file or a pipe, any terminal under `--ticker false`, and Git Bash's MinTTY with `MSYS=disable_pcon`.
- A *progress file* is the file of an `-f` argument that has the reporter `P` and not the formatting character `t`. A *terse file* is the file of an `-f` argument that has the reporter `P` and the formatting character `t`.
- The *interval* of an output is the shortest time between two counts lines that progress output writes to it while the tests run. It is 10 seconds on a console that cannot redraw and 1 second in a progress file.
- *No tests run at all* in either of these cases. In both cases, as today, `scalatest/test` fails and no human-readable or JSON output is written.
  - Every selected module has the outcome *no tests matched*, and no failure is attached to the root.
  - `scalatest/test` cannot run one of the selected modules, because the module is a Scala.js or Scala Native module, does not test with this fork's ScalaTest at the plugin's version, or has an argument in its `testArgsDefault` that ScalaTest does not recognise.

This feature creates or changes:

- **The counts line.** It replaces today's summary line, so progress output and human-readable output use one format. An example is `Suites: 12/40+: 9 succeeded, 2 failed, 1 aborted. Tests: 820/850+: 810 succeeded, 3 failed, 5 ignored, 2 pending`.
  - A suite or test that is expected and has not ended counts only towards the number expected. A test class that is not run has not ended, and neither has a test that was running when its test worker died.
  - The number of tests expected can grow after its `+` has gone, because a running suite can add tests.
  - A suite whose `run` method is called directly, and not by ScalaTest, does not report that it started. While such a suite is counted, and neither its run nor any suite around it has ended, the number of tests expected has a `+`. The `+` comes back if it had already gone.
  - The counts can fall. Each of these is counted until `scalatest/test` learns that it does not belong in the counts, and is then left out, as it is today:
    - a module in which no test matched;
    - the test classes of a module that is not run;
    - a test class that its completed run did not start on;
    - an ignored test that the end of its run attributes to another suite.
- **Progress output on the console.** It is written with the reporter `P` on `-o`, and where no `-o` is given.
- **Progress files.** `-fP <path>` writes a progress file. `-fHP <path>` writes progress output and then human-readable output to one file.
- **Terse files.** `-fPt <path>` and `-fHPt <path>` write terse progress in place of counts lines.
- **The end of progress output.** Where human-readable output follows progress output in the same output, the end of the last module does not add a counts line. If a counts line had already given the final counts, the final counts appear in both that line and the summary line.
- **Files that fail during the run.** A progress file or terse file can now fail while the tests run. Where a write to such a file failed and *no tests run at all*, `scalatest/test` fails for the reason that no tests ran, and its failure does not name the file.
- **The characters that progress output takes.** `P` alone takes `w`, and in an `-f` also `t`. `H` and `P` together take every character that `H` takes, and in an `-f` also `t`.
- **The argument value that a build sets.** `Scalatest.Consolidation.P` has a method `t`, and so do its combinations with `H`. Only `.f` takes a reporter with `t`.
- **The documentation.** `mill-plugin/README.md` describes progress output, the character `t` and the counts line, and its examples of human-readable output end with the new summary line.

### Out of scope

- Terse progress on the console.
- The number of expected tests before their suites start.
- Redrawing in place in a file.

## Requirements

Each of these requirements follows from how Mill works.

- FR-001 Mill reports that a module failed to compile only once the tests of every other module have ended. Until then, progress output must treat the module as one whose test classes are still to become known: both numbers expected keep their `+`, and a terse file does not have the module's `M`.
- FR-002 Where the progress line is wider than the terminal, it must fit on one line. Mill removes text from the middle of the line, so its start and its end stay.
- FR-003 The progress line may skip counts that newer counts replace within 100 milliseconds, because Mill redraws its prompt at most once in that time.
- FR-004 Mill limits its prompt to part of the terminal's height. Where the prompt does not have room for every line, the progress line must be the first line below Mill's header and take the place of a task's line. On a terminal of 8 rows or fewer, Mill does not show the progress line while it also has a task's line to show.
- FR-005 On a terminal that reports a width of 0, Mill draws an empty prompt. `scalatest/test` must treat that terminal as a console that can redraw, so the terminal shows no progress until the last module ends.
- FR-006 The progress line must start with the prefix `scalatest]`, so that it looks like Mill's line for a task, which also starts with a prefix that ends in `]`. Once the progress line is a second old, Mill writes the line's age after the prefix, before the counts.

## Journeys

### J-001 A developer watches the tests at a terminal

Goal: Priya, a developer, sees how far the tests have got, and how many have failed so far, before the last of them ends.

Journey test: yes, complex: the numbers expected grow and settle as modules and suites start, one line is redrawn in place, and the human-readable output then takes over.

Test location: create mill-plugin/plugin/millTest/src/org/scalatest/mill/ProgressOutputJourneySpec.scala

* Priya's build has the test modules `core.test` and `app.test`
* `core.test` has the test classes `CalculatorSuite`, with 3 tests, and `StackSuite`, with 2 tests
* `app.test` has the test class `OrderSuite`, with 1 test
* Priya runs `scalatest/test` on both modules, on a console that can redraw
* The test classes of `core.test` become known before those of `app.test`
* `CalculatorSuite` starts
* The progress line should show `Suites: 0/2+. Tests: 0/3+`
* A test of `CalculatorSuite` succeeds
* The test classes of `app.test` become known
* The same line should show `Suites: 0/3. Tests: 1/3+: 1 succeeded`
* A second test of `CalculatorSuite` succeeds
* The third test of `CalculatorSuite` fails
* `CalculatorSuite` ends
* The same line should show `Suites: 1/3: 1 failed. Tests: 3/3+: 2 succeeded, 1 failed`
* `StackSuite` and `OrderSuite` start
* The same line should show `Suites: 1/3: 1 failed. Tests: 3/6: 2 succeeded, 1 failed`
* The remaining tests succeed
* The last module ends
* The progress line should be gone
* The human-readable output should end with `Suites: 3/3: 2 succeeded, 1 failed. Tests: 6/6: 5 succeeded, 1 failed`

### J-002 A script follows the tests through a file

Goal: Priya's script reports how far the tests have got, and the final counts.

Journey test: no

Each time is counted from the first counts line in `progress.txt`.

* Priya's build has the test module `core.test`
* `core.test` has one test class, `CalculatorSuite`, with 5 tests
* `progress.txt` holds the progress of an earlier evaluation of `scalatest/test`
* Priya runs `scalatest/test`, writing progress output alone to `progress.txt`
* `progress.txt` should hold only `Discovering Suites to run...`
* At 0 seconds, the test classes of `core.test` become known
* `progress.txt` should gain the line `Suites: 0/1. Tests: 0/0+` at once
* At 0.4 seconds, `CalculatorSuite` starts
* At 0.7 seconds, the first test succeeds
* `progress.txt` should not gain a line before 1 second
* At 1 second, `progress.txt` should gain only the line `Suites: 0/1. Tests: 1/5: 1 succeeded`
* No test ends between 1 second and 3.5 seconds
* `progress.txt` should not gain a line between 1 second and 3.5 seconds
* At 3.5 seconds, the second test fails
* `progress.txt` should gain the line `Suites: 0/1. Tests: 2/5: 1 succeeded, 1 failed` at once
* At 3.8 seconds, the remaining tests succeed
* At 3.8 seconds, the last module ends
* `progress.txt` should gain the line `Suites: 1/1: 1 failed. Tests: 5/5: 4 succeeded, 1 failed` at once

### J-003 A developer follows a terse file to see that tests are running

Goal: Priya, a developer, can tell at a glance that tests are running, and if anything has gone wrong.

Journey test: no

* Priya runs `scalatest/test`, writing terse progress alone to `dots.txt`
* Priya follows `dots.txt` as it grows
* Two tests succeed
* One test fails
* `dots.txt` should hold `..F`
* A test worker dies while a suite is running
* `dots.txt` should hold `..FAR`
* The last module ends
* `dots.txt` should hold only the characters of the results

### J-004 A developer checks in a CI log how far the tests have got

Goal: Priya, a developer, sees from the CI log that the tests are moving, and how many have failed so far.

Journey test: no

Each time is counted from the first counts line in the CI log.

* Priya's build has the test module `core.test`
* `core.test` has one test class, `CalculatorSuite`, with 5 tests
* Priya's CI job runs `scalatest/test` with the default output, on a console that cannot redraw
* The CI log should show `Discovering Suites to run...`
* At 0 seconds, the test classes of `core.test` become known
* The CI log should gain the line `Suites: 0/1. Tests: 0/0+` at once
* At 4 seconds, `CalculatorSuite` starts
* At 7 seconds, the first test succeeds
* The CI log should not gain a line before 10 seconds
* At 10 seconds, the CI log should gain only the line `Suites: 0/1. Tests: 1/5: 1 succeeded`
* No test ends between 10 seconds and 35 seconds
* The CI log should not gain a line between 10 seconds and 35 seconds
* At 35 seconds, the second test fails
* The CI log should gain the line `Suites: 0/1. Tests: 2/5: 1 succeeded, 1 failed` at once
* At 38 seconds, the remaining tests succeed
* At 38 seconds, the last module ends
* The CI log should not gain another line of progress output
* The human-readable output should follow the last counts line
* The human-readable output should end with `Suites: 1/1: 1 failed. Tests: 5/5: 4 succeeded, 1 failed`
