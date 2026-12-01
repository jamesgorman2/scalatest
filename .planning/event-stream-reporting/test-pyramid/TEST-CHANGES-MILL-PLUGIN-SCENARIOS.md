# Mill plugin: integration scenarios that go

Entries MP-044 to MP-073 of [TEST-CHANGES-MILL-PLUGIN.md](TEST-CHANGES-MILL-PLUGIN.md), whose § Conventions defines the path prefixes, the seam names, the two analyses cited here, and what a move of a scenario keeps. Each entry deletes, moves or converts integration scenarios of `mill-plugin/plugin/integration/src/`. A scenario named with `<…>` stands for each of its variants. The entries are grouped by the production unit or seam that holds each scenario's rule. The groups are in dependency order, so the ids do not run in sequence.

## Arguments and output files: `TestCommandArguments` and `ConsolidatedOutputFiles`

### MP-047 Move the output-argument scenarios to the argument parser

- **Subject** `IT/TestCommandOutputArgumentsSpec.scala`, 20 testcases:
  - "With a bare -o, stdout holds no consolidated output";
  - "The output argument <-oJ, -oD, -oHz, -fJH, -fHC, -fw> fails the test command before any test starts" (×6);
  - "-oHP writes the human-readable output to stdout";
  - "-o <-fHP, -fPH> tests.txt writes the human-readable output to the file tests.txt" (×2);
  - "The tests run under <-oP, -fP tests.txt>" (×2);
  - "<-fHcw, -fcwH, -fHHwwcc> writes the output that -fHwc writes" (×3);
  - "-o<w, c> writes no consolidated output to stdout" (×2);
  - "Two -f arguments that name one file fail the test command, naming the file: <arguments>" (×3).
- **Problem** Out of place. Each starts Mill to check parsing and `ConsolidatedOutputFiles`, and repeats non-BDD unit tests of the plugin.
- **End state** Move to `TestCommandArguments.parse`, with `TestCommandFailure.message` for a message and `ConsolidatedOutputFiles` over the MP-001 target for a file. That a failure comes before any test starts is MP-017's step order. Then each unit case that a moved scenario repeats is deleted or reduced, in `U/TestCommandArgumentsSpec.scala` unless another file is named:
  - the bare `-o` scenario and "-o<w, c> …": delete "take stdout as writing no human-readable output, whatever characters the -o holds";
  - "The output argument … fails …": reduce "reject an -o holding J, naming it" to `-oHJ` and `-oPJ`; "reject an -f holding J beside H or P, naming it" to `-fJP` and `-fHPJ`; "reject an -f holding no output letter, naming it" to `-f` and `-fcd`; and "reject an output argument holding any other character, upper or lower case, naming it" to `-oHC`, `-oH-` and `-fJy`;
  - "-oHP writes …": delete "accept -oHP, which writes human-readable output";
  - "-o <-fHP, -fPH> tests.txt writes …": delete `U/ConsolidatedOutputFilesSpec.scala` "write the human-readable output to an -fHP file";
  - "The tests run under …": reduce "accept -oP, which writes no human-readable output" to its check that `-oP` writes no human-readable output;
  - "<-fHcw, -fcwH, -fHHwwcc> writes …": reduce "read them as the same set" to its `-oPH` case;
  - "Two -f arguments that name one file …": reduce "reject the second, naming both arguments and the file" to its two `-fJ` arguments, and "reject them where their paths differ only in . and .. segments" to its `-fH ./tests.txt` and `-fP tests.txt` case.

  These stay, because no scenario states their rule: "reject a relative path beside the absolute path it resolves to"; `U/TestCommandFailureSpec.scala` "say which output arguments the command takes, …" and "name both arguments and the file", whose whole message each scenario checks only in part; and `U/ConsolidatedOutputFilesSpec.scala` "delete the file of an -fHP as an -fH file" and "write nothing to an -fP file".
- **Depends on** MP-002, MP-017.
- **Source** First analysis § 1.2, Other specs, `TestCommandOutputArgumentsSpec.scala` rows.

### MP-048 Move the output-file scenarios to the parser and the output files

- **Subject** `IT/TestCommandOutputFilesSpec.scala`, 7 testcases:
  - "Under a bare -o, only the file holds the human-readable output";
  - "Each of two -fH files receives the human-readable output";
  - "An -fH as the last argument fails the test command before any test starts";
  - "An -fJ with the character <c, w, d> writes the JSON output" (×3);
  - "-fJwd writes the JSON output that -fJ writes".
- **Problem** Out of place. Each starts Mill to check parsing or `ConsolidatedOutputFiles`, and repeats non-BDD unit tests of the plugin.
- **End state** Move to `TestCommandArguments.parse` and `ConsolidatedOutputFiles` over the MP-001 target. Then each unit case that a moved scenario repeats is deleted or reduced:
  - the bare `-o` scenario: reduce `U/TestCommandArgumentsSpec.scala` "keep the meaning of -oH or a bare -o beside it" to its `-oH` case;
  - the bare `-o` scenario and "Each of two -fH files …": reduce `U/ConsolidatedOutputFilesSpec.scala` "write to each -fH file the human-readable output its characters give, each line ended by the line separator" to its one `-fHw` file, and rename it "write to an -fH file the human-readable output its characters give, each line ended by the line separator". The reduced test's `-fHw` file is the only check that a file's own characters decide its output, and the only check of the line separator. MP-044 and MP-045 name the reduced test for that rule;
  - "An -fH as the last argument …": reduce `U/TestCommandArgumentsSpec.scala` "reject it as missing its path, naming it" by its `-fH` case;
  - "-fJwd writes the JSON output that -fJ writes": delete `U/ConsolidatedOutputFilesSpec.scala` "write the same JSON output to each -fJ file".

  These stay, because no scenario states their rule: `U/TestCommandFailureSpec.scala` "say the -f takes a path, naming it", whose whole message the scenario checks only in part; `U/TestCommandArgumentsSpec.scala` "hold them on an -f", which checks the characters parsed; and MP-003's testcase that `c` on an `-fJ` leaves the JSON output whole, which "An -fJ with the character c …" does not check.
- **Depends on** MP-002, MP-003, MP-017.
- **Source** First analysis § 1.2, Other specs, `TestCommandOutputFilesSpec.scala` rows.

### MP-052 Move the selectors-either-side scenario to the argument parser

- **Subject** `IT/SeveralModuleSelectorsSpec.scala`, "Module selectors on either side of an output argument".
- **Problem** Out of place, and missing below integration: `U/TestCommandArgumentsSpec.scala` "name the file at the path, resolved against the workspace root, wherever the module selector stands" holds one selector.
- **End state** Move to `TestCommandArguments.parse`.
- **Source** First analysis § 1.3, § 10 ("Unit cases missing"); levels analysis § 2.4.

### MP-069 Delete the scenario that K:build-ctx covers

- **Subject** `IT/JsonOutputArgumentSpec.scala`, "The JSON output at a relative path with a folder in it is written below the workspace root".
- **Problem** Duplicate. MP-036 checks that a relative path whose folder does not exist is written below the workspace root.
- **End state** Delete; the remaining test is MP-036.
- **Depends on** MP-036.
- **Source** First analysis § 5.1 (K:build-ctx).

## The library's writers and the stdout writer

MP-044 to MP-046 delete scenarios that repeat a BDD scenario of `dotty/consolidation`, named as the remaining test. Where a unit test of the plugin is also named, it checks the plugin's half.

### MP-044 Delete the filtering-character scenarios

- **Subject** `IT/TestCommandFilteringCharactersSpec.scala`, all 30 testcases. Each scenario, then its remaining test in `C/HumanReadableFilteringSpec.scala` unless another file is named:
  - "The filtering character <c, x, e, o, m> omits <its line>" (×5): "`c` omits each succeeded test", "`<character>` omits each <outcome> test", "`o` omits each info message", "`m` omits each markup message".
  - "The filtering character c on -fH omits - pushes from the file": "`c` omits each succeeded test"; `U/ConsolidatedOutputFilesSpec.scala` "write to an -fH file the human-readable output its characters give, …", as MP-048 reduces it.
  - "Without a filtering character, [info] <info>, sent outside a test by the scope <scope>, is shown" (×2): "Without a filtering character, <subject> is shown"; `C/HumanReadableMessageSpec.scala` "A scope's message sits after the children that had started before the run reported it, and before the next".
  - "The filtering character r omits a pending scope": "`r` omits each pending scope".
  - "Without a filtering character, every line is shown": the scenario of the same name.
  - "The filtering character o keeps a note": "Under all filtering characters, a kept test's <kind> is kept".
  - "Two filtering characters on one argument each omit their lines": "Two filtering characters each omit the lines of what they name".
  - "Under c, each succeeded execution of a test is omitted": "`c` omits only the succeeded executions of a test".
  - "Under c, the note pushed attached to the omitted test pushes is omitted", "Under c, the info built attached to the omitted scope when empty is omitted", "Under c, the info checked attached to the kept test pops is kept": "Under `c`, the note of an omitted test is omitted", "Under `c`, the info of an omitted scope is omitted", "Under `c`, the messages of a kept test are kept".
  - "Under r, the info attached to a pending scope kept as a header is omitted", "Under r, a pending scope holding a failed test keeps its line above that test": `C/HumanReadableFilteringSpec.scala` "Under `r`, the info of a pending scope kept as a header is omitted" and the scenario of the second name.
  - "Under c, a succeeded test that runs a suite keeps its line above that suite": "Under `c`, a succeeded test that ran a suite keeps its line above that suite".
  - "Under rx, a pending scope whose only test is ignored is omitted", "Nested scopes whose one test succeeded are omitted under c", "A scope with a test left after c is kept", "Under c, a pending scope whose one test succeeded is omitted", "Under c, a scope with no children is kept": the scenarios of the same rules.
  - "Under c, a scope whose only test succeeded is omitted though it holds a message": "Under `c`, nested scopes whose one test succeeded are omitted" with "Under `c`, the info of an omitted scope is omitted".
  - "Under c, the line <[queue.test], Run 1:, QueueSpec:> of a node holding only succeeded tests is kept" (×3): "Under `c`, the line `<line>` of a node holding only a succeeded test is kept".
  - "The summary line under c still counts the succeeded tests": "Under all filtering characters, the summary line counts every suite and test".
  - "c on -oH leaves the file's succeeded tests": "`c` on one of two human-readable outputs applies to that output alone".
- **Problem** Duplicate. The filtering rule is the library's. The only part of each scenario that needs Mill is the human-readable output reaching stdout, which is K:stdout-writer.
- **End state** Delete; the remaining tests are those named above, with MP-035 for K:stdout-writer.
- **Depends on** MP-035, MP-048.
- **Source** First analysis § 1.2, `IT/TestCommandFilteringCharactersSpec.scala` table.

### MP-045 Delete the formatting-character scenarios that repeat the library

- **Subject** `IT/TestCommandFormattingCharactersSpec.scala`, 18 of its 19 testcases. Each scenario, then its remaining test in `C/HumanReadableFormattingSpec.scala` unless another file is named:
  - "Human-readable output <on stdout, in tests.txt> without w is in colour" (×2): "An output without `w` is in colour".
  - "Human-readable output <on stdout, in tests.txt> with w has no colour" (×2): "An output with `w` has no colour".
  - "With d, the line for <the test pushes, the scope A stack, the suite StackSpec> ends with its duration" (×3): "With `d`, the line of each test, scope, suite and module with a duration ends with that duration".
  - "With d on -fH, the line for the test pushes in the file tests.txt ends with its duration": `C/ConsolidatedWritersSpec.scala` "`d` on one output adds no duration to another output"; `U/ConsolidatedOutputFilesSpec.scala` "write to an -fH file the human-readable output its characters give, …", as MP-048 reduces it.
  - "Without d, the line for <each of the four nodes> has no duration" (×4): "Without `d`, no line carries a duration".
  - "With d, a stopped run's line ends with the run's duration": "With `d`, <ended>'s line ends with the duration its <closing event> carries".
  - "With d, the line of <a run that completed, the root, which has no error or output attached> stays hidden" (×2): "With `d`, a completed run with no output shows no line", "With `d`, a root with nothing attached shows no line".
  - "With d, the line for the test peeks, which has no duration, is unchanged": "With `d`, the line of an ignored test carries no duration".
  - "With d, the line for the module core.test, which has no duration, is unchanged", where core.test fails to compile: "With `d`, the line of a module whose tests did not start carries no duration"; MP-033 for Mill not running the tests of a module whose compile failed.
  - "w on -oH leaves the file's colour": `C/ConsolidatedWritersSpec.scala` "`w` on one output leaves another output in colour".
- **Problem** Duplicate. Colour through Mill's console is K:stdout-writer. The first analysis § 1.4 places the module scenario under R1, but on the code `TestCommandRun` gives no module a time, so an in-memory test of that scenario cannot fail on the test command's own handling.
- **End state** Delete; the remaining tests are those named above, with MP-035. MP-057 moves the other testcase.
- **Depends on** MP-033, MP-035, MP-048.
- **Source** First analysis § 1.2, Other specs, `TestCommandFormattingCharactersSpec.scala` rows, and § 1.4, row `TestCommandFormattingCharactersSpec.scala:218`.

### MP-046 Delete the other scenarios that repeat the library

- **Subject** Each scenario, then its remaining test:
  - `IT/TestCommandOutputArgumentsSpec.scala` "With no -o, the human-readable output on stdout is in colour" and "-oHw writes the human-readable output to stdout without colour": `C/HumanReadableFormattingSpec.scala` "An output without `w` is in colour" and "An output with `w` has no colour".
  - `IT/TestCommandOutputFilesSpec.scala` "An -fH file receives the human-readable output beside an -fJ file's JSON output": `C/ConsolidatedWritersSpec.scala` "Each writer is called once, in the order given".
  - `IT/TestCommandOutputFilesSpec.scala` "Each of two -fJ files receives the JSON output": `C/ConsolidatedWritersSpec.scala` "Every JSON output receives the same JSON"; `IT/TestCommandOutputFilesSpec.scala` "-fJwd writes the JSON output that -fJ writes", which MP-048 moves.
  - `IT/JsonOutputNodesSpec.scala` "A canceled test is canceled, with the cancel's message": `C/JsonOutputNodesSpec.scala` "A canceled test holds its outcome, its closing event's message and its TestCanceledException".
  - `IT/JsonOutputNodesSpec.scala` "Top-level suites are ordered by name": `C/JsonOutputNodesSpec.scala` "A run's top-level suites are ordered by their names' code units, …", which CO-020 of [TEST-CHANGES-CONSOLIDATION-JSON-AND-STATE.md](TEST-CHANGES-CONSOLIDATION-JSON-AND-STATE.md) keeps in place of the human-readable scenario of the rule.
  - `IT/TestCommandResultSpec.scala` "A run that a test stops is shown stopped": `C/HumanReadableModuleRunsSpec.scala` "A run that aborted or stopped shows its line: a run that <how>".
  - `IT/ClassGlobsSpec.scala` "The only matched suite aborting before its tests run counts as a test result": `C/ModuleTestResultSpec.scala` "A run that reports a suite as aborted gives its module a test result"; `U/JvmTestModuleRunSpec.scala` "… when class globs are given and a run of the module reported a suite as aborted should not attach the failure Mill's testOnly fails with".
  - `IT/DiscoveryOutputAcrossModulesSpec.scala` "beta.test's runs, output and failure in the human-readable output": `C/HumanReadableModuleOutputSpec.scala` "A module's captured lines, then its abort with each failure under it, follow the lines for its runs"; `C/HumanReadableModuleRunsSpec.scala` "A run assigned test classes that ran none of them shows its line; …"; `U/ClassGlobSpec.scala` "be the message Mill's testOnly fails with, …".
  - `IT/EverySelectedModuleRunsSpec.scala` "broken.test's failure in the human-readable output": `C/HumanReadableModuleOutputSpec.scala` "A module given a failure but no run shows its line and its abort, among the other modules in order by name".
  - `IT/EveryWorkerSpec.scala` "A test failing in the second fork group fails the test command, and every other suite still runs": `C/ModulesFailingTheTestCommandSpec.scala` "A run that completed and reports <test ending> makes its module fail the test command".
  - `IT/EveryWorkerSpec.scala` "Runs are numbered by fork group even when the first fork group's run ends last": `C/HumanReadableRunSpec.scala` "A module's runs are numbered by fork group, then worker index, whatever order they were added in"; `C/JsonOutputRunsSpec.scala` "Every run node is kept, in order of number, …".
  - `IT/OutputOfEachWorkerSpec.scala` "Only the run whose worker wrote to stdout is shown, after the suites of the run whose worker did not": `C/HumanReadableModuleRunsSpec.scala` "The suites of runs that are not shown form one list by name, …".
- **Problem** Duplicate. What each adds beyond the library is a Mill seam: K:stdout-writer for colour, K:worker-launch for the capture and fork groups.
- **End state** Delete; the remaining tests are those named above, with MP-027 and MP-035.
- **Depends on** MP-027, MP-035, MP-048.
- **Source** First analysis § 1.2, Other specs and Group-B specs.

### MP-068 Delete the scenarios that K:stdout-writer covers

- **Subject** `IT/TestCommandOutputArgumentsSpec.scala` "With no -o, stdout holds the human-readable output"; `IT/TestCommandOutputFilesSpec.scala` "The file holds the lines that stdout shows, without Mill's prefix".
- **Problem** Duplicate. Each scenario checks the human-readable output reaching stdout through Mill's logger, which MP-035 checks.
- **End state** Delete; the remaining test is MP-035.
- **Depends on** MP-035.
- **Source** First analysis § 5.1 (K:stdout-writer).

## The consolidation library

### MP-050 Move the scenarios that need a real `Framework` run, and the scenario of one tree in both outputs, to the consolidation library

- **Subject**
  - `IT/JsonOutputNodesSpec.scala` "A message sent from another thread records that thread".
  - `IT/JsonOutputEncodingSpec.scala` "A message holding characters JSON must escape is written as valid UTF-8 and reads back unchanged".
  - `IT/JsonOutputTreeSpec.scala` "Both outputs hold the same suites, scopes and tests in the same order".
  - `IT/TestCommandResultSpec.scala` "A test ConfigMapWrapperSuite registers only under an empty config map is shown as not run, and fails the test command".
  - `IT/TestCommandOutputSpec.scala` "A suite whose constructor throws is shown aborted with its exception, and the other suite still runs".
- **Problem** Out of place, duplicate, and wrong wording. Each scenario starts Mill and a worker JVM, though its rule needs nothing from either. A `Framework` run in the test JVM gives what four of the scenarios need, and no in-process test covers any of the four end to end:
  - the thread scenario needs a message sent from a real thread other than its test's;
  - the encoding scenario needs a message to pass through the emitter, the test event log, the decoder and the JSON writer;
  - the config-map and constructor scenarios need the fork's real event order.

  The first analysis § 1.3 places "Both outputs hold the same suites, scopes and tests in the same order" on a `Framework` run too. On the code, that scenario compares the two outputs written from one tree, so it needs no event. The encoding scenario's steps also state the rules of three non-BDD tests of core's JSON encoder in `C/JsonEncodingSpec.scala`: "write a lone surrogate as a \\u escape", "write text that encodes to UTF-8" and "write text that decodes to the string it was given".

  In `dotty/consolidation`, the encoding scenario's automation reads the text that `JsonWriter` gives, not a file. There, its steps "the file is valid UTF-8 and holds no JSON null" and "the file holds the lone surrogate as an escape" each claim a check of a file that the automation does not make. Each claim is an essential error under [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 5.
- **End state** Move to `dotty/consolidation`'s tests.
  - The thread, encoding, config-map and constructor scenarios drive `C/EmittedRuns.scala` `eventLogOfFrameworkRun`, then `Consolidation` and its writers. The config-map scenario passes the runner arguments `-Ddb=on`. The constructor scenario needs the helper to take two suite classes.
  - "Both outputs hold the same suites, scopes and tests in the same order" writes one root, built by CO-001 of [TEST-CHANGES-CONSOLIDATION-ASSEMBLY-AND-HUMAN-READABLE.md](TEST-CHANGES-CONSOLIDATION-ASSEMBLY-AND-HUMAN-READABLE.md), with `HumanReadableWriter` and `JsonWriter`. The root holds the nodes that the scenario's Given steps name. The suite wrapped with `ConfigMapWrapperSuite` is built as one suite holding its scope and that scope's tests.
  - Reword the encoding scenario's step "the file is valid UTF-8 and holds no JSON null" to "the JSON output's text encodes to valid UTF-8 and holds no JSON null", and its step "the file holds the lone surrogate as an escape" to "the JSON output holds the lone surrogate as an escape". `U/ConsolidatedOutputFileSpec.scala` (MP-004) shows that the file is written as UTF-8. Every other step and title is unchanged.
  - Rule 8 does not convert the encoding scenario. Its steps state what `mill-plugin/JSON.md` promises a reader of the JSON output: a UTF-8 file holding RFC 8259 JSON, from which a message reads back as the test sent it. CO-018 deletes the library's own encoding scenario under rule 8, because the rule of that scenario is how core's JSON encoder writes one string handed to it.
  - Delete the three `C/JsonEncodingSpec.scala` tests named under Problem, under rule 7. The encoding scenario remains as their one test. "escape a quote and a backslash", "escape control characters" and "write non-ASCII text, a surrogate pair included, verbatim" stay, because no step of the encoding scenario states how the encoder writes those characters.
- **Depends on** CO-001 of [TEST-CHANGES-CONSOLIDATION-ASSEMBLY-AND-HUMAN-READABLE.md](TEST-CHANGES-CONSOLIDATION-ASSEMBLY-AND-HUMAN-READABLE.md), and CO-018 and CO-029 of [TEST-CHANGES-CONSOLIDATION-JSON-AND-STATE.md](TEST-CHANGES-CONSOLIDATION-JSON-AND-STATE.md).
- **Source** First analysis § 1.3, § 10 ("Unit cases missing"). The code, for the tree scenario and the encoder tests.

### MP-051 Move the module-name ordering scenario to the JSON writer

- **Subject** `IT/SeveralModuleSelectorsSpec.scala`, "Module names that sort by character code".
- **Problem** Out of place, and missing below integration: `C/JsonWriterSpec.scala` "given runs of two modules" holds two names, not names that sort differently by character code.
- **End state** Move to `dotty/consolidation`'s tests, driving `Consolidation` and `JsonWriter` with modules `B1`, `alpha`, `b10`, `b2` and `beta`, the modules that the scenario's Then names.
- **Source** First analysis § 1.3, § 10 ("Unit cases missing").

### MP-059 Move the compatibility-fixture scenario to the consolidation library

- **Subject** `IT/CompatibilityFixtureSpec.scala`, "The compatibility fixture is shown in full, apart from the nodes below each collapsed subtree's root".
- **Problem** Out of place. The scenario runs the test command under Mill, which compiles the fixture and forks a worker JVM, though the scenario checks only the library's rendering of the fixture's run.
- **End state** Move, R10, to `scalatestConsolidation`'s tests (`dotty/consolidation`), with the scenario's wording unchanged.
  - Build change: `scalatestConsolidation`'s `Test / unmanagedSourceDirectories` in `project/DottyBuild.scala` gains the fixture's suite folders, `dotty/compatibility-test/src/fixture/scala/compatibility/fixture` and `dotty/compatibility-test/src/fixture/scala-jvm/compatibility/fixture`. These are the folders that `mill-plugin/build.mill` `compatibilityFixtureSuites` copies today. The scenario's expected output holds suites of both folders.
  - The fixture's suites compile against the fork, which the project's test classpath already holds through `commonTestDotty`. The fixture's other sources, `compatibility/recorders` and `scala-jvm/compatibility/timing`, are left out, because the scenario runs none of them.
  - Under the project's `-Werror -Wunused:all`, two fixture tests fail to compile on an unused `fixture` parameter: `FixtureAnyFunSpecSpec` "is pending" (`FunSpecSpecs.scala`) and `FixtureAsyncWordSpecSpec` "be pending" (`WordSpecSpecs.scala`). The build silences warnings in the fixture's sources, for example with `-Wconf:src=.*compatibility-test.src.fixture.*:s`, and the fixture's sources stay unchanged, because their line numbers are in the expected output.
  - The fixture's suites hold failing and aborting tests. The library's own sample suites lose `@DoNotDiscover`, so that they run as a build tool runs the classes it discovers. `scalatestConsolidation`'s `Test / testOptions` gains a `Tests.Filter` that keeps the packages `samples` and `compatibility.fixture` out of test discovery.
  - The test runs the fixture's suite classes, named in the test, through one `Framework` runner over CO-029's in-memory emitter. CO-029's helper then takes several suite classes, as MP-050's constructor scenario also needs. The test feeds the event log to `Consolidation` as one run of `core.test`, feeds the fixture's two captured lines by hand, and writes the output with `HumanReadableWriter`. `StackFrames` moves with the scenario.
- **Depends on** CO-029 of [TEST-CHANGES-CONSOLIDATION-JSON-AND-STATE.md](TEST-CHANGES-CONSOLIDATION-JSON-AND-STATE.md), and so EM-001 of [TEST-CHANGES-EMITTER.md](TEST-CHANGES-EMITTER.md).
- **Source** First analysis § 1.4, § 6 (R10).

## The test command: the R1 and R2 class, the evaluator and the command's result

### MP-054 Move the R1 scenarios to the test command's class

- **Subject**
  - `IT/EverySelectedModuleRunsSpec.scala`: "broken.test does not compile, flags --keep-going"; "broken.test's tests cannot start: whose mvnDeps holds com.example::absent:0.0.1, …"; "A test of alpha.test fails and the JSON output cannot be written".
  - `IT/TestCommandOutputFilesSpec.scala`: "A file an earlier test command wrote is gone before the first test starts"; "A test module the test command cannot run leaves no file at the path"; "An -fH path inside a file fails the test command with the other outputs written".
  - `IT/JsonOutputArgumentSpec.scala`: "A folder at the path fails the test command before any test starts, naming the path, and is kept".
  - `IT/ModuleFolderIntegrationSpec.scala`: "A test command that fails on a framework argument leaves the file an earlier test command left in the module folder".
- **Problem** Out of place. Each checks the test command's own step order or per-module failure handling, which has no seam until R1 (and R3 for the `broken.test` compile scenario).
- **End state** Move to the MP-014 class over a stub of its trait, with the MP-001 target for a file failure and the MP-018 walk for an upstream failure. Each scenario's Mill half is the contract test of its seam, named in the first analysis § 1.4.
- **Depends on** MP-002, MP-014, MP-017, MP-018, MP-031, MP-033.
- **Source** First analysis § 1.4 (rows marked R1).

### MP-055 Move the R2 scenarios to the test command's class

- **Subject** `IT/ModuleFolderIntegrationSpec.scala` "A test command whose class globs match no test class deletes the file an earlier test command left in the module folder"; `IT/CapturedOutputSpec.scala` "After a failing test is fixed, a second test command shows the fixed run alone and succeeds".
- **Problem** Out of place. Each checks that the test command clears the module folder, which has no seam until R2.
- **End state** Move to the MP-014 class, recording the clearing operation of MP-015. MP-016 shows the real operation empties a folder.
- **Depends on** MP-015, MP-016.
- **Source** First analysis § 1.4 (rows marked R2).

### MP-072 Delete the output-file scenarios that a moved R1 scenario repeats

- **Subject** Each scenario, then the scenario that MP-054 moves and that is its remaining test:
  - `IT/JsonOutputArgumentSpec.scala` "No file is at the path while the run executes": `IT/TestCommandOutputFilesSpec.scala` "A file an earlier test command wrote is gone before the first test starts".
  - `IT/TestCommandOutputFilesSpec.scala` "A folder at the -fH path fails the test command before any test starts": `IT/JsonOutputArgumentSpec.scala` "A folder at the path fails the test command before any test starts, naming the path, and is kept".
  - `IT/JsonOutputArgumentSpec.scala` "A path inside a regular file fails the test command after the runs end, naming the path, and the human-readable output is still written": `IT/TestCommandOutputFilesSpec.scala` "An -fH path inside a file fails the test command with the other outputs written".
- **Problem** Duplicate. The first analysis § 1.4 gives each scenario its own row, but on the code `ConsolidatedOutputFiles` deletes and writes an `-fH` file and an `-fJ` file through one path, with no branch on the output's letter. Each pair therefore states one rule at the MP-014 class. In the second and third pairs, the remaining scenario's steps state every check of the deleted one and one more: in the second pair, that the folder is kept; in the third, that another output file is still written. In the first pair, neither scenario states more, and the remaining one is in the feature that covers both kinds of `-f` file.
- **End state** Delete; the remaining tests are those named above, as MP-054 moves them.
- **Depends on** MP-054.
- **Source** First analysis § 1.4, rows `TestCommandOutputFilesSpec.scala:126`, `:164`, `:178` and `JsonOutputArgumentSpec.scala:54`, `:73`, `:92`.

### MP-073 Delete the R1 scenarios that another moved scenario repeats in memory

- **Subject** Each scenario, then its remaining tests:
  - `IT/EverySelectedModuleRunsSpec.scala` "broken.test's tests cannot start: whose generatedSources task throws an exception …": "broken.test does not compile, flags --keep-going" of the same spec, which MP-054 moves; MP-019 for finding and naming the failing upstream task; MP-033 for the failure that Mill gives a module's run when a task upstream of it fails.
  - `IT/TestCommandOutputFilesSpec.scala` "A file that the test command has no permission to delete at the -fH path fails the test command before any test starts" (Windows): `IT/JsonOutputArgumentSpec.scala` "A folder at the path fails the test command before any test starts, naming the path, and is kept", which MP-054 moves; `U/ConsolidatedOutputFileSpec.scala` "fail on a file it has no permission to delete, and keep the file", which MP-004 keeps.
- **Problem** Duplicate. In each pair, the two scenarios differ only in what a unit does that the in-memory test double replaces, so at the MP-014 class they take one path and state one rule.
  - The generatedSources pair: the stub build gives broken.test's run a failure that names one upstream task, and the test command attaches that failure to broken.test whichever task it names. Mill and the MP-018 walk decide which task failed. The compile scenario stays, because its module, cause and failure are those of MP-033's contract scenario. Its `--keep-going` is a condition, not a check: the stub build stands in for it, as it stands in for `mill -j 2`. So its wording stays under [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 5. The plugin's evaluator runs with `failFast` off with or without that flag (MP-013).
  - MP-033's check that broken.test's failures hold one entry is the Mill half that the first analysis § 5.1 gives MP-033, which no in-memory test can show, so it is not a second test of the in-memory scenario's rule.
  - The no-permission pair: `ConsolidatedOutputFiles.delete` stops at the first target whose delete fails, and the test command then stops before any test starts, whatever the failure. Only `ConsolidatedOutputFile.delete`, which the MP-001 target replaces, decides whether the path holds a folder or a file without delete permission. The folder scenario stays, because its steps state every check of the other scenario and one more: the folder is kept, which in memory shows that the test command writes nothing to the path after the failure.
- **End state** Delete; the remaining tests are those named above.
- **Depends on** MP-004, MP-019, MP-033, MP-054.
- **Source** First analysis § 1.2, Other specs, row `…OutputFilesSpec.scala:164` (no delete permission, Windows), and § 1.4, rows `EverySelectedModuleRunsSpec.scala:179` and `:203` (generatedSources throws).

### MP-065 Delete the scenarios that K:evaluator-execute covers

- **Subject** `IT/EverySelectedModuleRunsSpec.scala`, "A test of alpha.test fails, flags none" (Core) and "late.test compiles only after a test of alpha.test has run".
- **Problem** Duplicate, once MP-033 has its extension.
- **End state** Delete; the remaining test is MP-033.
- **Depends on** MP-033.
- **Source** First analysis § 5.1 (K:evaluator-execute).

### MP-066 Delete the scenario that K:command-result covers

- **Subject** `IT/FrameworkArgumentsSpec.scala`, "The framework argument -oD fails the test command, naming -oD" (Core).
- **Problem** Duplicate. The message is `U/TestCommandFailureSpec.scala` "say which framework arguments the command takes, naming the argument"; parsing first is R1's step order; the console message is K:command-result.
- **End state** Delete; the remaining tests are that unit test, MP-017 and MP-033.
- **Depends on** MP-017, MP-033.
- **Source** First analysis § 5.1 (K:command-result).

## Module selection, resolution and checks

### MP-056 Move the R4 scenarios to module selection

- **Subject**
  - `IT/ModuleSelectorSpec.scala` "The test command given nosuch.test, one resolving to no module, fails before any test starts".
  - `IT/ModulesTheTestCommandCannotRunSpec.scala` "Module selectors alpha.test, util and tool".
  - `IT/SeveralModuleSelectorsSpec.scala`: "Module selectors alpha.test __.test" (Core); "Only an output argument"; "Two module selectors that share a test module"; "A module selector's test modules are ordered by name".
- **Problem** Out of place. Each checks selection's own decisions, which have no seam until R4.
- **End state** Move to `ModuleSelection` over a stub `resolve` (MP-020), with the MP-014 class for "fails before any test starts". The message is `U/TestCommandFailureSpec.scala` "name the selector and Mill's error" or "name each selector, on its own line, in the order given". Mill's half is MP-032 and MP-033.
- **Depends on** MP-014, MP-017, MP-021, MP-032, MP-033.
- **Source** First analysis § 1.4 (rows marked R4).

### MP-063 Delete the scenarios that K:module-check covers

- **Subject** `IT/ModulesTheTestCommandCannotRunSpec.scala` "A test module that tests with the release under test through a module it depends on" and "A test module whose testArgsDefault holds an unrecognised argument"; `IT/ModulesOwnScalaTestArgumentsSpec.scala` "A test whose tag the module's own arguments exclude is not shown".
- **Problem** Duplicate, once MP-031 has its extension.
- **End state** Delete; the remaining test is MP-031.
- **Depends on** MP-031.
- **Source** First analysis § 5.1 (K:module-check).

### MP-064 Delete the scenario that K:module-resolve covers

- **Subject** `IT/ModuleFolderIntegrationSpec.scala`, "The module folder of a cross module's test module is named as Mill writes the module in a task name".
- **Problem** Duplicate, once MP-032 has its extension.
- **End state** Delete; the remaining test is MP-032.
- **Depends on** MP-032.
- **Source** First analysis § 5.1 (K:module-resolve).

## Module inputs and discovery

### MP-061 Delete the scenarios that K:discovery covers

- **Subject** `IT/DiscoveryOutputAcrossModulesSpec.scala` "beta.test's discovery output in the JSON output, with javaHome <…>" (×2); `IT/ClassGlobsAndFrameworkArgumentsAcrossModulesSpec.scala` "Arguments -- samples.Alpha1 samples.Beta1"; `IT/ClassGlobsSpec.scala` "The class glob samples.Fast, which matches no test class, fails the test command".
- **Problem** Duplicate, once MP-029 has its extension.
- **End state** Delete; the remaining test is MP-029.
- **Depends on** MP-029.
- **Source** First analysis § 5.1 (K:discovery).

### MP-062 Delete the scenarios that K:module-inputs covers

- **Subject** `IT/EnvironmentOfEachWorkerSpec.scala` "With propagateEnv false, a worker does not receive FIXTURE_OUTER from the environment in which mill started, with no Mill daemon" and "On Windows, a worker receives MILL_PARAMS holding the arguments mill.bat was given<…>" (×2); `IT/ModuleFolderIntegrationSpec.scala` "With testReportXml Some("test-report.xml") and no arguments, the module folder holds no JUnit XML report"; `IT/CapturedOutputSpec.scala` "With test sandboxing off, a test sees the module's forkEnv variable and the working directory testForked gives it".
- **Problem** Duplicate, once MP-030 has its extension.
- **End state** Delete; the remaining test is MP-030.
- **Depends on** MP-030.
- **Source** First analysis § 5.1 (K:module-inputs).

## Module run and workers

### MP-049 Move the other scenarios that repeat a unit test

- **Subject** Each scenario, then its location and what its move does to the unit tests that it repeats:
  - `IT/ClassGlobsAndFrameworkArgumentsAcrossModulesSpec.scala` "Class globs that match only alpha.test's classes": `JvmTestModuleRun.forkGroupLauncherOrReportFailure` over `WorkerLayout`, with `JsonWriter`. Delete `U/WorkerLayoutSpec.scala` "Laying out a module's queue" "class globs are given" "they keep no class" "give no layout, naming the class globs", and `U/JvmTestModuleRunSpec.scala` "the class globs keep no class" "attach to the module the failure Mill's testOnly fails with, unprefixed, and show the module with no run".
  - `IT/ClassGlobsAndFrameworkArgumentsAcrossModulesSpec.scala` "Framework arguments that exclude every test the class globs keep": `JvmTestModuleRun.reportNoTestResultForClassGlobs`. Delete the `U/JvmTestModuleRunSpec.scala` variant "class globs are given, every fork group of the module was laid out, every worker of it wrote its result or started no process, and no run of the module reported a test result". Its variant for a worker whose JVM ended without writing its result stays.
  - `IT/ModulesOwnScalaTestArgumentsSpec.scala` "The module's own <-oD, -s samples.OtherSuite> leaves the human-readable output unchanged" (×2): `ModuleScalaTestArguments`. Reduce `U/ModuleScalaTestArgumentsSpec.scala` "withhold each with its values, keeping those a run receives" by `-oD` and `-s samples.OtherSuite`. The Mill read is MP-031.
  - `IT/CapturedOutputSpec.scala` "A test's line and the JVM's own line take one form": `OutputCapture` with a real `Consolidation` and `HumanReadableWriter`. `U/OutputCaptureSpec.scala` "pass them to the run once it is named, tagged with their streams, in the order they were completed" stays: its rule is the order in which lines complete across writes, which the scenario does not state. `forkArgs` reaching the JVM is MP-030.
  - `IT/EverySelectedModuleRunsSpec.scala` "Two of beta.test's fork groups each hold only samples.Beta1": `JvmTestModuleRun.forkGroupLauncherOrReportFailure` over `WorkerLayout`. Delete `U/WorkerLayoutSpec.scala` "Laying out a module's queue" "two fork groups each hold the same one class" "give no layout, naming the shared processFolder and the groups sharing it", and `U/JvmTestModuleRunSpec.scala` "two fork groups would share a processFolder" "attach the groups and the folder to the module, without naming the module" and "give nothing to launch". The `WorkerLayoutSpec` cases under test parallelism and for batch workers stay.
  - `IT/EveryWorkerSpec.scala` "A worker that cannot start fails the test command, and the other fork groups' runs are kept": `WorkerRun`. Delete `U/WorkerRunSpec.scala` "starting the worker throws before its event log exists" "attach what starting threw to the module, naming the worker, and fail the consolidation" and "starting the first of two workers throws before its event log exists" "attach what starting threw to the module, naming the first worker, and still give the second worker's run to the consolidation". Mill throwing on an existing `testargs` file is Mill's behaviour, not the plugin's.
- **Problem** Out of place, and each repeats non-BDD unit tests of the plugin.
- **End state** Move to the location named for each, then delete or reduce the unit tests named for it.
- **Depends on** MP-007, MP-030, MP-031.
- **Source** First analysis § 1.2, Other specs and Group-B specs.

### MP-053 Move the stream-order scenario to the output capture

- **Subject** `IT/CapturedOutputSpec.scala`, "Each stream's lines keep their order, with Mill's daemon".
- **Problem** Out of place, and missing below integration: no unit test writes to both streams from two threads.
- **End state** Move to `OutputCapture`: two threads write 2,000 lines each to `stdout` and `stderr`. This assumes that os-lib pumps each stream on one thread; MP-028 is the run that exercises that path.
- **Depends on** MP-028.
- **Source** First analysis § 1.3, "How this was checked" qualification 3, § 10; levels analysis § 2.4.

### MP-057 Move the R5 scenarios to the module run, and reword the root's times scenario

- **Subject**
  - `IT/TestCommandFormattingCharactersSpec.scala` "With d, the line for the module core.test ends with its duration".
  - `IT/OutputOfEachWorkerSpec.scala` "Without test parallelism, the module's time spans its runs, and each fork group's worker writes its event log in the group's processFolder".
  - `IT/JsonOutputRootSpec.scala` "The root's times enclose the module's, the module's enclose the run's, and no test event log records the root's or the module's times".
  - `IT/LibraryWithoutMillSpec.scala` "Replaying the test command's run through the library writes the same JSON text".
- **Problem** Out of place, and wrong wording in the `JsonOutputRootSpec` scenario. Each scenario checks the module's timing or what the plugin feeds the library, which have no seam until R5 (with R1 for the root's times and the library feed). At the module run, a stub launcher stands in for the worker's emitter, which writes the event log. The `JsonOutputRootSpec` scenario's step "the run's test event log holds no event for the root or the module", and its title's clause "and no test event log records the root's or the module's times", then claim a check that the moved automation cannot make. That claim is an essential error under [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 5.
- **End state** Move to the MP-022 class body over a stub launcher, with the MP-014 class where the root is involved. MP-027 checks the worker folders. Reword the `JsonOutputRootSpec` scenario:
  - Delete the step "And the run's test event log holds no event for the root or the module".
  - Retitle the scenario "The root's times enclose the module's, and the module's enclose the run's".
  - No other step changes.

  The deleted step's rule needs no test of its own, because the test event log has no item for a root or a module. `TestEventLogEncoder` (`dotty/core/src/main/scala/org/scalatest/events/TestEventLogEncoder.scala`) writes only `runStarted`, `structure`, `event` and `runEnded` items, and none of its inputs carries a build tool, a module selector or a module. `TestEventLogDecoder` rejects any other item, as `dotty/scalatest-test/src/test/scala/org/scalatest/events/TestEventLogDecoderSpec.scala` "report an unknown item" asserts. The moved automation makes no check in the deleted step's place. `U/JvmTestModuleRunSpec.scala` "give each worker the runner argument that names its event log" asserts the runner arguments each worker receives, so [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 13, removes any check of the runner arguments from the moved scenarios.
- **Depends on** MP-014, MP-024, MP-027.
- **Source** First analysis § 1.4 (rows marked R5).

### MP-058 Move the R6 scenario to the log-level clamp

- **Subject** `IT/CapturedOutputSpec.scala`, "At testLogLevel Debug, the run's line still holds the test's output, and Mill's Running Test Class line is not shown".
- **Problem** Out of place, and wrong wording. The clamp has no seam until R6. Each of these wording errors is an essential error under [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 5:
  - At the MP-025 function the test command writes no console of its own, so the step "no line of the human-readable output or of the console holds Running Test Class" claims a console check that the moved automation cannot make.
  - The old automation of the Then step "the lines under Run 1: hold the test's line" had CalculatorSuite write only to stdout. The scenario therefore never tested that the test's stderr reaches the lines under Run 1:, though the title's "the test's output" claims both streams.
  - The Then step "the lines under Run 1: hold the test's line" names the test's own line, `- adds two numbers`. The step's old automation checked only that the lines under Run 1: contain `[stdout] dividing now`. The moved automation asserts the exact lines under Run 1:, so the Then step must state those lines.
  - No Given step states what the test writes.
- **End state** Move to the MP-025 function. MP-027 holds the console check.
  - After the Given step, add the step "And CalculatorSuite's one test, adds two numbers, writes dividing now to stdout and warn: about to divide to stderr".
  - Reword the step "no line of the human-readable output or of the console holds Running Test Class" to "no line of the human-readable output holds Running Test Class".
  - Reword the Then step "the lines under Run 1: hold the test's line" to "the lines under Run 1: are exactly CalculatorSuite: and - adds two numbers, followed by [stdout] dividing now and [stderr] warn: about to divide in either order". The two streams' lines may interleave in either order, because a worker gives no order between stdout and stderr.
- **Depends on** MP-026, MP-027.
- **Source** First analysis § 1.4, `CapturedOutputSpec.scala:111` row.

### MP-060 Delete the scenarios that K:worker-launch covers

- **Subject** 24 testcases:
  - `IT/EveryWorkerSpec.scala`: "Without test parallelism, each fork group runs its suites in one worker of its own"; "A fork group whose two classes must run at the same time runs in its first two workers, numbered in that order"; "A module with no test class has one empty run, which the human-readable output does not show"; "Under testBatchFrameworkTasks, a module with no fork group has one empty run".
  - `IT/OutputOfEachWorkerSpec.scala`: "Under test parallelism with test sandboxing off, each fork group runs its suites in one or two workers of its own, …"; "Under testBatchFrameworkTasks with test parallelism on, each fork group still runs its suites in one worker, …"; "Under testBatchFrameworkTasks, each worker's stdout is on that worker's run alone, and none reaches the console"; "Each worker's stdout lines are on that worker's run, in the order written"; "Under test parallelism, each worker's stdout and stderr are on that worker's run alone, and none reaches the console".
  - `IT/SeveralModuleSelectorsSpec.scala` "The working directory of each module's tests".
  - `IT/ModuleFolderIntegrationSpec.scala` "The test command leaves Mill's own report from an earlier testForked as it was, and creates no testOnly task folder".
  - `IT/ClassGlobsSpec.scala`: "Class globs that select one fork group's classes start only that group's worker, testBatchFrameworkTasks true"; "Class globs that select one class under test parallelism run it in one worker, in the module folder".
  - `IT/ClassGlobsAndFrameworkArgumentsAcrossModulesSpec.scala` "Arguments -- -- -n samples.Fast" and "Arguments -- *1 -- -z slow".
  - `IT/FrameworkArgumentsSpec.scala` "A framework argument takes effect over the module's own argument for the same config map key, testBatchFrameworkTasks <true, false>" (×2).
  - `IT/CapturedOutputSpec.scala` "A failing test that writes to both streams reaches the console only through the human-readable output" (Core).
  - `IT/TestCommandOutputArgumentsSpec.scala`: "With no -o, no other line on stdout carries the test command's prefix"; "With no -o, no line on stderr other than Mill's line naming the task carries the test command's prefix"; "With a bare -o, the console holds none of the run's lines".
  - `IT/TestCommandResultSpec.scala` "A failed test is not named outside the human-readable output".
  - `IT/TestCommandOutputSpec.scala` "Neither ScalaTest's end-of-run summary nor Mill's list of failed tests reaches the console".
  - `IT/JsonOutputArgumentSpec.scala` "core.test -o -fJ <report> writes the JSON output, and -o keeps its meaning beside it".
- **Problem** Duplicate, once MP-027 has its extension. Two of the scenarios also check the module folder's location, which R2 covers (MP-015).
- **End state** Delete; the remaining test is MP-027, with MP-015 for the folder location.
- **Depends on** MP-015, MP-027.
- **Source** First analysis § 5.1 (K:worker-launch).

### MP-067 Delete the scenarios that K:worker-process-result covers, and rename the Feature they leave

- **Subject** `IT/TestCommandResultSpec.scala` "A worker JVM that exits before any run exists in it fails the test command"; `IT/ClassGlobsSpec.scala` "The JVM running the only matched suite dying before its tests run is not reported as class globs that match no test"; the name of the `IT/TestCommandResultSpec.scala` Feature "A worker that dies fails the test command, whether or not a run existed in it".
- **Problem** Duplicate, and wrong wording. Each scenario's Mill half is a worker JVM that ends early, which MP-034 covers as K:worker-process-result. Once the scenario of a worker that exits before any run exists is deleted, the Feature's name claims a case with no run that no scenario left in the Feature shows. That claim is an essential error under [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 5.
- **End state** Delete the two scenarios; the remaining test is MP-034, with MP-011 for `ProcessExit`. Rename the Feature to "A worker that dies fails the test command".
- **Depends on** MP-011, MP-034.
- **Source** First analysis § 5.1 (K:worker-process-result).

## The integration module's own suites

### MP-070 Delete the scenarios that repeat another integration scenario

- **Subject** 15 testcases. Each scenario, then its remaining test:
  - `IT/AddingThePluginSpec.scala` "Adding the plugin's header line alone lets the test command run a module built with Scala 3.3" (Core): MP-037, whose 3.3 fixture build adds the plugin by its header line alone.
  - `IT/HeaderPluginSpec.scala`, Scala 3.9: "has that line, naming the plugin's own version, as its whole header" (the Scala 3.3 test of that name, and MP-041's Scala 3.9 scenario, which runs a Scala 3.9 build that adds the plugin by that line); "loads with the plugin, …" (MP-038); "resolves core.test's scalatest and scalactic from the fork" (MP-041). The Scala 3.9 "has that line" test reads the header of `mill-plugin/plugin/integration/resources/scala-3.9/build.mill`, a fixture that no remaining test runs.
  - `IT/HeaderPluginSpec.scala` "passes core.test.testForked", Scala 3.3 and 3.9 (×2): MP-040's `core.test.testForked` row, and for 3.9 also MP-041's Scala 3.9 scenario.
  - `IT/EverySelectedModuleRunsSpec.scala` "A test of alpha.test fails, flags --keep-going": MP-033 and MP-013. A failing test is not a failed Mill task, and `failFast` is off either way.
  - `IT/MillOwnTestTasksSpec.scala` "`mill core.test` gives the same result and console output with the plugin as without it": MP-040's `core.test.testForked` row. `../SPECIFICATION.md` R-060 does not name the bare `test` command.
  - `IT/ModuleFolderIntegrationSpec.scala` "With testReportXml <…> and <…>, the module folder holds no JUnit XML report", the four variants after the first (×4): MP-030. The plugin passes a literal `None`.
  - `IT/ModuleSelectorSpec.scala` "The test command given core, one resolving to a module that is not a test module, fails before any test starts": the MP-056 move of "Module selectors alpha.test, util and tool".
  - `IT/ModulesTheTestCommandCannotRunSpec.scala` "Module selectors alpha.test and other.test": MP-031.
  - `IT/ModulesTheTestCommandCannotRunSpec.scala` "Module selectors alpha.test and util": the MP-056 move of "Module selectors alpha.test, util and tool".
- **Problem** Duplicate. Each scenario's rule is asserted by the remaining test named for it above.
- **End state** Delete; the remaining tests are those named above. Delete the `mill-plugin/plugin/integration/resources/scala-3.9/` fixture with them, because no remaining test reads it.
- **Depends on** MP-013, MP-030, MP-031, MP-033, MP-037, MP-038, MP-040, MP-041, MP-056.
- **Source** First analysis § 1.6.

### MP-071 Convert the area-tag scenarios to a programmer test

- **Subject** `IT/EveryScenarioHasAnAreaTagSpec.scala`, "Every scenario of every integration suite carries an area tag, from its suite's annotation or its own tags" and "A scenario that carries only the Core tag, or no tag, lacks an area tag".
- **Problem** Programmer test as BDD. Both check how the integration suites are tagged, which no feature reader cares about. The first scenario reads the integration module's compiled class files, so it is out of process, and the first analysis's kept set does not list it.
- **End state** Convert to an `AnyFreeSpec` in the integration module. The first test stays out of process, in the target set under the rule for an out-of-process test that an entry keeps ([SPECIFICATION.md](SPECIFICATION.md) § Test placement rules): the external surface is the module's compiled classes folder, and no test double can list the suites the module holds.
- **Source** Levels analysis § 1.1.
