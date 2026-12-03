The decisions behind [SPECIFICATION.md](SPECIFICATION.md).

## After a root failure, the test command waits for each started module's tests to end before it writes the consolidated output.

**Alternatives**

- Writing the root that `Consolidation.root` builds at the moment of the root failure leaves each test still running at that moment with no outcome, contrary to `SPECIFICATION.md` AC-005. It also drops every result that arrives later.
- Ending each open run when the root failure occurs leaves the run's open suites, scopes and tests unaborted until the roadmap's feature 8 is built (`../ROADMAP.md` § 8. JVM runs that do not complete).

**Reasoning** The plugin owns each module's run-task body, so it can wait for that body to return. Waiting gives every started module its full results.

**Costs** A module whose tests start and never end keeps the test command waiting, as such a module does today. If, after a root failure, a module's started tests end without returning control to the test command, the test command writes no consolidated output.

**Settled by** [Wait for started modules' tests, or end open runs at the catch?](https://github.com/jamesgorman2/scalatest/issues/289)

---

## A behaviour rests on existing tests instead of an acceptance criterion only where existing tests prove all of it and no epic requirement that this feature addresses depends on its criterion alone.

**Alternatives**

- Leaving every behaviour to the library tests that prove its library part would leave the epic requirements on outcomes, and on the root in the human-readable output, with no criterion in this specification.
- Keeping a criterion for every behaviour cannot work, as `build-loop` forbids proving again what an existing test proves.

**Reasoning** The criteria for the outcome of the root, of a module and of a run, and for the root in the human-readable output, stay, because these criteria are this feature's only criteria for `../SPECIFICATION.md` R-098f, R-098e, R-098d and R-143. Each acceptance test of the criteria for the outcomes tests the outcome that `Consolidation.root` decides, not how a writer writes that outcome, so it replaces no test of the outputs. Existing tests prove three behaviours in full: Mill's report naming an output file that cannot be written (the test command writes the consolidated output through the same code whether or not a root failure occurs); a module whose compile failed holding no failure saying that its tests did not run when no root failure occurs; and each run's outcome in the human-readable and JSON outputs being unchanged. Each epic requirement that these behaviours bear on is still addressed by a criterion of this feature for another behaviour.

**Costs** The acceptance test of `SPECIFICATION.md` AC-004 replaces the `HumanReadableOutput` test of the root's abort line and checks no colour, so no test proves that `HumanReadableOutput` shows that line in red. Only tests in which no root failure occurs prove Mill's report of an output file that cannot be written, so if the test command handled a root failure through code of its own, a fault in that code could break the report unnoticed.

**Settled by** [Which acceptance criteria that existing tests already prove does the spec keep?](https://github.com/jamesgorman2/scalatest/issues/356)

**See**

- The epic coverage table: [SPECIFICATION.md](SPECIFICATION.md) § Acceptance criteria.
- Mill's report names an output file that cannot be written:
  - `mill-plugin/plugin/test/src/org/scalatest/mill/EveryModuleRunsSpec.scala`, "A test of alpha.test fails and the JSON output cannot be written";
  - `mill-plugin/plugin/test/src/org/scalatest/mill/OutputFilesSpec.scala`, "An -fH path inside a file fails the test command with the other outputs written";
  - `mill-plugin/plugin/test/src/org/scalatest/mill/filesystem/ConsolidatedOutputFileSpec.scala`, "fails with the cause, and keeps the file, where a file was put at its path after it was deleted".
- A module whose compile failed holds no failure saying its tests did not run when no root failure occurs: `mill-plugin/plugin/test/src/org/scalatest/mill/EveryModuleRunsSpec.scala`, "broken.test does not compile, flags --keep-going".
- The JSON writer tests that stay, narrowed to writing the outcome that a root or module carries, given a root or module that carries `Aborted` or carries no outcome:
  - `dotty/consolidation/src/test/scala/org/scalatest/consolidation/JsonOutputRunAndRootSpec.scala`, "The root node holds the outcome the root carries";
  - `dotty/consolidation/src/test/scala/org/scalatest/consolidation/JsonWriterSpec.scala`, "The JSON output's root when given no failure or output, though a module was given both should have no outcome, failures or output";
  - `dotty/consolidation/src/test/scala/org/scalatest/consolidation/JsonWriterSpec.scala`, "A module of the JSON output when given a failure but no run should be written with no run node, aborted with that failure".
- Each run's outcome in the outputs:
  - `dotty/consolidation/src/test/scala/org/scalatest/consolidation/JsonOutputRunAndRootSpec.scala`, the scenarios "A run node records the outcome its run carries", for runs that carry no outcome, the outcome stopped and the outcome aborted;
  - `dotty/consolidation/src/test/scala/org/scalatest/consolidation/HumanReadableRunSpec.scala`, "A completed run with no output attached shows no line, so its suites sit under the module's line", and Feature "Runs that abort or stop".

---
