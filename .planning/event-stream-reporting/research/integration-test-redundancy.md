# Which integration tests are needed, and what do the others cost?

This note covers every test added or changed in `main...HEAD` on `feature/event-stream-reporting--failures-no-module` that starts a process, starts Mill, forks a JVM, runs `Runner` or `Framework`, or does real file IO, and every BDD spec (`AnyFeatureSpec` with `GivenWhenThen`). The areas are the Mill plugin's integration specs, `dotty/consolidation`, `jvm/`, `dotty/scalatest-test` and `dotty/compatibility-test`. It tests one hypothesis: the instruction to write BDD tests produced many slow tests that repeat in-memory tests, or that could be in-memory tests without losing information. Each scenario was judged against the unit tests and the code by reading source, under the rule in "How this was checked". No test suite was run. Times are the per-testcase `time` attributes of the JUnit reports named in each section.

## Short answer

**The hypothesis holds for the Mill integration specs and for `dotty/compatibility-test`. It does not hold elsewhere, because nothing else starts a process.**

| Area | Tests in scope | Recorded s | Verdict |
|---|---|---|---|
| Mill plugin integration | 222 | 21,107.9 | **Holds.** 192 testcases (18,559 s, 88%) repeat an in-memory test or another integration scenario, can be proved in memory now or after a refactor, or are covered by one contract test per Mill seam. 30 stay: 12 contract tests, 14 that test Mill behaviour, and 4 that do not start a process (§ 1.9). |
| `dotty/consolidation` | 445 | 12.0 | **Does not hold.** No test starts a process. 10 scenarios repeat a unit test, at 0.1 s in total. 6 others write a temp file that a refactor could remove, which does not save time (§ 2). |
| `jvm/` | 1 added test, 124 files with expected strings changed | 0.0 | **Does not apply.** The branch does not add an integration or BDD test here (§ 3). |
| `dotty/scalatest-test` | 356 | 29.2 | **Does not hold on cost.** Every run is in the sbt test JVM. 13 tests (2.4 s) need a real file or JVM. There is duplication: about 150 scenarios, mostly the decoder scenarios, repeat a `Then` already asserted (§ 4.1). |
| `dotty/compatibility-test` (only under `--compat`) | 52 | 99.1 | **Holds.** 89 s is in-memory logic, repeated launches, or 3.2.20 outcomes that a recorded table checked by one contract test would give. 9 tests (9.7 s) stay (§ 4.2). |

For comparison, the Mill plugin's 327 unit tests record 9.8 s (`mill-plugin/out/plugin/test/testForked.dest/test-report.xml`).

The user's example is the scenario at `IT/EverySelectedModuleRunsSpec.scala:179` ("broken.test does not compile", 268.5 s). It is S\* plus two contract seams, and does not need a Mill run of its own:

- Its JSON and human-readable `Then` steps are D: `C/JsonWriterSpec.scala:262`, `:275`, `:147`; `C/ModuleEndedAbnormallySpec.scala:48`.
- broken.test getting the failure while alpha and beta still run and consolidate is the plugin's own orchestration (`S/TestCommand.scala:56-64`) and upstream walk (`S/EvaluatedTasks.scala:11-23`, `:29-35`). After R1 and R3 (§ 6), a stub that fails broken.test's run task through a failed upstream `broken.test.compile` proves it in memory.
- The failure text is a shallow mapping of Mill's result: `ExecResult.Failure.msg`, or the thrown exception, then `strip` (`S/EvaluatedTasks.scala:44-51`). That is the seam K:evaluated-task-results.
- Mill keeping the other modules going is the seam K:evaluator-execute (`S/FailFastOffEvaluator.scala:16-40`). This scenario passes `--keep-going`, under which Mill keeps going by itself.
- One extended test, `IT/EverySelectedModuleRunsSpec.scala:294`, covers both seams (§ 5.1).

Path prefixes used below:

- `IT/` is `mill-plugin/plugin/integration/src/org/scalatest/mill/`.
- `U/` is `mill-plugin/plugin/test/src/org/scalatest/mill/` (the plugin's unit tests).
- `S/` is `mill-plugin/plugin/src/org/scalatest/mill/` (the plugin's code).
- `C/` is `dotty/consolidation/src/test/scala/org/scalatest/consolidation/`.
- `CM/` is `dotty/consolidation/src/main/scala/org/scalatest/consolidation/`.
- `E/` is `dotty/scalatest-test/src/test/scala/org/scalatest/tools/`.
- `CT/` is `dotty/compatibility-test/src/test/scala/org/scalatest/compatibility/`.
- `Framework.scala`, `Runner.scala` and `ArgsParser.scala` are in `jvm/core/src/main/scala/org/scalatest/tools/`. `dotty/core` takes them through source generators (`project/DottyBuild.scala:56`).
- `TestEventLogEmitter.scala` and `SuiteStructure.scala` are in `dotty/core/src/main/scala/org/scalatest/tools/`.

Categories:

- **D**, duplicate: an existing in-memory test asserts the same behaviour.
- **S**, stub: plugin or fork logic that an in-memory test with a stub of the Mill or process seam proves, through code that exists today.
- **S\***: as S, after the refactor named in § 6.
- **K**, contract seam: the plugin hands a Mill value or setting through a shallow shim. One minimal integration test per seam covers it, shared by every scenario that depends on that seam. **K kept** is the seam's one test. **K absorbed** is a scenario whose only remaining fact is that seam, so it can go once the kept test is extended as § 5 says.
- **I-red**: needs integration, but repeats another integration scenario.
- **I**: Mill, JVM or OS behaviour that no stub can reproduce and the plugin does not decide (§ 7).
- **L**: does not start a process.

Where a scenario has several `Then` steps, its category is where its remaining information goes once its D steps are set aside.

## How this was checked

**The rule.**

- Plugin or fork logic is proved with a stub: decisions, ordering, mapping, consolidation, file layout and argument handling that the plugin's own code makes. That is S, or S\* where the seam takes Mill types and needs a refactor first.
- A pass-through gets one contract test per seam: a Mill value or setting that the plugin hands on through a shallow shim. That is K.
- Only Mill, JVM or OS behaviour that no stub can reproduce, and that the plugin does not decide, is I. Each I row names that fact.
- "It is end-to-end" and "the value comes from Mill" are not reasons for I.

**Two passes.** Five audits first judged every scenario against the unit tests and code seams. A second pass applied the rule to every testcase that the first pass had left as needing integration in whole or in part: 111 Mill testcases (14,700.8 s) and 174 sbt tests (120.7 s). The Mill second pass came in two halves whose seam and refactor names overlapped. §§ 5 and 6 merge them, and number the refactors once for the whole document.

**Spot checks, against the code at `77f62ad9e`.**

- First pass: 16 claims (9 D rows, 5 seams, 2 dotty claims). 12 held, and the tables carry the corrections for the other 4. Every `IT/` scenario line was taken again from the source, because one audit had cited wrong lines for 12 of its 18 specs. 31 sampled `U/`, `S/` and `C/` lines were all right.
- Second pass: 18 checks. All held, three with a qualification that the text now carries.
  - 12 re-judged rows:
    - `IT/EverySelectedModuleRunsSpec.scala:179` (S\* and K)
    - `IT/EverySelectedModuleRunsSpec.scala:294` (K kept)
    - `IT/CapturedOutputSpec.scala:65` (S) and `:83` (D)
    - `IT/ModuleSelectorSpec.scala:25`, `nosuch.test` (S\*)
    - `IT/TestCommandResultSpec.scala:101` (I)
    - `IT/AnotherGoalFailsFirstSpec.scala:35`, `:58` (I)
    - `IT/HeaderPluginSpec.scala:48` (I)
    - `E/TestEventLogRunSpec.scala:314`, `:351` (S\*)
    - `E/TestEventLogEmitterStartSpec.scala:129` (I)
  - 3 contract seams, each a shallow pass-through: K:module-inputs (`S/JvmTestModuleInputs.scala:33-89`), K:module-check (`S/ModuleCheckTask.scala:14-21`) and K:evaluated-task-results (`S/EvaluatedTasks.scala:44-51`).
  - 3 refactors, each feasible as described: R1, R4 and R5.
- The three qualifications:
  1. R1 must take modules as `ModuleName` or a type parameter. `SelectedTestModule` wraps a Mill `TestModule` (`S/SelectedTestModule.scala:9`), so no unit test can build one.
  2. `IT/EverySelectedModuleRunsSpec.scala:294` today asserts only the console message (`:302-304`). It shows that the other modules kept going only once it is extended as § 5.1 says. `IT/EverySelectedModuleRunsSpec.scala:162` and `:279` can go only after that.
  3. `IT/CapturedOutputSpec.scala:65` is S because `OutputCapture` decides each stream's order under its lock (`S/OutputCapture.scala:18-20`, `:59-64`). That assumes that os-lib pumps each stream on one thread. The daemon half of K:worker-launch (`IT/CapturedOutputSpec.scala:51`) is the run that exercises that path.

**Merging and totals.**

- The first Mill audit's per-spec counts for the filtering, formatting and output-argument specs (34, 21, 28) do not match the report (30, 19, 26). The report's counts are used.
- The Mill totals map each of the report's 222 testcases to one category. Per-row times are rounded to 0.1 s, so the category sums come to within 0.2 s of the report's 21,107.9 s.

## 1. Mill plugin integration specs

Source: `mill-plugin/out/plugin/integration/testForked.dest/test-report.xml`, 222 testcases, 21,107.9 s. All 33 spec files are new on the branch.

### 1.1 Totals

| Category | Testcases | Recorded s | Share of time |
|---|---|---|---|
| D | 95 | 4,793.1 | 23% |
| S | 8 | 1,107.3 | 5% |
| S\* | 27 | 2,878.3 | 14% |
| K kept | 12 | 1,269.6 | 6% |
| K absorbed | 45 | 7,368.6 | 35% |
| I-red | 17 | 2,412.0 | 11% |
| I | 14 | 1,278.0 | 6% |
| L | 4 | 1.2 | 0% |

Many of the D rows match a consolidation BDD spec such as `C/HumanReadableFilteringSpec.scala`. Those specs run in memory, and they are the only tests of the human-readable writer (§ 10). Their twins in the Mill specs therefore repeat an in-memory test, not a non-BDD unit test.

### 1.2 Duplicates (D)

**`IT/TestCommandFilteringCharactersSpec.scala`: all 30 testcases, 1,063.6 s.** Each scenario runs `mill scalatest/test core.test -oH<chars>` and checks whether a line is present. The filtering rule is in the library. Each scenario has a twin in `C/HumanReadableFilteringSpec.scala`, often with the same title. Parsing each character is covered at `U/TestCommandArgumentsSpec.scala:93`. The one Mill-bound line, `S/TestCommand.scala:47`, is K:stdout-writer.

| IT line | Scenario | In-memory twin (`C/HumanReadableFilteringSpec.scala` unless named) | s |
|---|---|---|---|
| `:162` (×5) | c, x, e, o, m each omit their line | `:187`, `:199`, `:221`, `:245` | 339.5 |
| `:173` | c on `-fH` | `:187`; `U/ConsolidatedOutputFilesSpec.scala:81` | 43.4 |
| `:184` (×2) | `[info]` outside a test shown | `:177`; `C/HumanReadableMessageSpec.scala:127`; emission `E/TestEventLogNodeEventsSpec.scala:462` | 167.7 |
| `:196` | r omits a pending scope | `:264` | 92.5 |
| `:207` | no character, every line shown | `:150` | 33.0 |
| `:221` | o keeps a note | `:235` | 65.5 |
| `:230` | two characters on one argument | `:276` | 46.4 |
| `:240` | c omits succeeded executions (RetrySpec) | `:301`; emission `E/TestEventLogNodeEventsSpec.scala:416` | 34.4 |
| `:252`, `:261`, `:271` | messages of omitted and kept nodes under c | `:313`, `:323`, `:334` | 97.2 |
| `:280`, `:291` | r and header-kept scopes | `:349`, `:372` | 41.0 |
| `:302` | succeeded test that runs a suite keeps its line | `:384`; emission `E/TestEventLogUserCodeRunsSpec.scala:906` | 11.7 |
| `:314`, `:324`, `:334`, `:343`, `:353`, `:363` | scope rules under c and rx | `:397`, `:410`, `:422`, `:408-410` with `:323`, `:440`, `:431` | 49.5 |
| `:376` (×3) | `[queue.test]`, `Run 1:`, `QueueSpec:` kept | `:464` | 25.4 |
| `:391` | summary line under c | `:494` | 11.5 |
| `:403` | c on `-oH` leaves the file | `:507` | 5.2 |

**Other specs (58 testcases, 3,003.5 s):**

| IT file:line | Scenario | In-memory twin | s |
|---|---|---|---|
| `TestCommandFormattingCharactersSpec.scala:138` (×2) | without w, in colour | `C/HumanReadableFormattingSpec.scala:71`; colour through Mill is K:stdout-writer | 196.3 |
| `…FormattingCharactersSpec.scala:154` (×2) | with w, no colour | `C/HumanReadableFormattingSpec.scala:80`; `U/TestCommandArgumentsSpec.scala:88` | 135.1 |
| `…FormattingCharactersSpec.scala:165` (×3) | d on test, scope, suite lines | `C/HumanReadableFormattingSpec.scala:93` | 138.3 |
| `…FormattingCharactersSpec.scala:175` | d on `-fH` | `U/ConsolidatedOutputFilesSpec.scala:81`; `C/ConsolidatedWritersSpec.scala:25` | 53.4 |
| `…FormattingCharactersSpec.scala:185` (×4) | without d, no duration | `C/HumanReadableFormattingSpec.scala:137` | 117.5 |
| `…FormattingCharactersSpec.scala:195` | d on a stopped run | `C/HumanReadableFormattingSpec.scala:149`; emission `E/TestEventLogRunSpec.scala:298` | 94.2 |
| `…FormattingCharactersSpec.scala:207` (×2) | hidden lines stay hidden | `C/HumanReadableFormattingSpec.scala:169`, `:180` | 57.6 |
| `…FormattingCharactersSpec.scala:218` (ignored peeks) | no-duration line unchanged | `C/HumanReadableFormattingSpec.scala:191` | 53.2 |
| `…FormattingCharactersSpec.scala:230` | w on `-oH` leaves the file | `C/ConsolidatedWritersSpec.scala:35` | 12.2 |
| `TestCommandOutputArgumentsSpec.scala:99` | bare `-o`: no stdout output | `U/TestCommandArgumentsSpec.scala:69`, `:134` | 52.0 |
| `…OutputArgumentsSpec.scala:127` (×6) | `-oJ`, `-oD`, `-oHz`, `-fJH`, `-fHC`, `-fw` fail | `U/TestCommandArgumentsSpec.scala:231`, `:237`, `:243`, `:249`; message `U/TestCommandFailureSpec.scala:38` | 278.3 |
| `…OutputArgumentsSpec.scala:139` | `-oHP` | `U/TestCommandArgumentsSpec.scala:82` | 56.7 |
| `…OutputArgumentsSpec.scala:151` (×2) | `-fHP` / `-fPH` | `U/ConsolidatedOutputFilesSpec.scala:60`, `:97`; `U/TestCommandArgumentsSpec.scala:119` | 50.4 |
| `…OutputArgumentsSpec.scala:164` (×2) | tests run under `-oP` / `-fP` | `U/TestCommandArgumentsSpec.scala:77`; `U/ConsolidatedOutputFilesSpec.scala:141` | 45.1 |
| `…OutputArgumentsSpec.scala:177` (×3) | `-fHcw` variants | `U/TestCommandArgumentsSpec.scala:119` (the same three variants) | 38.3 |
| `…OutputArgumentsSpec.scala:190` (×2) | `-ow`, `-oc` | `U/TestCommandArgumentsSpec.scala:69` | 24.1 |
| `…OutputArgumentsSpec.scala:201`, `:211` | colour with Mill colour on | `C/HumanReadableFormattingSpec.scala:71`, `:80` | 14.1 |
| `…OutputArgumentsSpec.scala:229` (×3) | two `-f` naming one file | `U/TestCommandArgumentsSpec.scala:170`, `:179`, `:186`; `U/TestCommandFailureSpec.scala:48` | 12.6 |
| `TestCommandOutputFilesSpec.scala:75`, `:85`, `:95`, `:105` | bare `-o`; two `-fH`; `-fH` beside `-fJ`; two `-fJ` | `U/ConsolidatedOutputFilesSpec.scala:81`, `:108`; `U/TestCommandArgumentsSpec.scala:134`; `C/ConsolidatedWritersSpec.scala:63`, `:90` | 178.3 |
| `…OutputFilesSpec.scala:115` | `-fH` as the last argument | `U/TestCommandArgumentsSpec.scala:193`; `U/TestCommandFailureSpec.scala:25` | 26.0 |
| `…OutputFilesSpec.scala:164` (no delete permission, Windows) | fails before any test | `U/ConsolidatedOutputFileSpec.scala:65` | 16.7 |
| `…OutputFilesSpec.scala:193` (×3), `:203` | `-fJ` with c, w, d; `-fJwd` equals `-fJ` | `U/TestCommandArgumentsSpec.scala:111`; `U/ConsolidatedOutputFilesSpec.scala:108` asserts `-fJwd` text equals `-fJ` text | 85.7 |
| `JsonOutputNodesSpec.scala:24` | canceled test | `C/JsonOutputNodesSpec.scala:65`; `C/JsonWriterSpec.scala:532` | 270.0 |
| `JsonOutputNodesSpec.scala:45` | top-level suites by name | `C/JsonOutputNodesSpec.scala:384`; `C/HumanReadableTreeSpec.scala:160` | 149.3 |
| `ClassGlobsSpec.scala:106` | only matched suite aborting counts as a result | `U/JvmTestModuleRunSpec.scala:214-218`; `C/ModuleTestResultSpec.scala:55` | 119.1 |
| `ClassGlobsAndFrameworkArgumentsAcrossModulesSpec.scala:39` | globs match only alpha's classes | `U/WorkerLayoutSpec.scala:205`; `U/JvmTestModuleRunSpec.scala:75`; `C/JsonWriterSpec.scala:263` | 42.3 |
| `…AcrossModulesSpec.scala:66` | framework args exclude every kept test | `U/JvmTestModuleRunSpec.scala:141` | 49.1 |
| `ModulesOwnScalaTestArgumentsSpec.scala:37` (×2) | module's `-oD` / `-s` leave output unchanged | `U/ModuleScalaTestArgumentsSpec.scala:35-48` withholds both; the Mill read is K:module-check | 421.3 |
| `TestCommandResultSpec.scala:88` | stopped run shown stopped | emission `E/TestEventLogRunSpec.scala:298`; `C/HumanReadableModuleRunsSpec.scala:35` | 39.8 |
| `CapturedOutputSpec.scala:83` | the test's line and the JVM's `-Xlog` line take one form | `U/OutputCaptureSpec.scala:22`: a line written before the run exists is held and passed on. `forkArgs` reaching the JVM is K:module-inputs. | 176.5 |

**Group-B specs (7 testcases, 726.0 s):**

| IT file:line | Scenario | In-memory twin | s |
|---|---|---|---|
| `DiscoveryOutputAcrossModulesSpec.scala:67` | beta.test runs, output, failure in human-readable output | `C/HumanReadableModuleOutputSpec.scala:12`; `C/HumanReadableModuleRunsSpec.scala:58`; `U/ClassGlobSpec.scala:76`; `U/JvmTestModuleRunSpec.scala:140-141`. The Feature title at `:24` names the wrong subject. | 50.6 |
| `EverySelectedModuleRunsSpec.scala:214` | broken.test failure in human-readable output | `C/HumanReadableModuleOutputSpec.scala:58` | 58.8 |
| `EverySelectedModuleRunsSpec.scala:245` | two fork groups each hold only Beta1 | `U/WorkerLayoutSpec.scala:231-233`; `U/JvmTestModuleRunSpec.scala:44-58` (attached, nothing launched); `S/JvmTestModuleRun.scala:291` | 115.9 |
| `EveryWorkerSpec.scala:46` | failing test in second fork group | `C/ModulesFailingTheTestCommandSpec.scala:35`; `C/ConsolidationSpec.scala:77-78` | 70.2 |
| `EveryWorkerSpec.scala:97` | runs numbered by fork group | `C/ConsolidatedModuleSpec.scala:31`; `C/JsonOutputRunsSpec.scala:16`; `C/HumanReadableRunSpec.scala:204`. Includes a 3 s sleep. | 145.3 |
| `EveryWorkerSpec.scala:171` | worker that cannot start | `U/WorkerRunSpec.scala:217-227`, `:304-305`; `U/WorkerLayoutSpec.scala:362`. What is left is that Mill throws on an existing `testargs` file, which is Mill's behaviour. | 206.9 |
| `OutputOfEachWorkerSpec.scala:186` | only the run that wrote stdout is shown | `C/HumanReadableModuleRunsSpec.scala:79`, `:58`. The capture is K:worker-launch. | 78.3 |

### 1.3 In memory today (S)

| IT file:line | Seam (file:line) | What the stub replaces | s |
|---|---|---|---|
| `JsonOutputNodesSpec.scala:34` (message from another thread) | `C/EmittedRuns.scala:23`, a real `Framework` run in process | Mill and the worker JVM. No emitter test checks the other thread's name, and `E/StatedLines.scala:8` drops `threadName` from the comparison. | 114.2 |
| `JsonOutputEncodingSpec.scala:29` | `C/EmittedRuns.scala:23` with `EscapeSuite`. Today four unit tests each cover one link (`E/TestEventLogEventsSpec.scala:183`, `U/EventLogLinesSpec.scala:31`, `C/JsonEncodingSpec.scala:52`, `U/ConsolidatedOutputFileSpec.scala:102`), and none covers the whole chain. | Mill and the worker JVM | 116.7 |
| `JsonOutputTreeSpec.scala:46` (both outputs hold one tree) | `C/EmittedRuns.scala:23` over the same suites, both writers on one `Consolidation`. `C/ConsolidatedWritersSpec.scala:45` uses one small run. | Mill and the worker JVM | 113.8 |
| `TestCommandResultSpec.scala:39` (ConfigMapWrapperSuite registers only under an empty map) | `C/EmittedRuns.scala:23` with `runnerArguments = Seq("-Ddb=on")` | Mill and the worker JVM | 196.8 |
| `TestCommandOutputSpec.scala:25` (constructor throws, other suite runs) | `C/EmittedRuns.scala:23`, once the test helper takes two suite classes (it takes one) | Mill and the worker JVM | 129.0 |
| `SeveralModuleSelectorsSpec.scala:71` (selectors either side of `-fJ`) | `TestCommandArguments.parse`; add a two-selector case beside `U/TestCommandArgumentsSpec.scala:128-131` | Mill | 254.4 |
| `SeveralModuleSelectorsSpec.scala:168` (names sorted by character code) | add `B1`, `alpha`, `b10`, `b2` to `C/JsonWriterSpec.scala:173-176` | Mill | 67.8 |
| `CapturedOutputSpec.scala:65` (2000 lines per stream keep order, with the daemon) | two threads feeding `OutputCapture.stdout` and `.stderr` 2000 writes each (`S/OutputCapture.scala:18-20`, `:59-64`) | os-lib's pump threads. Assumes one pump thread per stream; see "How this was checked". | 114.6 |

### 1.4 In memory after a refactor (S\*)

The refactors are in § 6. Where a row also has a Mill half, its seam is named, and the seam's kept test covers it.

| IT file:line | What a unit test takes over | Refactor | Mill half | s |
|---|---|---|---|---|
| `EverySelectedModuleRunsSpec.scala:179` | broken.test gets the failure; alpha and beta still consolidate | R1, R3 | K:evaluated-task-results, K:evaluator-execute | 268.5 |
| `EverySelectedModuleRunsSpec.scala:203` (absent dependency) | a failed check that is not a cannot-run reason; the others still run | R1 | K:module-check | 115.9 |
| `EverySelectedModuleRunsSpec.scala:203` (generatedSources throws) | finding and naming the failing upstream task | R1, R3 | K:evaluated-task-results | 150.9 |
| `EverySelectedModuleRunsSpec.scala:308` | which message wins when a test fails and the JSON cannot be written (`S/TestCommand.scala:65-71`) | R1 | K:command-result | 191.2 |
| `TestCommandOutputFilesSpec.scala:126` | outputs deleted before the first test (`S/TestCommand.scala:128`, `:132`) | R1 | none | 105.6 |
| `TestCommandOutputFilesSpec.scala:140` | delete runs before the check returns `CannotRunModules` (`:128`, `:36-37`) | R1 | none | 108.1 |
| `TestCommandOutputFilesSpec.scala:164` (folder at path) | a failed delete stops the command before selection (`:128-129`) | R1 | K:command-result | 54.0 |
| `TestCommandOutputFilesSpec.scala:178` | a write failure after `consolidation.end` wins (`:65-71`) | R1 | K:command-result | 22.9 |
| `JsonOutputArgumentSpec.scala:54` | no file at the path while the run executes (`:128`) | R1 | none | 92.2 |
| `JsonOutputArgumentSpec.scala:73` | a folder at the `-fJ` path fails before any test | R1 | K:command-result | 41.7 |
| `JsonOutputArgumentSpec.scala:92` | a `-fJ` path inside a file fails after the runs end | R1 | K:command-result | 59.6 |
| `TestCommandFormattingCharactersSpec.scala:218` (module that fails to compile) | a failed run task gives its module a failure and no time (`:59-64`) | R1 | K:evaluator-execute | 33.2 |
| `ModuleFolderIntegrationSpec.scala:103` | framework argument fails, leftover kept (`S/TestCommand.scala:124-133`) | R1 | none | 74.2 |
| `ModuleFolderIntegrationSpec.scala:90` | leftover deleted when globs match nothing (`S/TestCommand.scala:107-112`) | R2 | none | 277.1 |
| `CapturedOutputSpec.scala:241` | a second command shows the fixed run alone, because the module folder is cleared | R2 | none | 88.3 |
| `ModuleSelectorSpec.scala:25` (`nosuch.test`) | Mill's error is appended, and the command fails before any test (`S/ModuleSelection.scala:46-47`); message D at `U/TestCommandFailureSpec.scala:84` | R4, R1 | K:module-resolve, K:command-result | 37.2 |
| `ModulesTheTestCommandCannotRunSpec.scala:149` | non-test modules dropped, outputs deleted, each selector named, fail before any test; message D at `U/TestCommandFailureSpec.scala:92` | R4, R1 | K:module-resolve, K:command-result | 83.9 |
| `SeveralModuleSelectorsSpec.scala:103` (Core) | duplicates removed, so each module gets one run task (`S/ModuleSelection.scala:12`, `:31`) | R4, R1 | K:module-resolve | 74.1 |
| `SeveralModuleSelectorsSpec.scala:90` (only an output argument) | the empty-selector check (`S/ModuleSelection.scala:21`) | R4 | none | 29.2 |
| `SeveralModuleSelectorsSpec.scala:136`, `:152` (shared module; order by name) | de-duplication and sorting (`S/ModuleSelection.scala:12-15`, `:31`) | R4 | none | 159.3 |
| `TestCommandFormattingCharactersSpec.scala:165` (module line) | the module's time span comes from the plugin's own `now()` calls (`S/JvmTestModuleRun.scala:69`, `:75`) | R5 | none | 40.9 |
| `OutputOfEachWorkerSpec.scala:26` | `timeModule` brackets every run | R5 | K:worker-launch | 111.2 |
| `JsonOutputRootSpec.scala:78` | root encloses module encloses run, from the order of the `now()` calls (`S/TestCommand.scala:52`, `:65`; `S/JvmTestModuleRun.scala:69`, `:75`). It shares `:23`'s run. | R1, R5 | none | 0.0 |
| `LibraryWithoutMillSpec.scala:147` | the plugin feeds the library only the event log, the captured lines, the module, the selectors, the tool and the times (`S/TestCommand.scala:48-65`; `S/JvmTestModuleRun.scala:122-144`) | R1, R5 | none | 168.2 |
| `CapturedOutputSpec.scala:111` (`testLogLevel` Debug) | the clamp to `Info` (`S/JvmTestModuleInputs.scala:54`) | R6 | K:worker-launch | 234.0 |
| `CompatibilityFixtureSpec.scala:261` | the compatibility fixture run through `Framework` in an sbt test, then `HumanReadableWriter`, with the captured lines fed by hand. `runOutsideMill` (`IT/LibraryWithoutMillSpec.scala:42-70`) still calls Mill (`:33-39`) and forks `java` (`:51`). | R10 | none | 256.9 |

### 1.5 Covered by a contract test (K)

57 testcases fall to 13 seams: 12 kept tests (1,269.6 s) and 45 absorbed testcases (7,368.6 s). § 5.1 lists every seam, its kept test, the extension that test needs, and the rows it absorbs.

### 1.6 Repeats another integration scenario (I-red)

| IT file:line | Repeats | Why it adds nothing | s |
|---|---|---|---|
| `AddingThePluginSpec.scala:15` (Scala 3.3) | every 3.3 fixture build | every fixture adds only the header line | 119.3 |
| `HeaderPluginSpec.scala:39` (3.9) | `:39` (3.3) | the meta-build does not depend on the test module's Scala version | 51.5 |
| `HeaderPluginSpec.scala:48` (3.9) | `:48` (3.3) | both versions resolve the same `_3` artifacts | 58.4 |
| `HeaderPluginSpec.scala:58` (3.3, 3.9) | the `core.test.testForked` row of `MillOwnTestTasksSpec.scala:43`; 3.9 also by `AddingThePluginSpec.scala:15` (3.9) | the plugin on the meta-build does not touch `testForked` | 118.6 |
| `EverySelectedModuleRunsSpec.scala:162` (`--keep-going`) | `:162` with no flags | a failing test is not a failed Mill task (`S/TestCommand.scala:62-64`), and `failFast` is always `FALSE` (`S/FailFastOffEvaluator.scala:26`) | 52.8 |
| `MillOwnTestTasksSpec.scala:43` (`core.test`, `testForked`, `testOnly`, `testCached`) | `__.test` | the same forked task; the plugin does not override any task. The 1,095.8 s on the `core.test` row is all 12 lazily shared runs (§ 9). | 1,095.8 |
| `ModuleFolderIntegrationSpec.scala:74` (4 of 5 variants) | its first variant | the plugin passes a literal `None` (`S/JvmTestModuleInputs.scala:50`) and does not branch on the file name or the arguments. The `samples.Gamma*` row cannot fail. | 324.0 |
| `ModuleSelectorSpec.scala:25` (`core`) | `ModulesTheTestCommandCannotRunSpec.scala:135`, `:149` | the same path (`S/ModuleSelection.scala:41-43`) and message | 92.6 |
| `ModulesTheTestCommandCannotRunSpec.scala:66` | `:78` | `__.test` also resolves alpha.test and other.test | 242.7 |
| `ModulesTheTestCommandCannotRunSpec.scala:135` | `:149` | a subset | 256.3 |

### 1.7 Tests of Mill behaviour (I)

14 testcases, 1,278.0 s. § 7 gives the fact each one needs. Five of them exist only because a requirement names a Mill feature (R-050a, R-056a, R-060, R-062). They test Mill, not plugin code.

### 1.8 Whether the Mill-classpath learning blocks stubbing

The learning at `.docs/learnings/mill-build-tooling.md:58-62` says:

> A Mill module's `compileMvnDeps` reach neither its runtime classpath nor its `ScalaTests` test module's classpath. A Mill plugin that depends on Mill through `compileMvnDeps` therefore has no Mill or os-lib classes in its unit tests: a test naming `os.*` fails with `Not found: os`.

and

> Keep classes under unit test free of Mill and os-lib types. Do the Mill wiring, such as setting `os.Inherit.out`, in the class that calls Mill. […] Test that wiring under testkit.

It blocks loading, and so constructing, Mill classes in unit tests under the build's current settings. It does not block stubbing:

- The missing classes are a build setting. The plugin takes Mill as `compileMvnDeps` (`mill-plugin/build.mill:44`).
- The unit test module already adds one Mill artifact itself. `mill-plugin/build.mill:58-64` adds `mill-core-api-daemon`, with a comment saying the unit tests build Mill's `Result.SerializedException`, and `U/ThrownExceptionSpec.scala:38` does that.
- Adding `mill-libs` to `plugin.test` would let unit tests name `Evaluator`, `Task` and `ExecResult`. It would not give them a real `Evaluator`, `TestModule` or `TaskCtx`, which need a running build. Nor would it give a cheap stub of `Evaluator`, which has many members.
- A stub of a seam over plain types does not need a Mill class.

So the classpath does not force the refactors in § 6. They are still the practical route, and they follow the learning's own advice. The learning's "Test that wiring under testkit" is what the contract tests in § 5 do.

### 1.9 What could be removed or moved

| Action | Testcases | Recorded s |
|---|---|---|
| Delete D rows | 95 | 4,793.1 |
| Delete I-red rows | 17 | 2,412.0 |
| Move S rows in memory | 8 | 1,107.3 |
| Move S\* rows in memory after their refactor (§ 6) | 27 | 2,878.3 |
| Delete K-absorbed rows once the seam's kept test is extended (§ 5.1) | 45 | 7,368.6 |
| **Total** | **192** | **18,559.3 (88%)** |

30 testcases stay, 2,548.8 s: 12 K kept (1,269.6 s), 14 I (1,278.0 s) and 4 L (1.2 s). The extensions in § 5.1 add to the kept tests' cost, chiefly the rebuilt `IT/EveryWorkerSpec.scala:30`. § 9 explains why the real saving is smaller than these sums.

## 2. `dotty/consolidation`

Source: `dotty/consolidation/target/test-reports/TEST-*.xml`, run of 2026-11-29 20:35. The scope is 46 added files: 445 tests, 12.0 s. The run held six stale reports of test classes that no longer exist; they are excluded.

### 2.1 Verdict

The hypothesis does not hold. No test starts a process, forks a JVM, or calls `Runner` or `MasterRunner`. Two specs run `Framework` in the test JVM through `C/EmittedRuns.scala:23`, which writes a temp event-log file. After the first scenario of each suite, which pays for class loading (0.1–1.1 s), scenarios take 0–50 ms. Deleting every duplicate saves well under 0.1 s, so the cost of the duplication is upkeep, not run time.

| Category | Scenarios | Recorded s |
|---|---|---|
| D | 10 | 0.10 |
| S (D for some steps, the rest in memory already) | 26 | 2.76 |
| S\* (a real `Framework` run in this JVM, with a temp file R7 would remove) | 6 | 1.83 |
| Not a duplicate, in memory | 246 | 3.81 |
| Non-BDD (`AnyWordSpec`), in memory | 157 | 3.54 |

### 2.2 Duplicates (D)

| BDD scenario | Unit test asserting the same | s |
|---|---|---|
| `C/JsonOutputEncodingSpec.scala:15` | `C/JsonEncodingSpec.scala:52`, `:60` (the same literal at `C/JsonOutputEncodingSpec.scala:11` and `C/JsonEncodingSpec.scala:16`) | 0.037 |
| `C/ConsolidatedWritersSpec.scala:105` | `C/JsonWriterSpec.scala:73` | 0.003 |
| `C/JsonOutputNodesSpec.scala:65` | `C/JsonWriterSpec.scala:532`; `:855` | 0.002 |
| `C/JsonOutputNodesSpec.scala:255` | `C/JsonWriterSpec.scala:913` | 0.007 |
| `C/JsonOutputNodesSpec.scala:279` | `C/JsonWriterSpec.scala:945`, `:929` | 0.014 |
| `C/JsonOutputNodesSpec.scala:312` | `C/JsonWriterSpec.scala:759`, `:896` | 0.002 |
| `C/JsonOutputFedDirectlySpec.scala:129` | `C/JsonWriterSpec.scala:93`, `:157` | 0.002 |
| `C/HumanReadableFormattingSpec.scala:80` | `C/ConsolidationSpec.scala:265` | 0.027 |
| `C/HumanReadableRunSpec.scala:551` | `C/ConsolidationSpec.scala:156` | 0.001 |
| `C/HumanReadableRunSpec.scala:572` | `C/ConsolidationSpec.scala:208`. It is also checked again at `C/ModulesFailingTheTestCommandSpec.scala:85` and `C/ModuleEndedAbnormallySpec.scala:91`. | 0.001 |

### 2.3 S and S\* rows

- **S (26).**
  - JSON node and run scenarios that repeat one `JsonWriterSpec` value check and add an untested one, fed straight to `Consolidation`: `C/JsonOutputNodesSpec.scala:42`, `:161`, `:185`, `:240`; `C/JsonOutputFedDirectlySpec.scala:18` (×3), `:39`, `:146`; `C/JsonOutputRunsSpec.scala:16`, `:52`.
  - State checks that repeat `C/ConsolidationSpec.scala:77-116` around methods with no unit test (`CM/Consolidation.scala:53`, `:64`): `C/ModulesFailingTheTestCommandSpec.scala:35` (×2), `:45`, `:94`, `:103`; `C/ModuleEndedAbnormallySpec.scala:22`, `:34`.
  - Numbering, writer order and output before `end()`: `C/HumanReadableRunSpec.scala:180`, `:204` (numbering D at `C/ConsolidatedModuleSpec.scala:54`, `:31`); `C/ConsolidatedWritersSpec.scala:63`; `C/LibraryWithoutMillSpec.scala:26`, `:40`.
  - `C/MillPluginDocumentationSpec.scala:100`, `:109`, `:117` read the checked-in documents (`C/MillPluginDocuments.scala:26`, `:29`). That is a fixture read, not file-system behaviour. The 1.1 s is the schema library loading once.
- **S\* (6), after R7.** Each runs the fork's `Framework` in this JVM, as `.docs/learnings/scalatest-internals.md` requires for ScalaTest's real event order. Only the temp file is external, and K:event-log-file covers it.
  - `C/EmittedRunSpec.scala:11`: rendering D at `C/HumanReadableFailureSpec.scala:75`, `:120`. The real `TestFailedException` stack depth and the UTF-8 bytes (`TestEventLogEmitter.scala:431-433`) come from fork code.
  - `C/ChangedRegistrationOrderSpec.scala:18`: the rule is D at `C/HumanReadableExecutionSpec.scala:438`.
  - `C/ChangedRegistrationOrderSpec.scala:39`, `:63`, `:95`, `:110` need `SuiteSortingReporter`'s order for nested suites (`CM/TreeAssembler.scala:62-77`). `:95` and `:110` repeat one run (`:89-93`), which a `lazy val` could share.

## 3. `jvm/`

There is no integration or BDD test in scope. `git diff --name-status main...HEAD -- jvm/` does not list an added test file. 124 changed test files only replace a literal `"\n"` with `Prettifier.lineSeparator` in expected strings (for example `jvm/scalatest-test/src/test/scala/org/scalatest/EveryShouldContainAllOfSpec.scala:307-309`). `jvm/scalactic-test/src/test/scala/org/scalactic/anyvals/NonEmptyStringSpec.scala:82-84` accepts the JDK 11+ message. One unit test was added, at `jvm/scalatest-test/src/test/scala/org/scalatest/tools/StringReporterSuite.scala:70` (0.0 s). It is not a duplicate: `:60` only counts colour codes. No test reads or writes files. The tests of the `jvm/core` changes are under `dotty/` (§ 4).

## 4. `dotty/scalatest-test` and `dotty/compatibility-test`

Sources: `dotty/scalatest-test/target/test-reports/*.xml` and `dotty/compatibility-test*/target/test-reports/*.xml`, runs of 2026-11-29. Every file in scope is added. Where a report does not give a per-test time, the time is an estimate, marked `~`.

Two in-memory seams exist today:

- **The emitter seam** runs a real suite against the emitter writing to memory: `E/SuiteRegistrationSitesSpec.scala:143`, `E/EventLogRecording.scala:25`, over `TestEventLogEmitter.appendingTo(OutputStream)` (`TestEventLogEmitter.scala:544`). It replaces the `Runner`/`Framework` launch and the event-log file.
- **The structure seam** reads the structure without a run: `SuiteStructure.scala:39` (`read`), then `dotty/core/src/main/scala/org/scalatest/events/TestEventLogEncoder.scala:20` (`structure`). The structure line is written before any test runs, so nothing is lost.

### 4.1 `dotty/scalatest-test`: duplication without cost

**Recorded time.** 356 tests in scope, 29.2 s:

- the six BDD specs and their decoder specs: 327 tests, 25.2 s
- `E/FrameworkStopSpec.scala`: 12 tests, 3.2 s
- `E/TestEventLogEmitterStartSpec.scala`: 15 tests, 0.13 s
- `SuiteRegistrationUnderABuildToolSpec`: 2 tests, 0.66 s

**What the code shows.**

- **Every launch is in memory apart from one temp file.** `Runner.run` and `Framework` run inside the sbt test JVM (`E/TestEventLogRuns.scala:106`, `:142`). They are this fork's code. Their only contact with the outside is the event-log file, which they build from a path: `Runner.scala:968` and `Framework.scala:1259` call `TestEventLogEmitter.startedIfGiven`. R7 lets a test pass an emitter that writes to memory.
- **The socket is incidental in two of the three socket scenarios.** `serverThread` is a public `AtomicReference` (`Framework.scala:777`), so a plain thread blocked on a latch makes `done()` wait without a socket (`E/TestEventLogRunSpec.scala:246`). The server thread relays a sub-process's `RunStopped` through `dispatchReporter(e)` (`Framework.scala:1020`), a line the branch does not change, so a test can call it directly (`E/TestEventLogRunSpec.scala:314`).
- **The Mill learning does not apply.** No seam here takes a Mill type.

| Category | Tests | Recorded s | Rows |
|---|---|---|---|
| D | about 150 | about 1.0 | The 137 "The decoder reads …" scenarios (26 in `TestEventLogNodeEventsSpec`, 60 in `TestEventLogStructureSpec`, 14 in `TestEventLogFurtherStructureSpec`, 20 in `TestEventLogUserCodeRunsSpec`, 17 in `TestEventLogEventsSpec`). Each decodes the stated lines and compares them in the same notation as its paired run scenario, which has already decoded the written lines (`E/TestEventLogNodeEventsSpec.scala:62-68` against `:56-57`). Field-level decoding is at `E/TestEventLogDecoderSpec.scala:115`, `:179`. Also 4 in `TestEventLogRunDecoderSpec` (repeat `E/TestEventLogDecoderSpec.scala:108`, `:165`); `E/TestEventLogNodeEventsSpec.scala:184` (repeats `E/SuiteRegistrationSitesSpec.scala:291`); `:446` (repeats `:499`); `E/TestEventLogEventsSpec.scala:191` (×5), `:221`, `:289`, `:321` (repeat `E/TestEventLogEncoderSpec.scala:338`, `:343`, `:356`, `:444`, `:248`). |
| S | 25 re-judged, plus about 116 other run scenarios | 9.3, plus about 11 | Re-judged: `E/TestEventLogNodeEventsSpec.scala:209`, `:277`, `:355` (the 3.0 s is the sample's sleep at `dotty/scalatest-test/src/test/scala/samples/EventSamples.scala:123`); `E/TestEventLogStructureSpec.scala:593` (×3), `:567` (structure seam, so no loop of up to 30 launches); `E/TestEventLogEventsSpec.scala:167` (×7), `:262`; `E/FrameworkStopSpec.scala` with the emitter off (×3); `E/SuiteRegistrationSitesSpec.scala:782`. The others fit the emitter seam (`E/TestEventLogUserCodeRunsSpec.scala:906`–`:964`; most of `E/TestEventLogNodeEventsSpec.scala:168`–`:435`; `E/TestEventLogFurtherStructureSpec.scala:284`–`:350`) or the structure seam (53 Labels scenarios at `E/TestEventLogStructureSpec.scala:647`, 3.0 s). |
| S\* | 52 | 5.4 | After R7: run endings by each launcher (`E/TestEventLogRunSpec.scala:97` ×5); stop (`:281`, `:298`; `E/FrameworkStopSpec.scala:59-124` with the emitter on, ×9); discovery (`E/TestEventLogNodeEventsSpec.scala:328`; `E/TestEventLogStructureSpec.scala:440` ×2; `E/TestEventLogFurtherStructureSpec.scala:115`, `:229`; `E/TestEventLogRunSpec.scala:165` ×2), by building a `DiscoverySuite` from class names; `-P2` (`E/TestEventLogNodeEventsSpec.scala:266`, `:287`); instances the launcher builds (`E/TestEventLogFurtherStructureSpec.scala:95`, `:105`, `:170`, `:207`, `:270`; `E/TestEventLogNodeEventsSpec.scala:317`; `E/TestEventLogStructureSpec.scala:665`; `E/TestEventLogUserCodeRunsSpec.scala:872`, `:889`); registrations that throw (`E/TestEventLogStructureSpec.scala:478`, `:505`); `OutOfMemoryError` (`E/TestEventLogNodeEventsSpec.scala:391`); launcher decisions (`E/TestEventLogRunSpec.scala:113`, `:135`, `:203` ×2, `:227`, `:404`, `:427`, `:447`); `E/SuiteRegistrationSitesSpec.scala:772`; the socket rows `E/TestEventLogRunSpec.scala:246`, `:314`; `:351` (R8); `:370`, `:385`. The last two are cancelled by `assume` on any JDK 9+ (`E/TestEventLogRunSpec.scala:48`), so they never run in this build. |
| K kept | 5 | ~2.3 | K:event-log-file: `E/TestEventLogRunSpec.scala:69`, `E/TestEventLogStructureSpec.scala:408` (×2). K:own-JVM-streams: `E/TestEventLogNodeEventsSpec.scala:473`. K:runpath-discovery: `E/TestEventLogNodeEventsSpec.scala:142`. |
| I | 8 | 0.08 | `E/TestEventLogEmitterStartSpec.scala:29`, `:40`, `:51`, `:63`, `:129`, `:148`, `:156`, `:175` (§ 7). The other 7 tests of that spec are S through `appendingTo` (`TestEventLogEmitter.scala:544`) and the `processIdentity` parameter (`:476`). |

The D count (137) and the per-spec totals are from the reports. The other "about" figures are hand counts. R7 removes temp folders, not time: the S\* scenarios already take 0.01–0.05 s.

**A step in every run scenario claims more than it checks.** "The run's reporters are told what ScalaTest 3.2.20 tells them" (`E/TestEventLogNodeEventsSpec.scala:46-49`, `E/TestEventLogFurtherStructureSpec.scala:46-49`, `E/TestEventLogUserCodeRunsSpec.scala:842-845`) compares with a hand-written list (`E/StatedRun.scala:4`), never with 3.2.20. Either drop the claim, or move the samples into the compatibility fixture under K:recorded-3.2.20-outcomes.

### 4.2 `dotty/compatibility-test`: the one sbt area where the hypothesis holds

These suites run only with `--compat` (`test-all.sh:64-67`). Each `ofFixture` in `CT/UpstreamCompatibilitySpec.scala` forks two JVMs, one on 3.2.20 and one on the fork (`CT/ForkedRuns.scala:102-106`). 3.2.20 never changes, so its side of each comparison could be a checked-in table, with one contract test (K:recorded-3.2.20-outcomes) that regenerates the tables and diffs them. `E/StringReporterRecordedTextSpec.scala:651`, `:668` already do this for reporter text.

| Spec file:line | Scenario | Category | Seam or refactor | s |
|---|---|---|---|---|
| `CT/UpstreamCompatibilitySpec.scala:51`, `:65` (×2), `:77`, `:202` | a `-C` reporter, the `Framework` event handler, loggers given `-oDU`, and the default reporter receive what 3.2.20 sends | S\* | R9 for the fork's side; the 3.2.20 side is K:recorded-3.2.20-outcomes; `:202`'s fixture lines are K:own-JVM-streams | 9.8 |
| `:96` (×2) | the event log holds every event, in order | S (field coverage D at `E/TestEventLogEncoderSpec.scala:331`) | in process, as `E/TestEventLogRuns.scala:185` does | 3.3 |
| `:128` (×3) | the same event log under other reporter arguments | S | in-process `runnerRun` twice (`E/TestEventLogRuns.scala:106`) | 7.5 |
| `:143` | `org.scalatest.events` keeps its fields and constructor parameters | S | reflection over the fork's classes against a recorded 3.2.20 list | 0.8 |
| `:241` (×2), `:255` (×2) | accepts and rejects each argument list as 3.2.20 does | S | the parser seam (`ArgsParser.scala:31`, `:183`, `:185`) against a recorded table; about 280 JVMs become calls. K:runner-exit keeps the `System.exit(1)` path. | 34.5 |
| `:226` (×2) | with the runner argument and no reporter argument, nothing is printed | S (loggers D at `E/TestEventLogRunSpec.scala:404`) | the reporter configuration asserted in memory; "nothing else reaches fd 1 or fd 2" is K:own-JVM-streams | 2.5 |
| `:274` (×2) | rejects the runner argument without a file, or given twice | S (parser D at `E/TestEventLogArgumentSpec.scala:44`, `:49`) | in process, as `E/TestEventLogRunSpec.scala:447` does | 1.2 |
| `:175`, one character list per launch (×2) | reporters write what they write on 3.2.20 | K kept (K:own-JVM-streams) | real stdout, stderr and file destinations in a fresh JVM | 3.5 |
| `:175`, the other 12 | the other character lists | I-red | per-flag text is S at `E/StringReporterRecordedTextSpec.scala:651`, `:668`; the destinations repeat the two kept launches | 22.6 |
| `:155` (×2) | no extra file and no extra thread compared with 3.2.20 | I (§ 7) | none | 3.6 |
| `CT/InlineAccessorsSpec.scala:12` | code compiled against 3.2.20 finds every inline accessor | I (§ 7); the 3.2.20 side could be recorded | none | 1.0 |
| `dotty/compatibility-test/src/platform-test/scala/org/scalatest/compatibility/PlatformCompatibilitySpec.scala:22`, no arguments and one character list per platform (×2 JS, ×2 Native) | a build tool sends what 3.2.20 sends | I (§ 7); the 3.2.20 side could be recorded | none | 1.6 |
| the same, the other 6 character lists per platform (×12) | the other character lists | I-red | repeat the JVM matrix; formatting is shared code | 7.2 |

Totals: S 14 (49.7 s), S\* 5 (9.8 s), K kept 2 (3.5 s), I 7 (6.2 s), I-red 24 (29.8 s). 9 tests (9.7 s) stay. Linking the platform programs is the larger cost there, and the reports do not record it.

## 5. Contract seams

Each seam has one kept test. "Absorbs" lists the scenarios whose remaining fact is that seam; they can go once the kept test has the extension given.

### 5.1 Mill plugin

| Seam | Plugin hand-off | Kept test, and its extension | Absorbs | Absorbed: testcases, s |
|---|---|---|---|---|
| **K:worker-launch** | `S/JvmTestModuleRun.scala:141`, `:163-233` (queue and batch launchers); `S/WorkerTaskCtx.scala:14-37` (`os.Inherit` and the logger); `S/ModuleFolderTaskCtx.scala:7`; `S/WorkerLayout.scala:73-127`; `S/JvmTestModuleInputs.scala:54` | Rebuild `IT/EveryWorkerSpec.scala:30` (Core) as one lazily shared `-j 4` run over five test modules: queue with parallelism off and two fork groups; queue with parallelism on and two classes that wait for each other; queue with parallelism on and no test class; batch with two fork groups; batch with no fork group. Give every module `testLogLevel` Debug and a framework `-D` argument. Each test writes one stdout and one stderr line, and reports `user.dir` and the `-D` value. Assert, per module: the runs per fork group; each event log is in the folder whose `sandbox` is that worker's `user.dir` (`worker-<i>` where parallel); the `-D` value reached the worker; the lines are on their own run only; the console holds none of them, and does not hold a `Running Test Class` line or a test class name; there is no module failure; neither `testForked.dest` nor `testOnly.dest` exists. Also keep `IT/CapturedOutputSpec.scala:51` for the same binding under Mill's daemon, which a no-daemon run cannot show. | `IT/EveryWorkerSpec.scala:14`, `:69`, `:124`, `:147`; `IT/OutputOfEachWorkerSpec.scala:45`, `:78`, `:102`, `:125`, `:152`; `IT/SeveralModuleSelectorsSpec.scala:179`; `IT/ModuleFolderIntegrationSpec.scala:122`; `IT/ClassGlobsSpec.scala:36`, `:59`; `IT/ClassGlobsAndFrameworkArgumentsAcrossModulesSpec.scala:24` (`-n` and `-z` rows); `IT/FrameworkArgumentsSpec.scala:15` (×2); `IT/CapturedOutputSpec.scala:186`; `IT/TestCommandOutputArgumentsSpec.scala:79`, `:89`, `:107`; `IT/TestCommandResultSpec.scala:120`; `IT/TestCommandOutputSpec.scala:48`; `IT/JsonOutputArgumentSpec.scala:32`. The Mill halves of `IT/OutputOfEachWorkerSpec.scala:26` and `IT/CapturedOutputSpec.scala:111`. | 24, 3,069.0 |
| **K:discovery** | `S/JvmTestModuleRun.scala:85-108` (`ZincOp.GetTestTasks` with globs and run arguments), `:264-281` | Keep `IT/EverySelectedModuleRunsSpec.scala:333`. Give alpha.test `javaHome` and a class `Noisy` whose loading writes a line; pass class globs so that each module's discovery gets them. Assert that alpha's module output holds Noisy's line and only the matched suites ran. | `IT/DiscoveryOutputAcrossModulesSpec.scala:42` (×2); `IT/ClassGlobsAndFrameworkArgumentsAcrossModulesSpec.scala:24` (Alpha1/Beta1 row); `IT/ClassGlobsSpec.scala:78`, only if one module's globs match only a `Tag` object | 4, 1,398.3 |
| **K:module-inputs** | `S/JvmTestModuleInputs.scala:64-89` reads the module's settings, and `:33-59` hands them to `TestModuleUtil` unchanged (`:50` passes `None`) | Keep `IT/EnvironmentOfEachWorkerSpec.scala:45` (daemon, `propagateEnv` true). Add a module with `propagateEnv` false, and give both `testReportXml Some("test-report.xml")`. Assert each module's variables, the working directory against `testForked`'s, and that neither module folder holds a JUnit XML report. | `IT/EnvironmentOfEachWorkerSpec.scala:45` (no daemon), `:86` (×2); `IT/ModuleFolderIntegrationSpec.scala:74` (first variant); `IT/CapturedOutputSpec.scala:156` | 5, 973.8 |
| **K:module-check** | `S/ModuleCheckTask.scala:14-21` (`testArgsDefault()`, `millResolver().resolution`) | Keep `IT/ModulesTheTestCommandCannotRunSpec.scala:78`. Add `shared` with `indirect.test`, and assert indirect.test is not named. Add `args.test`, and assert it is named with `--not-a-scalatest-argument`. | `IT/ModulesTheTestCommandCannotRunSpec.scala:96`, `:117`; `IT/ModulesOwnScalaTestArgumentsSpec.scala:22`. The Mill half of `IT/EverySelectedModuleRunsSpec.scala:203` (absent dependency). | 3, 586.9 |
| **K:module-resolve** | `S/ModuleSelection.scala:38-49` (`resolveModulesOrTasks`); `S/SelectedTestModule.scala:11`, `:13` | Keep `IT/SeveralModuleSelectorsSpec.scala:118`. Add a cross test module to the shared build, and assert its module node's name. Add a second command, `scalatest/test nosuch.test`, and assert `resolves to no module: `. | `IT/ModuleFolderIntegrationSpec.scala:150`. The Mill halves of `IT/ModuleSelectorSpec.scala:25` (`nosuch.test`), `IT/ModulesTheTestCommandCannotRunSpec.scala:149` and `IT/SeveralModuleSelectorsSpec.scala:103`. | 1, 82.4 |
| **K:evaluator-execute** | `S/FailFastOffEvaluator.scala:16-40`; `S/TestCommand.scala:30`, `:59` | Keep `IT/EverySelectedModuleRunsSpec.scala:294`, and tag it Core in place of `:162`. Make beta's compile wait for `Alpha1.slow.failed`. Assert that Beta1's markers exist, that broken.test is aborted with one failure containing `broken.test.compile Compilation failed`, and that the console holds `The tests of alpha.test and broken.test failed`. | `IT/EverySelectedModuleRunsSpec.scala:162` (no flags), `:279`. The Mill halves of `:179` and `:203` (generatedSources), and of `IT/TestCommandFormattingCharactersSpec.scala:218`. | 2, 270.9 |
| **K:evaluated-task-results** | `S/EvaluatedTasks.scala:27`, `:37-51` | No test of its own. The `Failure` branch is covered by the extended `IT/EverySelectedModuleRunsSpec.scala:294`, and the `Exception` branch by `IT/ModulesTheTestCommandCannotRunSpec.scala:78` (`com.example:absent_3:0.0.1`). | The Mill halves of `IT/EverySelectedModuleRunsSpec.scala:179`, `:203` (×2) | 0 |
| **K:command-result** | `S/TestCommand.scala:134` (`Result.Failure(message)`) | No test of its own. The extended `IT/EverySelectedModuleRunsSpec.scala:294` asserts its console message. | `IT/FrameworkArgumentsSpec.scala:36` (parse-first is R1; the message is D at `U/TestCommandFailureSpec.scala:63`). The console halves of the S\* rows in § 1.4 that name it. | 1, 61.9 |
| **K:worker-process-result** | `S/JvmTestModuleRun.scala:114-118`; `S/ProcessExit.scala:8-12` | Keep `IT/TestCommandResultSpec.scala:66` (a JVM that wrote an event log, then exited without `out.json`). | `IT/TestCommandResultSpec.scala:74`; `IT/ClassGlobsSpec.scala:128` | 2, 331.5 |
| **K:stdout-writer** | `S/TestCommand.scala:45-47`, lines to `ctx.log.streams.out` | Keep `IT/CapturedOutputSpec.scala:133` (ticker on, `--color true` and `false`, prefix and colours). | `IT/TestCommandOutputArgumentsSpec.scala:69`; `IT/TestCommandOutputFilesSpec.scala:51` | 2, 297.2 |
| **K:build-ctx** | `S/TestCommand.scala:125` (`workspaceRoot`), `:127-128`, `:44`, `:101` (`withFilesystemCheckerDisabled`) | Keep `IT/TestCommandOutputFilesSpec.scala:64` (shared build). | `IT/JsonOutputArgumentSpec.scala:109` | 1, 296.7 |
| **K:module-run-task** | `S/TestCommand.scala:48-59`, `:76-105` (`Task.ctx()`, the inputs task, the checker off, `BuildInfo.millVersion`) | Keep `IT/JsonOutputRootSpec.scala:23` (Core). | none | 0 |
| **K:plugin-header** | the published plugin and its libraries on the meta-build | Keep `IT/HeaderPluginSpec.scala:39` (3.3). Every other scenario also loads the plugin; this one pins the versions. | none | 0 |

`IT/LibraryWithoutMillSpec.scala:121` leans on K:stdout-writer. `IT/TestCommandResultSpec.scala:101` could join K:worker-launch if its kept test also asserted that two suites in one worker form one run (§ 7).

### 5.2 sbt projects

| Seam | What it covers | Kept test | Absorbs |
|---|---|---|---|
| **K:event-log-file** | A path given to a launcher becomes the real file, through temp file, atomic move, unbuffered append and close (`TestEventLogEmitter.scala:529-542`). Each event is visible to a reader as soon as it is handed off, and a closed log can be moved. | Keep `E/TestEventLogRunSpec.scala:69` (the `Framework` path end to end) and `E/TestEventLogStructureSpec.scala:408` (a reader sees the structure during the run, which a buffer cannot show). Add a `Runner.run` twin of `:69` if R7 removes the file from every `Runner` scenario. | The file half of every S\* row that R7 serves: `C/EmittedRunSpec.scala:11`, `C/ChangedRegistrationOrderSpec.scala:18-110`, the launch rows in § 4.1, and "the file can be moved" in `E/TestEventLogRunSpec.scala:246`. |
| **K:own-JVM-streams** | A test's writes reach a real JVM's fd 1 and fd 2 untouched, and the configured reporters write there (`Framework.scala:1235`). In the sbt JVM `System.out` is shared, so only a real JVM shows that nothing redirects them. | Keep `E/TestEventLogNodeEventsSpec.scala:473` in the default run. Under `--compat`, keep one `CT/UpstreamCompatibilitySpec.scala:175` character list per launch. | `CT/UpstreamCompatibilitySpec.scala:175` (destinations), `:202` (fixture lines), `:226` (nothing printed) |
| **K:recorded-3.2.20-outcomes** | That checked-in tables of 3.2.20's events, logger lines, summaries, reporter text, argument outcomes, event-class shapes and inline accessors still match the real 3.2.20 artifact on this JDK and fixture | New: one scenario that regenerates every table from 3.2.20 in forked JVMs and diffs it with the checked-in copy. It needs to run only when the fixture or the JDK changes, or once per JDK in the matrix. Prior art: `E/StringReporterRecordedTextSpec.scala:651`. | The 3.2.20 side of `CT/UpstreamCompatibilitySpec.scala:51`, `:65`, `:77`, `:143`, `:202`, `:241`, `:255`, and of `CT/InlineAccessorsSpec.scala:12` and `PlatformCompatibilitySpec.scala:22`. The "3.2.20 tells them" lists (§ 4.1), if their samples move into the fixture. |
| **K:runner-exit** | On a list the first check rejects, `Runner` prints why and calls `System.exit(1)` (`Runner.scala:805-808`) | New: one forked `ArgumentsLauncher` launch (`dotty/compatibility-test/src/fixture/scala-jvm/compatibility/recorders/ArgumentsLauncher.scala:14`) with one rejected list, on the fork | The process half of `CT/UpstreamCompatibilitySpec.scala:241`, `:255` |
| **K:runpath-discovery** | `Runner -R` reads class files from a real runpath (`E/TestEventLogRuns.scala:234`) | Keep `E/TestEventLogNodeEventsSpec.scala:142` | `E/TestEventLogNodeEventsSpec.scala:328`, `E/TestEventLogStructureSpec.scala:440`, `E/TestEventLogFurtherStructureSpec.scala:115`, `:229`, `E/TestEventLogRunSpec.scala:165` |

The socket does not need a seam (§ 4.1). The new K:recorded-3.2.20-outcomes and K:runner-exit tests are not in the counts. K:recorded-3.2.20-outcomes costs about one 3.2.20-side launch per table it regenerates.

## 6. Refactors behind the S\* rows

| Id | Refactor | Rows that need it |
|---|---|---|
| **R1** | Move the step order of `TestCommand.run` (`S/TestCommand.scala:124-133`) and `checkAndRunTests`/`runTests` (`:27-72`) into a Mill-free class over a plain trait. The trait deletes the output files, selects the modules, and gives per module a check result `Either[String, ModuleCheck]` and a run failure `Option[String]`. Inject `now`, the stdout line sink (`:45-47`) and the Mill version (`:51`). The Mill adapter keeps `FailFastOffEvaluator`, `execute`, `Task.Anon` and `BuildCtx`. The trait takes modules as `ModuleName` or a type parameter, because `SelectedTestModule` wraps a Mill `TestModule` (`S/SelectedTestModule.scala:9`). A stub then shows: the order of the steps; that a failed check or run attaches its failure to its own module while the others run and consolidate; and which failure wins after `consolidation.end` (`:65-71`). | 18 Mill rows in § 1.4: `IT/EverySelectedModuleRunsSpec.scala:179`, `:203` (×2), `:308`; `IT/TestCommandOutputFilesSpec.scala:126`, `:140`, `:164`, `:178`; `IT/JsonOutputArgumentSpec.scala:54`, `:73`, `:92`; `IT/TestCommandFormattingCharactersSpec.scala:218`; `IT/ModuleFolderIntegrationSpec.scala:103`; `IT/ModuleSelectorSpec.scala:25`; `IT/ModulesTheTestCommandCannotRunSpec.scala:149`; `IT/SeveralModuleSelectorsSpec.scala:103`; `IT/JsonOutputRootSpec.scala:78`; `IT/LibraryWithoutMillSpec.scala:147`. Also the parse-first half of `IT/FrameworkArgumentsSpec.scala:36`. |
| **R2** | Move `clearedModuleFolder` (`S/TestCommand.scala:107-112`) to a Mill-free class over `java.nio.file.Path`. os-lib is not on the unit test classpath either. | `IT/ModuleFolderIntegrationSpec.scala:90`; `IT/CapturedOutputSpec.scala:241`. Also the folder location in `IT/ModuleFolderIntegrationSpec.scala:122` and `IT/SeveralModuleSelectorsSpec.scala:179`. |
| **R3** | Make the upstream walk of `EvaluatedTasks` (`S/EvaluatedTasks.scala:11-23`, `:29-35`) work over a plain `Map[K, outcome]`, `inputs: K => Seq[K]` and `name: K => Option[String]`. The adapter keeps `of`, `nameOf` and `errorOf` (`:27`, `:37-51`). | `IT/EverySelectedModuleRunsSpec.scala:179`, `:203` (generatedSources) |
| **R4** | Make `ModuleSelection` work over `resolve: String => Either[String, Seq[ResolvedModule]]`, with `ResolvedModule(name, isTestModule, isJvm)` and a handle that the adapter keeps. This covers `S/ModuleSelection.scala:12`, `:20-31` and `:38-49`. | `IT/ModuleSelectorSpec.scala:25` (`nosuch.test`); `IT/ModulesTheTestCommandCannotRunSpec.scala:149`; `IT/SeveralModuleSelectorsSpec.scala:90`, `:103`, `:136`, `:152` |
| **R5** | Make the class body of `JvmTestModuleRun` work over a plain launcher: `layOut`; `launch(plannedWorker, eventLogFile: java.nio.file.Path, capture): Future[WorkerProcess]`; and `discover: () => Set[TestClassName]`, with no `os.Path`. Today's `WorkerLauncher` (`S/JvmTestModuleRun.scala:146-161`) takes `TestModuleUtil` and `WorkerTaskCtx`. The smallest step is the module timing (`:67-83`: `now()` at `:69` before the workers start, `timeModule` at `:75` after they all end), as a companion function that takes `now` and a function that runs the workers. | `IT/TestCommandFormattingCharactersSpec.scala:165` (module line); `IT/OutputOfEachWorkerSpec.scala:26`; `IT/JsonOutputRootSpec.scala:78`; `IT/LibraryWithoutMillSpec.scala:147` |
| **R6** | Move the log-level clamp (`S/JvmTestModuleInputs.scala:54`) into a Mill-free function over the level's `Int` value. The adapter maps it back to `TestReporter.LogLevel`. | `IT/CapturedOutputSpec.scala:111` |
| **R7** | Inject the emitter into the launchers. Add a `private[scalatest]` overload of `Framework.runner` (`Framework.scala:1092`) and of the run path of `Runner.run` (`Runner.scala:968`) that takes `Option[String] => Option[TestEventLogEmitter]` in place of `TestEventLogEmitter.startedIfGiven`. A test passes `_ => Some(TestEventLogEmitter.appendingTo(buffer))`, with `runStarted` written into the buffer first. `org.scalatest.consolidation` can reach it, because it is inside `org.scalatest`. | 6 consolidation rows (§ 2.3); 51 `dotty/scalatest-test` rows (§ 4.1) |
| **R8** | Extract the decision at `Framework.scala:1119` (`if (remoteArgs.isEmpty) testEventLogFileArg else None`) as a pure function. Without it, a test needs a `ServerSocket`, because remote arguments make `Framework` build a `-K` socket reporter at construction (`Framework.scala:1190`). | `E/TestEventLogRunSpec.scala:351` |
| **R9** | Add an in-process launch to `CT/ForkedRuns.scala`. It runs `compatibility.recorders.RunnerLauncher` or `FrameworkLauncher` in a `URLClassLoader` over `ComparisonClasspaths.of(Library.Fork)` (`CT/ForkedRuns.scala:84-92`), with the recorders writing to memory. The class loader still links the fixture, compiled against 3.2.20, against the fork. It does not give a fresh JVM's stdout and stderr, threads, working directory or `System.exit`. | `CT/UpstreamCompatibilitySpec.scala:51`, `:65` (×2), `:77`, `:202` |
| **R10** | Move `IT/CompatibilityFixtureSpec.scala:261` to an sbt test that runs the fixture under `dotty/compatibility-test/src/fixture` through `Framework`. | `IT/CompatibilityFixtureSpec.scala:261` |

## 7. Rows kept as I

Each row names the fact that no stub can reproduce and that the seams' contract tests do not already cover.

**Mill plugin (14 testcases, 1,278.0 s).**

These five exist only because a requirement in `.planning/event-stream-reporting/SPECIFICATION.md` names a Mill feature. They test Mill, not plugin code: the plugin's code does not run, or does not take part in the fact.

- **`IT/CapturedOutputSpec.scala:218`** (132.5 s), for R-050a (`SPECIFICATION.md:176`). Mill's `+` runs `banner` to completion, with its own prefix on the console, before the test command starts. The plugin's capture is bound only inside worker and discovery bodies, so the plugin's code does not reach `banner`'s output.
- **`IT/AnotherGoalFailsFirstSpec.scala:35`** (165.4 s), for R-062 (`SPECIFICATION.md:251`). Without `--keep-going`, Mill's `+` stops at the failed `broken.compile` and never starts `scalatest/test`. The plugin's code does not run.
- **`IT/AnotherGoalFailsFirstSpec.scala:58`** (58.6 s), for R-056a (`SPECIFICATION.md:145`). With `--keep-going`, Mill still runs `scalatest/test` after the failed goal. The plugin does not read `--keep-going`: `S/FailFastOffEvaluator.scala:26` turns `failFast` off either way.
- **`IT/MillOwnTestTasksSpec.scala:43`, `testLocal` and `__.test`** (2 testcases, 0.0 s recorded; the runs are on the `core.test` row), for R-060 (`SPECIFICATION.md:78`). `testLocal` runs in Mill's own JVM beside the plugin's jars on the meta-build classpath, and only a real meta-build shows that no class clashes. `__.test` must not reach the plugin's external `scalatest/test` command, whose name matches a test module's `test`. It also covers the console of the forked path. R-060 names each task, so dropping the I-red task rows (§ 1.6) needs a spec change.

The others:

- **`IT/TestCommandResultSpec.scala:101`** (66.8 s). Mill's test-runner subprocess hands every class a worker claims from the queue to one ScalaTest `Framework.runner`, so a stop requested in one class stops the later class. No plugin code decides this, and a stub of `TestModuleUtil` would only restate the assumption. It would join K:worker-launch if that test asserted that two suites in one worker form one run.
- **`IT/HeaderPluginSpec.scala:48`** (3.3, 82.9 s). The fork's published POMs make Coursier resolve scalactic from `com.edc`, not `org.scalactic`. No plugin code takes part, and K:module-check shows only that `scalatest-core` comes from the fork (`S/ModuleCheck.scala:10`). A check that reads the published `scalatest_3` POM without Mill would also show it.
- **`IT/AddingThePluginSpec.scala:15`** (Scala 3.9, 147.9 s). The fork's artifacts are built with Scala 3.3 but run on a Scala 3.9 module's runtime classpath. Only a real compile and run shows the worker loading them and the emitter running. No other scenario uses 3.9. It could move to a cross-version test of the fork.
- **`IT/LibraryWithoutMillSpec.scala:121`** (192.0 s). Mill's test runner drives the fork's `Framework` inside a worker, and this row checks that the result has the same events and stdout as an independent `Framework` driver. Mill's driver is not plugin code. K:worker-launch checks folders and forking, not event content. Its feed half is S\*, as for `:147`.
- **`IT/MillBspServerSpec.scala:51` (×3), `:59`, `:67`** (5 testcases, 431.9 s). A real BSP server lists targets, classes and environments, fails `buildTarget/test`, and sends notifications, with the plugin's `ExternalModule` (`S/TestCommandModule.scala:17`) and jars in the meta-build. A stub BSP server would only restate the assumption. The five share one lazy pair of sessions (`IT/MillBspServerSpec.scala:21-26`), so fewer rows would not save time.

**sbt projects (15 tests, 6.3 s).**

- **`E/TestEventLogEmitterStartSpec.scala:29`, `:40`, `:51`, `:63`, `:148`, `:156`, `:175`.** These are OS file semantics that `TestEventLogEmitter.scala:532-540` relies on but does not decide. `CREATE_NEW` refuses a planted symbolic link and leaves its target untouched. `ATOMIC_MOVE` replaces a file an earlier run left. A directory under the temp name, or a missing folder, makes the start fail without creating a file. Each is a different fact, so one contract test would cover only one.
- **`E/TestEventLogEmitterStartSpec.scala:129`.** A `FileOutputStream` written by an interrupted thread keeps working for every thread, where a `FileChannel` would close (`TestEventLogEmitter.scala:538-540`). That is JVM behaviour, and a buffer cannot show it.
- **`CT/UpstreamCompatibilitySpec.scala:155` (×2).** These check the threads alive, and the files left in a fresh JVM's working directory, after a full launch. A shared sbt JVM cannot show that. The 3.2.20 side must stay live, because JDK-owned thread names change between JDK versions and the live comparison cancels them out.
- **`CT/InlineAccessorsSpec.scala:12`.** This checks the inline-accessor names and erased signatures that the compiler wrote into the fork's class files. It is already one in-process read of class files, and does not fork.
- **`PlatformCompatibilitySpec.scala:22`, no arguments and one character list per platform (×4).** These need the Scala.js and Scala Native runtimes and the platform sources the fork links. The JVM cannot run them.

## 8. Excessive IO and repeated setup

1. **A fresh fixture build where a shared build would do.** `withFixtureBuild` (`IT/FixtureBuilds.scala:9-16`) starts a new `IntegrationTester` on a fresh copy, so the first Mill command compiles from scratch. A fresh-build scenario records 60–350 s. A later scenario on a shared build records 5–60 s. The specs that do this:
   - `IT/ClassGlobsSpec.scala`, all 5 scenarios, through `IT/SingleModuleFixture.scala:8-23` (1,156 s)
   - `IT/FrameworkArgumentsSpec.scala`, all 3 (522 s)
   - `IT/JsonOutputNodesSpec.scala`, all 3, through `IT/JsonOutputFixture.scala:16-20` (534 s)
   - `IT/CapturedOutputSpec.scala:83`, `:111`, `:156` (544 s). These only edit the build file, which a shared build restores (`IT/SharedFixtureBuilds.scala:29-33`).
   - `IT/EverySelectedModuleRunsSpec.scala:203` (×2), `:245`, `:279`, `:294`, `:308`, `:333`, through `IT/SeveralModulesFixture.scala:11`
   - `IT/EveryWorkerSpec.scala:124`, `:147`, `:171` and `IT/OutputOfEachWorkerSpec.scala:45`, `:78`, `:125`, `:186`, through `IT/EveryWorkerFixture.scala:9-10`
   - `IT/ModulesTheTestCommandCannotRunSpec.scala:96`, `:117`, `:135`, `:149`
   - one or two scenarios each in `IT/JsonOutputArgumentSpec.scala`, `IT/ModulesOwnScalaTestArgumentsSpec.scala`, `IT/TestCommandResultSpec.scala`, `IT/TestCommandFormattingCharactersSpec.scala` (`:26-30`) and `IT/TestCommandOutputFilesSpec.scala` (`IT/StackSuiteFixture.scala:29-33`)

   Adding a suite or editing a sample can be undone on a shared build with `WorkspaceReset.fixtureFiles` (`IT/WorkspaceReset.scala:56-62`).
2. **The same Mill command run once per assertion.**
   - `IT/TestCommandOutputArgumentsSpec.scala:69`, `:79` and `:89` each run the same command through `:45-51`, costing 278 s. `:99` and `:107` each run the same bare `-o` command through `:53-58`, costing 81 s.
   - `-oHc` runs on an unchanged build at `IT/TestCommandFilteringCharactersSpec.scala:252`, `:271`, `:324`, `:334` and `:391`. `IT/TestCommandFormattingCharactersSpec.scala` runs `-oHd` six times and `-oH` four times.
   - The fix is the lazy shared result used at `IT/JsonOutputRootSpec.scala:16`, `IT/TestCommandOutputSpec.scala:18` and `IT/ModulesOwnScalaTestArgumentsSpec.scala:18`.
3. **A whole earlier test command run only to leave a file.** `writeEarlierReport` (`IT/SharedFixtureBuilds.scala:49-55`) runs a full test command in each fresh-build scenario of `IT/ModulesTheTestCommandCannotRunSpec.scala`. In `:117`, `:135` and `:149` the command fails before any test starts. There, deleting the file is decided at `S/TestCommand.scala:128`, so an `os.write` would do. The modules these scenarios add could also go into the shared build's set-up.
4. **The same build compiled twice.**
   - `IT/EveryWorkerSpec.scala:14` and `IT/OutputOfEachWorkerSpec.scala:26` run nearly the same command, each on its own copy of the build.
   - `IT/LibraryWithoutMillSpec.scala:121` and `:147` each start their own build for the same run.
   - `IT/ModuleFolderIntegrationSpec.scala:74` runs five test commands for a literal `None`.
   - `IT/MillOwnTestTasksSpec.scala:34` removes `out/core` before each of its 12 runs, so each run recompiles. This is deliberate, so that every task starts from the same state.
5. **Repeated `Framework` runs in `dotty/scalatest-test`.**
   - Every run scenario launches twice: once without the runner argument, to compare with a hand-written list, then with it (`E/TestEventLogNodeEventsSpec.scala:46-58`).
   - The Labels group makes 53 launches and 53 temp folders for a structure line that the structure seam builds in memory (`E/TestEventLogStructureSpec.scala:647`).
   - The random-order loop can make up to 30 launches (`E/TestEventLogStructureSpec.scala:85-92`); about 1.2 are expected.
   - `dotty/scalatest-test/src/test/scala/samples/EventSamples.scala:123` sleeps 3 s under `-W 1 1`, where just over 1 s would do.
6. **Forked JVMs in `dotty/compatibility-test`.** These are the cost driver of `CT/UpstreamCompatibilitySpec.scala:241`, `:255` and `:175` (§ 4.2).
7. **Consolidation.** `C/ChangedRegistrationOrderSpec.scala:89-93` runs the same `Framework` run twice, once per output, for `:95` and `:110`. It costs milliseconds.

## 9. Caveats

- **Contention inflates the Mill times.** The integration run used 16 workers on 8 cores. Under that load, splitting the longest classes cut a 2,388 s run by 170 s, not the predicted 550 s (`.docs/learnings/mill-build-tooling.md:309-313`). Recorded times are wall times under that load, not the cost of a scenario alone.
- **The first scenario on a shared build pays for the build.** That cost covers the workspace copy, the compile and any earlier test command. Deleting that scenario moves the cost to the next one. The savings in § 1.9 are therefore an upper bound. Fresh-build scenarios save about their recorded time. Several kept tests are first on their build, so deleting their neighbours does not cut the build's cost.
- **Lazily shared runs are recorded on one row.** `IT/MillOwnTestTasksSpec.scala:43`'s 12 runs are all on the `core.test` row (1,095.8 s). Dropping its four I-red rows removes 8 of the 12 runs: about 730 s, an estimate.
- **The removals depend on other work.** S\* rows can go only after their refactor (§ 6). K-absorbed rows can go only after their seam's kept test has its extension (§ 5). The extensions add to the kept tests' cost.
- **Requirement ids are inferred.** No scenario in scope carries an AC id. The only AC ids on the branch were in the specification of [Failures that belong to no module](https://github.com/jamesgorman2/scalatest/issues/287), and none match these scenarios. The audits mapped scenarios to R ids in `.planning/event-stream-reporting/SPECIFICATION.md` by reading. Before deleting a scenario, check that its requirement keeps one end-to-end check where it names a Mill feature, as R-060 does.
- **Some counts are approximate.** The dotty counts marked "about" are hand counts. The decoder count (137) and the per-spec totals were confirmed from the reports.

## 10. Gaps: behaviour that only BDD specs or integration specs test

- **Consolidation methods with no unit test.** `Consolidation.modulesFailingTheTestCommand`, `hasEndedAbnormally` and `hasTestResult` are tested only by `C/ModulesFailingTheTestCommandSpec.scala`, `C/ModuleEndedAbnormallySpec.scala` and `C/ModuleTestResultSpec.scala`, all `AnyFeatureSpec`. The human-readable writer and `TreeAssembler` do not have an `AnyWordSpec`. The human-readable BDD specs (`C/HumanReadable*Spec.scala`, 200 scenarios) are their only tests.
  - So the Mill D rows in § 1.2 repeat BDD specs. Deleting the BDD twins too would leave that behaviour untested.
  - `C/ModuleEndedAbnormallySpec.scala:117` and `C/ModuleTestResultSpec.scala:180` both test the same blocking read, each with a thread and a 10 s `eventually`.
- **The list called "what ScalaTest 3.2.20 tells them" is never compared with 3.2.20.** See § 4.1. The real R-001 check is `CT/UpstreamCompatibilitySpec.scala:51`, `:65`.
- **Mill-typed plugin logic with no unit seam.** `TestCommand`, `ModuleSelection`, `EvaluatedTasks`, `SelectedTestModule` and the class body of `JvmTestModuleRun` take Mill types, so integration alone tests their logic today (§ 1.4). That includes:
  - the step order at `S/TestCommand.scala:124-133`
  - the per-module orchestration at `:27-72`, including the message choice at `:65-71`
  - module de-duplication and sorting at `S/ModuleSelection.scala:12-31`
  - the upstream walk at `S/EvaluatedTasks.scala:11-35`
  - the module timing at `S/JvmTestModuleRun.scala:67-83`

  R1–R6 (§ 6) give each a unit seam.
- **Unit cases missing, found through the S rows:**
  - two module selectors either side of `-fJ` (`U/TestCommandArgumentsSpec.scala:128-131` has one)
  - module names that sort by character code (`C/JsonWriterSpec.scala:173-176` has two names)
  - the thread name of a message sent from another thread, through a real emitter
  - a broad tree through both writers
  - a `ConfigMapWrapperSuite` whose registration and execution differ, end to end in memory
  - a suite whose constructor throws beside one that runs, through `Framework`
  - per-stream order of 2000 lines through `OutputCapture` from two threads
