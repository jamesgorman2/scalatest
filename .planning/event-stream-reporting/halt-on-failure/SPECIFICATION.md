# `--halt-on-failure`

Scale: feature.

## Summary

`scalatest/test` runs the tests of every selected test module, even after one has failed. On a large build, a developer who only needs to know that something is broken waits for every other test. With `--halt-on-failure`, once `scalatest/test` knows of a failure, it does not start any more modules' tests or test classes, and a test class that has failed does not start any more tests. The consolidated output shows what did not start.

## Plan

[Plan: `--halt-on-failure`](https://github.com/jamesgorman2/scalatest/issues/455)

## Spec documents

- [SPECIFICATION-SCENARIOS.md](SPECIFICATION-SCENARIOS.md) — the scenarios, what covers each journey step, and what covers each epic requirement.
- [TECHNICAL-DESIGN.md](TECHNICAL-DESIGN.md) — how `scalatest/test` learns of each kind of failure, how it stops work at three levels, how what did not start is recorded and shown, and how this is tested in memory.
- [TECHNICAL-DESIGN-DECISIONS.md](TECHNICAL-DESIGN-DECISIONS.md) — the decisions behind the technical design.

## Scope

These terms are used throughout:

- `scalatest/test` *halts on failure* where it is given `--halt-on-failure`, or where the `ConsolidatedTest` module that runs it sets `.haltOnFailure`.
- `scalatest/test` *has halted* once it halts on failure and has learned of a failure. `scalatest/test` learns of a failed test when the test's run reports the failure, not when the test's module ends. `scalatest/test` learns of a failed check once every selected module has been checked. Where `scalatest/test` refuses a module, `scalatest/test` does not halt, even where the check of another module has failed.
- A *failure* is anything that makes a node of the consolidated output fail, such as a failed or canceled test, an aborted suite, a test worker that dies, a module that does not compile, or a check that fails.
- A *check* is what `scalatest/test` does for each selected test module before any test starts, to find whether it can run the module's tests. A check *fails* only where it ends in an error without finding whether `scalatest/test` can run the module's tests, such as where a dependency of the module does not resolve.
- `scalatest/test` *cannot run* a selected test module where the module's check finds one of the reasons that `mill-plugin/README.md` § Module selectors lists, such as an argument in the module's `testArgsDefault` that ScalaTest does not recognise.
- `scalatest/test` *refuses* each module that it cannot run, once every selected module has been checked, whether or not `scalatest/test` halts on failure. `scalatest/test` then fails before any test starts, names each refused module, and does not produce any consolidated output.
- A test class *has failed* once it has reported a failed or canceled test, or once it or a suite nested in it has aborted.
- A test worker *has stopped recording* where it can record nothing more of its run although the run has not ended. A test worker stops recording in two cases:
  - ScalaTest cannot read the structure of a test class that is about to start, which is its nested suites, scopes, tests and tags, as where the class's `nestedSuites` method throws;
  - something that the run reports cannot be encoded or written.
- A test class *waits* where its module's tests have started and no test worker has taken the class.
- A nested suite, scope or test *ran* where its run reports it or a node below it. Where a nested suite did not start because `scalatest/test` had halted, the suite ran only where one of its own tests ran. A test of a suite nested in it does not count. ScalaTest can run a suite's tests before the suite starts, as it does for its path traits, `PathAnyFunSpec` and `PathAnyFreeSpec`.
- *Not run* is the outcome of what neither started nor ran because `scalatest/test` had halted: a test module, a test class of a module whose tests started, or a nested suite, scope or test of a test class that started. *Not run* is never a failure. It has a reason, which is *halt on failure*. The consolidated output can also show as not run a test class that did not start because its test worker died, as § Requirements states. *Not run* does not cover these:
  - a test class that its test worker passed over, that is, did not start when the class's turn came, after the test worker had stopped recording;
  - a nested suite, scope or test left unstarted by a failure that the test worker could not record.
- An *ignored* test is one that its suite marks as ignored. It is shown as ignored, and never as not run, even where its test class failed before reaching it.

This feature creates or changes:

- **The command line.** `--halt-on-failure` is an argument of `scalatest/test`. It takes no value and goes before the `--` that starts the test arguments.
- **The argument value of a `ConsolidatedTest` module.** The method `.haltOnFailure` takes no value.
- **What starts once `scalatest/test` has halted.** `scalatest/test` starts no further module's tests, test worker or waiting test class, except as § Requirements states. It waits for whatever is already running, and then ends as it does without `--halt-on-failure`.
- **A test worker in which a test class has failed.** Where `scalatest/test` halts on failure and the test worker does not stop recording, such a test worker starts no further test or test class, and its run ends as stopped.
- **A test worker that has stopped recording.** Where `scalatest/test` halts on failure, such a test worker starts no further test class. The consolidated output shows its run as aborted, as it does without `--halt-on-failure`.
- **The consolidated output.** The human-readable and JSON outputs show what is not run, with the reason.
  - The JSON output shows each module, test class, nested suite, scope and test that is not run.
  - The human-readable output shows each module, test class, nested suite, scope and test that is not run, except what is below a scope or nested suite that is not run and has no node below it that ran. For such a scope or nested suite, the human-readable output gives the number of nodes below it that are not run.
  - The summary line counts what is not run only in the number of suites or tests expected. The test classes of a module that is not run are not counted.
- **The documentation.** `mill-plugin/README.md` describes `--halt-on-failure`, `.haltOnFailure`, the outcome *not run*, why the run of a failed test class is shown as stopped, and what the consolidated output shows and leaves out where a test worker has stopped recording. It no longer says without qualification that every selected module runs. `mill-plugin/JSON.md` and `mill-plugin/consolidated.schema.json` describe the outcome *not run* and its reason.

### Out of scope

- A fatal error in Mill's own JVM, such as an `OutOfMemoryError` in a compile. It ends `scalatest/test` as it does without `--halt-on-failure`.
- Modules, test classes, nested suites, scopes and tests that did not start for any reason other than that `scalatest/test` had halted, such as those left in a run that a suite had already asked ScalaTest to stop. How the consolidated output shows them does not change, except as § Requirements states.
- Nodes that started and did not finish. How the consolidated output shows them does not change.
- A test class that runs its own tests without checking whether ScalaTest has been asked to stop. Such a class runs to its end, and the consolidated output shows the result of each of its tests.
- Interrupting a test that is already running.
- Adding `--halt-on-failure` to a `mill` command that names a `ConsolidatedTest` module. Such a command takes no further argument.

## Journeys

### J-001 `scalatest/test` halts after a test fails

Goal: Priya, a developer, learns of a failure without waiting for the tests that have not started.

Journey test: yes, complex: the outcome depends on what several modules and their test workers are doing when the test fails.

Test location: create mill-plugin/plugin/millTest/src/org/scalatest/mill/HaltOnFailureJourneySpec.scala

* Priya's build has the test modules `core.test`, `api.test` and `web.test`
* Priya runs `scalatest/test` on all three modules, halting on failure
* `core.test` and `api.test` are each running one test class
* `core.test` and `api.test` each have another test class waiting
* `web.test` has not started
* A test in the running test class of `core.test` fails
* The running test class of `core.test` should not start any more tests
* The running test class of `api.test` should finish
* The waiting test classes should not start
* The tests of `web.test` should not start
* The consolidated output should show the results of the test classes that ran
* The consolidated output should show the tests that the failed test class did not start as not run
* The consolidated output should show each waiting test class as not run
* The consolidated output should show `web.test` as not run
* `scalatest/test` should fail, naming only `core.test`

### J-002 `scalatest/test` halts after a module fails to compile

Goal: Priya, a developer, learns that a module does not compile without waiting for the tests that have not started.

Journey test: yes, complex: the failure comes from a module whose tests never start, while another module's test workers are running.

Test location: create mill-plugin/plugin/millTest/src/org/scalatest/mill/HaltOnFailureJourneySpec.scala

* Priya's build has the test modules `core.test`, `api.test` and `web.test`
* Priya runs `scalatest/test` on all three modules, halting on failure
* `core.test` is running one test class
* `core.test` has another test class waiting
* `web.test` has not started
* `api.test` fails to compile
* The running test class of `core.test` should finish
* The waiting test class of `core.test` should not start
* The tests of `web.test` should not start
* The consolidated output should show the results of the test class that ran
* The consolidated output should show the compile failure of `api.test`
* The consolidated output should show the waiting test class of `core.test` as not run
* The consolidated output should show `web.test` as not run
* `scalatest/test` should fail, naming only `api.test`

### J-003 A failed check stops every module's tests from starting

Goal: Priya, a developer, learns before any test starts that the check of a module has failed.

Journey test: no

* Priya's build has the test modules `api.test`, `core.test` and `web.test`
* Priya runs `scalatest/test` on all three modules, halting on failure
* `web.test` has not been checked
* The check of `api.test` fails
* `web.test` should still be checked
* The tests of `core.test` and `web.test` should not start
* The consolidated output should show the failure of `api.test`
* The consolidated output should show `core.test` and `web.test` as not run
* `scalatest/test` should fail, naming only `api.test`

### J-004 A build author sets a `ConsolidatedTest` module to halt on failure

Goal: Tomasz, a build author, makes the integration tests halt on failure for everyone who runs them.

Journey test: no

* Tomasz defines the `ConsolidatedTest` module `integrationTests`, which halts on failure
* Priya runs `integrationTests`
* The tests of one selected module have not started
* A test of another selected module fails
* The tests of the module that has not started should not start
* `integrationTests` should fail

## Requirements

- FR-001 Where Mill starts to compile a selected module once `scalatest/test` has halted, as Mill can do until the task that failed has ended, `scalatest/test` must not start that module's tests.
- FR-002 Where a test worker that has had no failure of its own starts a waiting test class after `scalatest/test` has halted, the consolidated output must show the class with its results and not as not run.
- FR-004 Where a test worker dies after it takes a test class, and before it starts the class or passes the class over because of an earlier failure, the consolidated output must show the failure of the test worker, as without `--halt-on-failure`. Where no other test worker starts the class, one of these also applies:
  - Where, on Windows, `scalatest/test` halted, or another test worker took the class, at the moment that the test worker that died took it, the consolidated output may either leave the class out or show it as not run.
  - In every other case, the consolidated output must leave the class out, as without `--halt-on-failure`.
- FR-006 Where `scalatest/test` halts on failure, a test worker that has stopped recording must start no further test class. Where the test class that it is on has failed by then, or where the failure of that class is what could not be recorded, that class must start no further test. Otherwise that class must run to its end, even where one of its tests then fails.
- FR-007 Where `scalatest/test` halts on failure, the consolidated output must leave out each test class that a test worker passes over after it has stopped recording, whether the test worker takes its test classes one at a time or was given all of them at once.
- FR-008 If a suite of ScalaTest's path traits, `PathAnyFunSpec` and `PathAnyFreeSpec`, is a test class that has started, or is nested at any depth in a test class as that class starts, the consolidated output must show the result of each of the suite's tests that the ScalaTest arguments of its run do not exclude. The consolidated output must show each of these results once, unless the suite starts more than once. Both rules apply whether or not `scalatest/test` halts on failure, even after one of the tests has failed, and even if the nested suite does not start, or starts only after its test class has ended. If a suite around such a nested suite did not start because `scalatest/test` had halted, the consolidated output must show the suite around it as not run, with the nested suite and its results below it. If the suite around it did not start for any other reason, the consolidated output must show the suite around it as aborted, with the nested suite and its results below it. This requirement applies only if the test worker neither dies nor stops recording before the test class ends.
