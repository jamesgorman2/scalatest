# Progress output on Mill's console: coverage

Part of [SPECIFICATION.md](SPECIFICATION.md), whose § Journeys holds each `J-nnn`. [SPECIFICATION-SCENARIOS-COUNTS-LINE.md](SPECIFICATION-SCENARIOS-COUNTS-LINE.md) holds S-001 to S-013 and S-051. [SPECIFICATION-SCENARIOS-PROGRESS-OUTPUT.md](SPECIFICATION-SCENARIOS-PROGRESS-OUTPUT.md) holds every other `S-nnn`.

## Existing tests removed

These tests assert that the summary line shows a count of zero, which this feature changes.

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/HumanReadableSummaryLineSpec.scala, A part of the summary line keeps its colour where its count is 0 / A run whose tests succeed, are ignored or are pending

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/HumanReadableSummaryLineSpec.scala, The human-readable output ends with one unindented summary line, each part in the colour of a line of its kind and every other character cyan / A run that aborts while a suite and a test are open

## Existing tests renamed

In `dotty/consolidation/src/test/scala/org/scalatest/consolidation/HumanReadableSummaryLineSpec.scala`, the Feature "The human-readable output ends with one unindented summary line, each part in the colour of a line of its kind and every other character cyan" becomes "The human-readable output ends with one unindented summary line". Its scenario "A test that runs twice counts twice" stays.

## Journey coverage

| Journey | Step | Covered by |
|---|---|---|
| J-001 | Priya runs `scalatest/test` on both modules, on a console that can redraw | S-015, S-021, S-027, S-028, S-029, S-043, S-047, S-048, S-052 |
| J-001 | The test classes of `core.test` become known before those of `app.test` | S-007, S-022 |
| J-001 | `CalculatorSuite` starts | S-009 |
| J-001 | The progress line should show `Suites: 0/2+. Tests: 0/3+` | S-007, S-009, S-014 |
| J-001 | A test of `CalculatorSuite` succeeds | S-001, S-014 |
| J-001 | The test classes of `app.test` become known | S-008 |
| J-001 | The same line should show `Suites: 0/3. Tests: 1/3+: 1 succeeded` | S-001, S-008, S-009, S-014 |
| J-001 | A second test of `CalculatorSuite` succeeds | S-001, S-014 |
| J-001 | The third test of `CalculatorSuite` fails | S-002, S-005, S-006 |
| J-001 | `CalculatorSuite` ends | S-003, S-004 |
| J-001 | The same line should show `Suites: 1/3: 1 failed. Tests: 3/3+: 2 succeeded, 1 failed` | S-002, S-003, S-009, S-014 |
| J-001 | `StackSuite` and `OrderSuite` start | S-010, S-011, S-012 |
| J-001 | The same line should show `Suites: 1/3: 1 failed. Tests: 3/6: 2 succeeded, 1 failed` | S-010, S-014 |
| J-001 | The remaining tests succeed | S-001, S-014 |
| J-001 | The last module ends | S-013, S-026, S-051 |
| J-001 | The progress line should be gone | S-026 |
| J-001 | The human-readable output should end with `Suites: 3/3: 2 succeeded, 1 failed. Tests: 6/6: 5 succeeded, 1 failed` | S-013, S-026 |
| J-002 | Priya runs `scalatest/test`, writing progress output alone to `progress.txt` | S-037, S-038, S-047, S-048 |
| J-002 | `progress.txt` should hold only `Discovering Suites to run...` | S-021, S-037 |
| J-002 | At 0 seconds, the test classes of `core.test` become known | S-046 |
| J-002 | `progress.txt` should gain the line `Suites: 0/1. Tests: 0/0+` at once | S-007, S-008, S-009, S-046 |
| J-002 | At 0.4 seconds, `CalculatorSuite` starts | S-010, S-018 |
| J-002 | At 0.7 seconds, the first test succeeds | S-018, S-019 |
| J-002 | `progress.txt` should not gain a line before 1 second | S-018 |
| J-002 | At 1 second, `progress.txt` should gain only the line `Suites: 0/1. Tests: 1/5: 1 succeeded` | S-010, S-019 |
| J-002 | No test ends between 1 second and 3.5 seconds | S-020 |
| J-002 | `progress.txt` should not gain a line between 1 second and 3.5 seconds | S-020 |
| J-002 | At 3.5 seconds, the second test fails | S-017 |
| J-002 | `progress.txt` should gain the line `Suites: 0/1. Tests: 2/5: 1 succeeded, 1 failed` at once | S-002, S-017 |
| J-002 | At 3.8 seconds, the remaining tests succeed | S-039 |
| J-002 | At 3.8 seconds, the last module ends | S-023, S-024, S-040, S-041, S-042, S-050 |
| J-002 | `progress.txt` should gain the line `Suites: 1/1: 1 failed. Tests: 5/5: 4 succeeded, 1 failed` at once | S-003, S-023, S-024 |
| J-003 | Priya runs `scalatest/test`, writing terse progress alone to `dots.txt` | S-034, S-043, S-044, S-045, S-049 |
| J-003 | Priya follows `dots.txt` as it grows | S-031 |
| J-003 | Two tests succeed | S-030, S-031 |
| J-003 | One test fails | S-030 |
| J-003 | `dots.txt` should hold `..F` | S-030 |
| J-003 | A test worker dies while a suite is running | S-030, S-032 |
| J-003 | `dots.txt` should hold `..FAR` | S-032 |
| J-003 | The last module ends | S-030, S-033, S-035, S-036 |
| J-003 | `dots.txt` should hold only the characters of the results | S-033, S-034, S-035 |
| J-004 | Priya's CI job runs `scalatest/test` with the default output, on a console that cannot redraw | S-016, S-027, S-047, S-048 |
| J-004 | The CI log should show `Discovering Suites to run...` | S-021 |
| J-004 | At 0 seconds, the test classes of `core.test` become known | S-046 |
| J-004 | The CI log should gain the line `Suites: 0/1. Tests: 0/0+` at once | S-007, S-008, S-009, S-046 |
| J-004 | At 4 seconds, `CalculatorSuite` starts | S-010, S-018 |
| J-004 | At 7 seconds, the first test succeeds | S-018, S-019 |
| J-004 | The CI log should not gain a line before 10 seconds | S-018 |
| J-004 | At 10 seconds, the CI log should gain only the line `Suites: 0/1. Tests: 1/5: 1 succeeded` | S-010, S-019 |
| J-004 | No test ends between 10 seconds and 35 seconds | S-020 |
| J-004 | The CI log should not gain a line between 10 seconds and 35 seconds | S-020 |
| J-004 | At 35 seconds, the second test fails | S-016, S-017 |
| J-004 | The CI log should gain the line `Suites: 0/1. Tests: 2/5: 1 succeeded, 1 failed` at once | S-002, S-017 |
| J-004 | At 38 seconds, the remaining tests succeed | S-018, S-025 |
| J-004 | At 38 seconds, the last module ends | S-025 |
| J-004 | The CI log should not gain another line of progress output | S-025 |
| J-004 | The human-readable output should follow the last counts line | S-025, S-027 |
| J-004 | The human-readable output should end with `Suites: 1/1: 1 failed. Tests: 5/5: 4 succeeded, 1 failed` | S-003, S-013, S-025 |

## Epic coverage

| Epic requirement | Covered by |
|---|---|
| R-153 | S-028 |
| R-050a | S-015 |
| R-048 | S-023, S-025, S-026, S-027, S-043 |
| R-049a | S-023, S-025, S-028, S-036 |
| R-138 | S-029, S-030, S-043, S-052 |
| R-199 | S-030, S-043, S-045 |
| R-077 | S-037 |
| R-163 | S-038 |
| R-164 | S-038 |
| R-165 | S-040, S-050 |
| R-166 | S-042 |
| R-147 | S-041 |
| R-140 | S-025, S-026, S-036 |
| R-141 | S-013, S-025 |
| R-090a | S-001, S-002, S-003, S-004, S-005, S-048, S-051 |
| R-198 | S-030, S-031, S-032, S-033, S-034, S-035, S-049, FR-001 |
| R-090b | S-007, S-008, S-009, S-010, S-011, S-012, S-019, FR-001 |
| R-090c | S-014, S-017, S-031, S-046 |
| R-090d | S-018, S-019, S-020, S-024, FR-003 |
| R-090e | S-006, S-029, S-030 |
| R-089 | S-014, S-016, S-022, FR-002, FR-003, FR-005, FR-006 |
| R-091 | S-015, FR-004 |
