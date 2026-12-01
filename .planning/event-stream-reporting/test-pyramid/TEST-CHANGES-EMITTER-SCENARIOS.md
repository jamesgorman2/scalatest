# Test changes: the emitter's BDD scenarios

Part of [TEST-CHANGES-EMITTER.md](TEST-CHANGES-EMITTER.md). Sources and path prefixes are defined in [TEST-CHANGES-EMITTER.md](TEST-CHANGES-EMITTER.md) § Sources and paths.

The six BDD specs are `E/TestEventLog{Events,FurtherStructure,NodeEvents,Run,Structure,UserCodeRuns}Spec.scala`. This part covers the scenarios whose rule belongs to the emitter or to the structure it writes. [TEST-CHANGES-EMITTER-LAUNCHES.md](TEST-CHANGES-EMITTER-LAUNCHES.md) covers the scenarios whose rule belongs to a launcher.

## Decoder scenarios and decoder specs

### EM-015 Delete the decoder scenarios whose run scenario decodes the same lines

- **Subject:** Every scenario titled "The decoder reads the event log of: …" or "The decoder reads the structure of: …" in `E/TestEventLogNodeEventsSpec.scala` (26), `E/TestEventLogStructureSpec.scala` (60), `E/TestEventLogFurtherStructureSpec.scala` (14) and `E/TestEventLogUserCodeRunsSpec.scala` (20).
- **Problem:** Programmer test as BDD. Each scenario is paired with the run scenario that has the same title without the "The decoder reads … of: " prefix. Each scenario hands the decoder the lines that its paired run scenario states, and compares what the decoder yields with the stated notation. So it asserts only how the decoder reads each field.
- **End state:** Delete. Rule 8 of [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules converts each scenario to a non-BDD unit test. The paired run scenario compares the written lines with the stated lines on each stated field. It then decodes the written lines and compares them with the stated notation. So rule 7 deletes the converted test. Rule 8 also deletes it, because `EV/TestEventLogDecoderSpec.scala` asserts the decoding of each field.
- **Depends on:** none
- **Source:** first analysis § 4.1, D row.

### EM-016 Delete the decoder scenarios of TestEventLogEventsSpec

- **Subject:** Every scenario of `E/TestEventLogEventsSpec.scala` titled "The decoder reads the event log of: …" (17): "… MessagesSpec, …" (×7); "… Text: …" (×5); "… A cause chain with a suppressed throwable"; "… A StackDepth exception"; "… A property check failure"; "… A throwable whose message is null"; "… An assertion with analysis".
- **Problem:** Programmer test as BDD. Each scenario hands the decoder lines that the scenario states, and compares what the decoder yields with the stated notation. So it asserts only how the decoder reads each field. The first analysis § 4.1 calls these scenarios duplicates of their run scenarios. In the code, no run scenario of `E/TestEventLogEventsSpec.scala` compares decoded events with a stated notation.
- **End state:** Delete. Rule 8 of [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules converts each scenario to a non-BDD unit test, then deletes it, because these non-BDD tests, which stay, assert its rule:
  - a test's start, its messages, its close and a failure's analysis: the `EV/TestEventLogDecoderSpec.scala` "reading a ScalaTest event" tests of every field of a `TestStarting`, `InfoProvided`, `NoteProvided`, `AlertProvided`, `MarkupProvided`, `TestSucceeded` and `TestFailed`;
  - a text's escaped characters, its lone surrogates and an empty text: the "reading a string" tests of `EV/TestEventLogDecoderSpec.scala`. These tests also assert the empty text's rule, because the decoder reads an empty text by the same path as any other text. So no test is added;
  - a cause, a suppressed throwable, a StackDepth exception's file and line, a property check, and a throwable with no message: the "reading a throwable" tests of `EV/TestEventLogDecoderSpec.scala`;
  - the failed code's pathname: `TestEventLogEventsDecoderSpec` (in `E/TestEventLogEventsSpec.scala`) "yield the throwable with that pathname in the file name's place";
  - the run's start and end, its structure, and the run and suite events around the test's events: the "reading the runStarted event", "reading a structure event", "reading a ScalaTest event" and "reading the runEnded event" tests of `EV/TestEventLogDecoderSpec.scala`.
- **Depends on:** none
- **Source:** first analysis § 4.1, D row.

### EM-017 Delete TestEventLogRunDecoderSpec

- **Subject:** `E/TestEventLogRunSpec.scala` `TestEventLogRunDecoderSpec`, all 4 tests.
- **Problem:** Duplicate. The decoder spec asserts the same decoding of the run's start and of each run ending.
- **End state:** Delete. `EV/TestEventLogDecoderSpec.scala`'s "reading the runStarted event" and "reading the runEnded event" tests assert the rule.
- **Depends on:** none
- **Source:** first analysis § 4.1, D row. The row places `TestEventLogDecoderSpec.scala` and `TestEventLogEncoderSpec.scala` under `E/`. Both are under `EV/`.

## What the event log keeps of each event

### EM-018 Move the event scenarios that the encoder spec partly repeats to the emitter seam

- **Subject:** `E/TestEventLogEventsSpec.scala`: "Text: a text of two lines"; "Text: a text beyond ASCII"; "Text: a text holding a lone surrogate"; "Text: a text holding a tab and a carriage return"; "Text: an empty text"; "A cause chain with a suppressed throwable"; "A property check failure"; "An assertion with analysis".
- **Problem:** Out of place. Each scenario launches `Framework` with a temporary file, but its rule is what the event log keeps of one value of an event, which the emitter writes. The first analysis § 4.1 calls these scenarios duplicates of `EV/TestEventLogEncoderSpec.scala`. On the code, the encoder spec repeats only part of them: no encoder test writes an empty text, or the frames of a cause and of a suppressed throwable.
- **End state:** Move to the emitter seam, run through the Framework mock of EM-003. Scenario wording is unchanged. Under [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 13, each moved scenario compares the written lines with the stated lines only on the test events and fields that its Then step names. The comparison leaves out each event's `item` and `executions` and each throwable's `id`. The encoder tests that repeat a scenario's rule are deleted or reduced:
  - delete "escape a high surrogate that ends the string", whose rule "Text: a text holding a lone surrogate" states;
  - delete "mark a PropertyCheckFailedException as a property check", whose rule "A property check failure" states;
  - reduce "escape a quotation mark, a backslash and every control character, so that the event stays on one line" by the line feed, carriage return and tab, which "Text: a text of two lines" and "Text: a text holding a tab and a carriage return" state;
  - reduce "escape a lone surrogate and write a surrogate pair and other non-ASCII characters as they are" to its lone surrogates and its surrogate pair, because "Text: a text beyond ASCII" states the other non-ASCII characters.

  "write its class name, message, frames, cause and suppressed throwables in order, numbering each in the order written" and "write every field the format keeps of a TestFailed, in its class's order" stay. Their rules are the order and numbering of what is written, which no scenario states.
- **Depends on:** EM-003
- **Source:** first analysis § 4.1, D row.

### EM-019 Move the other event scenarios to the emitter seam

- **Subject:** `E/TestEventLogEventsSpec.scala`: "MessagesSpec, …: a test that …" (×7); "A StackDepth exception"; "A throwable whose message is null".
- **Problem:** Out of place. Each scenario launches `Framework` with a temporary file, but its rule is how the emitter writes a test's messages or failure.
- **End state:** Move to the emitter seam, run through the Framework mock of EM-003. Under [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 13, each message or failure scenario compares the written lines with the stated lines only on the test events and fields that its Then step names. The comparison leaves out each event's `item` and `executions` and each throwable's `id`. The message call times are recorded around the run in memory, as they are around the launch today.
- **Depends on:** EM-003
- **Source:** first analysis § 4.1, S row.

## The step every run scenario shares

### EM-020 Run the "without the runner argument" step in memory, and say what it checks

- **Subject:** In every scenario of the six BDD specs that runs "without the runner argument": that run, and the step after it that checks the run's reporters:
  - "the run's reporters are told the events the stated run lists";
  - "the run's reporters are told the events the stated run lists, without the argument", in:
    - `E/TestEventLogNodeEventsSpec.scala` "A suite's constructor throws under discovery";
    - `E/TestEventLogFurtherStructureSpec.scala` "A suite run through ConfigMapWrapperSuite, discovered by the command-line runner with -R and no -s";
    - `E/TestEventLogFurtherStructureSpec.scala` "The command-line runner discovers with -R, without -s, a wrapped suite whose constructor throws given an empty config map";
  - "the run's reporters are told the events one of the stated runs lists, without the argument", in `E/TestEventLogNodeEventsSpec.scala` "Suites the command-line runner discovers are top-level".
- **Problem:** Repeated setup, and wrong wording. Each such scenario launches twice: once without the runner argument, then once with it. Each step claims a comparison with a stated run, but no step of the scenario states that run. Each step also names none of the events it checks. In fact, each step compares the run's reported events with a list that the spec states by hand: a `StatedRun`'s `reported` (`E/StatedRun.scala`), or a `RegistrationThatThrows`'s `reports` (`E/TestEventLogStructureSpec.scala`).
- **End state:** Move, and reword.
  - The run without the runner argument goes, with no emitter, to the same location as its scenario's run with the argument, in the entry that moves or keeps that scenario.
  - Each step is reworded to name the events it checks, as the correction of an essential error ([SPECIFICATION.md](SPECIFICATION.md) § Test placement rules, rule 5). In each new wording, `<events>` stands for the list that the step compares with. Each entry is written as the list states it, and the entries are joined by "; ".
  - In the 9 scenarios of `E/TestEventLogStructureSpec.scala` built from `registrationsThatThrow`, "the run's reporters are told the events the stated run lists" becomes "the run's reporters are told, in order and among others: <events>". Each of these steps compares only the run's events of the kinds that the spec's private `reported` keeps: `SuiteStarting`, `SuiteCompleted`, `SuiteAborted`, `TestSucceeded`, `TestFailed`, `RunAborted` and `RunCompleted`.
  - In every other scenario, "the run's reporters are told the events the stated run lists" becomes "the run's reporters are told, in order: <events>".
  - "the run's reporters are told the events the stated run lists, without the argument" becomes "the run's reporters are told, in order, without the argument: <events>".
  - `E/TestEventLogNodeEventsSpec.scala` "Suites the command-line runner discovers are top-level" accepts either of two event lists, one for each order in which the runner can discover the two suites on the scenario's runpath. Its step becomes "the run's reporters are told, in order, without the argument, either: [<events>] or [<events>]". The first list is `discoveredWithAddSuiteFirst.reported`, and the second is `discoveredWithSqrtPropSpecFirst.reported`.
  - `E/TestEventLogFurtherStructureSpec.scala` "A build tool runs a wrapped suite whose constructor throws given an empty config map" checks what the run without the runner argument throws and reports. No step states that check, and no other test asserts it, so the check stays under rule 13. No step is added for it: a check that no step states makes no false claim, so rule 5 does not reword the scenario.
  - `dotty/compatibility-test/src/test/scala/org/scalatest/compatibility/UpstreamCompatibilitySpec.scala` compares the run with ScalaTest 3.2.20, under `--compat`.
- **Depends on:** EM-003
- **Source:** first analysis § 4.1, "A step in every run scenario claims more than it checks"; § 8 item 5; § 10.

## Node events

### EM-021 Move the node-event scenarios to the emitter seam, and two to ScalaTestRunner

- **Subject:** `E/TestEventLogNodeEventsSpec.scala`: "A suite whose tests run"; "A suite whose beforeAll throws"; "Nested suites sit under the suite that nests them"; "Sibling scopes of one text"; "Sibling scopes of one text in an async suite"; "A path suite whose tests run"; "A suite with no registration tree"; "An async suite whose tests run one after another"; "A suite wraps its reporter in its own"; "A suite runs its tests with the reporter its run was given"; "An async suite runs its tests with the reporter its run was given"; "A suite with a tag excluded and a test ignored"; "The events of tests in random order are assigned to their own nodes"; "A suite that completes"; "A nested suite's beforeAll throws"; "A Suites nests one instance twice"; "A suite runs a failed test again"; "A suite's run runs its tests twice"; "An async suite's run runs its tests twice"; "A DocSpec's markup"; "A suite's own messages"; "An info between two children of a scope".
- **Problem:** Out of place. Each scenario launches `Framework` with a temporary file, but its rule is how the emitter assigns a suite's events. The first analysis calls two of these scenarios duplicates, and on reading the code neither is one:
  - "Nested suites sit under the suite that nests them" runs the nested suites one after another. Its twin in `E/SuiteRegistrationSitesSpec.scala` runs them through a distributor.
  - "A DocSpec's markup" shows that the log assigns the markup to the suite, between its `SuiteStarting` and `SuiteCompleted`. Its twin, "A DocSpec should hand its markup off as its suite's own when it sends it", checks only that the emitter holds the markup and then releases it.
- **End state:** Move.
  - "A suite whose beforeAll throws" moves to `Framework#ScalaTestRunner` (EM-003), the narrowest in-memory location that shows the message its steps state. The scenario's reporter step and its stated event-log line give the `SuiteAborted` message as "database unreachable", the message of the exception that the suite's beforeAll throws. `Framework` reports that exception's message for a top-level suite whose run throws (`J/tools/Framework.scala`, the `catch` around a suite's run). The Framework mock runs the suite through `SuiteRunner`, whose `RuntimeException` case (`J/tools/SuiteRunner.scala`) reports the `SuiteAborted` message "Exception encountered when invoking run on a nested suite - database unreachable" instead.
  - "Nested suites sit under the suite that nests them" moves to `Framework#ScalaTestRunner` (EM-003), so that a test checks the `SuiteSortingReporter` wiring that the Framework mock copies from `Framework`. The scenario's reporter step states that the reporters are told each nested suite's events after the `SuiteCompleted` of the suite that nests it, which is the order that the `SuiteSortingReporter` of `Framework` gives the run's suite events. Through the Framework mock, the scenario would still pass if `Framework` stopped reporting through a `SuiteSortingReporter`.
  - Every other scenario moves to the emitter seam, run through the Framework mock of EM-003. `-l samples.Slow` becomes the run's `Filter`.
- **Depends on:** EM-003
- **Source:** first analysis § 4.1, the D and S rows.

## User code runs

### EM-022 Move the user-code scenarios to the emitter seam

- **Subject:** `E/TestEventLogUserCodeRunsSpec.scala`: "A test runs a helper"; "Tests of two nested suites each run a helper"; "Two tests each run a helper"; "A test run twice runs a helper each time"; "An async test runs a helper inside a Future"; "A test runs a helper on a thread of its own"; "A runNestedSuites override sends no SuiteStarting"; "A runNestedSuites override runs one nested suite twice"; "A suite's beforeAll runs a helper"; "A runNestedSuites override runs two suites sharing an ID in reverse order"; "A suite with no registration tree reports a test twice"; "A test reports to its suite's reporter, with no nameInfo"; "A test reports to the reporter its suite keeps, naming its suite"; "A test reports to the reporter the suite nesting it keeps, naming its suite"; "A test reports to the reporter its suite keeps, naming itself"; "A test reports to the reporter the suite nesting it keeps, naming itself"; "The test sends the message the second time it runs"; "The message is sent after the test has closed".
- **Problem:** Out of place. Each scenario launches `Framework` with a temporary file, but its rule is how the emitter assigns the events of code that a suite or test runs.
- **End state:** Move to the emitter seam, run through the Framework mock of EM-003.
- **Depends on:** EM-003
- **Source:** first analysis § 4.1, S row.

## Further structures

### EM-023 Move the further-structure scenarios to the emitter seam, one to ScalaTestRunner and one to doRunRunRunDaDoRunRun

- **Subject:** `E/TestEventLogFurtherStructureSpec.scala`: "What a suite run through ConfigMapWrapperSuite registers depends on its config map"; "A further structure marks an ignored test that only the suite instance that runs registers"; "A scope and a test that both structures of a suite run through ConfigMapWrapperSuite contain"; "A wrapped suite's beforeAll throws"; "A suite with no registration tree runs other tests than its first structure contains"; "A suite that runs its tests itself runs a test the filter drops"; "A nested suite's instance that runs registers a different tree from its first structure"; "An async suite's instance that runs registers a different tree from its first structure"; "Each test runs in an instance of its own, each registering the same tree"; "A later instance of a suite nesting suites registers a different tree from its first structure"; "A tags override drops a test its registered tags keep".
- **Problem:** Out of place. Each scenario launches with a temporary file, but its rule is when the emitter writes a further structure.
- **End state:** Move.
  - "A wrapped suite's beforeAll throws" moves to `Framework#ScalaTestRunner` (EM-003), the narrowest in-memory location that shows the message its steps state. The scenario's reporter step and its stated event-log line give the `SuiteAborted` message as "database unreachable", the message of the exception that the wrapped suite's beforeAll throws. `ConfigMapWrapperSuite.run` and `BeforeAndAfterAll.run` let that exception propagate out of the wrapper's run. `Framework` reports that exception's message for a top-level suite whose run throws (`J/tools/Framework.scala`, the `catch` around a suite's run). The Framework mock runs the suite through `SuiteRunner`, whose `RuntimeException` case (`J/tools/SuiteRunner.scala`) reports the `SuiteAborted` message "Exception encountered when invoking run on a nested suite - database unreachable" instead.
  - "A nested suite's instance that runs registers a different tree from its first structure" moves to `Runner.doRunRunRunDaDoRunRun` (EM-003), with `-Ddb=on` as the run's config map. The command-line runner runs this scenario, and its When steps name the command-line runner. Through the Framework mock, those steps would read "a build tool runs it", a wording change that rule 5 of [SPECIFICATION.md](SPECIFICATION.md) § Test placement rules does not allow. The scenario's reporter step states that the reporters are told the nested suite's events before the `SuiteCompleted` of the `Suites` that nests it. `Runner` without `-P` reports the suite events in that order. The Framework mock reports them through a `SuiteSortingReporter`, which holds the nested suite's events back until after that `SuiteCompleted`, so the reporter step would be false through the Framework mock.
  - Every other scenario moves to the emitter seam, run through the Framework mock of EM-003. The test builds a wrapped suite as `new ConfigMapWrapperSuite(classOf[…])`. `-Ddb=on` becomes the run's config map, and `-l samples.Slow` becomes its `Filter`.
- **Depends on:** EM-003
- **Source:** first analysis § 4.1, S row.

## Structure

### EM-024 Move the structure scenarios that check events to the emitter seam

- **Subject:** `E/TestEventLogStructureSpec.scala`: "A suite with a tag excluded and a test ignored"; "Every test of a suite annotated @Ignore"; "A test tagged org.scalatest.Ignore in a suite with no registration tree"; "An ignored test that the filter drops is not in the structure".
- **Problem:** Out of place. Each scenario launches `Framework` with a temporary file. It checks the structure, and also the `TestIgnored` and `TestStarting` events of the run, so it needs a run but not a launcher.
- **End state:** Move to the emitter seam, run through the Framework mock of EM-003, with `-l samples.Slow` as the run's `Filter`.
- **Depends on:** EM-003
- **Source:** first analysis § 4.1, S row.

### EM-025 Move the random-order structure scenario to the emitter seam

- **Subject:** `E/TestEventLogStructureSpec.scala` "A suite whose tests run in random order".
- **Problem:** Out of place, and repeated setup. The scenario launches `Framework` until the tests start out of declared order, up to 30 times, each with a temporary folder. The first analysis would read it at the structure seam with no loop. That location cannot show the scenario's Then "though the tests ran in another" order, which needs a run.
- **End state:** Move to the emitter seam, run through the Framework mock of EM-003. The loop stays, and each pass runs in memory.
- **Depends on:** EM-003
- **Source:** first analysis § 4.1, S row; § 8 item 5.

### EM-026 Move the Labels and structure-only scenarios to the structure seam

- **Subject:**
  - The Labels scenarios in `E/TestEventLogStructureSpec.scala`, "… declaring …" (53), and the same spec's "A suite that nests suites" and "A suite with no registration tree".
  - The production code that only the Labels launches test: the `scopesAndTestsOfRegistrationTree` overrides of `AnyFlatSpecLike`, `AnyPropSpecLike`, `AnyWordSpecLike`, `AsyncFeatureSpecLike`, `AsyncFlatSpecLike`, `AsyncFreeSpecLike`, `AsyncWordSpecLike`, the 13 `Fixture*Like` traits, `PathAnyFreeSpecLike` and `RefSpecLike`; `AnyWordSpecLike`'s `registerBranchNamed`; and the `nameLastRegisteredTest` calls in the `*FlatSpecLike` traits.
- **Problem:** Out of place. Each scenario launches with a temporary file to check one structure line, which the emitter writes before any test runs. These 53 launches and their temporary folders are the only tests of the 22 traits' changes.
- **End state:** Move to the structure seam (EM-003): `SuiteStructure.read(new samples.labels.<Sample>, Filter.default)`, or the stated suite, is passed to an `appendingTo` emitter's `addTopLevelSuite`. The written line is compared with the stated structure line, and the decoded line with the stated notation. The 22 traits are then tested in process.
- **Depends on:** EM-003
- **Source:** first analysis § 4.1, S row; § 8 item 5; emitter analysis § 2.1, the style-traits row; § 3, "The 22 style traits".
