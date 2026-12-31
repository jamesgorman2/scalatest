# JVM runs that do not complete: coverage

Part of [SPECIFICATION.md](SPECIFICATION.md), whose § Journeys holds each `J-nnn`.

## Existing tests removed

Each of these tests asserts behaviour that this feature changes or removes, or asserts only what is asserted by a scenario in [SPECIFICATION-SCENARIOS.md](SPECIFICATION-SCENARIOS.md) or by a programmer test outside this list.

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/ConsolidatedSchemaSpec.scala, JSON output validated against consolidated.schema.json / be valid if the consolidation ended while a test was running

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/testresults/state/NodeResultStateSpec.scala, A suite, scope or test / its run ended / be aborted with cause no closing event if it started but has no closing event

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/testresults/state/NodeResultStateSpec.scala, A suite, scope or test / its run ended / be aborted with cause suite aborted around if its suite reported that it aborted

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/testresults/state/NodeResultStateSpec.scala, A suite, scope or test / its run never ended / be aborted with cause not ended if it started but has no closing event

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/testresults/state/NodeResultStateSpec.scala, A suite, scope or test / its run never ended / be aborted with cause not ended if only a node below it started

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/testresults/state/NodeResultStateSpec.scala, A suite, scope or test / its run never ended / be not run if it did not start

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/testresults/state/NodeResultStateSpec.scala, A suite, scope or test / its run never ended / be not run if it did not start but another node in its suite did

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/testresults/state/NodeResultStateSpec.scala, A suite, scope or test / its run halted on a failure / be not run for another reason if the failure was that its nested suite aborted

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/testresults/state/NodeResultStateSpec.scala, A suite, scope or test / its run halted on a failure / be not run for another reason if its nested suite aborted after the failure

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/testresults/state/NodeResultStateSpec.scala, A suite, scope or test / its run has not ended / have no outcome while it has no closing event

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/testresults/state/NodeResultStateSpec.scala, A suite, scope or test / its run has not ended / be ignored if its structure marks it as ignored

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/testresults/state/NodeResultStateSpec.scala, A suite, scope or test / its run ended / end when its suite aborted if it is aborted with cause suite aborted around

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/testresults/state/NodeResultStateSpec.scala, A suite, scope or test / its run ended / be aborted with cause never opened if it is a suite with no opening or closing event

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/testresults/state/NodeResultStateSpec.scala, A suite, scope or test / its run ended / be not run if it is a test that did not run in a suite that ran

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/testresults/state/NodeResultStateSpec.scala, A suite, scope or test / its run halted on a failure / be not run, with the reason halt on failure, if it did not start and its worker died before its suite ended

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/testresults/state/NodeResultStateRulesSpec.scala, A suite, scope or test with no closing event / its run ended without recording how / be aborted with cause no closing event where it is a scope that opened

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/testresults/state/NodeResultStateRulesSpec.scala, A suite, scope or test with no closing event / its run ended without recording how / be aborted with cause no closing event where it is a suite that opened

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/testresults/state/NodeResultStateRulesSpec.scala, A suite, scope or test with no closing event / its run ended without recording how / be aborted with cause no closing event where it is a test that opened

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/testresults/state/NodeResultStateRulesSpec.scala, A suite, scope or test with no closing event / its run completed / be aborted with cause no closing event where it is a test that sent only a message

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/testresults/state/NodeResultStateRulesSpec.scala, A suite and its test with no closing event, nested in a suite that reported that it aborted / both be aborted with cause suite aborted around

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/HumanReadableOutcomeSpec.scala, Nodes without an outcome of their own when their suite aborts / A test open when its suite aborted shows `*** ABORTED ***`, in red

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/testresults/state/ModuleResultStateBuilderSpec.scala, A module / first used / throw an exception if test classes that did not run are added

Test location: remove from mill-plugin/plugin/millTest/src/org/scalatest/mill/TestClassesNotRunSpec.scala, After `scalatest/test` has halted on a failure, the consolidated output / does not show a test class, but shows the failure of its test worker, / if the worker took the class and then died, without an earlier failure

Test location: remove from mill-plugin/plugin/millTest/src/org/scalatest/mill/TestClassesNotRunSpec.scala, After `scalatest/test` has halted on a failure, the consolidated output / does not show a test class, but shows the failure of its test worker, / if the worker had a failure, took the class, and died before it recorded the class as not run

Test location: remove from mill-plugin/plugin/millTest/src/org/scalatest/mill/TestClassesNotRunSpec.scala, After `scalatest/test` has halted on a failure, the consolidated output / does not show a test class, but shows the failure of its test worker, / if the worker takes its test classes one at a time, and did not start the class because it had stopped recording

Test location: remove from mill-plugin/plugin/millTest/src/org/scalatest/mill/TestClassesNotRunSpec.scala, After `scalatest/test` has halted on a failure, the consolidated output / does not show a test class, but shows the failure of its test worker, / if the worker received all its test classes at once, and did not start the class because it had stopped recording

Test location: remove from mill-plugin/plugin/millTest/src/org/scalatest/mill/TestClassesNotRunSpec.scala, Without `--halt-on-failure`, a waiting test class is not shown as not run after its module's only test worker dies

Test location: remove from mill-plugin/plugin/millTest/src/org/scalatest/mill/TestClassesNotRunSpec.scala, After `scalatest/test` has halted on a failure, the consolidated output / shows a test class as not run / if a test worker recorded the class as not run and then died

Test location: remove from mill-plugin/plugin/millTest/src/org/scalatest/mill/TestClassesNotRunSpec.scala, After `scalatest/test` has halted on a failure, the consolidated output / shows a test class as not run / if its test worker did not start, and would have received all its test classes at once

Test location: remove from mill-plugin/plugin/millTest/src/org/scalatest/mill/TestClassesNotRunSpec.scala, After `scalatest/test` has halted on a failure, the consolidated output / shows only the results of a test class / that ran in a wrapper suite, under the class name of the wrapper suite

Test location: remove from mill-plugin/plugin/millTest/src/org/scalatest/mill/TestClassesNotRunSpec.scala, After `scalatest/test` has halted on a failure, the consolidated output / shows only the results of a test class / that two test workers took, if one of them had halted and the other ran the class

Test location: remove from mill-plugin/plugin/millTest/src/org/scalatest/mill/TestClassesNotRunSpec.scala, After `scalatest/test` has halted on a failure, the consolidated output / shows only the results of a test class / whose file was deleted from the queue while a test worker was taking the class

Test location: remove from mill-plugin/plugin/millTest/src/org/scalatest/mill/TestClassesNotRunSpec.scala, After `scalatest/test` has halted on a failure, the consolidated output / does not show that no tests matched, if a module has a test class that is not run and the arguments filter the tests

Test location: remove from mill-plugin/plugin/millTest/src/org/scalatest/mill/TestClassesNotRunSpec.scala, After `scalatest/test` has halted on a failure, the consolidated output / shows a module as failed, but does not show any of its test classes as not run, if the claims of a test worker cannot be read

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/testresults/state/RunResultStateBuilderSpec.scala, A run / it halted on a failure / list the test classes that it recorded as not run, in order of class name and without duplicates

Test location: remove from dotty/consolidation/src/test/scala/org/scalatest/consolidation/testresults/state/RunResultStateBuilderSpec.scala, A run / it did not record a test class as not run / not list any test class as not run, even if one of its suites did not start

## Journey coverage

These existing tests cover steps of several journeys:

- E-1: `NodeResultStateSpec`, "A suite, scope or test / its run never ended / keep the outcome that its closing event reported"
- E-2: `RunResultStateBuilderSpec`, "A run / its outcome is decided / be aborted with cause run not ended where it ended without recording how"
- E-3: `ScalatestTestResultSpec`, "A worker that dies fails scalatest/test / A test calling System.exit(0) fails scalatest/test"

| Journey | Step | Covered by |
|---|---|---|
| J-001 | Priya runs the tests of `samples` | S-006, S-009, S-013, S-015, S-016, S-017, S-034, S-035, S-038, S-039 |
| J-001 | The run should be aborted, with the reason process failed | S-021; existing: E-2 |
| J-001 | The test "opens" should be succeeded | existing: E-1 |
| J-001 | The test "exits" should be aborted, with the reason incomplete | S-001, S-002, S-003, S-019, S-029, S-032, S-033 |
| J-001 | The test "closes" should be not run, with the reason could not start | S-006, S-007, S-020, S-029, S-030, S-032, S-033, S-037 |
| J-001 | `InvoiceSuite` should be not run, with the reason could not start | S-013, S-018, S-020, S-024, S-030, S-032 |
| J-001 | `InvoiceSuite` should be shown directly under `samples` | S-013, S-018 |
| J-001 | The test command should fail | existing: E-3 |
| J-002 | Priya runs the tests of `samples` | S-010, S-022, S-025, S-026, S-036 |
| J-002 | The run should be aborted | S-031; existing: E-2 |
| J-002 | `LedgerSuite` should be aborted, with the reason incomplete | S-010, S-019 |
| J-002 | `LedgerSuite` should be shown inside the run | S-010, S-011, S-012, S-031 |
| J-002 | `InvoiceSuite` should be not run, with the reason could not start | S-013 |
| J-002 | `InvoiceSuite` should be shown directly under `samples` | S-013 |
| J-002 | The test command should fail | existing: E-3 |
| J-003 | Priya runs the tests of `samples` | S-008, S-009, S-014, S-027 |
| J-003 | The run should be stopped | existing: `FrameworkStopSpec`, "A build tool's run with the emitter on / where a test of its first suite requests a stop / closes with RunStopped, carrying the run's duration" |
| J-003 | The remaining tests of `LedgerSuite` should be not run, with the reason run stopped | S-008, S-029, S-032, S-033 |
| J-003 | `InvoiceSuite` should be not run, with the reason run stopped | S-014, S-018, S-027, S-032 |
| J-003 | `InvoiceSuite` should be shown directly under `samples` | S-014 |
| J-003 | The test command should fail | existing: `RunReadSideSpec`, "A run whose suites have not failed / have failed where it reported that it stopped" |
| J-004 | Priya runs the tests of `samples` | S-013 |
| J-004 | `samples` should have a failure that holds what the test worker printed | existing: `ScalaTestWorkerSpec`, "Running a worker / the worker's process ended without writing its result, as where its JVM died, before its run started / attach a failure that names the worker and gives what its process wrote" |
| J-004 | `LedgerSuite` and `InvoiceSuite` should each be not run, with the reason could not start | S-013 |
| J-004 | `LedgerSuite` and `InvoiceSuite` should each be shown directly under `samples` | S-013 |
| J-004 | The test command should fail | existing: `WorkerThatCannotStartSpec`, "A worker that cannot start / A worker that cannot start fails scalatest/test, and the other fork groups' runs are kept" |
| J-005 | Priya runs the tests of `samples` | S-021 |
| J-005 | The run of `LedgerSuite` should be aborted, with the reason process failed | S-021 |
| J-005 | The test "opens" should be succeeded | existing: E-1 |
| J-005 | The test "exits" should be aborted, with the reason incomplete | S-001 |
| J-005 | The test "closes" should be not run, with the reason could not start | S-006 |
| J-005 | Every test of `InvoiceSuite` should be succeeded | S-017, S-021 |
| J-005 | `InvoiceSuite` should be shown inside the other run | S-017, S-021 |
| J-005 | The test command should fail | existing: E-3 |
| J-006 | Priya runs the tests of `samples` | S-005, S-028 |
| J-006 | `LedgerSuite` should be aborted with the `StackOverflowError` | S-005 |
| J-006 | The test "opens" should be succeeded | existing: E-1 |
| J-006 | The test "overflows" should be aborted, with the reason incomplete | S-001 |
| J-006 | The test "closes" should be not run, with the reason could not start | S-007, S-023 |
| J-006 | Every test of `InvoiceSuite` should be succeeded | S-028 |
| J-006 | The test command should fail | existing: `ExecutionNodeFailedSpec`, "A test / have failed where it was aborted" |

## Epic coverage

| Epic requirement | Covered by |
|---|---|
| R-194 | S-025, S-026, S-027 |
| R-130c | S-010, S-012, S-013, S-014, S-015, S-016, S-017, S-018, S-019, S-034, S-038, S-039 |
| R-188 | S-013, S-014, S-018, S-024, S-038, S-039 |
| R-195 | S-010, S-011, S-012, S-017, S-019, S-031 |
| R-105 | S-011 |
| R-097b | S-022 |
| R-095a | S-009 |
| R-186 | S-006, S-007, S-008, S-013, S-014, S-018, S-020, S-023, S-024, S-032, S-033, S-038, S-039 |
| R-095b | S-001, S-002, S-003, S-005, S-010, S-019, S-032, S-033 |
| R-183 | S-032 |
| R-106c | S-030, S-031, S-037 |
| R-144 | S-031, S-035, S-036 |
| R-196 | S-029, S-030, S-037 |
| R-197 | S-038, S-039 |
| R-102 | S-021, S-031 |
| R-073 | S-010, S-022 |
