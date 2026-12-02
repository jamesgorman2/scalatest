The decisions behind [SPECIFICATION.md](SPECIFICATION.md).

## After a failure that belongs to no module, the test command waits for each started module's tests to end before it writes the consolidated output.

**Alternatives**

- Writing each module whose tests started in its state when the failure occurs cannot work, as `Consolidation.end` throws while any run's event stream is open (`dotty/consolidation/src/main/scala/org/scalatest/consolidation/Consolidation.scala`, `Consolidation.end`, which first checks each run with `RunFeed.requireEventStreamEnded`).
- Ending each open run when the failure occurs leaves the run's open suites, scopes and tests unaborted until the roadmap's feature 8 is built (`../ROADMAP.md` § 8. JVM runs that do not complete).

**Reasoning** The plugin owns each module's run-task body, so it can wait for that body to return with no library change. Waiting also gives every started module its full results.

**Costs** A module whose tests start and never end keeps the test command waiting, as such a module does today. If a module's started tests end without returning control to the test command after the failure, the test command writes no consolidated output.

**Settled by** [Wait for started modules' tests, or end open runs at the catch?](https://github.com/jamesgorman2/scalatest/issues/289)

---

## A behaviour rests on existing tests instead of an acceptance criterion only where existing tests prove all of it and no epic requirement that this feature addresses depends on its criterion alone.

**Alternatives**

- Leaving every behaviour whose library part a library test proves to that test leaves the epic requirements on outcomes and on the root's human-readable output with no criterion here.
- Keeping a criterion for every behaviour cannot work, as `build-loop` forbids proving again what an existing test proves.

**Reasoning** The criteria for the outcome of the root, for the outcome of a module whose tests never started, and for the root in the human-readable output are this feature's only criteria for the epic requirements they address, so these criteria stay although a library test proves the library's part. No existing test proves that the test command leaves the root, or a module whose tests never started, with the outcome aborted after a failure that belongs to no module. Two behaviours rest on existing tests instead: Mill's report naming an output file that cannot be written after a failure that belongs to no module, and a module whose compile failed holding no failure saying that its tests did not run when no failure belongs to no module. Existing plugin tests that run the test command prove all of each of these two behaviours, and another criterion of this feature addresses each epic requirement that these two behaviours bear on.

**Costs** The criteria for the outcomes and the human-readable output pass through library code that library tests already prove. Mill's report of an unwritable output file after a failure that belongs to no module rests on the test command writing the consolidated output, and choosing the test command's failure, through the same code as after a module's failure, so a test command with a path of its own for the root's failure could break that report unnoticed.

**Settled by** [Which acceptance criteria that existing tests already prove does the spec keep?](https://github.com/jamesgorman2/scalatest/issues/356)

**See**

- The epic coverage table: [SPECIFICATION.md](SPECIFICATION.md) § Acceptance criteria.
- Mill's report names an output file that cannot be written:
  - `mill-plugin/plugin/test/src/org/scalatest/mill/EveryModuleRunsSpec.scala`, "A test of alpha.test fails and the JSON output cannot be written";
  - `mill-plugin/plugin/test/src/org/scalatest/mill/OutputFilesSpec.scala`, "An -fH path inside a file fails the test command with the other outputs written";
  - `mill-plugin/plugin/test/src/org/scalatest/mill/filesystem/ConsolidatedOutputFileSpec.scala`, "fails with the cause, and keeps the file, where a file was put at its path after it was deleted".
- A module whose compile failed holds no failure saying its tests did not run when no failure belongs to no module: `mill-plugin/plugin/test/src/org/scalatest/mill/EveryModuleRunsSpec.scala`, "broken.test does not compile, flags --keep-going".

---
