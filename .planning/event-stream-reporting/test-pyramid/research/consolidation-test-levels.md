# At what level does the consolidation library test its code?

## Short answer

**The pyramid here is not inverted towards integration: it bulges at the module level.** The BDD specs and the `AnyWordSpec` suites run at the same level. Both feed events through `Consolidation`'s public API, with every internal class real, and read the writers' output.

| Level | Testcases | Share | Recorded s | BDD | Programmer |
|---|---|---|---|---|---|
| Unit | 89 | 19.5% | 1.07 | 9 | 80 |
| Module | 351 | 77.0% | 8.69 | 269 | 82 |
| Integration | 16 | 3.5% | 4.11 | 10 | 6 |
| Contract | 0 | 0% | 0 | 0 | 0 |
| **Total** | **456** | | **13.87** | **288** | **168** |

The ratio of unit to module to integration is about 1 : 3.9 : 0.18. Every file in `dotty/consolidation` is new in `main...HEAD`, so the area as a whole is the branch, and there is no earlier code to compare it with.

Flagged production units, by kind:

| Kind | Count | Units |
|---|---|---|
| No unit test; their rules are tested only at module level | 4 | `TreeAssembler`, `HumanReadableOutput`, `SummaryCounts`/`SummaryLine`, `FilteringCharacter` |
| No unit test; thin adapters tested only at module level | 3 | `HumanReadableWriter`, `JsonWriter`, `EndedRun` |
| Have unit tests, but only module tests reach their significant branches | 4 | `Consolidation` with `RunFeed`, `RunAssembly` with the `Assembled*` types, `RecordedRun` with `RecordedExecution`, `JsonOutput` |
| Tested only by integration tests | 0 | |
| No test at all | 0 | One dead method: `TimeRange.start` (`CM/TimeRange.scala:9`) |
| A Mill or os-lib type, a static call, the clock, `System.*`, the file system, a process or a thread keeps a unit test out | 0 | |

The findings that matter for fixing the pyramid:

1. **Style is not level.** 82 of the 168 programmer tests are module tests: 20 in `C/ConsolidationSpec.scala` and 62 in `C/JsonWriterSpec.scala`. Rewriting the BDD specs as `AnyWordSpec` would move nothing down. The first analysis's § 10 says some `Consolidation` methods, the human-readable writer and `TreeAssembler` are "tested only by BDD specs". On level, that is true of `hasTestResult`, the human-readable writer and `TreeAssembler`. It is not true of `modulesFailingTheTestCommand` and `hasEndedAbnormally`: 9 of their BDD scenarios already run at unit level (§ 2.2).
2. **The rules sit in four internal units that no test calls directly:** `TreeAssembler`, `RecordedRun`/`RecordedExecution`, `HumanReadableOutput` and `SummaryCounts`. Tests reach them only through the writers' text. So one rule is asserted many times, through both writers. For example, "a node open when its suite aborts is aborted" is asserted in 7 scenarios across 4 specs. That breaks "one defect must fail one test" (`bdd/automation.md` § Programmer Tests Run First).
3. **Nothing blocks the unit tests.** Every flagged unit is a pure function of case-class values, and the seams already exist: `TreeAssembler.topLevelSuitesOf(RecordedRun)`, `RecordedRun.empty.added`, `new HumanReadableOutput(root, …).lines`, `SummaryLine.of(runs)`, `JsonOutput.rootNode(root)`, `Consolidation`'s `newRun` and `now`, and `RunAssembly`'s `assembleTopLevelSuites`. The obstacle is test data: no builder makes an `AssembledNode` tree or a `ConsolidatedRoot`. That builder is the one change that unlocks the rest. None of R1–R6 or R8–R10 applies here. R7 applies only to the 6 `Framework` rows.
4. **The 16 integration tests cost little.** They take 4.1 s, mostly the loading of classes and the schema library. 6 run the fork's `Framework` with a temp file (first analysis § 2.3, S\* after R7). 10 read checked-in Mill plugin documents from disk. Moving them saves almost no time.

## Method

Path prefixes:

- `C/` is `dotty/consolidation/src/test/scala/org/scalatest/consolidation/`.
- `CM/` is `dotty/consolidation/src/main/scala/org/scalatest/consolidation/`.

Times come from `dotty/consolidation/target/test-reports/TEST-*.xml`, from a run of `sbt scalatestConsolidation/test` at `7ac247174` on 2026-11-30 at 13:25. All 456 tests passed. The reports already there were older than `18535d0ce`, which changed 18 test files, so the area's tests were run again. Six reports of test classes that no longer exist, all dated before 13:25, are excluded: `HumanReadableOutputsSpec`, `JsonOutputSpec`, `JsonOutputWriterSpec`, `ModuleFailedSpec`, `ProbeChunkSpec` and `TestClassNameSpec`. Each testcase name is distinct (456 of 456). The first analysis's 445 tests and 12.0 s come from an earlier run (its § 2).

Each test was classified by what it calls, by reading the test helpers:

- `C/ConsolidatedRuns.scala:168-191` (`started`, `outputAfter`, `consolidateInto`, `endAfter`) and `:65-71` (`addAll`, which builds events in memory with `dotty/common-test`'s `TestRunBuilder`).
- `C/JsonOutputs.scala:73` (`jsonOutputAfter`) and `:38` (`schemaValidRoot`).
- `C/EmittedRuns.scala:23-39` (`eventLogOfFrameworkRun`).
- `C/MillPluginDocuments.scala:16-29`.

The levels were applied as follows:

- **Unit.** One class with plain-value collaborators. This includes `Consolidation` given no run events: attachments, state, refusals and the lock.
- **Module.** The test goes through `Consolidation.start` → `addRun` → `end` → `write`, so the real `RunFeed`, `RunAssembly`, `RecordedRun`, `TreeAssembler`, `ConsolidatedModule` and writers all run.
- **Integration.** The test runs `Framework` with a temp event-log file, or reads a checked-in file. The `schemaValid*` helpers read `consolidated.schema.json` through `MillPluginDocuments`, once per JVM.

The build configures no coverage tool (`project/plugins.sbt`), so "lowest level that exercises a unit" was found by reading which tests call which unit.

## 1. Shape

### 1.1 By spec

Programmer tests (`AnyWordSpec`):

| Spec | Unit | Module | Integration | s |
|---|---|---|---|---|
| `AppendableChunkedWriterSpec` | 13 | | | 0.063 |
| `ConsolidatedModuleSpec` | 6 | | | 0.002 |
| `ConsolidationSpec` | 21 | 20 | | 0.605 |
| `FailureEndingSpec` | 3 | | | 0.001 |
| `GuardedByConsolidationSpec` | 3 | | | 0.111 |
| `JsonEncodingSpec` (tests core's `org.scalatest.events.JsonWriter`) | 7 | | | 0.128 |
| `JsonWriterSpec` | 2 | 62 | 6 | 1.671 |
| `NodeEventSpec` | 3 | | | 0.065 |
| `ProvidedMessageSpec` | 4 | | | 0.000 |
| `RunAssemblySpec` | 2 | | | 0.232 |
| `RunnerArgumentSpec` | 2 | | | 0.034 |
| `ScalaTestArgumentSpec` | 8 | | | 0.071 |
| `WorkerSpec` | 4 | | | 0.019 |
| `events/ConsolidationTestSupportSpec` (tests test support) | 2 | | | 0.093 |

BDD (`AnyFeatureSpec` with `GivenWhenThen`):

| Spec | Unit | Module | Integration | s |
|---|---|---|---|---|
| `HumanReadable*Spec` (12 specs) | | 200 | | 3.754 |
| `JsonOutputNodesSpec`, `JsonOutputRunsSpec`, `JsonOutputEncodingSpec` | | 25 | | 1.843 |
| `JsonOutputFedDirectlySpec` | | 7 | 1 | 0.744 |
| `ConsolidatedWritersSpec`, `LibraryWithoutMillSpec` | | 9 | | 1.108 |
| `ModuleTestResultSpec` | | 15 | | 0.690 |
| `ModulesFailingTheTestCommandSpec` | 5 | 8 | | 0.021 |
| `ModuleEndedAbnormallySpec` | 4 | 5 | | 0.054 |
| `ChangedRegistrationOrderSpec`, `EmittedRunSpec` | | | 6 | 1.112 |
| `MillPluginDocumentationSpec` | | | 3 | 1.450 |

The tests in mixed specs:

- `C/ConsolidationSpec.scala` unit: `:30`, `:36`, `:113`, `:121`, `:129`, `:137`, `:145-159` (×3), `:170-182` (×2), `:184`, `:226`, `:341-354` (×2), `:356`, `:390-427` (×5, `RunEvent`). The other 20 feed run events or read a writer's output.
- `C/JsonWriterSpec.scala` unit: `:131`, `:139`, which hand-build a `ConsolidatedRoot`. Integration, through `schemaValid*`: `:159`, `:244`, `:274`, `:281`, `:294`, `:305`.
- `C/JsonOutputFedDirectlySpec.scala` integration: `:146`.
- `C/ModulesFailingTheTestCommandSpec.scala` unit: `:94`, `:103`, `:112`, `:123`, `:134`.
- `C/ModuleEndedAbnormallySpec.scala` unit: `:48`, `:61`, `:104`, `:117` (a thread and a stub writer).

### 1.2 Time does not separate the levels

Of the 13.87 s, 8.43 s is the first testcase of each suite, which pays for class loading. Without those testcases:

| Level | Testcases | s | Median ms |
|---|---|---|---|
| Unit | 76 | 0.40 | 1 |
| Module | 329 | 3.35 | 2 |
| Integration | 13 | 1.69 | 12 |

The slowest testcase after the first of its suite, `C/JsonWriterSpec.scala:159` (0.815 s), is the first to load the JSON schema library.

## 2. Coverage of new production units

### 2.1 Lowest level per unit

| Unit | Lowest level | Tests at that level | Flag |
|---|---|---|---|
| `AppendableChunkedWriter` | Unit | `C/AppendableChunkedWriterSpec.scala` | |
| `Consolidation`, `RunFeed` | Unit | `C/ConsolidationSpec.scala` (21), BDD unit rows (9) | Branches at module level only (§ 2.3) |
| `EndedRun` (`CM/Consolidation.scala:355-364`) | Module | `C/HumanReadableModuleRunsSpec.scala:35`, `:58`, `:147`, `:183` | No unit test; thin |
| `GuardedByConsolidation` | Unit | `C/GuardedByConsolidationSpec.scala` | |
| `ConsolidationState` | Unit | `C/ConsolidationSpec.scala` | |
| `ConsolidatedModule.of` | Unit | `C/ConsolidatedModuleSpec.scala` | |
| `RunAssembly`, `AssembledEventStream`, `AssembledRun`, `AssembledNode`, `AssembledExecution`, `RunClosing`, `RunDiscovery` | Unit | `C/RunAssemblySpec.scala` (2), `C/ConsolidatedModuleSpec.scala` (`numberingOrder`) | Branches at module level only (§ 2.3) |
| `RecordedRun`, `RecordedExecution`, `ReceivedMessage` | Unit | `C/RunAssemblySpec.scala:43` (structure names and outcome only) | Rules at module level only (§ 2.3) |
| `TreeAssembler` | Module | `HumanReadableTree`, `Execution`, `Outcome`, `Collapse`, `SummaryLine`; `JsonOutputNodesSpec`; `JsonWriterSpec:722` | **No unit test** (§ 2.2) |
| `HumanReadableOutput`, `Segment`, `OutputLine` | Module | 200 `HumanReadable*Spec` scenarios; `C/ConsolidationSpec.scala:365`, `:377`; `C/JsonWriterSpec.scala:68` | **No unit test** (§ 2.2) |
| `SummaryCounts`, `SummaryLine` | Module | `C/HumanReadableSummaryLineSpec.scala`; the summary-line steps of other `HumanReadable*Spec` scenarios | **No unit test**; asserted only in BDD |
| `FilteringCharacter` | Module | `C/HumanReadableFilteringSpec.scala` (47) | **No unit test**; only BDD |
| `HumanReadableWriter` | Module | every human-readable test | No unit test; thin |
| `JsonOutput` | Unit | `C/JsonWriterSpec.scala:131`, `:139` (root times only) | Branches at module level only (§ 2.3) |
| `JsonWriter` | Module | `C/JsonWriterSpec.scala:87` (chunks, through `Consolidation`) | No unit test; thin |
| `RunEvent`, `Pid`, `RunProcess` | Unit | `C/ConsolidationSpec.scala:390-427` | |
| `FailureEnding`, `NodeEvent`, `ProvidedMessage` | Unit | their specs | |
| `RunnerArgument`, `ScalaTestArgument` | Unit | their specs | |
| `ForkGroup`, `WorkerIndex`, `CountedFromZero`, `Worker` | Unit | `C/WorkerSpec.scala` | |
| `TimeRange` | Unit | `C/JsonWriterSpec.scala:131`, `:139` | `start` (`CM/TimeRange.scala:9`) has no caller and no test |
| `Attachments`, `BuildTool`, `ModuleSelector`, `JsonValues`, `NodeKind`, `FormattingCharacter`, `CapturedLine`, `ModuleName`, `ExecutionIndex`, `RunNumber`, `StartOrder`, `ConsolidatedRoot` | Module | through `Consolidation` and the writers | Data or one-line mappings; not flagged |

### 2.2 Units with no unit test

- **`TreeAssembler`** (`CM/TreeAssembler.scala:18-198`). Its rules:
  - attributing a test that a later instance registers again (`:51-58`, `:185-189`)
  - the order of children (`:62-71`), including dropped tests (`:73-75`) and further runs of a placed suite (`:191-197`)
  - top-level suites ordered by name, then by start (`:108-113`)
  - which parent execution an execution sits under (`:94-99`, `:115-125`)
  - outcomes (`:160-175`) and abort times (`:177-178`)

  `C/RunAssemblySpec.scala:35-38` replaces `TreeAssembler` with a stub, so no test calls it alone. Its rules are asserted through rendered text, in the human-readable specs, and again through JSON, in `C/JsonOutputNodesSpec.scala` and `C/JsonWriterSpec.scala:722`. The first analysis's D rows in § 2.2 are some of these twins.
- **`HumanReadableOutput`** (`CM/HumanReadableOutput.scala:38-375`). Its rules:
  - which run lines show (`:65-68`)
  - filtering, including keeping a named node as a header (`:124-147`)
  - placing messages among children (`:162-169`)
  - the collapse count line (`:180-189`)
  - the lines for an empty message with no throwable message, where core's `StringReporter` throws (`:302-311`)
  - the depth of frame lines (`:341-348`)
  - dropping trailing empty lines (`:356-361`)

  Every test reaches it through `Consolidation.write` and `HumanReadableWriter`.
- **`SummaryCounts`** (`CM/SummaryLine.scala:44-56`). Its rules: a suite with no outcome counts as completed, a suite that did not run is expected but not completed, and a scope counts nothing. Only `C/HumanReadableSummaryLineSpec.scala` (6 BDD scenarios) and summary-line steps in other BDD scenarios assert them.
- **`FilteringCharacter`** (`CM/FilteringCharacter.scala:34-61`). Only `C/HumanReadableFilteringSpec.scala` (47 BDD scenarios) reaches it. Its tests also exercise `HumanReadableOutput.nodeLines`'s header and omission rules, which fall under the `HumanReadableOutput` row above.
- **Thin adapters.**
  - `HumanReadableWriter` (`CM/HumanReadableWriter.scala:3-16`) maps `d` and `w` to flags.
  - `JsonWriter` (`CM/JsonWriter.scala:6-15`) writes chunks and flushes.
  - `EndedRun.addAssignedTestClasses` (`CM/Consolidation.scala:363`).

  Each needs at most one unit test.

One defect fails many tests. Take the rule that a test or scope open when its suite aborts is aborted (`CM/TreeAssembler.scala:172-174`; `CM/RunAssembly.scala:83-84`, `:93`, `:104`). It is asserted at:

- `C/HumanReadableOutcomeSpec.scala:161`, `:179`, `:254`
- `C/HumanReadableCollapseSpec.scala:95`
- `C/HumanReadableSummaryLineSpec.scala:63`
- `C/JsonOutputFedDirectlySpec.scala:71`, `:104`

No test asserts it on its own.

### 2.3 Units with unit tests whose significant branches only module tests reach

- **`Consolidation` and `RunFeed`** (`CM/Consolidation.scala`). Unit tests cover state, attachments, refusals, writing before the end, and the lock. Only module tests reach:
  - the decision in `RunFeed.add` (`:299-309`): an abnormal run end ends the module abnormally, a node failure fails the test command, and a test result is recorded
  - `RunFeed.endEventStream` (`:323-336`)
  - `hasTestResult` (`:38-41`): all 15 scenarios in `C/ModuleTestResultSpec.scala` feed run events
  - `root`'s union of module keys and sort by name (`:205-219`), read through JSON at `C/JsonWriterSpec.scala:185`, `:281`
  - module and root times from the clock (`:21`, `:165`, `:171`, `:186`), read through JSON at `C/ConsolidationSpec.scala:251-339`
- **`RunAssembly` and the `Assembled*` types** (`CM/RunAssembly.scala`). The unit tests cover only the injected tree assembler. Only module tests reach:
  - `reportsFailure`, `reportsTestResult` and `endsRunAbnormally` (`:323-341`), and `runMessageOf` (`:343-347`)
  - `AssembledEventStream.endsItsModuleAbnormally` and `failsTestCommand` (`:262-265`)
  - `AssembledRun.ranNoneOfItsAssignedTestClasses` (`:276-277`)
  - `AssembledNode.duration`, `reportedDuration`, `threadName` and `eventLocation` (`:179-208`)
  - `AssembledExecution.isCollapsed` (`:141-142`)
  - `RunClosing.of` (`:215-222`)
- **`RecordedRun` and `RecordedExecution`.** Only module tests reach:
  - the outcome rules `suiteOutcome`, `scopeOutcome` and `testOutcome` (`CM/RunAssembly.scala:81-104`)
  - `closingEvent`'s preference for `SuiteAborted` (`:70-73`)
  - `ReceivedMessage.placedAmong` (`:47-51`)
  - `withStructure`'s first position and latest registration (`CM/RecordedRun.scala:46-62`)
  - re-parenting (`:64-72`)
  - the execution path (`:112-127`)
  - `childrenStartedIn` (`:129-134`)
- **`JsonOutput`** (`CM/JsonOutput.scala`). The unit tests cover root times only. Only module tests reach:
  - the run node (`:69-93`) and the node (`:95-118`)
  - a suite's shared-file location (`:136-145`)
  - throwable records, with refs for a repeated or cyclic throwable (`:213-259`)
  - `fileField` (`:169-172`)

### 2.4 The integration rows

- **`Framework` runs (6).** `C/EmittedRunSpec.scala:11`, and `C/ChangedRegistrationOrderSpec.scala:18`, `:39`, `:63`, `:95`, `:110`, run through `C/EmittedRuns.scala:23-39`. They reach no consolidation unit that module tests miss. What they add is the fork's real event order and real UTF-8 bytes. The first analysis's § 2.3 and § 6 (R7) cover them.
- **Reads of checked-in files (10).** `C/MillPluginDocumentationSpec.scala:99`, `:108` and `:116` read Mill plugin documents through `C/MillPluginDocuments.scala:29`. The 7 `schemaValid*` rows in § 1.1 read the schema once per JVM (`:26`). They reach the same production code as the module rows. Their only boundary is the directory that `repository.properties` names (`:16-24`).

## 3. Testability of the flagged units

No flagged unit takes a Mill or os-lib type, reads `System.*`, touches the file system, or starts a process or thread. The clock and the writers are injected functions. The static calls are pure:

- `RunAssembly.reportsFailure` and its siblings, on `TestEventLogEvent`.
- Core's `StringReporter` and `Resources`, called from `HumanReadableOutput`. Their output is the ScalaTest 3.2.20 text that the output must match, so they are not a seam to cut.

| Unit | Injection point for a unit test | Missing today |
|---|---|---|
| `TreeAssembler` | `TreeAssembler.topLevelSuitesOf(run: RecordedRun)` (`CM/TreeAssembler.scala:183`). Build the `RecordedRun` with `RecordedRun.empty.added(event)` from `TestRunBuilder` events, as `C/RunAssemblySpec.scala:35-38` does for `RunAssembly`. | Nothing |
| `RecordedRun`, `RecordedExecution` | `RecordedRun.empty.added` (`CM/RecordedRun.scala:27`). `RecordedExecution` is a case class (`CM/RunAssembly.scala:54`). | Nothing |
| `HumanReadableOutput` | `new HumanReadableOutput(root, showsDurations, filteringCharacters).lines` (`CM/HumanReadableOutput.scala:38`, `:50`) | A builder of `ConsolidatedRoot` and `AssembledNode` trees. `AssembledExecution` has 8 positional fields and `StructureNode` needs a `NodeId` (see `C/RunAssemblySpec.scala:28-33`). |
| `SummaryCounts`, `SummaryLine` | `SummaryLine.of(runs)` (`CM/SummaryLine.scala:63`) | The same builder |
| `FilteringCharacter` | `names(node)` and `names(message)` (`CM/FilteringCharacter.scala:34`, `:37`) | The same builder |
| `JsonOutput` | `JsonOutput.rootNode(root)` (`CM/JsonOutput.scala:22`). It is public. | The same builder |
| `HumanReadableWriter`, `JsonWriter` | `write: String => Unit`, applied to a built root | The same builder |
| `Consolidation`'s run branches | `newRun` (`CM/Consolidation.scala:17`) with `RunAssembly(module, worker, _ => tree)` (`CM/RunAssembly.scala:320`), and events from `RunEvent.of(TestEventLogEvent.…)`. `root` (`:205`) is readable in the package without a writer. | Nothing |
| `EndedRun` | through `addRun` | Nothing |

R1–R6 and R8–R10 of the first analysis do not apply. R7 applies only to the 6 `Framework` rows. For the 10 file reads, the existing `Test / resourceGenerators` in `project/DottyBuild.scala` (`scalatestConsolidation`) could put the documents on the test classpath. That would be a build change, and it would save almost no time, because loading the schema library dominates.

## Caveats

- **There is no coverage tool**, so § 2 comes from reading the code, not from measuring it. A branch counted as reached may be reached only partly.
- **Unit and module overlap at `Consolidation`.** A test that builds `Consolidation` and adds no run events still constructs the real `RunAssembly` factory. It is counted as unit, because no event reaches `RunAssembly`. A test that adds a run with an empty feed (`C/ConsolidationSpec.scala:36`, `:356`) runs `TreeAssembler` over an empty run. It is still counted as unit.
- **The schema-valid rows are integration only by the file-read rule.** Their assertions are about the JSON shape, and the schema file is read once per JVM.
- **The times come from one local run with suites in parallel.** First-in-suite times move between runs: compare `EmittedRunSpec`, 0.355 s at 12:44 and 0.836 s at 13:25.
- **`JsonEncodingSpec` and `ConsolidationTestSupportSpec`** are counted as unit tests, but they test core's JSON writer and the test support, not consolidation code. Without them, 80 testcases are unit tests of consolidation code.
