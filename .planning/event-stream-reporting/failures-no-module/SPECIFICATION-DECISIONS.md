The decisions behind [SPECIFICATION.md](SPECIFICATION.md).

## After a failure that belongs to no module, the test command waits for each started module's tests to end before it writes the consolidated output.

**Alternatives**

- Writing each module whose tests started in its state when the failure occurs cannot work, as `Consolidation.end` throws while any run's event stream is open (`dotty/consolidation/src/main/scala/org/scalatest/consolidation/Consolidation.scala`, `Consolidation.end`, which first checks each run with `RunFeed.requireEventStreamEnded`).
- Ending each open run when the failure occurs leaves the run's open suites, scopes and tests unaborted until the roadmap's feature 8 is built (`../ROADMAP.md` § 8. JVM runs that do not complete).

**Reasoning** The plugin owns each module's run-task body, so it can wait for that body to return with no library change. Waiting also gives every started module its full results.

**Costs** A module whose tests start and never end keeps the test command waiting, as such a module does today. If a module's started tests end without returning control to the test command after the failure, the test command writes no consolidated output.

**Settled by** [Wait for started modules' tests, or end open runs at the catch?](https://github.com/jamesgorman2/scalatest/issues/289)

---

## The outcomes of the root and of a module whose tests did not run, the root's human-readable output, the report of an unwritable output file, and the failures of a module whose compile failed without a failure that belongs to no module rest on existing tests, not on this feature's acceptance criteria.

**Alternatives**

- Keeping an acceptance criterion for each of these behaviours cannot work, as `build-loop` requires each criterion to keep its own acceptance test and forbids proving again what an existing test proves.
- Rewording each such criterion to the part only this feature delivers leaves the criteria for the root's outcome and for the outcome of a module whose tests did not run restating the criteria that attach their failures, and leaves the other criteria with no part of their own.

**Reasoning** A failure attached to the root or to a module gives that node its outcome and its human-readable lines through library code that existing tests prove. The runner writes every output, and reports an output file it cannot write, through plugin code whose existing tests run against the changed `TestCommandRun`. What this feature adds is attaching the failures, which AC-001 and AC-007 state.

**Costs** These behaviours rest on existing tests and on `TestCommandRun` writing the consolidated output after a failure attached to the root through the same code as after a module's failure. A `TestCommandRun` that wrote the consolidated output on a path of its own after a failure attached to the root could break these behaviours unnoticed.

**Settled by** [Which acceptance criteria that existing tests already prove does the spec keep?](https://github.com/jamesgorman2/scalatest/issues/356)

**See**

- The root with a failure is aborted: `dotty/consolidation/src/test/scala/org/scalatest/consolidation/JsonOutputRunAndRootSpec.scala`, "Output and failures attached to the root are written on the root: discovery fails".
- The root has no outcome after a module's compile fails:
  - `mill-plugin/plugin/test/src/org/scalatest/mill/EveryModuleRunsSpec.scala`, "broken.test does not compile, flags --keep-going";
  - `dotty/consolidation/src/test/scala/org/scalatest/consolidation/JsonWriterSpec.scala`, "The JSON output's root when given no failure or output, though a module was given both".
- The human-readable output on stdout and in an `-fH` file shows the root as aborted:
  - `dotty/consolidation/src/test/scala/org/scalatest/consolidation/HumanReadableOutputSpec.scala`, "The root's failures should show the root's abort and each failure in red";
  - `dotty/consolidation/src/test/scala/org/scalatest/consolidation/HumanReadableRunSpec.scala`, "A failure of a runner that is not a run fails the consolidation, and sits under the root's abort line";
  - `mill-plugin/plugin/test/src/org/scalatest/mill/OutputFilesSpec.scala`, "An -fH path inside a file fails the test command with the other outputs written".
- A module whose tests never started is aborted:
  - `dotty/consolidation/src/test/scala/org/scalatest/consolidation/JsonWriterSpec.scala`, "A module of the JSON output when given a failure but no run";
  - `mill-plugin/plugin/test/src/org/scalatest/mill/EveryModuleRunsSpec.scala`, "broken.test does not compile, flags --keep-going".
- Mill's report names an output file that cannot be written:
  - `mill-plugin/plugin/test/src/org/scalatest/mill/EveryModuleRunsSpec.scala`, "A test of alpha.test fails and the JSON output cannot be written";
  - `mill-plugin/plugin/test/src/org/scalatest/mill/OutputFilesSpec.scala`, "An -fH path inside a file fails the test command with the other outputs written";
  - `mill-plugin/plugin/test/src/org/scalatest/mill/filesystem/ConsolidatedOutputFileSpec.scala`, "fails with the cause, and keeps the file, where a file was put at its path after it was deleted".
- A module whose compile failed holds no failure saying its tests did not run when no failure belongs to no module: `mill-plugin/plugin/test/src/org/scalatest/mill/EveryModuleRunsSpec.scala`, "broken.test does not compile, flags --keep-going".

---
