# Mill plugin: test changes

## Summary

This is the Mill plugin's part of the work list in [TEST-CHANGES.md](TEST-CHANGES.md), which states the entry format. It covers the plugin's production code (`mill-plugin/plugin/src/`), its unit tests (`mill-plugin/plugin/test/src/`) and its integration specs (`mill-plugin/plugin/integration/src/`). It has 73 entries, MP-001 to MP-073, in three parts. The parts are in dependency order, and so are the entries within each part.

Of the 222 integration testcases, 126 are deleted, 64 move in process, 29 stay out of process as the target set, and the 2 in `IT/EveryScenarioHasAnAreaTagSpec.scala` are converted. The `IT/HeaderPluginSpec.scala` test "… with a test module on Scala 3.3 has that line, naming the plugin's own version, as its whole header" reads only a checked-in fixture file, so it is in-process already and has no entry. Of the unit module's 67 temp-file testcases, 52 move in memory, and the 15 of `U/ConsolidatedOutputFileSpec.scala` stay as the file adapter's contract test. MP-047 to MP-049 and MP-057 then delete or reduce the unit testcases that the scenarios they move repeat. MP-050 deletes the three consolidation library tests that its moved encoding scenario repeats. The unit module's 2 tests of `filesystemIgnoresCase` also stay out of process.

| End state | Entries |
|---|---|
| refactor | 10 |
| add | 8 |
| move | 16 |
| keep out-of-process | 20 |
| share setup | 2 |
| delete | 16 |
| convert | 1 |

## Parts

- [TEST-CHANGES-MILL-PLUGIN-SEAMS.md](TEST-CHANGES-MILL-PLUGIN-SEAMS.md) - MP-001 to MP-026: seams that let in-process tests reach the plugin's own decisions, the tests they enable, and the unit module's file-system tests.
- [TEST-CHANGES-MILL-PLUGIN-CONTRACTS.md](TEST-CHANGES-MILL-PLUGIN-CONTRACTS.md) - MP-027 to MP-043: the integration tests that stay, with their extensions and shared setup.
- [TEST-CHANGES-MILL-PLUGIN-SCENARIOS.md](TEST-CHANGES-MILL-PLUGIN-SCENARIOS.md) - MP-044 to MP-073: the integration scenarios that are deleted, moved in process or converted, grouped by the production unit or seam that holds each scenario's rule.

## Conventions

- **The two analyses.** "The first analysis" is [../research/integration-test-redundancy.md](../research/integration-test-redundancy.md). "The levels analysis" is [research/mill-plugin-test-levels.md](research/mill-plugin-test-levels.md). Each **Source** field cites one of them by section.
- **Path prefixes.** `S/`, `U/`, `IT/` and `C/` are the first analysis's (§ Short answer, "Path prefixes used below").
- **Seams and refactors.** K:<seam> names a Mill seam of the first analysis § 5.1, and R1 to R10 name the refactors of its § 6.
- **A moved scenario.** An integration scenario that moves stays an `AnyFeatureSpec` scenario with `GivenWhenThen`, with its wording unchanged, in the plugin's unit test module unless its entry names another project. Its automation drives the location its entry names. Where a moved scenario and an existing non-BDD test then assert the same rule, the non-BDD test is deleted, or reduced to the cases that no scenario states. MP-047, MP-048, MP-049, MP-050 and MP-057 name each non-BDD test they delete or reduce, and MP-047 to MP-050 name each that they leave.
- **A repeat of a consolidation scenario.** An integration scenario that repeats a BDD scenario of `dotty/consolidation` is deleted, and the consolidation scenario is its remaining test. [TEST-CHANGES-CONSOLIDATION.md](TEST-CHANGES-CONSOLIDATION.md) owns those scenarios.
- **Out-of-process tests beyond the first analysis's kept set.** Each entry that adds an out-of-process test (MP-005, MP-008, MP-016), or keeps one that the first analysis's kept set does not list (MP-004, MP-009, MP-071), names its external surface and why no test double can stand in for it. That puts the test in the target set ([SPECIFICATION.md](SPECIFICATION.md) § Test placement rules).
