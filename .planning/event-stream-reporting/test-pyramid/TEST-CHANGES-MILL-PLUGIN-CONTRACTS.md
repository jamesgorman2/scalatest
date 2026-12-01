# Mill plugin: integration tests that stay

Entries MP-027 to MP-043 of [TEST-CHANGES-MILL-PLUGIN.md](TEST-CHANGES-MILL-PLUGIN.md), whose § Conventions defines the path prefixes, the seam names and the two analyses cited here. These are the plugin's integration tests in the target set: one contract test per Mill seam, with the extension the first analysis § 5.1 gives it, and the tests of Mill behaviour in the first analysis § 7. The last group shares the setup of the tests that stay.

## Worker launch

### MP-027 Rebuild the worker-launch contract test

- **Subject** `IT/EveryWorkerSpec.scala`, "Under test parallelism, each fork group runs its suites in one or two workers of its own". The test covers K:worker-launch: `S/JvmTestModuleRun.scala` (the queue and batch launchers), `S/WorkerTaskCtx.scala`, `S/ModuleFolderTaskCtx.scala`, `S/WorkerLayout.scala` and the log-level clamp's Mill half.
- **Problem** Out of place in part: it checks one module shape and no failing test, so 24 scenarios check the other module shapes and the console of a run with a failing test (MP-060). Wrong wording: the steps "every module keeps test sandboxing on, its default" and "every module sets testLogLevel to Debug" each state one per-module setting as a step of its own, beside the Given step's table of per-module settings. The scenario has 25 steps, over the limit of five that `edc-bestpractice/bdd/gherkin.md` § Five Steps or Fewer sets for a scenario. That section's first remedy for a longer scenario is to replace a run of mechanical steps with one step. Moving the two settings into the table removes two steps, which leaves the scenario with 23 steps. The two steps are an essential error under [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 5.
- **End state** Keep out-of-process, rebuilt as one lazily shared `-j 4` run over five test modules, with the assertions the first analysis § 5.1 gives for K:worker-launch. Every module has `testLogLevel` Debug, so the run also shows that no `Running Test Class` line reaches the console.
  - Also make the test of `serial.test`'s `B1` fail after it writes its stdout and stderr lines. This takes over the console check of `IT/TestCommandOutputSpec.scala` "Neither ScalaTest's end-of-run summary nor Mill's list of failed tests reaches the console" and `IT/CapturedOutputSpec.scala` "A failing test that writes to both streams reaches the console only through the human-readable output", which MP-060 deletes.
  - The test then also asserts that no console line outside the human-readable output holds ScalaTest's end-of-run summary, such as `Run completed in`, `Tests: succeeded` or `*** 1 TEST FAILED ***`.
  - The test also asserts that no console line outside the human-readable output holds Mill's list of failed tests, which contains `tests failed:`.
  - A failed test adds no failure to its module's node, so the check that no module holds a failure stays as it is.
  - The test command is expected to fail, in place of the check that it succeeds. The scenario's step that checks the command's result reads "the test command fails", with no check of the console message. MP-033 is the one test of K:command-result, the test command's failure message reaching the console.
  - The Given step's table of the five modules' test settings gains the column `test sandboxing`, `on` in every row, and the column `testLogLevel`, `Debug` in every row. Delete the steps "every module keeps test sandboxing on, its default" and "every module sets testLogLevel to Debug".
- **Source** First analysis § 5.1 (K:worker-launch).

### MP-028 Keep the worker-launch test under Mill's daemon

- **Subject** `IT/CapturedOutputSpec.scala`, "A test's stdout line is shown under Run 1:, with Mill's daemon".
- **Problem** None. `OutputCapture` orders each stream's lines on the assumption that os-lib pumps each of a worker's streams on one thread. Only a run under Mill's daemon exercises that pump path, which MP-053 relies on.
- **End state** Keep out-of-process.
- **Source** First analysis § 5.1 (K:worker-launch), and "How this was checked", qualification 3.

## Discovery

### MP-029 Extend the discovery contract test

- **Subject** `IT/EverySelectedModuleRunsSpec.scala`, "A static initializer of a beta.test class throws during discovery". The test covers K:discovery: `ZincOp.GetTestTasks` in `S/JvmTestModuleRun.scala`, and `S/ModuleFolderTaskCtx.scala`.
- **Problem** Out of place in part: four scenarios check discovery's other inputs (MP-061).
- **End state** Keep out-of-process, with the extension the first analysis § 5.1 gives for K:discovery. Also add the module gamma.test, whose class globs match only a `Tag` object. The test then takes over the check of `IT/ClassGlobsSpec.scala` "The class glob samples.Fast, which matches no test class, fails the test command", which MP-061 deletes.
  - The test asserts that gamma.test's failures hold exactly one entry, the message for class globs that match no test class. gamma.test's one failure shows that Mill's discovery finds no test class in a `Tag` object.
  - The test does not check gamma.test's outcome. That a module given a failure and no run is aborted is the consolidation library's rule, which `C/JsonWriterSpec.scala` "given a failure but no run" "be written with no run node, aborted with that failure" (CO-017 of [TEST-CHANGES-CONSOLIDATION-JSON-AND-STATE.md](TEST-CHANGES-CONSOLIDATION-JSON-AND-STATE.md)) asserts in process.
- **Source** First analysis § 5.1 (K:discovery).

## Module inputs

### MP-030 Extend the module-inputs contract test

- **Subject** `IT/EnvironmentOfEachWorkerSpec.scala`, "With propagateEnv true, a worker receives FIXTURE_OUTER from the environment in which mill started, under a Mill daemon started in another environment". The test covers K:module-inputs: `JvmTestModuleInputs.task` and `testModuleUtil` in `S/JvmTestModuleInputs.scala`.
- **Problem** Out of place in part: five scenarios check other module settings (MP-062). Wrong wording: the step "the environment in which mill starts sets FIXTURE_OUTER and FIXTURE_BOTH to from-outer, under a Mill daemon that an earlier mill command started in an environment setting neither" joins two facts in one step (`edc-bestpractice/bdd/gherkin.md` § Given, When and Then). Splitting the step raises the scenario's steps from 11 to 12, over the limit of five that the same document's § Five Steps or Fewer sets. That section forbids reaching the limit by joining steps with "and". The joined step is an essential error under [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 5.
- **End state** Keep out-of-process, with the extension the first analysis § 5.1 gives for K:module-inputs. The test already asserts that `FIXTURE_FORK`, which the module's `forkEnv` sets, reaches the worker, through `JvmTestModuleInputs.task`'s read of `allForkEnv`. So the `forkEnv` half of `IT/CapturedOutputSpec.scala` "With test sandboxing off, a test sees the module's forkEnv variable …", which MP-062 deletes, needs no new assertion, and the extension's working-directory assertion covers its other half.

  Split the step that joins two facts into these two steps:
  - "a Mill daemon runs that an earlier mill command started in an environment setting neither FIXTURE_OUTER nor FIXTURE_BOTH";
  - "the environment in which mill starts sets FIXTURE_OUTER and FIXTURE_BOTH to from-outer".
- **Source** First analysis § 5.1 (K:module-inputs).

## Module check

### MP-031 Extend the module-check contract test

- **Subject** `IT/ModulesTheTestCommandCannotRunSpec.scala`, "A module selector that resolves to every test module". The test covers K:module-check (`S/ModuleCheckTask.scala`) and the `Exception` branch of K:evaluated-task-results.
- **Problem** Out of place in part: three scenarios check other module checks (MP-063).
- **End state** Keep out-of-process, with the extension the first analysis § 5.1 gives for K:module-check.
- **Source** First analysis § 5.1 (K:module-check, K:evaluated-task-results).

## Module resolution

### MP-032 Extend the module-resolution contract test

- **Subject** `IT/SeveralModuleSelectorsSpec.scala`, "A module selector that resolves to test modules and other modules". The test covers K:module-resolve: `MillModuleSelection`, the Mill adapter that MP-020 leaves, which resolves selectors with `resolveModulesOrTasks` and keeps the `isInstanceOf` tests.
- **Problem** Out of place in part: the cross-module folder name and Mill's unresolved-selector error are checked by other scenarios (MP-064, MP-056).
- **End state** Keep out-of-process, with the extension the first analysis § 5.1 gives for K:module-resolve.
- **Source** First analysis § 5.1 (K:module-resolve).

## Evaluator and the command's result

### MP-033 Extend the evaluator contract test

- **Subject** `IT/EverySelectedModuleRunsSpec.scala`, "A test of alpha.test fails and broken.test does not compile". The test covers K:evaluator-execute (`FailFastOffEvaluator.from` and the two `execute` calls in `S/TestCommand.scala`), the `Failure` branch of K:evaluated-task-results, and K:command-result.
- **Problem** Missing in part. Before this feature, the test asserted only the console message, so it did not show that the other modules kept going (first analysis "How this was checked", qualification 2).
- **End state** Keep out-of-process, with the extension the first analysis § 5.1 gives for K:evaluator-execute, less its check that broken.test is aborted. That check's rule is asserted by `C/JsonWriterSpec.scala` "given a failure but no run" "be written with no run node, aborted with that failure" (CO-017 of [TEST-CHANGES-CONSOLIDATION-JSON-AND-STATE.md](TEST-CHANGES-CONSOLIDATION-JSON-AND-STATE.md)). Tag the test Core in place of "A test of alpha.test fails, flags none".
  - The test asserts that broken.test's failures hold exactly one entry, whose message contains `broken.test.compile Compilation failed`. broken.test's one failure shows that the real evaluator's failure reaches the module.
  - The extension's wait sits on the compile of `beta`, the module that beta.test depends on through `moduleDeps`, not on beta.test's own compile. The run then also shows that the check before any test starts does not compile a test module's `moduleDeps`, which MP-065's deleted scenario "late.test compiles only after a test of alpha.test has run" showed.
- **Source** First analysis § 5.1 (K:evaluator-execute, K:evaluated-task-results, K:command-result).

## Worker process result

### MP-034 Keep the worker-process-result contract test

- **Subject** `IT/TestCommandResultSpec.scala`, "A test calling System.exit(0) fails the test command". The test covers K:worker-process-result: `processEndedWith` in `S/JvmTestModuleRun.scala` and the production lookup of `S/ProcessExit.scala`.
- **Problem** None.
- **End state** Keep out-of-process. MP-067 renames the Feature that holds this test.
- **Source** First analysis § 5.1 (K:worker-process-result).

## Stdout writer

### MP-035 Keep the stdout-writer contract test

- **Subject** `IT/CapturedOutputSpec.scala`, "The human-readable output is the same, colours included, with Mill's colour on and off". The test covers K:stdout-writer: the lines `S/TestCommand.scala` writes to `ctx.log.streams.out`.
- **Problem** None.
- **End state** Keep out-of-process.
- **Source** First analysis § 5.1 (K:stdout-writer).

## Build context and the module run task

### MP-036 Keep the build-context contract test

- **Subject** `IT/TestCommandOutputFilesSpec.scala`, "A relative path whose folder does not exist is written below the build's workspace root". The test covers K:build-ctx: `BuildCtx.workspaceRoot` and `BuildCtx.withFilesystemCheckerDisabled` in `S/TestCommand.scala`.
- **Problem** None.
- **End state** Keep out-of-process.
- **Source** First analysis § 5.1 (K:build-ctx).

### MP-037 Keep the module-run-task contract test

- **Subject** `IT/JsonOutputRootSpec.scala`, "One run of one suite is written as the root, module, run, suite and test, each with its times". The test covers K:module-run-task: `moduleRunTask` in `S/TestCommand.scala` and `S/TestCommandModule.scala`.
- **Problem** None.
- **End state** Keep out-of-process.
- **Source** First analysis § 5.1 (K:module-run-task).

## Plugin header

### MP-038 Keep the plugin-header contract test

- **Subject** `IT/HeaderPluginSpec.scala`, "A build whose header adds the plugin by one line with a test module on Scala 3.3 loads with the plugin, scalatest-core and the consolidation library on its meta-build's classpath". The test covers K:plugin-header: the published plugin, its libraries and `mill-plugin/plugin/src/scalatest/package.scala`.
- **Problem** None.
- **End state** Keep out-of-process.
- **Source** First analysis § 5.1 (K:plugin-header).

## Mill behaviour

### MP-039 Keep the end-to-end checks of R-050a, R-056a and R-062

- **Subject**
  - `IT/CapturedOutputSpec.scala`, "A task named before the test command keeps its output on the console, outside the human-readable output" (R-050a).
  - `IT/AnotherGoalFailsFirstSpec.scala`, "broken.compile before the test command" (R-062).
  - `IT/AnotherGoalFailsFirstSpec.scala`, "broken.compile before the test command, with --keep-going" (R-056a).
- **Problem** None. Each tests Mill, and exists because a requirement of `../SPECIFICATION.md` names a Mill feature.
- **End state** Keep out-of-process.
- **Source** First analysis § 7, Mill plugin.

### MP-040 Keep one R-060 check per named Mill task

- **Subject** `IT/MillOwnTestTasksSpec.scala`, "`mill <command>` gives the same result and console output with the plugin as without it", for `core.test.testForked`, `core.test.testOnly samples.CalculatorSuite`, `core.test.testCached`, `core.test.testLocal` and `__.test`.
- **Problem** The first analysis § 1.6 calls the `testForked`, `testOnly` and `testCached` rows repeats of `__.test`. R-060 names each task, so one check per task stays.
- **End state** Keep out-of-process. `removeModuleOutput` before each run stays: it is deliberate, so that every task starts from the same state.
- **Source** First analysis § 1.6, § 7 (R-060 row), § 8 item 4.

### MP-041 Keep the other tests of Mill, JVM and Coursier behaviour

- **Subject**
  - `IT/TestCommandResultSpec.scala`, "After a test stops the run, the run's later suite does not run".
  - `IT/HeaderPluginSpec.scala`, "… with a test module on Scala 3.3 resolves core.test's scalatest and scalactic from the fork".
  - `IT/AddingThePluginSpec.scala`, "Adding the plugin's header line alone lets the test command run a module built with Scala 3.9".
  - `IT/LibraryWithoutMillSpec.scala`, "Outside Mill, the library writes the same human-readable output as the test command for the same run".
  - `IT/MillBspServerSpec.scala`, all 5 scenarios.
- **Problem** None. Each needs a fact that no stub reproduces and that the plugin does not decide.
- **End state** Keep out-of-process.
- **Source** First analysis § 7, Mill plugin, "The others".

## Shared setup

Once the entries of [TEST-CHANGES-MILL-PLUGIN-SCENARIOS.md](TEST-CHANGES-MILL-PLUGIN-SCENARIOS.md) are done, the first analysis § 8 item 1 and item 3 are the only items of 1 to 4 that still apply to a test that stays out of process. MP-042 and MP-043 below fix them. MP-027 removes the duplicate build of item 4's first bullet, and MP-040 keeps its last bullet.

### MP-042 Share one build between the two kept `EverySelectedModuleRunsSpec` scenarios

- **Subject** `IT/EverySelectedModuleRunsSpec.scala`, "A test of alpha.test fails and broken.test does not compile" and "A static initializer of a beta.test class throws during discovery", each through `withSeveralModules`.
- **Problem** Repeated setup. Each copies and compiles a fresh `SeveralModulesFixture` build.
- **End state** Share setup: one shared build, with each scenario's build changes undone by `WorkspaceReset`.
- **Depends on** MP-029, MP-033.
- **Source** First analysis § 8, item 1.

### MP-043 Leave the earlier report by writing a file

- **Subject** `IT/ModulesTheTestCommandCannotRunSpec.scala`, `sharedModulesTheTestCommandCannotRun`, through `sharedFixtureBuildWithEarlierReport` and `runTestCommandOnAlpha`.
- **Problem** Repeated setup. The shared build runs a whole earlier test command only to leave a file. "A module selector that resolves to every test module" fails before any test starts, so the file's deletion is the plugin's own step.
- **End state** Share setup: write the earlier report with a plain file write. The modules that MP-031 adds go into this shared build's setup. In `IT/ModulesTheTestCommandCannotRunSpec.scala`, reword the background step "<report> is an absolute path at which a file exists that an earlier test command wrote" to "<report> is an absolute path at which a file exists". The old step then claims an earlier test command that the shared build no longer runs, an essential error under [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 5. Specs whose scenarios still run an earlier test command keep the step.
- **Depends on** MP-031.
- **Source** First analysis § 8, item 3.
