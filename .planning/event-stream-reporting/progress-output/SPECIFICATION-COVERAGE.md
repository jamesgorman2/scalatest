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
| J-001 | Priya runs `scalatest/test` on both modules, on a console that can redraw | S-015, S-021, S-027, S-028, S-029, S-043, S-044, S-045, S-047, S-048, S-052 |
| J-001 | The test classes of `core.test` become known before those of `app.test` | S-007, S-022, S-046 |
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
| J-002 | Priya runs `scalatest/test`, writing progress output alone to `progress.txt` | S-021, S-034, S-038, S-046, S-047, S-048, S-049 |
| J-002 | `progress.txt` should not hold the earlier progress when the first test starts | S-037 |
| J-002 | Tests end over several seconds | S-030, S-031, S-032, S-033, S-039 |
| J-002 | `progress.txt` should gain a line with the latest counts, at most once a second | S-016, S-017, S-018, S-019, S-020 |
| J-002 | The lines already in `progress.txt` should be unchanged | S-017 |
| J-002 | The last module ends | S-024, S-025, S-035, S-036, S-040, S-041, S-042, S-050 |
| J-002 | The last line of `progress.txt` should be the final counts, without a `+` | S-023, S-024 |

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
| R-089 | S-014, S-016, S-022, FR-002, FR-003, FR-005 |
| R-091 | S-015, FR-004 |
