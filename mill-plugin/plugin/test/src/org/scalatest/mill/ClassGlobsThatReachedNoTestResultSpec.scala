package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.RunEvent
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.WorkerRun.Ending.EndedWithResult
import org.scalatest.mill.WorkerRun.Ending.EndedWithoutResult

final class ClassGlobsThatReachedNoTestResultSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers {

  private val coreTest: ModuleName = ModuleName("core.test")

  private val classGlobs: Seq[ClassGlob] = Seq(ClassGlob("samples.StackSpec"))

  private def givenTheBackground(): ConsolidationUnderTest = {
    Given("Priya's test command was given the class glob `samples.StackSpec`")
    And("no run of `core.test` reported a test result")
    new ConsolidationUnderTest
  }

  private def addCompletedRunWithNoTestResult(consolidation: Consolidation, workerWroteResult: Boolean): Unit =
    consolidation.addRun(coreTest) { feed =>
      Seq(EventLogs.runStarted, EventLogs.runEndedCompleted).foreach(line => feed.add(RunEvent.decode(line)))
      feed.workerEnded(workerWroteResult)
    }

  private def failuresOfCoreTestOnceTheLastTestWorkerEnds(consolidationUnderTest: ConsolidationUnderTest, workerEndings: Seq[WorkerRun.Ending]): Seq[String] = {
    JvmTestModuleRun.reportNoTestResultForClassGlobs(consolidationUnderTest.consolidation, coreTest, classGlobs, everyForkGroupLaidOut = true, workerEndings)
    consolidationUnderTest.end()
    consolidationUnderTest.jsonOutput.moduleNode(coreTest).failureMessages
  }

  Feature("Error for class globs that reached no test result") {
    info("The error for class globs that reached no test result can be attached to a module once:")
    info("- class globs are given;")
    info("- every test worker of the module has ended; and")
    info("- no run of the module has reported a test result.")
    info("A test result is a report, in an event that ScalaTest sends, of a test as succeeded, failed, ignored, pending or canceled, or of a suite as aborted.")
    info("A test worker's result is the record of the worker's tests that the worker writes for Mill as the worker ends normally.")
    info(
      "The error for class globs that reached no test result is left out where a test worker ended without writing its result while a run of the worker's module is aborted or stopped. " +
        "The error is left out whatever aborted that run, including where the run was aborted with reason process failed after the run reported that it completed."
    )

    Scenario("Class globs that reached no test result add no error where a run that reported that it completed was aborted with reason process failed") {
      val consolidationUnderTest = givenTheBackground()
      Given("a run of `core.test` was aborted with reason process failed after it reported that it completed")
      addCompletedRunWithNoTestResult(consolidationUnderTest.consolidation, workerWroteResult = false)

      When("the last test worker of `core.test` ends without writing its result")
      val failureMessages = failuresOfCoreTestOnceTheLastTestWorkerEnds(consolidationUnderTest, Seq(EndedWithoutResult))

      Then("the error for class globs that reached no test result should not be attached to `core.test`")
      failureMessages should not contain ClassGlob.noTestMatchedMessage(classGlobs)
    }

    Scenario("Class globs that reached no test result add an error where every test worker of the module wrote its result") {
      val consolidationUnderTest = givenTheBackground()
      Given("every other test worker of `core.test` ended having written its result")
      addCompletedRunWithNoTestResult(consolidationUnderTest.consolidation, workerWroteResult = true)

      When("the last test worker of `core.test` ends having written its result")
      addCompletedRunWithNoTestResult(consolidationUnderTest.consolidation, workerWroteResult = true)
      val failureMessages = failuresOfCoreTestOnceTheLastTestWorkerEnds(consolidationUnderTest, Seq(EndedWithResult, EndedWithResult))

      Then("the error for class globs that reached no test result should be attached to `core.test`")
      failureMessages should contain(ClassGlob.noTestMatchedMessage(classGlobs))
    }
  }
}
