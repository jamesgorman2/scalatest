# Consolidation library: JSON output, consolidation state and Framework runs

Entries CO-016 to CO-027, CO-029 to CO-031, CO-033, CO-035 and CO-036 of [TEST-CHANGES-CONSOLIDATION.md](TEST-CHANGES-CONSOLIDATION.md), whose § Conventions defines the path prefixes, the sources and the terms used here.

## JsonOutput

### CO-016 Move the JSON scenarios off `Consolidation`, and delete the scenarios of a suite's tests in declared order and of a test that succeeded, then was aborted

- **Subject** `C/JsonOutputNodesSpec.scala`, every scenario; `C/JsonOutputRunsSpec.scala`, both scenarios; `C/JsonOutputRunAndRootSpec.scala`, "A run node records how the run ended" (×3), "A test open when its suite aborts is aborted, ended by the suite's abort, with no message of its own" and "Output and failures attached to the root are written on the root: discovery fails".
- **Problem** Out of place, and duplicate. Each feeds events through `Consolidation` and `JsonWriter` to reach `JsonOutput`, and many repeat a tree rule that a human-readable scenario states (levels analysis § 2.2, `TreeAssembler`). `JsonOutputNodesSpec` "A test that succeeded, then was aborted by its DistributedTestRunnerSuite, …" and "A test that failed, then was aborted by its DistributedTestRunnerSuite, …" each assert that a `SuiteAborted` that follows a test's own closing event gives the test its end time and duration (`RecordedExecution.closingEvent`). No human-readable scenario shows that end time or duration, and the two scenarios check them alike. `C/HumanReadableFailureSpec.scala` "A test that failed, then was aborted by its DistributedTestRunnerSuite, shows its abort line in place of its failure", which CO-006 moves, asserts the outcome and the failure that the `SuiteAborted` gives the test. `JsonOutputNodesSpec` "A suite's tests are in declared order, not the order they ran" states the rule of `C/HumanReadableTreeSpec.scala` "Below a top-level suite, a node's children appear in declared order, whatever their names and the order they ran in", which CO-006 moves.
- **End state** Move to `JsonOutput.rootNode` over a CO-001 root. Wording is unchanged. Eight of the moved scenarios run on CO-006's helper in place of a built tree, and render with `JsonOutput.rootNode` in place of `HumanReadableOutput`. Six of them are scenarios of `JsonOutputNodesSpec` that each state a rule of the run's assembly that no CO-006 scenario, CO-003 test or CO-005 test asserts:
  - "A run's top-level suites are ordered by their names' code units, so an uppercase name sorts before a lowercase one";
  - "A suite's start and completion assigned to the run, as a DiscoverySuite's are, contribute to no node";
  - "A canceled test holds its outcome, its closing event's message and its TestCanceledException": a `TestCanceled` gives its test the outcome canceled;
  - "A pending test holds the outcome pending": a `TestPending` gives its test the outcome pending;
  - "A pending scope holds the outcome pending": a `ScopePending` gives its scope the outcome pending;
  - "A test that failed, then was aborted by its DistributedTestRunnerSuite, is aborted with that SuiteAborted's message, end time and duration": a `SuiteAborted` that follows a test's own closing event gives the test its end time and duration.

  The other two each have a step that checks an order that the run's assembly gives:
  - `JsonOutputNodesSpec` "A test executed twice is two nodes, in the order they started": the order of the test's two executions;
  - `JsonOutputRunsSpec` "Every run node is kept, in order of number, …": the order of run 1's suites by name, Alpha then Zeta, which differs from the order run 1 ran them in. The order of a run's top-level suites by name is also the rule of the code-unit scenario of `JsonOutputNodesSpec`, so two scenarios assert that rule. This scenario gives each run's `RunAssembly` the run's worker.

  On a built tree, the builder's input, not the run's assembly, would give each of these orders, so each of these steps would check nothing.

  Delete "A test that succeeded, then was aborted by its DistributedTestRunnerSuite, …". The failed scenario remains.

  Delete "A suite's tests are in declared order, not the order they ran", under [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 6. The `HumanReadableTreeSpec` scenario remains: both scenarios reach the rule through the run's assembly, and the `HumanReadableTreeSpec` scenario's steps state every check of the deleted scenario.

  These stay as the twins that the first analysis § 1.2 names for Mill scenarios:
  - `JsonOutputNodesSpec` "A failed test holds its outcome…";
  - `JsonOutputNodesSpec` "A canceled test holds its outcome…";
  - the code-unit scenario of `JsonOutputNodesSpec`;
  - `JsonOutputRunsSpec` "Every run node is kept, in order of number…";
  - `JsonOutputRunAndRootSpec` "A run node records how the run ended".
- **Depends on** CO-001, CO-006.
- **Source** Levels analysis § 2.3 (`JsonOutput`; `RecordedRun` and `RecordedExecution`, the outcome rules and `closingEvent`); first analysis § 2.3, S rows.

### CO-017 Move the JSON writer's programmer tests onto built trees

- **Subject** `C/JsonWriterSpec.scala`, every test under these headings, except the tests that CO-005, CO-018, CO-021, CO-025 and CO-027 delete:
  - "The JSON output's root";
  - "A module of the JSON output";
  - "The ScalaTest version the library gives";
  - "A run node of the JSON output";
  - "A test node in the JSON output";
  - "A scope node in the JSON output";
  - "A suite node in the JSON output";
  - "A message in the JSON output";
  - "A test node with messages or a throwable in the JSON output";
  - "A run node of a run aborted with a throwable";
  - "A throwable record in the JSON output".
- **Problem** Out of place. 62 of the spec's tests reach `JsonOutput` through `Consolidation`. Among them are the tests that call `recordOf`, which reads a throwable record from a fed run node.
- **End state** Move to `JsonOutput.rootNode` over a CO-001 root, and a throwable record over a built `DecodedThrowable`. The tests that read `schemaValidRoot` keep that read. "given a failure but no run", which the first analysis § 1.2 names as the twin of a Mill scenario, stays.

  A test's name stays unchanged unless the name states an event feed, a clock or an order of adding that a built root does not have. Rule 5 of [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules does not apply, because the tests that this entry moves are `AnyWordSpec` tests, not BDD scenarios. This entry renames four tests, each to state what it checks:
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
  - The root test's `buildTool`, `startedAt`, `endedAt` and `duration` repeat `C/JsonOutputRunAndRootSpec.scala` "The root always has the caller's build tool and times from the caller's clock, and a module has times only where the caller starts or ends it", which CO-025 splits. Its `scalaTestVersion` repeats `JsonWriterSpec` "The ScalaTest version the library gives". Its outcome, failures and output repeat `JsonOutputRunAndRootSpec` "Output and failures attached to the root are written on the root". Its `kind` repeats every test that reads `schemaValidRoot`, because `consolidated.schema.json` fixes the root's `kind` as `root`. Its empty `contents` holds no module and checks no rule. No other test checks the order of all the root's keys, or a value of `moduleSelectors` that holds a selector, so those checks stay.
  - `JsonWriterSpec` "given two runs with no worker" checks run numbers that `ConsolidatedModule.of` gives the built module. `C/JsonOutputRunsSpec.scala` "A run given no fork group has no forkGroup, and a module's runs given none are numbered in the order they are given…" makes the same call and checks the same numbers.
  - `JsonWriterSpec` "given a failure but no run" builds its modules already in order by name, so its order check reads back the builder's input. Sorting the modules is `Consolidation.root`'s rule, which the two scenarios that CO-027 names assert.
  - `JsonWriterSpec` "it is a StackDepth exception whose failed code's path is known" checks the whole throwable record of a `StackDepth` throwable whose path is known, as the And step of `C/JsonOutputNodesSpec.scala` "A failed test holds its outcome…" does.
  - `JsonWriterSpec` "it is sent in a scope" checks that a message in a node with no thread holds its thread's name. `JsonWriterSpec` "it carries a location and a throwable" "hold its values in a fixed order" checks the same rule for a message of a run node, which also has no thread.
  - Each check of `JsonWriterSpec` "it never started" repeats a check of a `JsonOutputNodesSpec` scenario.
  - `JsonWriterSpec` "it is pending" "take its end time from its ScopePending and its duration from its times" checks a built scope's end time and duration. A built node's end time and duration do not depend on its outcome, so the test checks what `JsonOutputNodesSpec` "A scope that closed holds its name, label, location and times, with no outcome or thread, and its test" checks. Before CO-017, the test was also the only test of the rule that a `ScopePending` closes its scope at its own time, which CO-003's test now asserts.
  - `JsonWriterSpec` "its run reported discovery starting but not completing" builds the same run as "its run reported no run-level event", whose check of the whole run node shows that the run node has no discovery. Before CO-017, the discovery test also asserted the rule of `RecordedRun.discovery`, which CO-003's test now asserts.

  The first analysis § 2.3, S rows, says `JsonOutputNodesSpec` "A pending scope holds the outcome pending" repeats a `JsonWriterSpec` value check. On the code it does not: no `JsonWriterSpec` test checks a scope's outcome value, and "it is pending" "hold its values in a fixed order" checks only the order of the scope's keys. The first analysis § 2.2 also calls three throwable scenarios duplicates. On the code they are not:
  - `JsonWriterSpec` "its cause has a cause, and it has two suppressed throwables" also asserts a cause's cause numbered before the suppressed throwables;
  - "A throwable whose cause chain loops back to it ends the loop with a ref" is a loop of two, which no unit test has;
  - "A throwable with no message has no message key…" is the only test of a throwable with no message.

  The three throwable scenarios stay.
- **End state** Delete. The remaining test of each deleted test or check is the one its Problem bullet names. The encoding rule's remaining test is "A message holding characters JSON must escape is written as valid UTF-8 and reads back unchanged", which MP-050 of [TEST-CHANGES-MILL-PLUGIN-SCENARIOS.md](TEST-CHANGES-MILL-PLUGIN-SCENARIOS.md) moves into this library's tests. The canceled rule's is `JsonOutputNodesSpec` "A canceled test holds its outcome, its closing event's message and its TestCanceledException", which is now the twin of the Mill scenario that the first analysis § 1.2 pairs with the deleted `JsonWriterSpec` test. `JsonWriterSpec` "it never started" checks three rules. Each keeps one `JsonOutputNodesSpec` scenario:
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
- **End state** Delete. The `JsonOutputNodesSpec` scenario, which CO-016 moves onto CO-006's helper, remains. The first analysis § 1.2 names the deleted scenario as the twin of a Mill scenario; that Mill scenario's twin is now the `JsonOutputNodesSpec` scenario.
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

- **Subject** The scenarios that assert that a test or scope open when its suite aborts is aborted:
  - `C/HumanReadableOutcomeSpec.scala` "A test open when its suite aborted shows `*** ABORTED ***`, in red", "A scope open when its suite aborted shows its label in green and `*** ABORTED ***` in red" and "A scope open when its suite aborted shows each line of its label in green, and `*** ABORTED ***` on the last";
  - `C/HumanReadableCollapseSpec.scala` "A scope open when its suite aborted, with no started children, collapses inside a suite that partly ran";
  - `C/HumanReadableSummaryLineSpec.scala` "A run that aborts while a suite and a test are open";
  - `C/JsonOutputRunAndRootSpec.scala` "A test open when its suite aborts is aborted, ended by the suite's abort, with no message of its own" and "A scope open when its suite aborts is aborted".
- **Problem** Duplicate. One defect in `RecordedExecution.scopeOutcome` or `testOutcome`, or in `TreeAssembler.outcomeOf`, fails all seven.
- **End state** Delete `JsonOutputRunAndRootSpec` "A scope open when its suite aborts is aborted", whose rule is the second `HumanReadableOutcomeSpec` scenario's. The rule's remaining tests are the first two `HumanReadableOutcomeSpec` scenarios, on CO-006's helper. CO-007, CO-012 and CO-016 move the other four onto built trees, where the aborted node is given, so they no longer assert the rule.
- **Depends on** CO-006, CO-007, CO-012, CO-016.
- **Source** Levels analysis § 2.2, "One defect fails many tests".

## Consolidation and RunFeed

### CO-023 Move the module-flag scenarios onto a stubbed tree assembler, and reword the not-run scenario's title

- **Subject** The scenarios that feed run events to reach `Consolidation.hasTestResult`, `modulesFailingTheTestCommand` or `hasEndedAbnormally`:
  - `C/ModuleTestResultSpec.scala`, every scenario except "A read waits while another thread holds the consolidation's lock, and answers after the consolidation is written" (CO-024);
  - `C/ModulesFailingTheTestCommandSpec.scala`, "A module whose run completed and whose test succeeded does not fail the test command", "A run that completed and reports $testEnding makes its module fail the test command" (×2), "A suite that aborts inside a completed run makes its module fail the test command", "A test not run inside a completed run makes its module fail the test command once the run's event stream ends", "A run whose runEnded event records it as $outcome makes its module fail the test command" (×2) and "A run whose event stream ends without its runEnded event makes its module fail the test command";
  - `C/ModuleEndedAbnormallySpec.scala`, "A module whose run completed has not ended abnormally, though one of its tests failed", "…though one of its suites aborted", "A run whose runEnded event records it as $outcome ends its module abnormally before the run's event stream ends" (×2) and "A run whose event stream ends without its runEnded event ends its module abnormally and no other".
- **Problem** Out of place, and wrong wording. They run the real `TreeAssembler` to reach `RunFeed.add`'s decision, `RunFeed.endEventStream` and the three flags. The first analysis § 10 says these three methods are tested only by BDD scenarios. On the code, that holds for `hasTestResult` only: 9 scenarios of the other two already run with no run event (levels analysis, Short answer finding 1). The words "once the run's event stream ends" in the title "A test not run inside a completed run makes its module fail the test command once the run's event stream ends" claim a check that no step of that scenario makes. That claim is an essential error under [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 5.
- **End state** Move to `Consolidation` built through its package-private constructor with `newRun = RunAssembly(_, _, _ => tree)`, where the tree is a CO-001 tree holding the nodes the scenario names, and events from `RunEvent.of`. Retitle the not-run scenario "A test not run inside a completed run makes its module fail the test command". No other wording changes. These are the tests of `RunFeed.add` and `endEventStream`. The And steps of three `ModuleTestResultSpec` scenarios check an outcome that the built tree gives. Each outcome's assembly rule keeps one test, moved by CO-006:
  - "A suite that the consolidation reports as not run…": `C/HumanReadableTreeSpec.scala` "A suite that never started follows the executions of the suites that share its name".
  - "A test that its suite's structure marks ignored…": `C/HumanReadableOutcomeSpec.scala` "A marked test with no execution, in a suite that completed, shows as ignored rather than 'not run'".
  - "A run that aborts while a test is running…": `C/HumanReadableRunSpec.scala` "A run aborted by a test's fatal error shows its open nodes aborted, and its abort last under the run's line".

  Of the moved scenarios, these stay as the twins that the first analysis § 1.2 names for Mill scenarios: `ModuleTestResultSpec` "A run that reports a suite as aborted gives its module a test result", and `ModulesFailingTheTestCommandSpec` "A run that completed and reports $testEnding makes its module fail the test command".
- **Depends on** CO-001, CO-006.
- **Source** Levels analysis § 2.3 (`Consolidation` and `RunFeed`; `RunAssembly.reportsFailure`, `reportsTestResult` and `endsRunAbnormally`; `AssembledEventStream.endsItsModuleAbnormally` and `failsTestCommand`) and § 3; first analysis § 10.

### CO-024 Delete the second scenario of a read blocked by the lock

- **Subject** `C/ModuleTestResultSpec.scala`, "A read waits while another thread holds the consolidation's lock, and answers after the consolidation is written".
- **Problem** Duplicate. `C/ModuleEndedAbnormallySpec.scala` "A read waits while another thread holds the consolidation's lock, and answers after the consolidation is written" asserts the same rule, that a read takes the lock that `write` holds, for another read, also with a thread and a 10 s `eventually`.
- **End state** Delete. The `ModuleEndedAbnormallySpec` scenario remains.
- **Source** First analysis § 10, Consolidation methods with no unit test.

### CO-025 Delete the programmer tests that consolidation scenarios repeat, and split the test of a refused end and the scenario of the root's and a module's times

- **Subject**
  - `C/ConsolidationSpec.scala`, "be open and failed" under "given a run with a test that failed", "given a run with a test that was cancelled", "given a run with a suite that aborted", "given a process that ended before any run existed in it" and "given a failure attached to a module".
  - `C/ConsolidationSpec.scala`, "ended with nothing failed" "be ended".
  - `C/ConsolidationSpec.scala`, "started" "take its start time from its clock" and "ended" "take its end time from its clock".
  - `C/ConsolidationSpec.scala`, "ended while a run's event stream is being fed" "be refused, staying open".
  - `C/JsonWriterSpec.scala`, "given a run but neither started nor ended" "have no start time, end time or duration".
  - `C/JsonOutputRunAndRootSpec.scala`, "The root always has the caller's build tool and times from the caller's clock, and a module has times only where the caller starts or ends it".
- **Problem** Duplicate, and wrong wording. Each `ConsolidationSpec` and `JsonWriterSpec` test that this entry deletes asserts the rule of one of these scenarios:
  - the state checks of `C/ModulesFailingTheTestCommandSpec.scala` "A run that completed and reports $testEnding…" (×2), "A suite that aborts inside a completed run…", "A process of a module that ended before any run existed in it…" and "A failure attached to a module…";
  - `C/HumanReadableRunSpec.scala` "A run that ends completed leaves the state ended";
  - `C/JsonOutputRunAndRootSpec.scala` "The root always has the caller's build tool and times from the caller's clock, and a module has times only where the caller starts or ends it".

  This entry deletes one check of `ConsolidationSpec` "ended while a run's event stream is being fed": its check of a later end, which asserts the rule of `HumanReadableRunSpec` "A run that ends completed leaves the state ended". The test's refusal check also asserts a rule that no scenario states: the refusal's message names the module whose run's event stream has not ended. `C/LibraryWithoutMillSpec.scala` "A completed run whose event stream is held open" states the refusal, and that scenario's automation checks only that ending throws an `IllegalStateException`. Rule 7 of [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules therefore does not delete the refusal check, and the refusal check stays as the one test of the message under rule 9. The refusal check checks the exception's type only to read the message, and the `LibraryWithoutMillSpec` scenario remains the test of the refusal.

  The first analysis § 2.2 pairs `HumanReadableRunSpec` "A run whose event stream ends without its runEnded event leaves the state ended and failed" with a `ConsolidationSpec` test. On the code, no `ConsolidationSpec` test asserts that state, so this entry deletes no test for that scenario. CO-035 deletes that `HumanReadableRunSpec` scenario.

  The `JsonOutputRunAndRootSpec` scenario has three wording errors. Each of the three is an essential error under [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 5:
  - The title's clause "a module has times only where the caller starts or ends it" claims that a module the caller starts or ends has times, but no step of the scenario checks such a module.
  - The scenario states two rules: the root's build tool and times, and a module's lack of times.
  - The scenario's When step "the consolidation ends when the clock reads 1600 milliseconds after the epoch, and the library writes the JSON output" joins two events.
- **End state** Delete the `ConsolidationSpec` and `JsonWriterSpec` tests above, except "ended while a run's event stream is being fed". Delete that test's check of a later end, and split the test into two tests under the same heading. Each of the two tests asserts one rule: the state after a refused end, and the refusal's message.
  - "stay open" checks that the state stays open after the refused end. No other test asserts that a refused end leaves the state open.
  - "be refused, naming the run's module" checks that an end called from within the `feedEventStream` of a run under `core.test` throws an `IllegalStateException` with the message "the event stream of a run under core.test has not ended".

  The scenarios in the Problem's list remain, except that the `JsonOutputRunAndRootSpec` scenario is split into these two scenarios:
  - "The root always has the caller's build tool and times from the caller's clock" keeps the Given "a consolidation started with the build tool Mill 1.3.1, when the caller's clock reads 1000 milliseconds after the epoch". It drops the step "a run fed directly to the library whose events are runStarted, RunStarting, RunCompleted and runEnded marking the run completed". Its When step "the consolidation ends when the clock reads 1600 milliseconds after the epoch, and the library writes the JSON output" becomes "the consolidation ends when the clock reads 1600 milliseconds after the epoch". Its Then step "the root holds the build tool, startedAt 1000, endedAt 1600 and duration 600" becomes "the JSON output's root holds the build tool, startedAt 1000, endedAt 1600 and duration 600".
  - "A module that the caller neither starts nor ends has no times" has the Given "a run fed directly to the library whose events are runStarted, RunStarting, RunCompleted and runEnded marking the run completed". The old scenario's step "the module, which the caller neither started nor ended, has no startedAt, endedAt or duration key" becomes two steps: the And step "the caller neither started nor ended the run's module" and the Then step "the JSON output's module has no startedAt, endedAt or duration key". The new scenario's When step is "the consolidation ends".

  No other step or name changes. The first analysis § 1.2 names `ConsolidationSpec` "given a run with a test that failed" and `ModulesFailingTheTestCommandSpec` "A run that completed and reports $testEnding…" as the twins of a Mill scenario. The `ModulesFailingTheTestCommandSpec` scenario stays (CO-023).
- **Source** First analysis § 2.2, rows `C/HumanReadableRunSpec.scala:551`, `:572`, and § 2.3, S rows (state checks). The code, for the `JsonOutputRunAndRootSpec` scenario's wording and for the checks of "ended while a run's event stream is being fed".

### CO-036 Delete the tests of writing a consolidation before it has ended, and reword the `LibraryWithoutMillSpec` steps of ending and writing

- **Subject**
  - `C/LibraryWithoutMillSpec.scala`, "A completed run whose event stream is held open": the And step "refuses to write the human-readable output", with its checks that writing throws and writes no line, and the scenario's When step.
  - `C/LibraryWithoutMillSpec.scala`, "A completed run whose event stream has ended": the When step.
  - `C/ConsolidationSpec.scala`, "written before it has ended" "be refused, writing nothing".
- **Problem** Rule held by the types, and wrong wording.
  - The held-open scenario states two rules. Its Then step "the library refuses to end the consolidation" states that the library refuses an end while a run's event stream is held open. Its And step "refuses to write the human-readable output" states that the library refuses a write before the consolidation has ended. The held-open scenario's And step and the `ConsolidationSpec` test each call `Consolidation.write` on a consolidation that has not ended, and assert that the write is refused and writes nothing. The change of the library's API in [SPECIFICATION.md](SPECIFICATION.md) § Scope makes `Consolidation.write` package-private, so only code in the library's package can call it. The library's public types therefore hold the rule of the refused write, and that rule needs no scenario of its own.
  - In the held-open scenario, the When step "every event has been fed and the event stream is held open" states context, not an event. No step of the held-open scenario states the end whose refusal the Then step "the library refuses to end the consolidation" checks.
  - In the ended scenario, the When step "the caller ends the consolidation and writes it" joins two actions.

  Each of the three wording errors above is an essential error under [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 5.
- **End state** Delete the held-open scenario's And step "refuses to write the human-readable output" with its checks, and delete the `ConsolidationSpec` test. `EndedConsolidation` holds the rule that only an ended consolidation can be written. Reword the two scenarios as follows, keeping each scenario's rule:
  - In the held-open scenario, the When step "every event has been fed and the event stream is held open" becomes an And step with the same words, after the Given step "an event log of a completed run". Add the When step "the caller ends the consolidation" after that And step. The Then step "the library refuses to end the consolidation" checks that the caller's end throws an `IllegalStateException`.
  - In the ended scenario, the When step "the caller ends the consolidation and writes it" becomes two steps: the And step "the caller has ended the consolidation" and the When step "the caller writes the consolidation".

  No other step or name of either scenario changes.
- **Source** First analysis § 2.3, S rows (output before `end()`). The code, for the change of `Consolidation.write` and for the two scenarios' wording.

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
  - A test that is not run fails the consolidation state: `C/ModulesFailingTheTestCommandSpec.scala` "A test not run inside a completed run makes its module fail the test command", on CO-023's built tree.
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
- **End state** Refactor, with R7. `eventLogOfFrameworkRun` calls R7's `private[scalatest]` overload of `Framework.runner` with `_ => Some(TestEventLogEmitter.appendingTo(buffer))`, the buffer holding the run's start first, and decodes the buffer. Scenario wording is unchanged, apart from the `Given` that CO-030 rewords. The real file is K:event-log-file's concern. EM-036 of [TEST-CHANGES-EMITTER-LAUNCHES.md](TEST-CHANGES-EMITTER-LAUNCHES.md) keeps that seam's tests.
- **Depends on** EM-001.
- **Source** First analysis § 2.3 (S\* rows), § 5.2 (K:event-log-file) and § 6 (R7); emitter analysis § 3 (`Framework.runner`).

### CO-030 Delete the registration-change scenario with no nested suite, and reword the kept scenario's Given and the Feature's name

- **Subject** `C/ChangedRegistrationOrderSpec.scala`: the scenario "A test that later instances no longer register comes after the test that replaces it, in a suite with no nested suites"; the first `Given` of "…in a suite with two nested suites"; and the name of the Feature "A suite's scopes and tests keep the same order whether or not it has nested suites".
- **Problem** Duplicate, and wrong wording. `C/HumanReadableExecutionSpec.scala` "A test that ran but the last registration lacks keeps its place, after the test the last registration holds there" states the rule of the scenario with no nested suite. With no nested suite, `SuiteSortingReporter` reorders nothing, so the real `Framework` run adds no event order that the scenario's hand-written events lack. The first `Given` of "…in a suite with two nested suites" names its suite only as "the same suite", the suite of the scenario with no nested suite. Deleting that scenario leaves two wording errors: the kept scenario's first `Given` names a suite that no step states, and the Feature's name claims an order for a suite without nested suites, though every scenario left in the Feature has nested suites and none has a scope. Both wording errors are essential errors under [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 5.
- **End state** Delete the scenario with no nested suite. The `HumanReadableExecutionSpec` scenario, moved by CO-006, remains, and "…in a suite with two nested suites" keeps the `Framework` run of this feature. Reword the first `Given` of "…in a suite with two nested suites" from "the same suite, with nested suites FirstNestedSuite and SecondNestedSuite" to "a suite mixing in OneInstancePerTest that registers tests a and b, and whose instances built after a has run register c in place of a, with nested suites FirstNestedSuite and SecondNestedSuite". Rename the Feature from "A suite's scopes and tests keep the same order whether or not it has nested suites" to "A suite's nested suites do not change the order of its tests". No other step or name changes.
- **Depends on** CO-006.
- **Source** First analysis § 2.3, S\* rows (`C/ChangedRegistrationOrderSpec.scala:18`).

### CO-031 Share one run between the two dropped-test scenarios

- **Subject** `C/ChangedRegistrationOrderSpec.scala`, "The human-readable output shows the nested suites before a test that only a further structure holds" and "The JSON output holds the nested suites before a test that only a further structure holds".
- **Problem** Repeated setup. Both run the same `Framework` run through `eventLogOfSuiteWhoseFirstStructureHasNoTest`.
- **End state** Share setup: the event log is a `lazy val` of the spec, read by both scenarios. The `Given` steps stay in each scenario.
- **Depends on** CO-029.
- **Source** First analysis § 2.3, S\* rows, and § 8 item 7.
