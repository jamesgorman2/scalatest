# Emitter and its sbt test projects: test levels, and how far down new code is tested

## Short answer

**By testcase count, the emitter's pyramid is not inverted. By time it leans towards integration, but the whole default run costs 51 s.** Three quarters of the new testcases in `dotty/scalatest-test` are unit tests. The integration tests are the in-process `Runner` and `Framework` launches with a temp event log. They are 16% of the testcases and 57% of the recorded time. The new code that only integration tests reach is the launcher code in `Framework` and `Runner`, plus the registration-tree overrides of 22 style traits.

New testcases in `main...HEAD` (§ 1.1):

| Project | Level | Testcases | Share | Recorded s | BDD | Programmer |
|---|---|---|---|---|---|---|
| `dotty/scalatest-test` | Unit | 1,005 | 76% | 12.19 | 137 | 868 |
| | Module | 109 | 8% | 9.57 | 0 | 109 |
| | Integration | 214 | 16% | 28.95 | 185 | 29 |
| | Contract | 0 | 0% | 0 | 0 | 0 |
| | **Total** | **1,328** | | **50.71** | **322** | **1,006** |
| `dotty/compatibility-test` (`--compat` only) | Unit | 22 | 30% | 0.17 | 0 | 22 |
| | Integration | 52 | 70% | 99.07 | 52 | 0 |

- **Ratio.** In `dotty/scalatest-test`, unit to module to integration is about 9.2 : 1 : 2.0 by count, and 1.3 : 1 : 3.0 by time.
- **`jvm/` expected strings.** The changed tests in `jvm/scalatest-test` and `jvm/scalactic-test` are 125 files holding 5,771 testcases (32.67 s), all at unit level. One testcase is new and tests new behaviour. The others only follow an output change (§ 1.3).
- **The area before the branch.** The tests that existed before the branch in the same projects are 12,200 testcases (289.1 s). By a rough source grep, 470 of them (49.3 s) are in classes that launch, do IO or open a socket (§ 1.4).

Flagged production units, by kind (§ 2):

| Kind | Count | Units |
|---|---|---|
| Tested only by integration tests | 28 | `Framework`, `ScalaTestRunner`, `ScalaTestTask`; `Runner.run`, `Runner.doRunRunRunDaDoRunRun`; `ConfigMapWrapperSuite.instanceWithEmptyConfigMap`; the `scopesAndTestsOfRegistrationTree` overrides of 22 style traits. Also `PlatformRuns`, test support whose job is to launch processes. |
| No unit test; lowest level is module | 10 | `InvocationContext`, `SuiteRegistration.registeredRun`, `EventOrigin`, `Suite`'s nested-suite start, `StepwiseNestedSuiteExecution`, `ParallelTestExecution`, `RandomTestOrder`, `TestsBeforeNestedSuites`, `SerialExecutionContext`, `Doc` |
| Have unit tests; significant branches only module tests reach | 3 | `TestEventLogEmitter` (hand-off and node assignment), `RegisteredSuite`, `SuiteNodeTable` (execution numbering) |
| Have unit tests; significant branches only integration tests reach | 2 | `TestEventLogEmitter` (the run-end line after the closing event, `endedAfter`, `endedIfThrownBy`), `Engine` (`throwFailureOfRegistrationAheadOfFirstUse`) |
| No test asserts the change | 4 | Line-separator edits in `Checkpoints`, `ReporterFactory`, `RegexStringMacro` (JVM and Dotty), `MasterRunner` (JS and Native) |
| A static call, the clock, `System.*`, the file system, a process or a thread keeps a unit test out | 2 | `Framework.runner` and `Runner.run`, through the static `TestEventLogEmitter.startedIfGiven(Option[String])` |

The findings that matter for fixing the pyramid:

1. **The launchers already have seams below their entry points, and no test uses them.**
   - `ScalaTestRunner` is `private[scalatest]` and takes `testEventLogEmitter: Option[TestEventLogEmitter]` (`J/tools/Framework.scala:744`, `:772`).
   - The `private[scalatest]` overload of `Runner.doRunRunRunDaDoRunRun` takes `handOffToTestEventLog` and `startOfTopLevelSuite` (`J/tools/Runner.scala:1107`).
   - Passing `TestEventLogEmitter.appendingTo(buffer)` (`T/TestEventLogEmitter.scala:544`) through either one tests the stop handling, `sendRunEvent`, `RunStopped` and the `DiscoverySuite` routing in memory today.
   - The first analysis's R7 (§ 6) is needed only for the decisions taken before the emitter exists: the default reporter, the `-g` rejection, the `remoteArgs` choice (R8), and starting and ending the file (§ 3).
2. **22 of the 29 changed style traits are tested only through the BDD Labels launches** (`E/TestEventLogStructureSpec.scala:647`). That covers their `scopesAndTestsOfRegistrationTree` overrides, and the scope and test naming that `AnyWordSpecLike` and `AnyFlatSpecLike` add. The same holds for `Engine.throwFailureOfRegistrationAheadOfFirstUse` (`J/Engine.scala:479`), for RefSpec and the path styles (`E/TestEventLogStructureSpec.scala:478`, `:505`). No seam is missing: `SuiteStructure.read(suite, filter)` (`T/SuiteStructure.scala:39`) and an `appendingTo` emitter reach every one in memory. That is the structure seam of the first analysis § 4.1.
3. **The emitter's own rules are tested at unit and module level, not by the BDD specs.** `E/TestEventLogEmitterSpec.scala`, `E/SuiteEventHandOffSpec.scala`, `E/TestMessageHandOffSpec.scala` and `E/SuiteRegistrationSitesSpec.scala` drive real suites through an emitter that writes to a stream double (`E/EventLogRecording.scala:25`). The BDD run scenarios add the launcher wiring above them. `RegisteredSuite` and `SuiteNodeTable` have no unit test of their own. What couples them to the emitter is its lock (`GuardedByEmitter`, `T/TestEventLogEmitter.scala:631`), not a type that a test cannot build.
4. **Time is not where the levels differ.** Integration time is the 214 in-process launches, at 0.01–1.4 s each. 6.5 s of the module time is three threaded tests, because `RecordingEventLog` sleeps 1 ms per write on purpose (`E/EventLogRecording.scala:41-43`). One encoder unit test that writes a chain of 10,000 causes takes 3.7 s. Moving every integration test down would save under 30 s per run. The case for moving them is "one defect fails one test" (`bdd/automation.md` § Programmer Tests Run First), not speed.

## Sources and path prefixes

- `E/` is `dotty/scalatest-test/src/test/scala/org/scalatest/tools/`, as in the first analysis.
- `EV/` is `dotty/scalatest-test/src/test/scala/org/scalatest/events/`.
- `CT/` is `dotty/compatibility-test/src/test/scala/org/scalatest/compatibility/`, as in the first analysis.
- `JT/` is `jvm/scalatest-test/src/test/scala/org/scalatest/`.
- `T/` is `dotty/core/src/main/scala/org/scalatest/tools/`.
- `V/` is `dotty/core/src/main/scala/org/scalatest/events/`.
- `J/` is `jvm/core/src/main/scala/org/scalatest/`. `dotty/core` compiles these sources through its source generators (`project/DottyBuild.scala`).
- `CO/` is `dotty/common-test/src/main/scala/org/scalatest/events/`.

The JUnit reports and their run times:

- `dotty/scalatest-test/target/test-reports/`: 2026-11-29 17:00. The tests in `jvm/scalatest-test` run here, because `GenScalaTestDotty.genTest` copies them (`project/GenScalaTestDotty.scala:595`). One stale report was excluded: `TEST-org.scalatest.tools.SlowpokeAlertHandOffSpec.xml`, dated 2026-11-15, whose class no longer exists.
- `dotty/scalactic-test/target/test-reports/`: 16:59. It holds the tests copied from `jvm/scalactic-test`.
- `dotty/compatibility-test/target/test-reports/`: 17:07.
- `dotty/compatibility-test.js/target/test-reports/` and `dotty/compatibility-test.native/target/test-reports/`: 17:09.
- `jvm/*/target/test-reports/` does not exist, because the Scala 2 projects were not run.

Each report class was matched to its source file by package and class name. Every report matches the source at HEAD: for example, `E/FrameworkStopSpec.scala` has 12 tests and `E/TestEventLogRunSpec.scala` has 23 scenarios.

How each test was classified:

- **Integration**: it launches `Runner.run` or `Framework` end to end, through `E/TestEventLogRuns.scala:106`, `:142` or `:176`; or it uses a temp file (`E/TemporaryEventLog.scala:13`); or it forks a JVM; or it reads jars from the file system.
- **Module**: it runs real suites through an emitter that writes to `RecordingEventLog`. No file is involved.
- **Unit**: it calls one unit with values or test doubles.
  - The 137 BDD scenarios whose names begin "The decoder reads" are unit tests of `TestEventLogDecoder`. `TestRunBuilder` and `EventLogComparison` are their test oracles. The first analysis rates them D (§ 4.1).
  - `E/TestEventLogEmitterSpec.scala` is split by test. The 7 tests under "asked how a top-level suite starts" (`:368`) run real suites, so they are module tests. The other 22 hand the emitter events or `SuiteStructure` values, so they are unit tests.

## 1. Shape

### 1.1 By spec (new specs)

| Spec | Level | Style | Testcases | s |
|---|---|---|---|---|
| `EV/TestEventLogDecoderSpec.scala` | Unit | programmer | 176 | 0.60 |
| `EV/TestEventLogEncoderSpec.scala` | Unit | programmer | 43 | 3.75 |
| `EV/TestRunBuilderSpec.scala` (test support) | Unit | programmer | 134 | 0.24 |
| `EV/EventLogComparisonSpec.scala` (test support) | Unit | programmer | 78 | 0.99 |
| `EV/NodeIdSpec.scala`, `EV/NotationTextSpec.scala`, `EV/RunOutcomeSpec.scala` | Unit | programmer | 16 | 0.03 |
| `E/StringReporterRecordedTextSpec.scala` | Unit | programmer | 253 | 0.27 |
| `E/ArgumentSplitterSpec.scala` | Unit | programmer | 53 | 0.49 |
| `E/ThrowableViewSpec.scala` | Unit | programmer | 27 | 0.55 |
| `E/SuiteStructureSpec.scala` | Unit | programmer | 15 | 0.07 |
| `E/TestEventLogArgumentSpec.scala` | Unit | programmer | 11 | 0.01 |
| `E/TopLevelSuiteReporterSpec.scala` | Unit | programmer | 7 | 0.03 |
| `E/StructureWrapperSpec.scala`, `E/DispatchReporterHandOffSpec.scala`, `E/ProcessIdentitySpec.scala` | Unit | programmer | 14 | 0.20 |
| `dotty/scalatest-test/src/test/scala/org/scalatest/MessageRecordingInformerSpec.scala` | Unit | programmer | 4 | 0.27 |
| `TestEventLog*DecoderSpec` classes in `E/TestEventLog{Events,FurtherStructure,NodeEvents,Run,Structure}Spec.scala` | Unit | programmer | 15 | 0.99 |
| `E/TestEventLogEmitterSpec.scala`, all but `:368` | Unit | programmer | 22 | 3.54 |
| The "decoder reads" scenarios of the six BDD specs | Unit | BDD | 137 | 0.17 |
| `E/TestEventLogEmitterSpec.scala:368` | Module | programmer | 7 | 0.17 |
| `E/SuiteEventHandOffSpec.scala` | Module | programmer | 40 | 7.19 |
| `E/SuiteRegistrationSitesSpec.scala` (`SuiteRegistrationSitesSpec`) | Module | programmer | 47 | 1.57 |
| `E/TestMessageHandOffSpec.scala` | Module | programmer | 15 | 0.64 |
| The run scenarios of `E/TestEventLog{Events,FurtherStructure,NodeEvents,Run,Structure,UserCodeRuns}Spec.scala` | Integration | BDD | 185 | 24.98 |
| `E/FrameworkStopSpec.scala` | Integration | programmer | 12 | 3.18 |
| `E/TestEventLogEmitterStartSpec.scala` | Integration | programmer | 15 | 0.13 |
| `E/SuiteRegistrationSitesSpec.scala:769` (`SuiteRegistrationUnderABuildToolSpec`) | Integration | programmer | 2 | 0.66 |
| `CT/ComparedSpec.scala`, `CT/ReporterTextSpec.scala`, `CT/EventLogCoverageSpec.scala`, `CT/ClassFileMethodsSpec.scala` | Unit | programmer | 22 | 0.17 |
| `CT/UpstreamCompatibilitySpec.scala` | Integration | BDD | 35 | 89.23 |
| `CT/InlineAccessorsSpec.scala` | Integration | BDD | 1 | 1.02 |
| `dotty/compatibility-test/src/platform-test/.../PlatformCompatibilitySpec.scala`, JS and Native | Integration | BDD | 16 | 8.83 |

The run scenarios, by spec:

| Spec | Integration testcases | s |
|---|---|---|
| `E/TestEventLogStructureSpec.scala` | 77 | 3.63 |
| `E/TestEventLogNodeEventsSpec.scala` | 30 | 6.23 |
| `E/TestEventLogRunSpec.scala` | 23 | 0.51 |
| `E/TestEventLogUserCodeRunsSpec.scala` | 20 | 7.06 |
| `E/TestEventLogFurtherStructureSpec.scala` | 18 | 0.99 |
| `E/TestEventLogEventsSpec.scala` | 17 | 6.56 |

No test in scope is a contract test by purpose. The first analysis nominates 5 of the integration tests as the kept tests of K:event-log-file, K:own-JVM-streams and K:runpath-discovery (§ 5.2).

Suite styles follow `edc-bestpractice/scala/scalatest.md`:

- The unit and module programmer specs are `AnyWordSpec`.
- The three integration programmer specs are `AnyFreeSpec`.
- The BDD specs are `AnyFeatureSpec` with `GivenWhenThen`, as the repo `CLAUDE.md` requires.

### 1.2 Where the time goes

- **Unit.** 3.72 s of the 12.19 s is one encoder test, "when writing a throwable should write a chain …". 3.17 s is the two threaded tests in `E/TestEventLogEmitterSpec.scala`.
- **Module.** 3.29 s is one threaded test, `E/SuiteEventHandOffSpec.scala` "handed the events of several suites by several threads at once". 1.17 s is that spec's first test, which pays for class loading. The threaded tests are slow because `RecordingEventLog.write` sleeps 1 ms per write, on purpose, so that writes made without a common lock overlap (`E/EventLogRecording.scala:41-43`).
- **Integration.** Each of the 214 launches takes 0.003–1.4 s. The slowest are the `MessagesSpec` scenarios of `E/TestEventLogEventsSpec.scala:167` (0.35–1.35 s each), and the 3 s sleep of the sample at `dotty/scalatest-test/src/test/scala/samples/EventSamples.scala:123` (first analysis § 8.5). Of `E/FrameworkStopSpec.scala`'s 3.18 s, 3.02 s is its first test.

### 1.3 `jvm/` changed tests

There are 125 changed files and 5,771 testcases in them (32.67 s), all at unit level and all programmer tests. Each file's testcases are counted whole, not only the edited ones.

| Cause | Files | New behaviour? |
|---|---|---|
| `InspectorAsserting` joins messages with `Prettifier.lineSeparator` (`J/enablers/InspectorAsserting.scala:98`): the `Every*`, `List*`, `Should*`, `Inspector*` specs and `jvm/scalactic-test/src/test/scala/org/scalactic/DifferSpec.scala` | 117 | No. Only expected strings change. |
| `Fact`, `DocSpec`/`Doc.stripMargin`, `Snapshots` line separators: `JT/FactSpec.scala:849`, `JT/DocSpecSpec.scala:231-244`, `JT/OldDocSpec.scala`, `jvm/scalactic-test/.../SnapshotsSpec.scala:57` | 4 | No |
| The `Framework` summary split by the line separator (`JT/tools/FrameworkSuite.scala:807`, `:837`, `:872`) | 1 | No |
| `JT/tools/StringReporterSuite.scala`: `ThrowableView.of` wraps the throwable (`:396`, `:403`), and the expected text uses the line separator | 1 | No, except `:70`, which is new and tests new behaviour: `Fragment.toPossiblyColoredText` colours each line split by the platform separator |
| `jvm/scalactic-test/.../anyvals/NonEmptyStringSpec.scala:82-84` accepts the JDK 11+ message | 1 | No. It follows the JDK, not the branch. |
| `JT/ShouldBeDefinedAtForAllSpec.scala` and `JT/ShouldCollectedTripleEqualsSpec.scala` add an import | (in the 117) | No |

`Prettifier.lineSeparator` is `scala.compat.Platform.EOL` (`jvm/scalactic/src/main/scala/org/scalactic/Prettifier.scala:460`). It reads the JVM's line separator once. The expected strings therefore tell `"\n"` from the platform separator only on Windows, where these reports were made.

### 1.4 The area before the branch

These figures are rough, and suffice only to compare with the branch.

- **`dotty/scalatest-test`.** 8,023 testcases (266.4 s) are in classes that the branch did not add or change. A source grep finds 470 of them (49.3 s) in classes that name `Runner.run`, `new Framework`, a file API, `ProcessBuilder` or a socket. 41.6 s of that is `TimeLimitsSpec`.
- **`dotty/scalactic-test`.** 4,177 testcases (22.7 s), none with such a marker.
- **The comparison.** The earlier tests are about 96% unit tests by count and 83% by time. The branch's new tests are 76% unit tests by count and 24% by time.

## 2. Coverage of new code by level

### 2.1 Tested only by integration tests

| Unit | New code | Lowest test |
|---|---|---|
| `Framework.ScalaTestTask` (`J/tools/Framework.scala:383`) | No tasks once a stop is requested (`:505`). Builds a `ConfigMapWrapperSuite`'s wrapped instance and hands off its abort (`:526-540`, `handOffAbortOfSuiteThatCannotStart` `:607`). | `E/FrameworkStopSpec.scala:79-121`; `E/TestEventLogRunSpec.scala:281`; `E/TestEventLogFurtherStructureSpec.scala:170` |
| `Framework.ScalaTestRunner` (`:744`) | `sendRunEvent` (`:799`); `RunStopped` in `done` (`:904`); the empty summary under the emitter (`:913`); `endedAfter` around `done` (`:881`) | `E/FrameworkStopSpec.scala:93`, `:97`; `E/TestEventLogRunSpec.scala:113`, `:298`, `:427`, `:246` |
| `Framework.runner` (`:1092`) | `parseArgsWithTestEventLog` (`:1116`); no event log under remote arguments (`:1119`); the default reporter only where no event log is written (`:1235`); `startedIfGiven` and `endedIfThrownBy` (`:1259-1260`) | `E/TestEventLogRunSpec.scala:69`, `:227`, `:351`, `:404`. `:370` is cancelled on JDK 9+ (`:48`), so the no-`ProcessHandle` path never runs here. |
| `Runner.run` (`J/tools/Runner.scala:793`) | The default reporter (`:838`); the `-g` rejection (`:845`); `startedIfGiven` and `endedAfter` (`:968-970`) | `E/TestEventLogRunSpec.scala:203` (×2), `:447`. `:385` is cancelled on JDK 9+. |
| `Runner.doRunRunRunDaDoRunRun` (`:1107`) | `sendRunEvent` (`:1155`); the hand-off and start for a `DiscoverySuite` (`:1164-1171`) | `E/TestEventLogRunSpec.scala:98` (×5), `:135`, `:165` (×2); `E/TestEventLogNodeEventsSpec.scala:142` |
| `ConfigMapWrapperSuite.instanceWithEmptyConfigMap` (`J/ConfigMapWrapperSuite.scala`) | One line. `Framework` holds the logic. | `E/TestEventLogFurtherStructureSpec.scala:170`, `:207`, `:229` |
| The `scopesAndTestsOfRegistrationTree` overrides of `AnyFlatSpecLike`, `AnyPropSpecLike`, `AnyWordSpecLike`, `AsyncFeatureSpecLike`, `AsyncFlatSpecLike`, `AsyncFreeSpecLike`, `AsyncWordSpecLike`, the 13 `Fixture*Like` traits, `PathAnyFreeSpecLike` and `RefSpecLike`; `AnyWordSpecLike`'s `registerBranchNamed`; and the `nameLastRegisteredTest` calls in the `*FlatSpecLike` traits | 22 traits | Only the Labels launches (`E/TestEventLogStructureSpec.scala:647`) and, under `--compat`, the forked fixture runs. `AnyFunSpecLike` and `AnyFeatureSpecLike` are unit-tested (`E/SuiteStructureSpec.scala:28`, `:41`). `AnyFunSuiteLike`, `AnyFreeSpecLike`, `AsyncFunSpecLike`, `AsyncFunSuiteLike` and `PathAnyFunSpecLike` are module-tested (`E/SuiteRegistrationSitesSpec.scala`, `E/SuiteEventHandOffSpec.scala`). |
| `PlatformRuns` (`dotty/compatibility-test/src/platform-test/.../PlatformRuns.scala:14`), test support | It runs the JS and Native programs | `PlatformCompatibilitySpec.scala:22`. That is what it is for. |

### 2.2 Lowest level is module

| Unit | Module tests |
|---|---|
| `InvocationContext` (`J/SuiteRegistration.scala:31-63`), with `carriedTo`, `within` and `cleared` | `E/SuiteRegistrationSitesSpec.scala:515-586` |
| `SuiteRegistration.registeredRun` (`J/SuiteRegistration.scala:127`) and `inContext` | `E/SuiteRegistrationSitesSpec.scala:178-342` |
| `EventOrigin` (`J/SuiteRegistration.scala:9`) | `E/TestMessageHandOffSpec.scala` |
| `Suite.runNestedSuites`'s nested-suite start, `startOfNestedSuite` and `distributeNestedSuite`, and the `report*` overloads that take an origin (`J/Suite.scala`) | `E/SuiteRegistrationSitesSpec.scala:261-291`; `E/SuiteEventHandOffSpec.scala` |
| `StepwiseNestedSuiteExecution`, `ParallelTestExecution`, `RandomTestOrder`, `TestsBeforeNestedSuites`, `SerialExecutionContext` and `Doc`: each wraps its run in `SuiteRegistration.registeredRun` or carries the context | `E/SuiteRegistrationSitesSpec.scala:432`, `:392`, `:386`, `:533`, `:499`. `TestsBeforeNestedSuites`'s structure order also has the unit test `E/TestEventLogEmitterSpec.scala:204` ("write a suite's scopes and tests before its nested suites …"). |

These mixins exist only to change how a suite runs, so a suite run is the natural lowest level. None of them needs a seam.

### 2.3 Branches that only a higher level exercises

| Unit | Has unit tests at | Branch, and the lowest test that reaches it |
|---|---|---|
| `TestEventLogEmitter` | `E/TestEventLogEmitterSpec.scala` (22): encoding failures, write rejection, interruption, concurrent whole-line writes, structure writing and the node table | **Module only:** the hand-off and node assignment (`handOff` `T/TestEventLogEmitter.scala:217`, `writeEventFrom` `:264`, `writeTestMessage` `:290`, `assignWithOrigin` `:332`, `assignFromItsOwnData` `:343`, `forget` `:245`), covered by `E/SuiteEventHandOffSpec.scala` (40) and `E/TestMessageHandOffSpec.scala` (15). **Integration only:** writing the run-end line after the event that closes the run (`append` `:417`). `E/TestEventLogEmitterStartSpec.scala:90-114` checks the run-end line through a temp file. The launch scenarios that assert a whole event log also check the run-end line, such as "A run by the command-line runner given … ends aborted" (`E/TestEventLogRunSpec.scala`). `EV/RunOutcomeSpec.scala:11-24` unit-tests the outcome that each closing event gives. `EV/TestEventLogEncoderSpec.scala:129-139` unit-tests the line written for each outcome. `endedAfter` and `endedIfThrownBy` (`:507-518`) are reached only by the launches in § 2.1. `startedIfGiven(Option[String])` (`:474`) is reached only by the launches. |
| `RegisteredSuite` (`T/RegisteredSuite.scala:76`) and its context classes `InRunOfSuite`, `InExecutionOfTest`, `ScopeExecution` and `OriginInRegisteredSuite` | One: the lock check (`E/TestEventLogEmitterSpec.scala:87`) | **Module only:** fixing the node, placing nested and new nodes, and claiming the suite-ID and suite-name reads (`fixNode` `:194`, `addNewNode` `:217`, `placeBy` `:230`, `tryClaimSuiteIdRead` `:185`), covered by `E/SuiteRegistrationSitesSpec.scala:588-715` |
| `SuiteNodeTable` (`T/SuiteNodeTable.scala:72`) | Through `TestEventLogEmitter.addTopLevelSuite`: five "return a node table holding …" tests (`E/TestEventLogEmitterSpec.scala:204`) | **Module only:** execution numbering (`Execution`, `NodeExecutions` `:12-53`; `executionPathAbove` `:174`; `takeExecutionForStartingRun` `:190`; `filterKeepingEarlier` `:131`), covered by `E/SuiteEventHandOffSpec.scala` |
| `Engine` (`J/Engine.scala`) | `registeredNodes` (`:487`), through `E/SuiteStructureSpec.scala` | **Integration only:** `throwFailureOfRegistrationAheadOfFirstUse` (`:479`), called by `RefSpecLike` (`jvm/refspec/.../RefSpecLike.scala:62`). Its only tests are `E/TestEventLogStructureSpec.scala:478` (×3) and `:505` (×9). |

### 2.4 Line-separator edits

These are not substantial changes. Most are asserted by the unit tests of § 1.3, or, for `CompilerText` (`dotty/scalactic/src/main/scala/org/scalactic/CompilerText.scala:21`) through `BooleanMacro`, by the earlier `JT/AssertionsSpec.scala:901-905`. No test asserts the edits in `Checkpoints` (`J/Checkpoints.scala`), `ReporterFactory` (`J/tools/ReporterFactory.scala`), `RegexStringMacro` (`jvm/scalactic-macro`, `dotty/scalactic`), or `MasterRunner` (`js/core`, `native/core`). `JT/CheckpointsSpec.scala:57` checks with `include`, line by line.

### 2.5 Units with unit tests and no flag

- `TestEventLogEncoder`, `TestEventLogDecoder`, `JsonWriter`, `JsonReader`, `OpenThrowable`, `RunOutcome`, `NodeId` and the `TestEventLogEvent` types, the malformed-input exceptions, `ArgumentSplitter`, `ProcessIdentity` (seam `readThrough`, `T/ProcessIdentity.scala:12`), `StructureWrapper`, `SuiteStructure`, `RegisteredNode`, `TestEventLogArgument`, `TestEventLogHandOff`, `SuiteStart`, `ThrowableView`, `ArgsParser.parseArgsWithTestEventLog`, `DispatchReporter`'s hand-off, `MessageRecordingInformer` (`J/ConcurrentInformer.scala:174`), `StringReporter`, `Fragment` and `Reporter.messageOrThrowablesDetailMessage`.
- `SuiteRunner`, `ConcurrentDistributor` and `DiscoverySuite`, through the injected start function in `E/TopLevelSuiteReporterSpec.scala`.
- Test support: `EventLogComparison`, `EventNotation` (through `TestRunBuilder`), `NotationText`, `TestRunBuilder`, `Compared` and `ReporterText`. `CompatibilityFixture` holds only constants.
- `SuiteId`, `TestName` and `TestClassName` are opaque aliases with no logic.
- `DashboardReporter`'s diff tidies imports and collection calls. It changes no behaviour.

## 3. Testability

| Flagged unit | What keeps a unit test out | Injection point |
|---|---|---|
| `Framework.runner` | The static `TestEventLogEmitter.startedIfGiven(testEventLogFile)` (`J/tools/Framework.scala:1259`) reads `ProcessIdentity.current` (`T/ProcessIdentity.scala:10`, the JVM's `ProcessHandle`) and writes the file system (`T/TestEventLogEmitter.scala:529-542`). Remote arguments make `Framework` build a socket reporter. | R7 for the emitter. R8 for the `remoteArgs` decision at `:1119`. |
| `ScalaTestRunner`, `ScalaTestTask` | Nothing hard. `ScalaTestRunner` takes the emitter (`:772`). Building one means about 28 constructor parameters on a path-dependent inner class of `Framework`, plus a `TaskDef`. `ScalaTestTask` is private and reached through `tasks`. `done` waits on `serverThread` (`:777`, `:893`) only where a sub-process server runs. | Today: `new framework.ScalaTestRunner(…, Some(TestEventLogEmitter.appendingTo(buffer)))`. Cheaper after R7's `runner` overload. That covers the stop, `RunStopped`, the empty summary, `sendRunEvent` and the `ConfigMapWrapperSuite` abort. |
| `Runner.run` | The static `startedIfGiven` (`J/tools/Runner.scala:968`). `Runner.run` renames its thread (`.docs/learnings/scalatest-internals.md`). Its reporters are built from strings, and `-g` opens a window. `-R` reads a runpath from the file system (K:runpath-discovery). | R7 for the default-reporter and `-g` decisions (`:838`, `:845`). |
| `Runner.doRunRunRunDaDoRunRun` | Nothing hard. It needs a `DispatchReporter`, a class loader and about 24 parameters. `E/DispatchReporterHandOffSpec.scala` already builds a `DispatchReporter`. | Today: pass `TestEventLogEmitter.handOffTo(Some(e))` and `startOfTopLevelSuiteFor(Some(e))` (`T/TestEventLogEmitter.scala:492`, `:499`), with `e = appendingTo(buffer)`, and suites as `SuiteParam`s. For the `DiscoverySuite` branch (`:1164-1171`), build `new DiscoverySuite("", classNames, true, loader, start)`, as `E/TopLevelSuiteReporterSpec.scala` does. That is the first analysis's "a `DiscoverySuite` from class names" (§ 4.1, S\*). |
| `ConfigMapWrapperSuite.instanceWithEmptyConfigMap` | As for `ScalaTestTask` | As for `ScalaTestTask` |
| The 22 style traits | Nothing | `SuiteStructure.read(new samples.labels.<Sample>, Filter.default)` (`T/SuiteStructure.scala:39`), or an `appendingTo` emitter's `startOfTopLevelSuite`. This is the structure seam of the first analysis § 4.1, Labels row. |
| `Engine.throwFailureOfRegistrationAheadOfFirstUse` | Nothing for the emitter's side: `startOfTopLevelSuite` on `samples.ThrowingScopeRefSpec` with an `appendingTo` emitter. What `Framework` does when the formatter throws outside its `try` (`E/TestEventLogStructureSpec.scala:478`) is `Framework`'s behaviour. | `appendingTo` today; R7 for the `Framework` half |
| `TestEventLogEmitter`: the run-end line after the closing event | Nothing | `appendingTo` (`T/TestEventLogEmitter.scala:544`). The first analysis § 4.1, I row, rates 7 of `E/TestEventLogEmitterStartSpec.scala`'s tests S, replaceable in memory through `appendingTo`. |
| `TestEventLogEmitter`: `endedAfter`, `endedIfThrownBy` | Nothing. They are `inline` so that stack depth matches 3.2.20 (`:506`). | `TestEventLogEmitter.endedIfThrownBy(Some(appendingTo(buffer)))(throw …)` |
| `RegisteredSuite`, `SuiteNodeTable` | Their state is `GuardedByEmitter`, which asserts `Thread.holdsLock(emitter)` (`T/TestEventLogEmitter.scala:631-643`). A unit test must hold the emitter's lock. The concurrency branches need threads by their nature. | `new RegisteredSuite(TestEventLogEmitter.appendingTo(new ByteArrayOutputStream), suite, None)`, as `E/StructureWrapperSpec.scala` does; `SuiteNodeTable.ofTopLevelSuite(emitter, structure, index)` (`T/SuiteNodeTable.scala:204`). Call both inside `emitter.synchronized`. |
| `InvocationContext`, `SuiteRegistration.registeredRun`, `EventOrigin` | A thread-local static (`J/SuiteRegistration.scala:38-63`). Tests set it with `within` and clear it with `cleared`. | None needed |
| The four line-separator edits with no test | `Prettifier.lineSeparator` is read once from the JVM (`jvm/scalactic/src/main/scala/org/scalactic/Prettifier.scala:460`). A test tells it from `"\n"` only on Windows. | None needed. Assert the text against `Prettifier.lineSeparator`, as § 1.3 does. |

R1–R6, R9 and R10 do not apply to this area. R7 and R8 apply only to the launcher entry points, `Framework.runner` and `Runner.run`.

## Caveats

- **No coverage tool is configured.** `project/plugins.sbt` names none. "Lowest level" and "only a higher level reaches" come from reading the code and grepping the test sources for each method. They are not measured branch coverage.
- **The level split inside a file is by test name.** It is reliable for the BDD specs, whose run scenarios all launch (checked for every `Scenario(` and helper: `E/TestEventLogNodeEventsSpec.scala:32`, `:97`; `E/TestEventLogStructureSpec.scala:39`; `E/TestEventLogEventsSpec.scala:56`; `E/TestEventLogFurtherStructureSpec.scala:30`; `E/TestEventLogUserCodeRunsSpec.scala:828`), and for `E/TestEventLogEmitterSpec.scala`, which was split by its `when` blocks.
- **Fixture reads are counted as unit.** `E/StringReporterRecordedTextSpec.scala:617` reads a checked-in resource once, as the class is constructed, and `CT/ClassFileMethodsSpec.scala:10` reads one class file. The consolidation analysis counts its document reads as integration. Counted that way, 255 testcases (0.32 s) move from unit to integration.
- **Cancelled tests show as passed.** `E/TestEventLogRunSpec.scala:370` and `:385` are cancelled by `assume` on JDK 9+, but the sbt reports show them as passed, with times of 0.015 s and 0.003 s.
- **The `jvm/` counts are whole files.** The 5,771 testcases are every testcase in the 125 changed files, not only those whose expected strings were edited.
- **The figures for the area before the branch are rough.** The grep for launch or IO markers is crude. It counts `TimeLimitsSpec`'s socket tests and misses launches through helpers.
- **The compatibility suites run only under `--compat`** (`test-all.sh`). Their 99 s are not part of the default run.
