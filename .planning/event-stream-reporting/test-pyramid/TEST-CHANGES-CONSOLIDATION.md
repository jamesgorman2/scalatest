# Test changes: the consolidation library

## Summary

This part of [TEST-CHANGES.md](TEST-CHANGES.md) covers `dotty/consolidation/`. No test of the library starts a process. The library's out-of-process tests are the 6 `Framework` runs that write a temp event-log file. Most BDD scenarios run every class of the library through `Consolidation`, so one rule of `TreeAssembler`, `RecordedRun` or `ConsolidatedModule` is asserted through both writers by many scenarios. The entries give the scenarios a built tree, move each one to the class that owns the rule its title names, add unit tests for the edge cases no scenario states, and delete the duplicates.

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

Reads of checked-in files stay in process. `C/MillPluginDocuments.scala` reads `README.md`, `JSON.md` and `consolidated.schema.json` from the Mill plugin's checked-in folder through the path that the test resource `repository.properties` gives. A read through a file path counts as a read of a read-only checked-in resource, because [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules names `consolidated.schema.json`, which this helper reads that way, as its example. So the 3 scenarios of `C/MillPluginDocumentationSpec.scala` and the 7 tests that call `schemaValidRoot` or `schemaViolationsOf` need no entry for their file reads. The levels analysis § 2.4 counts them as integration tests; under [SPECIFICATION.md](SPECIFICATION.md) they are in-process tests.

The first analysis § 10 lists three gaps that only a `Framework` run reaches: the thread name of a message sent from another thread, a `ConfigMapWrapperSuite` whose registration and execution differ, and a suite whose constructor throws beside one that runs. MP-050 of [TEST-CHANGES-MILL-PLUGIN-SCENARIOS.md](TEST-CHANGES-MILL-PLUGIN-SCENARIOS.md) moves the Mill scenarios that state them into this library's tests, over CO-029's in-memory `Framework` run. Those scenarios are the gaps' tests, so neither this part nor [TEST-CHANGES-EMITTER.md](TEST-CHANGES-EMITTER.md) adds another. The same entry moves a Mill scenario of a message holding characters JSON must escape, and deletes the three tests of `C/JsonEncodingSpec.scala` whose rules that scenario states. MP-050 also moves a Mill scenario that runs a broad tree through both writers, and MP-051 moves one that orders modules by character code; this part adds no test of either rule. MP-059 moves the compatibility-fixture scenario into this library's tests, and adds the fixture's suites to this project's test sources.

Where an entry keeps a consolidation scenario that a Mill integration scenario repeats (first analysis § 1.2), the entry says so. [TEST-CHANGES-MILL-PLUGIN.md](TEST-CHANGES-MILL-PLUGIN.md) owns the Mill scenarios.

## Test data

### CO-001 Add a builder of built trees

- **Subject** Test support in `C/`, beside `C/ConsolidatedRuns.scala`.
- **Problem** No seam. `HumanReadableOutput`, `SummaryLine`, `FilteringCharacter`, `JsonOutput` and the writers take a `ConsolidatedRoot` or `AssembledNode` tree, and no test can build one briefly: `AssembledExecution` has 8 positional fields and a `StructureNode` needs a `NodeId`. So every test of those classes feeds events through `Consolidation`.
- **End state** Refactor. Add a builder of `StructureNode`s with their `NodeId`s, `AssembledExecution`, `AssembledNode`, `AssembledEventStream`, `AssembledRun`, `ConsolidatedModule` (numbered through `ConsolidatedModule.of`) and `ConsolidatedRoot`. Each value has defaults, so that a test states only what it asserts on. No refactor in R1-R10 applies.
- **Source** Levels analysis, Short answer finding 3, and § 3.

## RecordedRun

### CO-003 Test `RecordedRun`'s recording rules alone

- **Subject** `CM/RecordedRun.scala`, `RecordedRun.added` and `RecordedRun.discovery`; `CM/RunAssembly.scala`, `ReceivedMessage.placedAmong`, `RunClosing.of` and `RecordedExecution.closing`.
- **Problem** Missing. Only tests through `Consolidation` reach these rules. Once CO-016 and CO-017 build their runs, no test reaches these rules:
  - `RunClosing.of`'s summary of a `RunCompleted` or a `RunStopped`;
  - `RecordedRun.discovery`'s rule that a run with no `DiscoveryCompleted` has no discovery;
  - `RecordedExecution.closing`'s rule that a `ScopePending`, one of core's `NodeClosing` events, closes its scope at the `ScopePending`'s time.
- **End state** Add a sociable unit test that folds events from `TestRunBuilder` into `RecordedRun.empty.added`. It covers each rule of the levels analysis § 2.3 (`RecordedRun` and `RecordedExecution`) for these methods that no scenario of CO-006 or CO-016 states, and at least:
  - the first `RunStarting`, `DiscoveryStarting` and `DiscoveryCompleted` each win over a later one;
  - the run's closing takes its time, duration and summary from the first `RunCompleted`, `RunStopped` or `RunAborted`;
  - a run fed a `DiscoveryStarting` but no `DiscoveryCompleted` has no discovery;
  - a scope's execution fed a `ScopeOpened` at time 100, then a `ScopePending` at time 104, closes at 104.

  Where it needs `placedAmong`, it calls it over an `AssembledNode` list from CO-001.
- **Depends on** CO-001.
- **Source** Levels analysis § 2.3 (`RecordedRun` and `RecordedExecution`; `RunAssembly` and the `Assembled*` types).

## TreeAssembler

### CO-005 Test `TreeAssembler`'s edge cases alone

- **Subject** `CM/TreeAssembler.scala`, `TreeAssembler.topLevelSuitesOf`. `C/JsonWriterSpec.scala`, "it is open when its run aborts" and "it started and its run completed with neither its SuiteCompleted nor a RunAborted".
- **Problem** Missing. No test calls `TreeAssembler` alone: `C/RunAssemblySpec.scala` replaces it with a stub. The two `JsonWriterSpec` tests assert its abort-time rule through `Consolidation` and the JSON output.
- **End state** Add a sociable unit test that calls `topLevelSuitesOf` over a `RecordedRun` built as CO-003 builds it. It covers each rule of the levels analysis § 2.2 (`TreeAssembler`) that no scenario of CO-006 states, and at least:
  - the abort time of a node aborted with no closing event, taken from its suite's `SuiteAborted`, else from the run's `RunAborted`, else absent;
  - two top-level suites of one name that never started, ordered as their structures first held them;
  - a suite, scope and test still open when the run's event stream ends without the run's outcome are not aborted;
  - a test that sent only a message, with no `TestStarting` or closing event, in a completed run whose suite completed, is not aborted;
  - of a test's executions, only the execution that failed has the failure;
  - each execution of a test keeps its own messages.

  The Then step of `C/HumanReadableExecutionSpec.scala` "A test shows a line for each execution, each with that execution's outcome, failure and messages" can tell the test's two executions apart only by their outcomes. So that scenario, not this test, is the one test of the rule that each execution keeps its own outcome ([SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 13).

  Delete the two `JsonWriterSpec` tests, which this test replaces.
- **Depends on** CO-003.
- **Source** Levels analysis § 2.2 (`TreeAssembler`) and § 3.

### CO-006 Move the assembly scenarios off `Consolidation`

- **Subject** The scenarios whose title names a rule of `RecordedRun`, `RunAssembly` or `TreeAssembler`:
  - `C/HumanReadableTreeSpec.scala`: "Nested suites sit under the suite that nests them"; "A suite a test ran sits under the test's line"; Feature "The order of suites, scopes and tests" except "A run's top-level suites appear in ascending lexicographic order by name, whatever their classes and the order they ran in" (CO-020); Feature "Nodes that share a name".
  - `C/HumanReadableExecutionSpec.scala`: every scenario.
  - `C/HumanReadableOutcomeSpec.scala`: Feature "Nodes without an outcome of their own when their suite aborts"; "A marked test with no execution, in a suite that completed, shows as ignored rather than 'not run'"; "A test that sends `TestIgnored` is ignored although no structure marks it ignored"; "A marked test that succeeded shows its execution's outcome".
  - `C/HumanReadableRunSpec.scala`: "A captured line fed before one of the run's messages comes before that message"; "Captured stdout and stderr lines keep the order they were fed, wherever they are fed among the events"; Feature "Runs that abort or stop".
  - `C/HumanReadableMessageSpec.scala`: Features "A suite's or scope's message sits after the last of the node's children that started before the run reported it, and before the next child" and "A test's messages sit among the suites it ran".
  - `C/HumanReadableSummaryLineSpec.scala`: Feature "An attributed suite or test is not counted".
  - `C/HumanReadableFailureSpec.scala`: "A test that failed, then was aborted by its DistributedTestRunnerSuite, shows its abort line in place of its failure".

  Three scenarios whose titles name a rule of rendering are also this entry's. In each, the Then step checks a result that `RunAssembly` gives from the events that the steps state:
  - `C/HumanReadableRunSpec.scala` "Captured lines sit after the lines for the run's suites, wherever they are fed among the events": its steps feed the captured lines at every point among the events, and `RunAssembly` decides where each captured line lands.
  - `C/HumanReadableRunSpec.scala` "A completed run with no output attached shows no line, so its suites sit under the module's line": its Given step states run events and a DiscoverySuite's events, and `RunAssembly` decides what output those events attach to the run.
  - `C/HumanReadableModuleRunsSpec.scala` "A run that reported a nested suite of an assigned test class ran that class": `RecordedRun` gives the class of every suite in the run's structure, nested suites included, and the run ran its assigned test class only if that class is among them.
- **Problem** Out of place. Each runs `Consolidation`, `RunFeed`, `ConsolidatedModule` and `HumanReadableWriter` to reach a rule of the run's assembly, or a rule of rendering that holds only for the tree that the run's assembly gives.
- **End state** Move. Add one helper to `C/ConsolidatedRuns.scala` that feeds a scenario's events and captured lines to a `RunAssembly`, with the real `RecordedRun` and `TreeAssembler`, puts the assembled run in a CO-001 root, and renders it with `new HumanReadableOutput(root, …).lines`. The helper's `RunAssembly` is `RunAssembly(module, None)` unless the scenario gives one, so that a scenario can assign test classes through `withAssigned`. Every scenario this entry names runs on the helper, with its wording unchanged. `C/HumanReadableMessageSpec.scala` "A scope's message sits after the children that had started before the run reported it, and before the next" stays as the twin that the first analysis § 1.2 names for a Mill scenario.
- **Depends on** CO-001.
- **Source** Levels analysis, Short answer finding 2, § 2.2 (`TreeAssembler`), and § 2.3 (`RecordedRun` and `RecordedExecution`, the outcome rules and `closingEvent`; `RunAssembly.added`).

## HumanReadableOutput

### CO-007 Move the rendering scenarios onto built trees

- **Subject** The human-readable scenarios whose title names a rule of rendering a given tree:
  - `C/HumanReadableCollapseSpec.scala`: every scenario.
  - `C/HumanReadableFailureSpec.scala`: every scenario except the one that CO-006 moves and the one that CO-033 deletes.
  - `C/HumanReadableFormattingSpec.scala`: Feature "Durations, only where `d` is among the output's formatting characters".
  - `C/HumanReadableMessageSpec.scala`: Feature "Messages sit under the node they attach to, each marked with its kind".
  - `C/HumanReadableModuleOutputSpec.scala`: every scenario except "A module given a failure but no run shows its line and its abort, among the other modules in order by name" (CO-027).
  - `C/HumanReadableModuleRunsSpec.scala`: every scenario except "A run that reported a nested suite of an assigned test class ran that class" (CO-006), "A run's assigned test classes accumulate across calls" and "Assigned test classes cannot be added once the consolidation has ended". The last two already run at their narrowest location, because `EndedRun` exists only through `Consolidation.addRun`, so they are `EndedRun`'s tests and need no change.
  - `C/HumanReadableOutcomeSpec.scala`: Features "A scope's or test's line: its label, then its outcome's suffix", "No line shows an outcome rolled up from the nodes below it" and "Each line of a multi-line label sits where its first line does"; "The count line of a suite that did not start leaves its marked test out"; "A suite that did not start, whose only test is marked ignored, shows no count line".
  - `C/HumanReadableRunSpec.scala`: in Feature "A run's line", every scenario except the four that CO-006 moves and the two that CO-015 moves; in Feature "The root", every scenario except "A failure of a runner that is not a run fails the consolidation, and sits under the root's abort line" and "A module started but given no run shows its line alone, among the other modules in order by name", which state rules of `Consolidation` and stay. The automation of "A line captured from a runner that is not a run sits under the root's line, after the module's lines" runs in two places, as the End state says.
  - `C/HumanReadableTreeSpec.scala`: "A scope's or test's line shows its label, with or without a leading `- `, never its name"; "A module's line heads its suites, unindented and in cyan".
- **Problem** Out of place. Each feeds events through `Consolidation` and every assembly class to reach a rule of `HumanReadableOutput`.
- **End state** Move to `new HumanReadableOutput(root, showsDurations, filteringCharacters).lines` over a CO-001 root, rendered with colour on or off as the scenario states. Wording is unchanged, apart from the three titles that CO-032 rewords. The following moved scenarios stay as the consolidation scenarios that the first analysis § 1.2 names as twins of Mill scenarios: the `d` scenarios of `HumanReadableFormattingSpec`, `HumanReadableModuleOutputSpec` "A module's captured lines, then its abort with each failure under it, follow the lines for its runs", and `HumanReadableModuleRunsSpec` "A run that aborted or stopped shows its line", "A run assigned test classes that ran none of them shows its line…" and "The suites of runs that are not shown form one list by name…".

  Two scenarios of `HumanReadableRunSpec` Feature "The root" render a root and also read the consolidation state.
  - A scenario whose Given or When steps act on a `Consolidation` stays whole on that `Consolidation`, because its rendering step checks what that same `Consolidation` writes when it ends. "A failure of a runner that is not a run fails the consolidation, and sits under the root's abort line" is such a scenario. Its Given steps attach the failure to a `Consolidation` and read that `Consolidation`'s state as failed, and its When step ends that `Consolidation`.
  - A scenario whose only `Consolidation` step is a state step after its rendering step runs in two places. "A line captured from a runner that is not a run sits under the root's line, after the module's lines" is such a scenario, and its state step is "the consolidation state the library gives is ended". The scenario's rendering steps run on a built root through `HumanReadableOutput`. The scenario's state step runs on a `Consolidation` that is given the same run and the same root output and is then ended, as rule 13 of [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules requires.
- **Depends on** CO-001.
- **Source** Levels analysis § 2.2 (`HumanReadableOutput`), § 2.3 (`AssembledExecution.isCollapsed`, `AssembledNode.reportedDuration`, `AssembledRun.ranNoneOfItsAssignedTestClasses`) and § 3.

### CO-008 Test `HumanReadableOutput`'s edge cases alone

- **Subject** `CM/HumanReadableOutput.scala`, `HumanReadableOutput.lines`.
- **Problem** Missing. Every test reaches it through `EndedConsolidation.write` and `HumanReadableWriter`.
- **End state** Add a solitary unit test over CO-001 roots. It covers each rule of the levels analysis § 2.2 (`HumanReadableOutput`) that no scenario of CO-007 states, and at least that a text of only line breaks keeps one empty line.
- **Depends on** CO-001.
- **Source** Levels analysis § 2.2 (`HumanReadableOutput`).

### CO-032 Reword the scenarios that claim a comparison with ScalaTest's own output

- **Subject** `C/HumanReadableFailureSpec.scala`:
  - "A failure whose message differs from that of a throwable that is not a `StackDepth` shows the throwable's first line, as ScalaTest 3.2.20 does";
  - "A suite aborted with a message that differs from that of a throwable that is not a `StackDepth` shows the throwable's lines, as ScalaTest 3.2.20 does";
  - "A failure with an empty message and a message-less `StackDepth` throwable shows the failing code's file and line, as ScalaTest 3.2.20 does for an empty message".
  - `C/HumanReadableFormattingSpec.scala`, the step "each line ends with a space and its node's duration in parentheses, as ScalaTest's `-oD` prints it".
- **Problem** Wrong wording. Each title or step claims that the output matches ScalaTest's own output, but each scenario compares the output with lines that the scenario states by hand. Nothing runs ScalaTest's reporter for comparison.
- **End state** Reword: each title loses its ending ", as ScalaTest 3.2.20 does" or ", as ScalaTest 3.2.20 does for an empty message", and the step loses ", as ScalaTest's `-oD` prints it". No other step changes. CO-007 moves the failure scenarios.
- **Source** The code. No analysis lists these titles; the first analysis § 4.1, "A step in every run scenario claims more than it checks", finds the same error in the emitter's specs.

## FilteringCharacter

### CO-009 Test which nodes and messages each filtering character names

- **Subject** `CM/FilteringCharacter.scala`, `FilteringCharacter.names(node)` and `names(message)`.
- **Problem** Missing. Only the 47 scenarios of `C/HumanReadableFilteringSpec.scala` reach it, through `Consolidation`.
- **End state** Add a solitary unit test over CO-001 nodes. It covers each case of `names` that no scenario of CO-010 states, and at least that no character names a canceled test or an aborted test. CO-010's scenarios already state the node and message each character names, that every character keeps a note and an alert, that `r` keeps a pending test, and that `e` keeps a pending scope, so the test leaves those out.
- **Depends on** CO-001.
- **Source** Levels analysis § 2.2 (`FilteringCharacter`).

### CO-010 Move the filtering scenarios onto built trees

- **Subject** `C/HumanReadableFilteringSpec.scala`, every scenario except "`c` on one of two human-readable outputs applies to that output alone" and "`c` on a human-readable output leaves the JSON output unchanged" (CO-013).
- **Problem** Out of place. Each feeds events through `Consolidation` to reach the filtering rules of `HumanReadableOutput.nodeLines`.
- **End state** Move to `HumanReadableOutput` over a CO-001 root, given the scenario's filtering characters. Wording is unchanged. The first analysis § 1.2 names these scenarios as twins of the Mill filtering scenarios, and they stay.
- **Depends on** CO-001.
- **Source** Levels analysis § 2.2 (`FilteringCharacter`).

## SummaryLine

### CO-011 Test `SummaryCounts` alone

- **Subject** `CM/SummaryLine.scala`, `SummaryCounts.of`.
- **Problem** Missing. Only BDD scenarios assert its rules, through `Consolidation`.
- **End state** Add a solitary unit test over CO-001 runs. It covers each rule of the levels analysis § 2.2 (`SummaryCounts`) that no scenario of CO-012 states, and at least that the counts of two runs are summed. CO-012's scenarios already state the counts of a completed, an aborted and a not-run suite, and of an aborted and a not-run test, so the test leaves those out.
- **Depends on** CO-001.
- **Source** Levels analysis § 2.2 (`SummaryCounts`).

### CO-012 Move the summary-line scenarios onto built trees

- **Subject** `C/HumanReadableSummaryLineSpec.scala`, Features "The human-readable output ends with one unindented summary line, each part in the colour of a line of its kind and every other character cyan" and "A part of the summary line keeps its colour where its count is 0".
- **Problem** Out of place. Each feeds events through `Consolidation` to reach `SummaryLine`.
- **End state** Move to `HumanReadableOutput.lines` over CO-001 runs, reading its last line. Wording is unchanged.
- **Depends on** CO-001.
- **Source** Levels analysis § 2.2 (`SummaryCounts`, `SummaryLine`).

## Writers

### CO-013 Move the per-writer scenarios onto the writers

- **Subject** `C/ConsolidatedWritersSpec.scala`, "`d` on one output adds no duration to another output" and "`w` on one output leaves another output in colour"; `C/HumanReadableFormattingSpec.scala`, Feature "Colour, unless `w` is among the output's formatting characters"; `C/HumanReadableFilteringSpec.scala`, "`c` on one of two human-readable outputs applies to that output alone" and "`c` on a human-readable output leaves the JSON output unchanged"; `C/ConsolidationSpec.scala`, "ended with colour off" "write the same text as with colour on, without ANSI escape sequences"; `C/JsonWriterSpec.scala`, "the JSON text is longer than one chunk" and "written with no JSON writer" "write the same human-readable output as one written with a JSON writer".
- **Problem** Out of place. Each reaches `HumanReadableWriter` or `JsonWriter` through `Consolidation`. The first analysis § 2.2 calls `HumanReadableFormattingSpec` "An output with `w` has no colour" a duplicate of the `ConsolidationSpec` test. On the code, the `ConsolidationSpec` test also asserts that the text is otherwise unchanged, which no other test asserts.
- **End state** Move to `HumanReadableWriter` and `JsonWriter` applied to one CO-001 root, each writing to a recording function. Scenario wording is unchanged. The `JsonWriterSpec` test "written with no JSON writer" writes the root once with a human-readable writer alone and once with a JSON writer and a human-readable writer, and compares the two human-readable outputs. Delete the `ConsolidationSpec` test's check that no line holds an escape sequence, which the `w` scenario makes. These scenarios stay as the twins that the first analysis § 1.2 names for the Mill formatting scenarios. `ConsolidatedWritersSpec` "Every output is written from the one consolidated tree" and the scenarios of Feature "Several writers" that CO-034 does not delete state rules of `EndedConsolidation.write` and need no change.
- **Depends on** CO-001.
- **Source** Levels analysis § 2.2 (thin adapters); first analysis § 2.2, row `C/HumanReadableFormattingSpec.scala:80`, and § 2.3.

### CO-014 Delete the test that the JSON writer is written once

- **Subject** `C/JsonWriterSpec.scala`, "written with a JSON writer" "write the JSON output to it once".
- **Problem** Duplicate. `C/ConsolidatedWritersSpec.scala` "A consolidation written with no human-readable writer still writes its JSON output" asserts that the JSON output is written once.
- **End state** Delete. The `ConsolidatedWritersSpec` scenario remains.
- **Source** First analysis § 2.2, row `C/ConsolidatedWritersSpec.scala:105`.

### CO-034 Delete the scenario of a JSON writer written before a human-readable writer

- **Subject** `C/ConsolidatedWritersSpec.scala`, "A JSON writer given before a human-readable writer is written first".
- **Problem** Duplicate. `C/ConsolidatedWritersSpec.scala` "Each writer is called once, in the order given" states the same rule: `EndedConsolidation.write` calls its writers in the order given. The writers of "Each writer is called once, in the order given" only record their call, so that scenario runs at a narrower location than the deleted scenario, which runs the real `JsonWriter` and `HumanReadableWriter`. The deleted scenario's check that the whole JSON output comes before the first human-readable line adds only that `JsonWriter` writes all its chunks before it returns. `C/JsonWriterSpec.scala` "the JSON text is longer than one chunk" checks that rule: the test reads the chunks only once `JsonWriter` has returned. The first analysis § 2.3 lists "Each writer is called once, in the order given" as S, a scenario some of whose steps a unit test repeats. On the code, no unit test asserts the order of the writers. Only the deleted scenario repeats the rule of that order.
- **End state** Delete, under [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 6. "Each writer is called once, in the order given" remains as the one test of the order in which `EndedConsolidation.write` calls its writers.
- **Source** First analysis § 2.3, S rows (writer order); the code.

## Run numbering

### CO-015 Keep the numbering scenarios and delete their unit twins

- **Subject** `C/HumanReadableRunSpec.scala`, "Each run given no worker shows its own suites and output under its own line, numbered in the order the runs were added" and "A module's runs are numbered by fork group, then worker index, whatever order they were added in"; `C/ConsolidatedModuleSpec.scala`, "be numbered in the order they were added" and "be numbered from 1 by fork group, then by worker index, whatever order they were added in".
- **Problem** Duplicate, and the scenarios are out of place: they reach `ConsolidatedModule.of` through `Consolidation`.
- **End state** Move the two scenarios to `ConsolidatedModule.of` over CO-001 runs given workers, rendered with `HumanReadableOutput`. Wording is unchanged. Delete the two `ConsolidatedModuleSpec` tests; the other tests of that spec are edge cases and stay. The first analysis § 1.2 names `ConsolidatedModuleSpec` "be numbered from 1 by fork group…" as the twin of a Mill scenario; that Mill scenario's remaining twin is the second `HumanReadableRunSpec` scenario.
- **Depends on** CO-001.
- **Source** First analysis § 2.3, S rows (numbering).

## JsonOutput

### CO-016 Move the JSON scenarios off `Consolidation`, and delete the scenario of a test that succeeded, then was aborted

- **Subject** `C/JsonOutputNodesSpec.scala`, every scenario; `C/JsonOutputRunsSpec.scala`, both scenarios; `C/JsonOutputRunAndRootSpec.scala`, "A run node records how the run ended" (×3), "A test open when its suite aborts is aborted, ended by the suite's abort, with no message of its own" and "Output and failures attached to the root are written on the root: discovery fails".
- **Problem** Out of place, and duplicate. Each feeds events through `Consolidation` and `JsonWriter` to reach `JsonOutput`, and many repeat a tree rule that a human-readable scenario states (levels analysis § 2.2, `TreeAssembler`). `JsonOutputNodesSpec` "A test that succeeded, then was aborted by its DistributedTestRunnerSuite, …" and "A test that failed, then was aborted by its DistributedTestRunnerSuite, …" each assert that a `SuiteAborted` that follows a test's own closing event gives the test its end time and duration (`RecordedExecution.closingEvent`). No human-readable scenario shows that end time or duration, and the two scenarios check them alike. `C/HumanReadableFailureSpec.scala` "A test that failed, then was aborted by its DistributedTestRunnerSuite, shows its abort line in place of its failure", which CO-006 moves, asserts the outcome and the failure that the `SuiteAborted` gives the test.
- **End state** Move to `JsonOutput.rootNode` over a CO-001 root. Wording is unchanged. Each of six scenarios of `JsonOutputNodesSpec` states a rule of the run's assembly that no CO-006 scenario, CO-003 test or CO-005 test asserts. These six scenarios use CO-006's helper, but render with `JsonOutput.rootNode` in place of `HumanReadableOutput`:
  - "A run's top-level suites are ordered by their names' code units, so an uppercase name sorts before a lowercase one";
  - "A suite's start and completion assigned to the run, as a DiscoverySuite's are, contribute to no node";
  - "A canceled test holds its outcome, its closing event's message and its TestCanceledException": a `TestCanceled` gives its test the outcome canceled;
  - "A pending test holds the outcome pending": a `TestPending` gives its test the outcome pending;
  - "A pending scope holds the outcome pending": a `ScopePending` gives its scope the outcome pending;
  - "A test that failed, then was aborted by its DistributedTestRunnerSuite, is aborted with that SuiteAborted's message, end time and duration": a `SuiteAborted` that follows a test's own closing event gives the test its end time and duration.

  Delete "A test that succeeded, then was aborted by its DistributedTestRunnerSuite, …". The failed scenario remains.

  These stay as the twins that the first analysis § 1.2 names for Mill scenarios: `JsonOutputNodesSpec` "A failed test holds its outcome…", "A canceled test holds its outcome…" and the code-unit scenario; `JsonOutputRunsSpec` "Every run node is kept, in order of number…"; `JsonOutputRunAndRootSpec` "A run node records how the run ended".
- **Depends on** CO-001, CO-006.
- **Source** Levels analysis § 2.3 (`JsonOutput`; `RecordedRun` and `RecordedExecution`, the outcome rules and `closingEvent`); first analysis § 2.3, S rows.

### CO-017 Move the JSON writer's programmer tests onto built trees

- **Subject** `C/JsonWriterSpec.scala`, every test under "The JSON output's root", "A module of the JSON output", "The ScalaTest version the library gives", "A run node of the JSON output", "A test node in the JSON output", "A scope node in the JSON output", "A suite node in the JSON output", "A message in the JSON output", "A test node with messages or a throwable in the JSON output", "A run node of a run aborted with a throwable" and "A throwable record in the JSON output", except the tests that CO-005, CO-018, CO-021, CO-025 and CO-027 delete.
- **Problem** Out of place. 62 of the spec's tests reach `JsonOutput` through `Consolidation`, including `recordOf`, which reads a throwable record from a fed run node.
- **End state** Move to `JsonOutput.rootNode` over a CO-001 root, and a throwable record over a built `DecodedThrowable`. The tests that read `schemaValidRoot` keep that read. "given a failure but no run", which the first analysis § 1.2 names as the twin of a Mill scenario, stays.

  A test's name stays unchanged unless the name states an event feed, a clock or an order of adding that a built root does not have. Rule 5 of [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules keeps the wording of BDD scenarios only. The tests that CO-017 moves are `AnyWordSpec` tests. CO-017 renames four tests, each to state what it checks:
  - "given a build tool, module selectors, a failure and output, and started and ended by its clock" "hold them, with its outcome, times and duration, in a fixed order" becomes "given a build tool, module selectors, a failure, output and times" "hold its module selectors, and its keys in a fixed order", which states the checks that CO-018 leaves it.
  - "given a failure but no run" "be written with no run node, among the modules in ascending order by name, though it was given its failure last" becomes "given a failure but no run" "be written with no run node, aborted with that failure", which states the checks that CO-018 leaves it. The renamed test builds only the module given the failure.
  - "its run reported a RunCompleted and then a RunAborted" "take its end time from the first" becomes "its closing and its RunAborted give different times" "take its end time and duration from its closing".
  - "given lines captured from its processes" "hold them in the order they were fed, each with its terminator" becomes "given lines captured from its processes" "hold them in the order the run holds them, each with its terminator".
- **Depends on** CO-001.
- **Source** Levels analysis, Short answer finding 1, and § 2.3 (`JsonOutput`; `AssembledNode.duration`, `threadName` and `eventLocation`).

### CO-018 Delete the JSON tests that a scenario or another JSON test repeats

- **Subject**
  - `C/JsonOutputEncodingSpec.scala`, "Text is written verbatim, with a lone surrogate escaped: a message holding characters JSON must escape".
  - `C/JsonWriterSpec.scala`, "it is canceled" "hold the outcome canceled and its TestCanceled's message".
  - `C/JsonWriterSpec.scala`, "given a build tool, module selectors, a failure, output and times", as CO-017 names it: its checks of the root's outcome, failures, output, `kind`, `scalaTestVersion`, `buildTool`, `startedAt`, `endedAt`, `duration` and `contents`.
  - `C/JsonWriterSpec.scala`, "given two runs with no worker" "hold their run nodes numbered from 1 in the order they were added".
  - `C/JsonWriterSpec.scala`, "given a failure but no run": its check of the order of the root's modules.
  - `C/JsonWriterSpec.scala`, "it is a StackDepth exception whose failed code's path is known" "give the path and line number as its location, with no stack trace".
  - `C/JsonWriterSpec.scala`, "it is sent in a scope" "hold its thread's name, since a scope has none".
  - `C/JsonWriterSpec.scala`, "it never started" "be aborted with reason notRun, with no times or thread".
  - `C/JsonWriterSpec.scala`, "it is pending" "take its end time from its ScopePending and its duration from its times".
  - `C/JsonWriterSpec.scala`, "its run reported discovery starting but not completing" "have no discovery".
- **Problem** Duplicate. The encoding scenario is also a programmer test as BDD: it asserts an edge case of core's JSON encoder. CO-017 moves the other `JsonWriterSpec` tests onto a built root, and on that root each of the following repeats another test:
  - The root test's `buildTool`, `startedAt`, `endedAt` and `duration` repeat `C/JsonOutputRunAndRootSpec.scala` "The root always has the caller's build tool and times from the caller's clock, …". Its `scalaTestVersion` repeats `JsonWriterSpec` "The ScalaTest version the library gives". Its outcome, failures and output repeat `JsonOutputRunAndRootSpec` "Output and failures attached to the root are written on the root". Its `kind` repeats every test that reads `schemaValidRoot`, because `consolidated.schema.json` fixes the root's `kind` as `root`. Its empty `contents` holds no module and checks no rule. No other test checks the order of all the root's keys, or a value of `moduleSelectors` that holds a selector, so those checks stay.
  - `JsonWriterSpec` "given two runs with no worker" checks run numbers that `ConsolidatedModule.of` gives the built module. `C/JsonOutputRunsSpec.scala` "A run given no fork group has no forkGroup, and a module's runs given none are numbered in the order they are given…" makes the same call and checks the same numbers.
  - `JsonWriterSpec` "given a failure but no run" builds its modules already in order by name, so its order check reads back the builder's input. Sorting the modules is `Consolidation.root`'s rule, which the two scenarios that CO-027 names assert.
  - `JsonWriterSpec` "it is a StackDepth exception whose failed code's path is known" checks the whole throwable record of a `StackDepth` throwable whose path is known, as the And step of `C/JsonOutputNodesSpec.scala` "A failed test holds its outcome…" does.
  - `JsonWriterSpec` "it is sent in a scope" checks that a message in a node with no thread holds its thread's name. `JsonWriterSpec` "it carries a location and a throwable" "hold its values in a fixed order" checks the same rule for a message of a run node, which also has no thread.
  - Each check of `JsonWriterSpec` "it never started" repeats a check of a `JsonOutputNodesSpec` scenario.
  - `JsonWriterSpec` "it is pending" "take its end time from its ScopePending and its duration from its times" checks a built scope's end time and duration. A built node's end time and duration do not depend on its outcome, so the test checks what `JsonOutputNodesSpec` "A scope that closed holds its name, label, location and times, with no outcome or thread, and its test" checks. Before CO-017, the test was also the only test of the rule that a `ScopePending` closes its scope at its own time, which CO-003's test now asserts.
  - `JsonWriterSpec` "its run reported discovery starting but not completing" builds the same run as "its run reported no run-level event", whose check of the whole run node shows that the run node has no discovery. Before CO-017, the discovery test also asserted the rule of `RecordedRun.discovery`, which CO-003's test now asserts.

  The first analysis § 2.3, S rows, says `JsonOutputNodesSpec` "A pending scope holds the outcome pending" repeats a `JsonWriterSpec` value check. On the code it does not: no `JsonWriterSpec` test checks a scope's outcome value, and "it is pending" "hold its values in a fixed order" checks only the order of the scope's keys. The first analysis § 2.2 also calls three throwable scenarios duplicates. On the code they are not: `JsonWriterSpec` "its cause has a cause, and it has two suppressed throwables" also asserts a cause's cause numbered before the suppressed throwables; "A throwable whose cause chain loops back to it ends the loop with a ref" is a loop of two, which no unit test has; and "A throwable with no message has no message key…" is the only test of a throwable with no message. The three throwable scenarios stay.
- **End state** Delete. The remaining test of each deleted test or check is the one its Problem bullet names. The encoding rule's remaining tests are `C/JsonEncodingSpec.scala` "write a lone surrogate as a \\u escape" and "write text that decodes to the string it was given". The canceled rule's is `JsonOutputNodesSpec` "A canceled test holds its outcome, its closing event's message and its TestCanceledException", which is now the twin of the Mill scenario that the first analysis § 1.2 pairs with the deleted `JsonWriterSpec` test. `JsonWriterSpec` "it never started" checks three rules. Each keeps one `JsonOutputNodesSpec` scenario:
  - A node that never ran is aborted with reason notRun: "A suite that aborts before its tests run is aborted, and its test is aborted with reason notRun".
  - A node has no key for a time or duration it lacks: "An ignored test has the end time and thread of its TestIgnored, and no start time or duration".
  - A node with no thread has no `threadName` key: "A scope that closed holds its name, label, location and times, with no outcome or thread, and its test".

  `JsonWriterSpec` "given a failure but no run" keeps its checks of the module's run nodes, outcome and failures.
- **Depends on** CO-003, CO-016, CO-017.
- **Source** First analysis § 2.2 and § 2.3, S rows (JSON nodes). The code, for the root test, the run numbers, the modules' order, the pending scope's end time and the discovery test.

### CO-019 Delete the JSON scenario of a run's output order

- **Subject** `C/JsonOutputRunAndRootSpec.scala`, "A run node's output holds its messages and captured lines in the order the library received them: a message between two captured lines".
- **Problem** Duplicate. `C/HumanReadableRunSpec.scala` "A captured line fed before one of the run's messages comes before that message" states the same rule: a run's output keeps the order it was fed.
- **End state** Delete. The `HumanReadableRunSpec` scenario, moved by CO-006, remains.
- **Depends on** CO-006.
- **Source** First analysis § 2.3, S rows (JSON node and run scenarios).

### CO-020 Delete the human-readable scenario of top-level suite order

- **Subject** `C/HumanReadableTreeSpec.scala`, "A run's top-level suites appear in ascending lexicographic order by name, whatever their classes and the order they ran in".
- **Problem** Duplicate. `C/JsonOutputNodesSpec.scala` "A run's top-level suites are ordered by their names' code units, so an uppercase name sorts before a lowercase one" states the same rule, also with classes and a run order that disagree with the names, and adds the code-unit order.
- **End state** Delete. The `JsonOutputNodesSpec` scenario, on CO-006's helper by CO-016, remains. The first analysis § 1.2 names the deleted scenario as the twin of a Mill scenario; that Mill scenario's twin is now the `JsonOutputNodesSpec` scenario.
- **Depends on** CO-016.
- **Source** Levels analysis, Short answer finding 2; first analysis § 1.2.

### CO-033 Delete the human-readable scenario of a test that succeeded, then was aborted

- **Subject** `C/HumanReadableFailureSpec.scala`, "A test that succeeded, then was aborted by its DistributedTestRunnerSuite, shows its abort line in place of its success".
- **Problem** Duplicate. `C/HumanReadableFailureSpec.scala` "A test that failed, then was aborted by its DistributedTestRunnerSuite, shows its abort line in place of its failure" states the same rule, and also shows that the `SuiteAborted`'s failure replaces the `TestFailed`'s.
- **End state** Delete. The failed scenario, moved by CO-006, remains.
- **Depends on** CO-006.
- **Source** The code. No analysis lists this scenario.

### CO-021 Delete the JSON writer's test of suites that share a name

- **Subject** `C/JsonWriterSpec.scala`, "A run node's top-level suites" "hold those that started in the order they started, then the one that never started".
- **Problem** Duplicate. `C/HumanReadableTreeSpec.scala` "Two top-level suites that share a name are not merged, and appear in the order they started" and "A suite that never started follows the executions of the suites that share its name" state its rule.
- **End state** Delete. The two `HumanReadableTreeSpec` scenarios, moved by CO-006, remain.
- **Depends on** CO-006.
- **Source** Levels analysis § 2.1 (`TreeAssembler` row) and § 2.2.

## One rule asserted by seven scenarios

### CO-022 Leave the abort of open nodes to two scenarios

- **Subject** The scenarios that assert that a test or scope open when its suite aborts is aborted: `C/HumanReadableOutcomeSpec.scala` "A test open when its suite aborted shows `*** ABORTED ***`, in red", "A scope open when its suite aborted shows its label in green and `*** ABORTED ***` in red" and "A scope open when its suite aborted shows each line of its label in green, and `*** ABORTED ***` on the last"; `C/HumanReadableCollapseSpec.scala` "A scope open when its suite aborted, with no started children, collapses inside a suite that partly ran"; `C/HumanReadableSummaryLineSpec.scala` "A run that aborts while a suite and a test are open"; `C/JsonOutputRunAndRootSpec.scala` "A test open when its suite aborts is aborted, ended by the suite's abort, with no message of its own" and "A scope open when its suite aborts is aborted".
- **Problem** Duplicate. One defect in `RecordedExecution.scopeOutcome` or `testOutcome`, or in `TreeAssembler.outcomeOf`, fails all seven.
- **End state** Delete `JsonOutputRunAndRootSpec` "A scope open when its suite aborts is aborted", whose rule is the second `HumanReadableOutcomeSpec` scenario's. The rule's remaining tests are the first two `HumanReadableOutcomeSpec` scenarios, on CO-006's helper. CO-007, CO-012 and CO-016 move the other four onto built trees, where the aborted node is given, so they no longer assert the rule.
- **Depends on** CO-006, CO-007, CO-012, CO-016.
- **Source** Levels analysis § 2.2, "One defect fails many tests".

## Consolidation and RunFeed

### CO-023 Move the module-flag scenarios onto a stubbed tree assembler

- **Subject** The scenarios that feed run events to reach `Consolidation.hasTestResult`, `modulesFailingTheTestCommand` or `hasEndedAbnormally`: `C/ModuleTestResultSpec.scala`, every scenario except "A read waits while another thread holds the consolidation's lock, and answers after the consolidation is written" (CO-024); `C/ModulesFailingTheTestCommandSpec.scala`, "A module whose run completed and whose test succeeded does not fail the test command", "A run that completed and reports $testEnding makes its module fail the test command" (×2), "A suite that aborts inside a completed run makes its module fail the test command", "A test not run inside a completed run makes its module fail the test command once the run's event stream ends", "A run whose runEnded event records it as $outcome makes its module fail the test command" (×2) and "A run whose event stream ends without its runEnded event makes its module fail the test command"; `C/ModuleEndedAbnormallySpec.scala`, "A module whose run completed has not ended abnormally, though one of its tests failed", "…though one of its suites aborted", "A run whose runEnded event records it as $outcome ends its module abnormally before the run's event stream ends" (×2) and "A run whose event stream ends without its runEnded event ends its module abnormally and no other".
- **Problem** Out of place. They run the real `TreeAssembler` to reach `RunFeed.add`'s decision, `RunFeed.endEventStream` and the three flags. The first analysis § 10 says these three methods are tested only by BDD scenarios. On the code, that holds for `hasTestResult` only: 9 scenarios of the other two already run with no run event (levels analysis, Short answer finding 1).
- **End state** Move to `Consolidation` built through its package-private constructor with `newRun = RunAssembly(_, _, _ => tree)`, where the tree is a CO-001 tree holding the nodes the scenario names, and events from `RunEvent.of`. Wording is unchanged. These are the tests of `RunFeed.add` and `endEventStream`. The And steps of three `ModuleTestResultSpec` scenarios check an outcome that the built tree gives. Each outcome's assembly rule keeps one test, moved by CO-006:
  - "A suite that the consolidation reports as not run…": `C/HumanReadableTreeSpec.scala` "A suite that never started follows the executions of the suites that share its name".
  - "A test that its suite's structure marks ignored…": `C/HumanReadableOutcomeSpec.scala` "A marked test with no execution, in a suite that completed, shows as ignored rather than 'not run'".
  - "A run that aborts while a test is running…": `C/HumanReadableRunSpec.scala` "A run aborted by a test's fatal error shows its open nodes aborted, and its abort last under the run's line".

  Of the moved scenarios, these stay as the twins that the first analysis § 1.2 names for Mill scenarios: `ModuleTestResultSpec` "A run that reports a suite as aborted gives its module a test result", and `ModulesFailingTheTestCommandSpec` "A run that completed and reports $testEnding makes its module fail the test command".
- **Depends on** CO-001, CO-006.
- **Source** Levels analysis § 2.3 (`Consolidation` and `RunFeed`; `RunAssembly.reportsFailure`, `reportsTestResult` and `endsRunAbnormally`; `AssembledEventStream.endsItsModuleAbnormally` and `failsTestCommand`) and § 3; first analysis § 10.

### CO-024 Delete the second scenario of a read blocked by the lock

- **Subject** `C/ModuleTestResultSpec.scala`, "A read waits while another thread holds the consolidation's lock, and answers after the consolidation is written".
- **Problem** Duplicate. `C/ModuleEndedAbnormallySpec.scala` "A read waits while another thread holds the consolidation's lock, and answers after the consolidation is written" asserts the same rule for another read, also with a thread and a 10 s `eventually`: a read takes the lock that `write` holds.
- **End state** Delete. The `ModuleEndedAbnormallySpec` scenario remains.
- **Source** First analysis § 10, Consolidation methods with no unit test.

### CO-025 Delete the programmer tests that consolidation scenarios repeat

- **Subject**
  - `C/ConsolidationSpec.scala`, "be open and failed" under "given a run with a test that failed", "given a run with a test that was cancelled", "given a run with a suite that aborted", "given a process that ended before any run existed in it" and "given a failure attached to a module".
  - `C/ConsolidationSpec.scala`, "ended with nothing failed" "be ended".
  - `C/ConsolidationSpec.scala`, "started" "take its start time from its clock" and "ended" "take its end time from its clock".
  - `C/ConsolidationSpec.scala`, "written before it has ended" "be refused, writing nothing".
  - `C/JsonWriterSpec.scala`, "given a run but neither started nor ended" "have no start time, end time or duration".
- **Problem** Duplicate. Each asserts the rule of a scenario: the state checks of `C/ModulesFailingTheTestCommandSpec.scala` "A run that completed and reports $testEnding…" (×2), "A suite that aborts inside a completed run…", "A process of a module that ended before any run existed in it…" and "A failure attached to a module…"; `C/HumanReadableRunSpec.scala` "A run that ends completed leaves the state ended"; `C/JsonOutputRunAndRootSpec.scala` "The root always has the caller's build tool and times from the caller's clock, and a module has times only where the caller starts or ends it"; and `C/LibraryWithoutMillSpec.scala` "A completed run whose event stream is held open". The first analysis § 2.2 pairs `HumanReadableRunSpec` "A run whose event stream ends without its runEnded event leaves the state ended and failed" with a `ConsolidationSpec` test. On the code, no `ConsolidationSpec` test asserts that state, so this entry deletes no test for that scenario. CO-035 deletes that `HumanReadableRunSpec` scenario.
- **End state** Delete. The scenarios named under Problem remain. The first analysis § 1.2 names `ConsolidationSpec` "given a run with a test that failed" and `ModulesFailingTheTestCommandSpec` "A run that completed and reports $testEnding…" as the twins of a Mill scenario; the second stays (CO-023).
- **Source** First analysis § 2.2, rows `C/HumanReadableRunSpec.scala:551`, `:572`, and § 2.3, S rows (state checks; output before `end()`).

### CO-035 Delete the scenarios of a run's ending that narrower scenarios repeat

- **Subject** `C/HumanReadableRunSpec.scala`, Feature "The consolidation state of a run that ends":
  - "A run that ends aborted leaves the state ended and failed";
  - "A run that ends stopped leaves the state ended and failed";
  - "A run whose event stream ends without its runEnded event leaves the state ended and failed";
  - "A test with no events and no test to attribute it to shows as not run, and fails the state";
  - "A test that a later structure drops before it starts, with no test to attribute it to, fails the state".
- **Problem** Duplicate. Each of these scenarios runs `Consolidation` with the real `TreeAssembler`. Each rule that one of these scenarios states is also stated by a scenario at a narrower location, or by a scenario that stays:
  - A run whose `runEnded` event records it as aborted or stopped fails the consolidation state: `C/ModulesFailingTheTestCommandSpec.scala` "A run whose runEnded event records it as $outcome makes its module fail the test command" (×2), on CO-023's built tree.
  - A run whose event stream ends without its `runEnded` event fails the consolidation state: `C/ModulesFailingTheTestCommandSpec.scala` "A run whose event stream ends without its runEnded event makes its module fail the test command", on CO-023's built tree.
  - A test that is not run fails the consolidation state: `C/ModulesFailingTheTestCommandSpec.scala` "A test not run inside a completed run makes its module fail the test command once the run's event stream ends", on CO-023's built tree.
  - A test that sends no event, in a completed suite, with no other test to attribute it to, is not run: `C/HumanReadableOutcomeSpec.scala` "A marked test with no execution, in a suite that completed, shows as ignored rather than 'not run'", whose Then step shows the unmarked test as not run, on CO-006's helper.
  - A test that only an earlier structure holds, with no test of its name run, is not run: `C/HumanReadableExecutionSpec.scala` "A test only an earlier registration holds, with no test of its name run, is not run", on CO-006's helper. That scenario feeds the same event log as the scenario of the dropped test.
  - Ending a failed consolidation leaves its state ended and failed: `C/HumanReadableRunSpec.scala` "A suite, scope and test still open when a run completes show as aborted and fail the state", which stays.
- **End state** Delete, under [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 6. The scenarios named under Problem remain. The Feature's five other scenarios stay on `Consolidation`, unchanged. Of those five, each of these three states a rule that no other test states:
  - "The runEnded event fails the state, not RunAborted or RunStopped": a `RunAborted` or `RunStopped` event does not fail the state on its own.
  - "A suite at two places that runs at only one, with the other place's tests attributed to it, leaves the state ended": tests attributed to the suite at another place do not fail the state.
  - "A suite, scope and test still open when a run completes show as aborted and fail the state": nodes still open when a run completes are aborted, and an aborted node at the end of the run's event stream fails the state. `C/ModulesFailingTheTestCommandSpec.scala` "A suite that aborts inside a completed run makes its module fail the test command" fails its module on the suite's `SuiteAborted` event, not on an aborted node at the end of the event stream.
- **Depends on** CO-006, CO-023.
- **Source** First analysis § 2.2, row `C/HumanReadableRunSpec.scala:572`. The code, for the other scenarios.

### CO-026 Read module times from the consolidation's root

- **Subject** `C/ConsolidationSpec.scala`, the tests under "given a module started, then ended", "given a module started but not ended", "given a module ended without being started", "given a module started twice", "given a module started again after it ended" and "given a module ended twice".
- **Problem** Out of place. Each reads the module's times through `JsonWriter` and `JsonOutput`, though the rule is `Consolidation`'s use of its clock.
- **End state** Move to `Consolidation.root`, reading the module's `TimeRange`. Test names are unchanged.
- **Source** Levels analysis § 2.3 (`Consolidation` and `RunFeed`, module and root times).

### CO-027 Delete the JSON writer's test of module order

- **Subject** `C/JsonWriterSpec.scala`, "given runs of two modules" "hold the modules in ascending order by name".
- **Problem** Duplicate. `C/HumanReadableModuleOutputSpec.scala` "A module given a failure but no run shows its line and its abort, among the other modules in order by name" and `C/HumanReadableRunSpec.scala` "A module started but given no run shows its line alone, among the other modules in order by name" state its rule. Those two scenarios stay on `Consolidation`, because their modules come from attachments and from times, and `Consolidation.root` unites those with the modules of runs. The order by character code, which the first analysis § 10 lists as a gap, is stated by the Mill scenario that MP-051 of [TEST-CHANGES-MILL-PLUGIN-SCENARIOS.md](TEST-CHANGES-MILL-PLUGIN-SCENARIOS.md) moves into this library's tests.
- **End state** Delete. The two scenarios named under Problem remain. The `HumanReadableModuleOutputSpec` scenario stays as the twin that the first analysis § 1.2 names for a Mill scenario.
- **Source** Levels analysis § 2.3 (`Consolidation` and `RunFeed`, `root`'s sort by name); first analysis § 10, unit cases missing (module names that sort by character code).

## The Framework runs

### CO-029 Run `Framework` with an emitter in memory

- **Subject** `C/EmittedRuns.scala`, `eventLogOfFrameworkRun`, and its tests: `C/EmittedRunSpec.scala`, "A multi-line, non-ASCII failure message"; `C/ChangedRegistrationOrderSpec.scala`, "A test that later instances no longer register comes after the test that replaces it, in a suite with two nested suites", "A suite that registers the same tests in every instance keeps their declared order", "The human-readable output shows the nested suites before a test that only a further structure holds" and "The JSON output holds the nested suites before a test that only a further structure holds".
- **Problem** Out of place. Each writes a temp event-log file, because `Framework.runner` starts the emitter through the static `TestEventLogEmitter.startedIfGiven`. Each needs the fork's real event order or bytes (first analysis § 2.3, S\* rows).
- **End state** Refactor, with R7. `eventLogOfFrameworkRun` calls R7's `private[scalatest]` overload of `Framework.runner` with `_ => Some(TestEventLogEmitter.appendingTo(buffer))`, the buffer holding the run's start first, and decodes the buffer. Scenario wording is unchanged, apart from the `Given` that CO-030 rewords. The real file is K:event-log-file's concern, whose kept tests EM-036 of [TEST-CHANGES-EMITTER.md](TEST-CHANGES-EMITTER.md) keeps.
- **Depends on** EM-001.
- **Source** First analysis § 2.3 (S\* rows), § 5.2 (K:event-log-file) and § 6 (R7); emitter analysis § 3 (`Framework.runner`).

### CO-030 Delete the registration-change scenario with no nested suite, and reword the kept scenario's Given and the Feature's name

- **Subject** `C/ChangedRegistrationOrderSpec.scala`: the scenario "A test that later instances no longer register comes after the test that replaces it, in a suite with no nested suites"; the first `Given` of "…in a suite with two nested suites"; and the name of the Feature "A suite's scopes and tests keep the same order whether or not it has nested suites".
- **Problem** Duplicate, and wrong wording. `C/HumanReadableExecutionSpec.scala` "A test that ran but the last registration lacks keeps its place, after the test the last registration holds there" states the rule of the scenario with no nested suite. With no nested suite, `SuiteSortingReporter` reorders nothing, so the real `Framework` run adds no event order that the scenario's hand-written events lack. The first `Given` of "…in a suite with two nested suites" names its suite only as "the same suite", the suite of the scenario with no nested suite. Deleting the scenario with no nested suite leaves the kept scenario's first `Given` naming a suite that no step states. Deleting the scenario with no nested suite also leaves the Feature's name claiming an order for a suite without nested suites, though every scenario left in the Feature has nested suites and none has a scope. Both wording errors are essential errors under [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 5.
- **End state** Delete the scenario with no nested suite. The `HumanReadableExecutionSpec` scenario, moved by CO-006, remains, and "…in a suite with two nested suites" keeps the `Framework` run of this feature. Reword the first `Given` of "…in a suite with two nested suites" from "the same suite, with nested suites FirstNestedSuite and SecondNestedSuite" to "a suite mixing in OneInstancePerTest that registers tests a and b, and whose instances built after a has run register c in place of a, with nested suites FirstNestedSuite and SecondNestedSuite". Rename the Feature from "A suite's scopes and tests keep the same order whether or not it has nested suites" to "A suite's nested suites do not change the order of its tests". No other step or name changes.
- **Depends on** CO-006.
- **Source** First analysis § 2.3, S\* rows (`C/ChangedRegistrationOrderSpec.scala:18`).

### CO-031 Share one run between the two dropped-test scenarios

- **Subject** `C/ChangedRegistrationOrderSpec.scala`, "The human-readable output shows the nested suites before a test that only a further structure holds" and "The JSON output holds the nested suites before a test that only a further structure holds".
- **Problem** Repeated setup. Both run the same `Framework` run through `eventLogOfSuiteWhoseFirstStructureHasNoTest`.
- **End state** Share setup: the event log is a `lazy val` of the spec, read by both scenarios. The `Given` steps stay in each scenario.
- **Depends on** CO-029.
- **Source** First analysis § 2.3, S\* rows, and § 8 item 7.