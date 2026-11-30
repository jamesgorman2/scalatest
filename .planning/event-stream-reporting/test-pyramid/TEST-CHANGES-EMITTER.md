# Test changes: the emitter and the launchers

Part of [TEST-CHANGES.md](TEST-CHANGES.md).

## Summary

These entries cover the test event log emitter, `Framework`, `Runner` and the sbt projects that test them. The production code is under `jvm/core`, `dotty/core`, `dotty/scalactic`, `dotty/matchers-core`, the `jvm/*spec` style traits, `jvm/scalactic*`, `js/`, `native/` and `dotty/common-test`. The tests are in `jvm/scalatest-test`, `jvm/scalactic-test` and `dotty/scalatest-test`.

Nearly every out-of-process test here runs `Runner` or `Framework` inside the sbt test JVM. The test is out of process only because the launcher writes a temporary event-log file, and sometimes because `Runner` reads a runpath. The entries move these tests to in-memory locations. Some locations exist today: an emitter writing to memory, `Framework#ScalaTestRunner`'s emitter parameter, and `Runner.doRunRunRunDaDoRunRun`'s hand-off and start parameters. R7 and R8 add the rest (EM-001, EM-002). About 140 decoder scenarios and duplicate tests are deleted. 13 out-of-process tests stay in the target set, and EM-006 adds one more.

## Parts

Entry ids increase in dependency order across the parts. The exception is EM-039, which sits after EM-004 in `TEST-CHANGES-EMITTER-SEAMS.md` § TestEventLogEmitter. Every entry depends only on entries with lower ids.

- [TEST-CHANGES-EMITTER-SEAMS.md](TEST-CHANGES-EMITTER-SEAMS.md): EM-001 to EM-013, and EM-039. The R7 and R8 refactors, the in-memory run helpers, the emitter's own tests, and the line-separator edits.
- [TEST-CHANGES-EMITTER-SCENARIOS.md](TEST-CHANGES-EMITTER-SCENARIOS.md): EM-015 to EM-026. The decoder scenarios, the duplicates, and the BDD run scenarios whose rule belongs to the emitter or to the structure it writes.
- [TEST-CHANGES-EMITTER-LAUNCHES.md](TEST-CHANGES-EMITTER-LAUNCHES.md): EM-027 to EM-038. The tests whose rule belongs to `Framework`, to `Runner` or to discovery, and the out-of-process tests of the target set that the launches keep.

## Sources and paths

- "The first analysis" is [../research/integration-test-redundancy.md](../research/integration-test-redundancy.md).
- "The emitter analysis" is [research/emitter-test-levels.md](research/emitter-test-levels.md).
- `E/` is `dotty/scalatest-test/src/test/scala/org/scalatest/tools/`.
- `EV/` is `dotty/scalatest-test/src/test/scala/org/scalatest/events/`.
- `JT/` is `jvm/scalatest-test/src/test/scala/org/scalatest/`.
- `J/` is `jvm/core/src/main/scala/org/scalatest/`.
- `T/` is `dotty/core/src/main/scala/org/scalatest/tools/`.

A scenario is named by its title. A parameterised title is written with `…` in place of the varying part.

## Findings that need no entry

- The changed expected strings in `jvm/scalatest-test` and `jvm/scalactic-test` only follow an output change.
- `JT/tools/StringReporterSuite.scala`'s test "toPossiblyColoredText should colour each line of a string split by the platform line separator and keep the separator between them" is an in-process unit test of new behaviour. No other test asserts the same rule, because the test before it only counts colour codes.
- The emitter analysis § 2.2 lists units whose lowest test is a module test. It finds that a suite run is their natural level. Those module tests run in process, so they need no change. The same holds for `TestEventLogEmitter`'s hand-off and node assignment (§ 2.3), whose module tests run in process too.
- The units in the emitter analysis § 2.5 have unit tests.
- The tests that existed before the branch (emitter analysis § 1.4) are outside this feature's scope.
- The rows and seams that belong to `dotty/compatibility-test` are out of scope: K:recorded-3.2.20-outcomes, K:runner-exit, R9 and `PlatformRuns`.
