# Test changes: the emitter's BDD scenarios

Part of [TEST-CHANGES-EMITTER.md](TEST-CHANGES-EMITTER.md). Sources and path prefixes are defined in [TEST-CHANGES-EMITTER.md](TEST-CHANGES-EMITTER.md) § Sources and paths.

The six BDD specs are `E/TestEventLog{Events,FurtherStructure,NodeEvents,Run,Structure,UserCodeRuns}Spec.scala`. This part covers the scenarios whose rule belongs to the emitter or to the structure it writes. [TEST-CHANGES-EMITTER-LAUNCHES.md](TEST-CHANGES-EMITTER-LAUNCHES.md) covers the scenarios whose rule belongs to a launcher.

## Encoder and decoder cases

### EM-014 Add the encoder and decoder cases that only BDD scenarios hold

- **Subject:** `EV/TestEventLogEncoderSpec.scala` and `EV/TestEventLogDecoderSpec.scala`.
- **Problem:** Missing. The first analysis's D verdict does not hold for two scenarios in `E/TestEventLogEventsSpec.scala`:
  - "Text: an empty text" is the only test that an empty message is written as `"message":""`, not left out as an absent value is.
  - "A cause chain with a suppressed throwable" is the only test that the frames of a cause and of a suppressed throwable are written. The encoder test of causes builds both without a stack trace.
- **End state:** Add solitary unit tests:
  - the encoder writes an empty message as an empty string, and the decoder yields it as an empty message, not an absent one;
  - in the encoder's "write its class name, message, frames, cause and suppressed throwables in order" test, the cause and a suppressed throwable each carry a frame, and the written text holds those frames.
- **Depends on:** none
- **Source:** first analysis § 4.1, D row.

## Decoder scenarios and decoder specs

### EM-015 Delete the decoder scenarios that repeat their run scenario

- **Subject:** Every scenario titled "The decoder reads the event log of: …" or "The decoder reads the structure of: …" in `E/TestEventLogNodeEventsSpec.scala` (26), `E/TestEventLogStructureSpec.scala` (60), `E/TestEventLogFurtherStructureSpec.scala` (14) and `E/TestEventLogUserCodeRunsSpec.scala` (20). Also the 7 scenarios "The decoder reads the event log of: MessagesSpec, …" in `E/TestEventLogEventsSpec.scala`.
- **Problem:** Duplicate. Each scenario decodes the lines that its paired run scenario states. The run scenario matches the written lines to those stated lines, then decodes the written lines and compares them with the same notation.
- **End state:** Delete. The paired run scenario has the same title without the "The decoder reads … of: " prefix, and it asserts the rule. `EV/TestEventLogDecoderSpec.scala` asserts the decoding of each field.
- **Depends on:** none
- **Source:** first analysis § 4.1, D row.

### EM-016 Delete the event decoder scenarios that the decoder spec repeats

- **Subject:** `E/TestEventLogEventsSpec.scala`: "The decoder reads the event log of: Text: …" (×5); "… A cause chain with a suppressed throwable"; "… A StackDepth exception"; "… A property check failure"; "… A throwable whose message is null"; "… An assertion with analysis".
- **Problem:** Duplicate. The first analysis gives the wrong reason for the last four scenarios. They do not decode the lines that their run scenario writes. They decode lines that also hold a message and a file pathname (`StatedRun.linesTheDecoderReads`). EM-018 deletes the run scenarios paired with the first six and with the property check and analysis scenarios.
- **End state:** Delete. The remaining tests are in `EV/TestEventLogDecoderSpec.scala` and in `TestEventLogEventsDecoderSpec` (in `E/TestEventLogEventsSpec.scala`):
  - escaped text: the "reading a string" tests;
  - causes, suppressed throwables, a StackDepth exception's file and line, a property check, and a throwable with no message: the "reading a throwable" tests;
  - an analysis: the "reading a ScalaTest event" test of every field of a `TestFailed`;
  - frames on a cause and a suppressed throwable, and the failed code's pathname: the two `TestEventLogEventsDecoderSpec` tests.

  The empty text has no decoder test. EM-014 adds one.
- **Depends on:** EM-014
- **Source:** first analysis § 4.1, D row.

### EM-017 Delete TestEventLogRunDecoderSpec

- **Subject:** `E/TestEventLogRunSpec.scala` `TestEventLogRunDecoderSpec`, all 4 tests.
- **Problem:** Duplicate. The decoder spec asserts the same decoding of the run's start and of each run ending.
- **End state:** Delete. `EV/TestEventLogDecoderSpec.scala`'s "reading the runStarted event" and "reading the runEnded event" tests assert the rule.
- **Depends on:** none
- **Source:** first analysis § 4.1, D row. The row places `TestEventLogDecoderSpec.scala` and `TestEventLogEncoderSpec.scala` under `E/`. Both are under `EV/`.

## What the event log keeps of each event

### EM-018 Delete the event scenarios that the encoder spec repeats

- **Subject:** `E/TestEventLogEventsSpec.scala`: "Text: a text of two lines"; "Text: a text beyond ASCII"; "Text: a text holding a lone surrogate"; "Text: a text holding a tab and a carriage return"; "Text: an empty text"; "A cause chain with a suppressed throwable"; "A property check failure"; "An assertion with analysis".
- **Problem:** Duplicate. Each scenario launches `Framework` with a temporary file to show how the encoder writes one value.
- **End state:** Delete. `EV/TestEventLogEncoderSpec.scala` asserts each rule: the "writing a string" tests; "write its class name, message, frames, cause and suppressed throwables in order"; "mark a PropertyCheckFailedException as a property check"; the test that writes every field the format keeps of a `TestFailed`; and the cases that EM-014 adds.
- **Depends on:** EM-014
- **Source:** first analysis § 4.1, D row.

### EM-019 Move the other event scenarios to the emitter seam

- **Subject:** `E/TestEventLogEventsSpec.scala`: "MessagesSpec, …: a test that …" (×7); "A StackDepth exception"; "A throwable whose message is null".
- **Problem:** Out of place. Each scenario launches `Framework` with a temporary file, but its rule is how the emitter writes a test's messages or failure.
- **End state:** Move to the emitter seam (EM-003). The message call times are recorded around the run in memory, as they are around the launch today.
- **Depends on:** EM-003
- **Source:** first analysis § 4.1, S row.

## The step every run scenario shares

### EM-020 Run the "without the runner argument" step in memory

- **Subject:** In every run scenario of the six BDD specs that has it: the run "without the runner argument", and the step "the run's reporters are told what ScalaTest 3.2.20 tells them".
- **Problem:** Repeated setup. Each such scenario launches twice: once without the runner argument, then once with it. The step also compares the run with a hand-written list (`E/StatedRun.scala`), never with 3.2.20.
- **End state:** Move. The run without the runner argument goes, with no emitter, to the same in-memory location as its scenario's run with the argument, in the entry that moves that scenario. The step's wording stays, as every existing scenario's wording does. Its claim therefore stays unchecked in the default run. `dotty/compatibility-test/src/test/scala/org/scalatest/compatibility/UpstreamCompatibilitySpec.scala` makes the real comparison with 3.2.20 under `--compat`, and recording 3.2.20's side (K:recorded-3.2.20-outcomes) is out of scope.
- **Depends on:** EM-003
- **Source:** first analysis § 4.1, "A step in every run scenario claims more than it checks"; § 8 item 5; § 10.

## Node events

### EM-021 Move the node-event scenarios to the emitter seam

- **Subject:** `E/TestEventLogNodeEventsSpec.scala`: "A suite whose tests run"; "A suite whose beforeAll throws"; "Nested suites sit under the suite that nests them"; "Sibling scopes of one text"; "Sibling scopes of one text in an async suite"; "A path suite whose tests run"; "A suite with no registration tree"; "An async suite whose tests run one after another"; "A suite wraps its reporter in its own"; "A suite runs its tests with the reporter its run was given"; "An async suite runs its tests with the reporter its run was given"; "A suite with a tag excluded and a test ignored"; "The events of tests in random order are assigned to their own nodes"; "A suite that completes"; "A nested suite's beforeAll throws"; "A Suites nests one instance twice"; "A suite runs a failed test again"; "A suite's run runs its tests twice"; "An async suite's run runs its tests twice"; "A DocSpec's markup"; "A suite's own messages"; "An info between two children of a scope".
- **Problem:** Out of place. Each scenario launches `Framework` with a temporary file, but its rule is how the emitter assigns a suite's events. The first analysis calls two of these scenarios duplicates, and on reading the code neither is one:
  - "Nested suites sit under the suite that nests them" runs the nested suites one after another. Its twin in `E/SuiteRegistrationSitesSpec.scala` runs them through a distributor.
  - "A DocSpec's markup" shows that the log assigns the markup to the suite, between its `SuiteStarting` and `SuiteCompleted`. Its twin, "A DocSpec should hand its markup off as its suite's own when it sends it", checks only that the emitter holds the markup and then releases it.
- **End state:** Move to the emitter seam (EM-003). `-l samples.Slow` becomes the run's `Filter`.
- **Depends on:** EM-003
- **Source:** first analysis § 4.1, the D and S rows.

## User code runs

### EM-022 Move the user-code scenarios to the emitter seam

- **Subject:** `E/TestEventLogUserCodeRunsSpec.scala`: "A test runs a helper"; "Tests of two nested suites each run a helper"; "Two tests each run a helper"; "A test run twice runs a helper each time"; "An async test runs a helper inside a Future"; "A test runs a helper on a thread of its own"; "A runNestedSuites override sends no SuiteStarting"; "A runNestedSuites override runs one nested suite twice"; "A suite's beforeAll runs a helper"; "A runNestedSuites override runs two suites sharing an ID in reverse order"; "A suite with no registration tree reports a test twice"; "A test reports to its suite's reporter, with no nameInfo"; "A test reports to the reporter its suite keeps, naming its suite"; "A test reports to the reporter the suite nesting it keeps, naming its suite"; "A test reports to the reporter its suite keeps, naming itself"; "A test reports to the reporter the suite nesting it keeps, naming itself"; "The test sends the message the second time it runs"; "The message is sent after the test has closed".
- **Problem:** Out of place. Each scenario launches `Framework` with a temporary file, but its rule is how the emitter assigns the events of code that a suite or test runs.
- **End state:** Move to the emitter seam (EM-003).
- **Depends on:** EM-003
- **Source:** first analysis § 4.1, S row.

## Further structures

### EM-023 Move the further-structure scenarios to the emitter seam

- **Subject:** `E/TestEventLogFurtherStructureSpec.scala`: "What a suite run through ConfigMapWrapperSuite registers depends on its config map"; "A further structure marks an ignored test that only the suite instance that runs registers"; "A scope and a test that both structures of a suite run through ConfigMapWrapperSuite contain"; "A wrapped suite's beforeAll throws"; "A suite with no registration tree runs other tests than its first structure contains"; "A suite that runs its tests itself runs a test the filter drops"; "A nested suite's instance that runs registers a different tree from its first structure"; "An async suite's instance that runs registers a different tree from its first structure"; "Each test runs in an instance of its own, each registering the same tree"; "A later instance of a suite nesting suites registers a different tree from its first structure"; "A tags override drops a test its registered tags keep".
- **Problem:** Out of place. Each scenario launches with a temporary file, but its rule is when the emitter writes a further structure.
- **End state:** Move to the emitter seam (EM-003). The test builds a wrapped suite as `new ConfigMapWrapperSuite(classOf[…])`. `-Ddb=on` becomes the run's config map, and `-l samples.Slow` becomes its `Filter`.
- **Depends on:** EM-003
- **Source:** first analysis § 4.1, S row.

## Structure

### EM-024 Move the structure scenarios that check events to the emitter seam

- **Subject:** `E/TestEventLogStructureSpec.scala`: "A suite with a tag excluded and a test ignored"; "Every test of a suite annotated @Ignore"; "A test tagged org.scalatest.Ignore in a suite with no registration tree"; "An ignored test that the filter drops is not in the structure".
- **Problem:** Out of place. Each scenario launches `Framework` with a temporary file. It checks the structure, and also the `TestIgnored` and `TestStarting` events of the run, so it needs a run but not a launcher.
- **End state:** Move to the emitter seam (EM-003), with `-l samples.Slow` as the run's `Filter`.
- **Depends on:** EM-003
- **Source:** first analysis § 4.1, S row.

### EM-025 Move the random-order structure scenario to the emitter seam

- **Subject:** `E/TestEventLogStructureSpec.scala` "A suite whose tests run in random order".
- **Problem:** Out of place, and repeated setup. The scenario launches `Framework` until the tests start out of declared order, up to 30 times, each with a temporary folder. The first analysis would read it at the structure seam with no loop. That location cannot show the scenario's Then "though the tests ran in another" order, which needs a run.
- **End state:** Move to the emitter seam (EM-003). The loop stays, and each pass runs in memory.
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
