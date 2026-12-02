The decisions behind [SPECIFICATION.md](SPECIFICATION.md).

## After a failure that belongs to no module, the test command waits for each started module's tests to end before it writes the consolidated output.

**Alternatives**

- Writing each module whose tests started in its state when the failure occurs cannot work, as `Consolidation.end` throws while any run's event stream is open (`dotty/consolidation/src/main/scala/org/scalatest/consolidation/Consolidation.scala`, `Consolidation.end`, which first checks each run with `RunFeed.requireEventStreamEnded`).
- Ending each open run when the failure occurs leaves the run's open suites, scopes and tests unaborted until the roadmap's feature 8 is built (`../ROADMAP.md` § 8. JVM runs that do not complete).

**Reasoning** The plugin owns each module's run-task body, so it can wait for that body to return with no library change. Waiting also gives every started module its full results.

**Costs** A module whose tests start and never end keeps the test command waiting, as such a module does today. If a module's started tests end without returning control to the test command after the failure, the test command writes no consolidated output.

**Settled by** [Wait for started modules' tests, or end open runs at the catch?](https://github.com/jamesgorman2/scalatest/issues/289)

---

## The specification keeps an acceptance criterion only where it states behaviour that is unique, which no existing test proves, and non-trivial.

**Alternatives**

- Keeping every criterion that an existing test already proves cannot work, as `build-loop` requires each criterion to keep its own acceptance test and forbids proving again what an existing test proves.
- Rewording every such criterion to the part only this feature delivers leaves AC-002 and AC-015 restating AC-001 and AC-007, and leaves AC-003, AC-004, AC-018 and AC-019 with no part of their own.

**Reasoning** The user gave the rule. A failure attached to the root or to a module gives that node its outcome and its human-readable lines through library code that existing tests prove. The runner writes every output, and reports an output file it cannot write, through plugin code whose existing tests run against the changed `TestCommandRun`. What this feature adds is attaching the failures, which AC-001 and AC-007 state.

**Costs** The outcomes of the root and of a module whose tests did not run, the root's human-readable output, and the report of an unwritable file after a failure that belongs to no module rest on existing tests and on `TECHNICAL-DESIGN.md` § Components § `TestCommandRun` keeping the root's failure on the module failure's write and failure path. A build that gives the root's failure its own path could break them unnoticed.

**Settled by** [Which acceptance criteria that existing tests already prove does the spec keep?](https://github.com/jamesgorman2/scalatest/issues/356)

**See**

- AC-002, the root with a failure is aborted: removed. `dotty/consolidation/src/test/scala/org/scalatest/consolidation/JsonOutputRunAndRootSpec.scala`, "Output and failures attached to the root are written on the root: discovery fails". Attaching the failure is AC-001.
- AC-003, the root has no outcome after a module's compile fails: removed. `mill-plugin/plugin/test/src/org/scalatest/mill/EveryModuleRunsSpec.scala`, "broken.test does not compile, flags --keep-going"; `dotty/consolidation/src/test/scala/org/scalatest/consolidation/JsonWriterSpec.scala`, "The JSON output's root when given no failure or output, though a module was given both".
- AC-004, the human-readable output on stdout and in an `-fH` file shows the root as aborted: removed. `dotty/consolidation/src/test/scala/org/scalatest/consolidation/HumanReadableOutputSpec.scala`, "The root's failures should show the root's abort and each failure in red"; `dotty/consolidation/src/test/scala/org/scalatest/consolidation/HumanReadableRunSpec.scala`, "A failure of a runner that is not a run fails the consolidation, and sits under the root's abort line"; `mill-plugin/plugin/test/src/org/scalatest/mill/OutputFilesSpec.scala`, "An -fH path inside a file fails the test command with the other outputs written". The runner writes every output in one write, which AC-001 reaches.
- AC-015, a module whose tests never started is aborted: removed. `dotty/consolidation/src/test/scala/org/scalatest/consolidation/JsonWriterSpec.scala`, "A module of the JSON output when given a failure but no run"; `mill-plugin/plugin/test/src/org/scalatest/mill/EveryModuleRunsSpec.scala`, "broken.test does not compile, flags --keep-going". Attaching the failure is AC-007.
- AC-018, Mill's report names an unwritable output file after a failure that belongs to no module: removed. `mill-plugin/plugin/test/src/org/scalatest/mill/EveryModuleRunsSpec.scala`, "A test of alpha.test fails and the JSON output cannot be written"; `mill-plugin/plugin/test/src/org/scalatest/mill/OutputFilesSpec.scala`, "An -fH path inside a file fails the test command with the other outputs written"; `mill-plugin/plugin/test/src/org/scalatest/mill/filesystem/ConsolidatedOutputFileSpec.scala`, "fails with the cause, and keeps the file, where a file was put at its path after it was deleted".
- AC-019, a module whose compile failed holds no failure saying its tests did not run when no failure belongs to no module: removed. `mill-plugin/plugin/test/src/org/scalatest/mill/EveryModuleRunsSpec.scala`, "broken.test does not compile, flags --keep-going", which asserts that `broken.test` holds exactly one failure.

---
