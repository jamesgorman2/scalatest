# Consolidation library: assembly, human-readable output and writers

Entries CO-001 to CO-015, CO-032 and CO-034 of [TEST-CHANGES-CONSOLIDATION.md](TEST-CHANGES-CONSOLIDATION.md), whose § Conventions defines the path prefixes, the sources and the terms used here.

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

  Where the test needs `placedAmong`, it calls `placedAmong` over an `AssembledNode` list from CO-001.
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
- **End state** Move. Add one helper to `C/ConsolidatedRuns.scala` that feeds a scenario's events and captured lines to a `RunAssembly`, with the real `RecordedRun` and `TreeAssembler`, and returns the assembled run. The helper's `RunAssembly` is `RunAssembly(module, None)` unless the scenario gives one, so that a scenario can give the run a worker or assign test classes through `withAssigned`. Every scenario this entry names runs on the helper, with its wording unchanged. Each scenario puts the assembled run in a CO-001 root, and renders the root with `new HumanReadableOutput(root, …).lines`. `C/HumanReadableMessageSpec.scala` "A scope's message sits after the children that had started before the run reported it, and before the next" stays as the twin that the first analysis § 1.2 names for a Mill scenario.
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
- **End state** Move to `new HumanReadableOutput(root, showsDurations, filteringCharacters).lines` over a CO-001 root, rendered with colour on or off as the scenario states. Wording is unchanged, apart from the three titles that CO-032 rewords. The following moved scenarios stay as the consolidation scenarios that the first analysis § 1.2 names as twins of Mill scenarios:
  - the `d` scenarios of `HumanReadableFormattingSpec`;
  - `HumanReadableModuleOutputSpec` "A module's captured lines, then its abort with each failure under it, follow the lines for its runs";
  - `HumanReadableModuleRunsSpec` "A run that aborted or stopped shows its line";
  - `HumanReadableModuleRunsSpec` "A run assigned test classes that ran none of them shows its line…";
  - `HumanReadableModuleRunsSpec` "The suites of runs that are not shown form one list by name…".

  Two scenarios of `HumanReadableRunSpec` Feature "The root" render a root and also read the consolidation state.
  - A scenario whose Given or When steps act on a `Consolidation` stays whole on that `Consolidation`, because its rendering step checks what that same `Consolidation` writes when it ends. "A failure of a runner that is not a run fails the consolidation, and sits under the root's abort line" is such a scenario. Its Given steps attach the failure to a `Consolidation` and read that `Consolidation`'s state as failed, and its When step ends that `Consolidation`.
  - A scenario runs in two places where its only `Consolidation` step is a state step that comes after its rendering step. "A line captured from a runner that is not a run sits under the root's line, after the module's lines" is such a scenario, and its state step is "the consolidation state the library gives is ended". The scenario's rendering steps run on a built root through `HumanReadableOutput`. The scenario's state step runs on a `Consolidation` that is given the same run and the same root output and is then ended, as rule 13 of [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules requires.
- **Depends on** CO-001.
- **Source** Levels analysis § 2.2 (`HumanReadableOutput`), § 2.3 (`AssembledExecution.isCollapsed`, `AssembledNode.reportedDuration`, `AssembledRun.ranNoneOfItsAssignedTestClasses`) and § 3.

### CO-008 Test `HumanReadableOutput`'s edge cases alone

- **Subject** `CM/HumanReadableOutput.scala`, `HumanReadableOutput.lines`.
- **Problem** Missing. Every test reaches it through `EndedConsolidation.write` and `HumanReadableWriter`.
- **End state** Add a solitary unit test over CO-001 roots. It covers each rule of the levels analysis § 2.2 (`HumanReadableOutput`) that no scenario of CO-007 states, and at least that a text of only line breaks keeps one empty line.
- **Depends on** CO-001.
- **Source** Levels analysis § 2.2 (`HumanReadableOutput`).

### CO-032 Reword the scenarios that claim a comparison with ScalaTest's own output

- **Subject**
  - `C/HumanReadableFailureSpec.scala`, the titles:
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
- **End state** Add a solitary unit test over CO-001 nodes. It covers each case of `names` that no scenario of CO-010 states, and at least that no character names a canceled test or an aborted test. CO-010's scenarios already state these, so the test leaves them out:
  - the node and message each character names;
  - that every character keeps a note and an alert;
  - that `r` keeps a pending test;
  - that `e` keeps a pending scope.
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

- **Subject**
  - `C/ConsolidatedWritersSpec.scala`, "`d` on one output adds no duration to another output" and "`w` on one output leaves another output in colour";
  - `C/HumanReadableFormattingSpec.scala`, Feature "Colour, unless `w` is among the output's formatting characters";
  - `C/HumanReadableFilteringSpec.scala`, "`c` on one of two human-readable outputs applies to that output alone" and "`c` on a human-readable output leaves the JSON output unchanged";
  - `C/ConsolidationSpec.scala`, "ended with colour off" "write the same text as with colour on, without ANSI escape sequences";
  - `C/JsonWriterSpec.scala`, "the JSON text is longer than one chunk" and "written with no JSON writer" "write the same human-readable output as one written with a JSON writer".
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
