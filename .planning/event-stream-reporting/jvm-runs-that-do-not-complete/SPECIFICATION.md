# JVM runs that do not complete

Scale: feature.

## Summary

When a test worker dies or cannot start, or its run stops, the consolidated output does not show every test class and test that this affected. A developer cannot tell which test class ended the test worker's process while the class's suite was being built, or which test classes never ran. A test that never ran because of another failure is shown as a failure of its own. This feature shows what was running as *incomplete* and what a failure or a stop kept from running as *not run*, so that only the cause is shown as a failure.

## Plan

[Plan: JVM runs that do not complete](https://github.com/jamesgorman2/scalatest/issues/491)

## Spec documents

- [SPECIFICATION-SCENARIOS.md](SPECIFICATION-SCENARIOS.md) — the scenarios.
- [SPECIFICATION-COVERAGE.md](SPECIFICATION-COVERAGE.md) — the existing tests that this feature removes, what covers each journey step, and what covers each epic requirement.
- [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md) — how ScalaTest core, the consolidation library and the Mill plugin record and decide what did not complete, and how it is tested.

## Scope

These terms are used throughout:

- A *test worker* is a JVM process that Mill starts to run some of a module's test classes. A test worker hosts at most one run.
- A test worker *dies* where its process ends without giving Mill the worker's result.
- The *worker's result* is what a test worker gives Mill as it ends normally. It identifies each test that reported an outcome by its test class, its name and, for a test of a nested suite, that suite's `suiteId`. It identifies each suite that aborted by its test class. Where the worker's result does not tell several tests apart, it *names* all of them.
- The test classes *assigned* to a test worker are those that its Mill claim files name or, where the module sets `testBatchFrameworkTasks`, every test class in the list that the worker was given.
- A run *starts on* a test class where its test event log reports that the run is about to build the class's suite.
- A run's test event log is *lost* where the run's test worker gives Mill its result, but no event read from the log says how the run ended.
- Nothing is read from a run's test event log after the first error in reading it, as where the log cannot be opened or one of its lines cannot be decoded. To decide what the consolidated output shows, an event that is not read counts as one that the run did not send.
- A run *ran* a test class where the run started on the class, or where the run's test event log is lost and the worker's result names the class.
- A suite, scope or test *ran* where any of these hold, except that only the next item applies to a suite that did not start because its run had halted on a failure:
  - an event of its run reports it;
  - it is the suite of a test class that its run ran;
  - it is a test that is not ignored and that the worker's result names, and its run's test event log is lost;
  - a node below it ran.
- A suite that did not start because its run had halted on a failure *ran* only where one of its own tests ran.
- A registered test that never ran is *attributed* where the run ran a test with the same ScalaTest test name, in a suite with the same `suiteId`, at another place in the test structure.
- A registered suite or scope that never ran is *attributed* where it has registered tests below it and all of them are attributed.
- Where a suite asked its run to stop, the run *stopped* during that suite's test class, even where the suite then reported that it completed.
- *Halt on failure* is the existing reason for the outcome not run. It applies to what `--halt-on-failure` kept from starting. It applies to a test class that was assigned to test workers only where the run of each of them reported that it did not start the class because it had halted. It applies to a registered suite, scope or test only where its run reported that it had halted. This feature does not change what it applies to.

This feature creates or changes:

- **The run's test event log.** The log is the contract between a run and what reads the log. Each run that `scalatest/test` starts reports each test class that it starts on, by the class's fully qualified name, just before it builds the class's suite. This report decides the outcome and the place of the test class, even where the suite never starts.
- **The reason *incomplete*.** *Incomplete* is a reason for the outcome aborted, which is a failing outcome. It applies to each suite, scope or test that ran and whose end no event reports, whatever happened to its run. A suite that reported that it aborted keeps its own error and does not have this reason. Runs and modules keep their own reasons, *process failed* and *not ended*.
- **The reasons *could not start* and *run stopped*.** These are reasons for the outcome not run, which is not a failing outcome. The first of these that applies to a registered suite, scope or test that never ran, and that is neither ignored nor attributed, gives its outcome:
  1. Not run, with the reason halt on failure, where that reason applies.
  2. Not run, with the reason could not start, where either of these holds:
     - a suite above it reported that it aborted;
     - the suite of its test class had not ended, and its run either has not ended or ended without reporting that it completed or stopped.
  3. Not run, with the reason run stopped, where its run stopped during its test class or before the suite of its test class ended.
  4. Aborted, with the reason not run, in every other case, because its own suite skipped it.
- **Test classes that no run ran.** The consolidated output shows each such test class at most once, directly under its module and after the module's runs. A test class that a run reported as a suite, such as a nested suite, is not shown again. The first of these that applies gives the outcome of the test class:
  1. Not shown, where the claim files of one of the module's test workers cannot be read and the class is not known to be assigned to any test worker. The module then has a failure that names the class.
  2. Not run, with the reason halt on failure, where that reason applies.
  3. Not run, with the reason could not start, where any of these hold:
     - the class was assigned to a test worker that died, that had no run, that could not be started, or whose run's test event log was lost;
     - the class was assigned to a test worker whose run has not ended, or ended without reporting that it completed or stopped;
     - the class was left in its fork group's queue when the group's last test worker ended;
     - no test worker was started for the class's fork group;
     - the class's module failed before it started a test worker.
  4. Not run, with the reason run stopped, where the class was assigned to a test worker whose run stopped.
  5. Not shown, where the class was assigned only to test workers whose runs completed. The class does not affect the test command.
- **A test class that no test worker took.** A module that has a test class that is not run with the reason could not start, and that has not failed for another reason, has a failure that names each such class. This happens where a class is left in Mill's test queue although every test worker ended normally. The test command therefore fails wherever a test class is not run.
- **Test classes without a reported suite.** A test class that a run ran and did not report as a suite is shown by its fully qualified class name, and takes its place by that name among the run's suites.
- **Runs whose test event log is lost.** The worker's result decides what ran. The consolidated output does not take the outcome of a test from the worker's result.
- **The human-readable output.** It gives the reasons incomplete, could not start and run stopped beside the outcome, as it does for halt on failure. Where it prints in colour, anything that is not run with the reason could not start or run stopped, and has not failed, is orange. Anything that is not run with the reason halt on failure stays yellow, and anything that has failed stays red. It shows the line of a run that completed without running any of the test classes assigned to its test worker.
- **The JSON output.** It gives the reasons incomplete, could not start and run stopped.
- **The documentation.** `mill-plugin/README.md`, `mill-plugin/JSON.md` and `mill-plugin/consolidated.schema.json` describe the three reasons, what each applies to, and where the consolidated output shows a test class that no run ran. `mill-plugin/README.md` also describes the failure of a module whose test class no test worker took.

### Out of scope

- Interrupting `scalatest/test`, such as by Ctrl-C. The command does not regain control after it is interrupted.
- A file that `scalatest/test` writes to list a module's test classes.
- Test classes that `-m`, `-w` or `-s` excludes. They are excluded before test classes are assigned, and are not shown.

## Journeys

### J-001 A developer finds the test that ended its process

Goal: Priya, a developer, finds which test crashed, and what it kept from running.

Journey test: no

* The module `samples` has the test classes `LedgerSuite` and `InvoiceSuite`
* `samples` has one test worker, which takes `LedgerSuite` first
* `LedgerSuite` has the tests "opens", "exits" and "closes", in that order
* The test "exits" ends its process
* Priya runs the tests of `samples`
* The run should be aborted, with the reason process failed
* The test "opens" should be succeeded
* The test "exits" should be aborted, with the reason incomplete
* The test "closes" should be not run, with the reason could not start
* `InvoiceSuite` should be not run, with the reason could not start
* `InvoiceSuite` should be shown directly under `samples`
* The test command should fail

### J-002 A developer finds the test class that ended its process as its suite was built

Goal: Priya, a developer, finds the test class that crashed when no test had started.

Journey test: no

* The module `samples` has the test classes `LedgerSuite` and `InvoiceSuite`
* `samples` has one test worker, which takes `LedgerSuite` first
* `LedgerSuite` ends its process while its suite is being built
* Priya runs the tests of `samples`
* The run should be aborted
* `LedgerSuite` should be aborted, with the reason incomplete
* `LedgerSuite` should be shown inside the run
* `InvoiceSuite` should be not run, with the reason could not start
* `InvoiceSuite` should be shown directly under `samples`
* The test command should fail

### J-003 A developer sees what a stopped run skipped

Goal: Priya, a developer, finds what did not run after a suite stopped the run.

Journey test: no

* The module `samples` has the test classes `LedgerSuite` and `InvoiceSuite`
* `samples` has one test worker, which takes `LedgerSuite` first
* `LedgerSuite` stops its run after its test "opens"
* Priya runs the tests of `samples`
* The run should be stopped
* The remaining tests of `LedgerSuite` should be not run, with the reason run stopped
* `InvoiceSuite` should be not run, with the reason run stopped
* `InvoiceSuite` should be shown directly under `samples`
* The test command should fail

### J-004 A developer sees what did not run when a test worker cannot start

Goal: Priya, a developer, learns which test classes a test worker's failed startup kept from running.

Journey test: no

* The module `samples` has the test classes `LedgerSuite` and `InvoiceSuite`
* `samples` has a JVM option that keeps its test worker from starting
* Priya runs the tests of `samples`
* `samples` should have a failure that holds what the test worker printed
* `LedgerSuite` and `InvoiceSuite` should each be not run, with the reason could not start
* `LedgerSuite` and `InvoiceSuite` should each be shown directly under `samples`
* The test command should fail

### J-005 A developer sees that another worker's test class was not affected

Goal: Priya, a developer, sees that a crash in one test worker did not change the results of another.

Journey test: no

* The module `samples` has the test classes `LedgerSuite` and `InvoiceSuite`
* `samples` has two test workers, each running one of the test classes
* `LedgerSuite` has the tests "opens", "exits" and "closes", in that order
* The test "exits" ends its process
* Priya runs the tests of `samples`
* The run of `LedgerSuite` should be aborted, with the reason process failed
* The test "opens" should be succeeded
* The test "exits" should be aborted, with the reason incomplete
* The test "closes" should be not run, with the reason could not start
* Every test of `InvoiceSuite` should be succeeded
* `InvoiceSuite` should be shown inside the other run
* The test command should fail

### J-006 A developer sees that the next test class ran after a suite aborted in the same worker

Goal: Priya, a developer, sees that a suite that aborted did not keep the next test class from running.

Journey test: no

* The module `samples` has the test classes `LedgerSuite` and `InvoiceSuite`
* `samples` has one test worker, which takes `LedgerSuite` first
* `LedgerSuite` has the tests "opens", "overflows" and "closes", in that order
* The test "overflows" throws a `StackOverflowError`
* Priya runs the tests of `samples`
* `LedgerSuite` should be aborted with the `StackOverflowError`
* The test "opens" should be succeeded
* The test "overflows" should be aborted, with the reason incomplete
* The test "closes" should be not run, with the reason could not start
* Every test of `InvoiceSuite` should be succeeded
* The test command should fail
