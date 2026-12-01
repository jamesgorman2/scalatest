# Test changes: the emitter and the launchers

Part of [TEST-CHANGES.md](TEST-CHANGES.md).

## Summary

These entries cover the test event log emitter, `Framework`, `Runner` and the sbt projects that test them. The production code they cover is under `jvm/core`, the style traits' projects `jvm/*spec`, `dotty/core`, `dotty/scalactic`, `jvm/scalactic-macro`, `js/core` and `native/core`. The tests are in `jvm/scalatest-test` and `dotty/scalatest-test`, apart from EM-013's test, which only `scalatestTestDottyJS` and `scalatestTestDottyNative` compile.

Nearly every out-of-process test here runs `Runner` or `Framework` inside the sbt test JVM. Such a test leaves the test JVM's memory only because the launcher writes a temporary event-log file, and sometimes because `Runner` reads a runpath. The entries move these tests to in-memory locations. Some locations exist today: an emitter writing to memory, `Framework#ScalaTestRunner`'s emitter parameter, and `Runner.doRunRunRunDaDoRunRun`'s hand-off and start parameters. R7 and R8 add the rest (EM-001, EM-002). 149 decoder scenarios and duplicate tests are deleted. 13 out-of-process tests stay in the target set, and EM-006, EM-040 and EM-041 add three more.

## Parts

Each entry depends only on entries with lower ids. In the parts below, each entry's id is higher than the id of every entry before it, except EM-039, which sits after EM-004 in `TEST-CHANGES-EMITTER-SEAMS.md` § TestEventLogEmitter.

- [TEST-CHANGES-EMITTER-SEAMS.md](TEST-CHANGES-EMITTER-SEAMS.md): EM-001 to EM-007, EM-009 to EM-013, and EM-039. The R7 and R8 refactors, the in-memory run helpers, the emitter's own tests, the unit tests of `RegisteredSuite`, `SuiteNodeTable` and `Engine`, and the line-separator edits.
- [TEST-CHANGES-EMITTER-SCENARIOS.md](TEST-CHANGES-EMITTER-SCENARIOS.md): EM-015 to EM-026. The decoder scenarios, the duplicates, and the BDD run scenarios whose rule belongs to the emitter or to the structure it writes.
- [TEST-CHANGES-EMITTER-LAUNCHES.md](TEST-CHANGES-EMITTER-LAUNCHES.md): EM-027 to EM-038, and EM-040 to EM-042. The tests whose rule belongs to `Framework`, to `Runner` or to discovery. The out-of-process tests that the target set keeps for the launchers, and the two that EM-040 and EM-041 add. The scenarios of a run's ending whose check another run scenario's steps state.

## Sources and paths

- "The first analysis" is [../research/integration-test-redundancy.md](../research/integration-test-redundancy.md).
- "The emitter analysis" is [research/emitter-test-levels.md](research/emitter-test-levels.md).
- The path prefixes `E/`, `EV/`, `JT/`, `J/` and `T/` are the emitter analysis's (§ Sources and path prefixes).

A scenario is named by its title. A parameterised title is written with `…` in place of the varying part.

## Findings that need no entry

- The changed expected strings in `jvm/scalatest-test` and `jvm/scalactic-test` only follow an output change.
- `JT/tools/StringReporterSuite.scala`'s test "toPossiblyColoredText should colour each line of a string split by the platform line separator and keep the separator between them" is an in-process unit test of new behaviour. No other test asserts the same rule: the `StringReporterSuite` test before it only counts colour codes.
- The emitter analysis § 2.2 lists units whose lowest test is a module test. It finds that a suite run is their natural level. Those module tests run in process, so they need no change. The module tests of `TestEventLogEmitter`'s hand-off and node assignment (emitter analysis § 2.3) also run in process, and also need no change.
- The units in the emitter analysis § 2.5 have unit tests.
- The tests that existed before the branch (emitter analysis § 1.4) are outside this feature's scope.
- `PlatformRuns` belongs to `dotty/compatibility-test`, which [SPECIFICATION.md](SPECIFICATION.md) § Out of scope leaves out.
