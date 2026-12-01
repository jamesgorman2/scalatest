# Test changes: the consolidation library

## Summary

This part of [TEST-CHANGES.md](TEST-CHANGES.md) covers `dotty/consolidation/`. No test of the library starts a process. The library's out-of-process tests are the 6 `Framework` runs that write a temp event-log file. Most BDD scenarios run every class of the library through `Consolidation`, so one rule of `TreeAssembler`, `RecordedRun` or `ConsolidatedModule` is asserted through both writers by many scenarios. The entries give the scenarios a tree built in code, move each one to the class that owns the rule its title names, add unit tests for the edge cases no scenario states, and delete the duplicates.

## Parts

- [TEST-CHANGES-CONSOLIDATION-ASSEMBLY-AND-HUMAN-READABLE.md](TEST-CHANGES-CONSOLIDATION-ASSEMBLY-AND-HUMAN-READABLE.md) - CO-001 to CO-015, CO-032 and CO-034: the builder of built trees, `RecordedRun`, `TreeAssembler`, `HumanReadableOutput`, `FilteringCharacter`, `SummaryLine`, the writers and run numbering.
- [TEST-CHANGES-CONSOLIDATION-JSON-AND-STATE.md](TEST-CHANGES-CONSOLIDATION-JSON-AND-STATE.md) - CO-016 to CO-027, CO-029 to CO-031, CO-033, CO-035 and CO-036: `JsonOutput`, the abort of open nodes, `Consolidation` and `RunFeed`, and the `Framework` runs.

## Conventions

Path prefixes:

- `C/` is `dotty/consolidation/src/test/scala/org/scalatest/consolidation/`.
- `CM/` is `dotty/consolidation/src/main/scala/org/scalatest/consolidation/`.

Sources:

- "First analysis" is `../research/integration-test-redundancy.md`.
- "Levels analysis" is `research/consolidation-test-levels.md`.
- "Emitter analysis" is `research/emitter-test-levels.md`.

Terms:

- A **built tree** is an `AssembledNode` tree, an `AssembledRun` or a `ConsolidatedRoot` that the builder of CO-001 makes in code, with no event fed.
- A scenario moved onto a built tree no longer asserts the rules that assembled the tree. Each such rule keeps the one test that the moving entry names.

Reads of checked-in files stay in process. `C/MillPluginDocuments.scala` reads `README.md`, `JSON.md` and `consolidated.schema.json` from the Mill plugin's checked-in folder through the path that the test resource `repository.properties` gives. A read through a file path counts as a read of a read-only checked-in resource. [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules gives `consolidated.schema.json` as its example of such a resource, and this helper reads that file through a file path. So the 3 scenarios of `C/MillPluginDocumentationSpec.scala` and the 7 tests that call `schemaValidRoot` or `schemaViolationsOf` need no entry for their file reads. The levels analysis § 2.4 counts them as integration tests; under [SPECIFICATION.md](SPECIFICATION.md) they are in-process tests.

MP-050, MP-051 and MP-059 of [TEST-CHANGES-MILL-PLUGIN-SCENARIOS.md](TEST-CHANGES-MILL-PLUGIN-SCENARIOS.md) move Mill scenarios into this library's tests, among them the tests of the three gaps that the first analysis § 10 says only a `Framework` run reaches. Neither this part nor [TEST-CHANGES-EMITTER.md](TEST-CHANGES-EMITTER.md) adds a test of a rule that those moved scenarios state.

Where an entry keeps a consolidation scenario that a Mill integration scenario repeats (first analysis § 1.2), the entry says so. [TEST-CHANGES-MILL-PLUGIN.md](TEST-CHANGES-MILL-PLUGIN.md) owns the Mill scenarios.
