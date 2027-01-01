# Progress output on Mill's console

Scale: feature.

## Summary

While `scalatest/test` runs, neither the console nor any file shows how far the tests have got or what has failed so far. A developer, or a script that follows the run, learns this only when every run has ended. This feature writes the suite and test counts while the tests run, to the console and to files, and gives a file a terse form with one character for each result.

## Plan

[Plan: Progress output on Mill's console](https://github.com/jamesgorman2/scalatest/issues/514)

## Spec documents

- [SPECIFICATION-SCENARIOS.md](SPECIFICATION-SCENARIOS.md) — the scenarios.
- [SPECIFICATION-COVERAGE.md](SPECIFICATION-COVERAGE.md) — the existing test that this feature removes, what covers each journey step, and what covers each epic requirement.
- [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md) — how the consolidation library counts while runs are open, how the Mill plugin writes progress output, and the programmer tests of each kind of output.

## Scope

These terms are used throughout:

- The *counts line* is the line of suite and test counts that progress output writes and that human-readable output ends with. An example is `Suites: 12/40+: 9 succeeded, 2 failed, 1 aborted. Tests: 820/850+: 810 succeeded, 3 failed, 5 ignored, 2 pending`.
- The *summary line* is the counts line that ends human-readable output.
- *Terse progress* is progress output with the formatting character `t`.
- The *final counts* are the counts once every run and module has ended.
- A *console that can redraw* is one on which Mill draws its live prompt: Mill's ticker is on, and Mill knows the width of the user's terminal. Every other console is a *console that cannot redraw*, such as a CI log, output sent to a file or a pipe, any terminal under `--ticker false`, and Git Bash's MinTTY with `MSYS=disable_pcon`.
- The *progress line* is the one line that progress output updates in place on a console that can redraw.
- *No tests run at all* where no test in any selected module matches the filter arguments, or where `scalatest/test` cannot run one of the selected modules. In both cases `scalatest/test` fails and does not write any human-readable or JSON output, as it does today.
- A *progress file* is the file of an `-f` argument that has the reporter `P` and not the formatting character `t`. A *terse file* is the file of an `-f` argument that has both.

This feature creates or changes:

- **The counts line.** It replaces today's summary line, so progress output and human-readable output use one format.
  - Each half gives the number that have ended, a `/`, the number expected, and then each outcome that has a count above zero. The outcomes of suites are in the order succeeded, failed, aborted. The outcomes of tests are in the order succeeded, failed, canceled, ignored, pending.
  - A suite counts as ended where it ended with any of its three outcomes, aborted included. It counts as aborted where it ran and aborted, as failed where it ended otherwise and is a failed node, and as succeeded where it ended and is not a failed node. *Failed node* is defined in `.docs/ubiquitous-language.md` § Consolidation.
  - A test counts as ended where it succeeded, failed, was canceled, was ignored or is pending. An ignored test is therefore in both numbers.
  - A suite or test that is expected and has none of these outcomes counts only towards the number expected, as it does today. Examples are a test class that is not run and a test that was running when its test worker died.
  - The number of suites expected has a `+` after it until the test classes of every selected module are known, or can no longer become known.
  - The number of tests expected has a `+` after it until then, and until every expected suite has started or can no longer start. The tests of a suite are known only once the suite starts.
  - Mill reports that a module failed to compile only once the tests of every other module have ended. Both numbers therefore keep their `+` until then.
  - The counts leave out a module in which no test matched, and a test class that its completed run did not start on, as the summary line does today. Each counts until that is known, so the counts can fall.
- **When progress output starts and ends.**
  - It starts once the arguments are accepted, every module selector has named a test module, and every progress file and terse file is created. Otherwise `scalatest/test` fails before any test starts, and does not write any progress output.
  - It shows ScalaTest's message `Discovering Suites to run...` until the test classes of a first module are known. Terse progress does not show it.
  - It ends with the final counts only where no human-readable output follows it in the same output. Where no tests run at all, it therefore always ends with `Suites: 0/0. Tests: 0/0`. Terse progress never shows counts.
- **Progress output on the console.** It is written with the reporter `P` on `-o`, and where no `-o` is given.
- **Progress files.** `-fP <path>` writes a progress file. `-fHP <path>` writes progress output and then human-readable output to one file.
- **Terse files.** `-fPt <path>` and `-fHPt <path>` write terse progress in place of counts lines. Terse progress is for files only. Its characters are `.` for a test that succeeds, `F` for one that fails, `C` for one that is canceled, `I` for one that is ignored, `P` for one that is pending, `A` for a suite that aborts, `R` for a run that aborts, and `M` for a module that fails for a reason other than a failed suite, scope, test or run in it. The `M` of a module that failed to compile appears only once the tests of every other module have ended.
- **Files that fail during the run.** A progress file or terse file that can no longer be written does not stop the tests, and does not count as a failure for `--halt-on-failure`. `scalatest/test` deletes the file and fails once the tests have run.
- **The characters that progress output takes.** `P` alone takes `w`, and in an `-f` also `t`. `H` and `P` together take every character that `H` takes, and in an `-f` also `t`. A filtering character does not change what progress output writes.
- **The argument value that a build sets.** `Scalatest.Consolidation.P` has a method `t`, and so do its combinations with `H`. Only `.f` takes a reporter with `t`.
- **The documentation.** `mill-plugin/README.md` describes progress output, the character `t` and the counts line, and its examples of human-readable output end with the new summary line.

On a console that can redraw, Mill shortens the progress line to the width of the terminal by removing text from its middle, and limits how often the line is redrawn. Mill also limits its prompt to part of the height of the terminal. The progress line is the first line below Mill's header, so on a short terminal it can take the place of one of Mill's task lines.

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
