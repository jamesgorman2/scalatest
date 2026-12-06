package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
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

  private val stackSpecWithAnOpenedTestThatHasNoClosingEvent: SampleSuite = SampleSuite("StackSpec", Seq(SampleTest.withoutClosingEvent("pushes")))

  private def failuresOfCoreTestOnceTheLastTestWorkerEnds(consolidationUnderTest: ConsolidationUnderTest, workerEndings: Seq[WorkerRun.Ending]): Seq[String] = {
    JvmTestModuleRun.reportNoTestResultForClassGlobs(consolidationUnderTest.consolidation, coreTest, classGlobs, everyForkGroupLaidOut = true, workerEndings)
    consolidationUnderTest.end()
    consolidationUnderTest.jsonOutput.moduleNode(coreTest).failureMessages
  }

  Feature("Failure for class globs that reached no test result") {
    info(
      "Where class globs are given, the failure for class globs that reached no test result is attached to a module once every test worker of the module has ended and no run of the module has reported a test result."
    )
    info("The failure for class globs that reached no test result is left out where:")
    info("- laying out the files of a fork group of the module, or starting or running a test worker of the module, failed; or")
    info("- a test worker of the module ended without writing its result and, once every test worker of the module has ended, either:")
    info("  - another failure is attached to the module; or")
    info("  - a run of the module is aborted or stopped.")

    Scenario("Class globs that reached no test result add no failure where a run of the module is aborted") {
      val consolidationUnderTest = givenTheBackground()
      Given("a run of `core.test` is aborted")
      SampleSuite.addRun(consolidationUnderTest.consolidation, coreTest, Seq(stackSpecWithAnOpenedTestThatHasNoClosingEvent))

      When("the last test worker of `core.test` ends without writing its result")
      val failureMessages = failuresOfCoreTestOnceTheLastTestWorkerEnds(consolidationUnderTest, Seq(EndedWithoutResult))

      Then("the failure for class globs that reached no test result should not be attached to `core.test`")
      failureMessages should not contain ClassGlob.noTestMatchedMessage(classGlobs)
    }

    Scenario("Class globs that reached no test result add a failure where every test worker of the module wrote its result") {
      val consolidationUnderTest = givenTheBackground()
      Given("every other test worker of `core.test` ended having written its result")

      When("the last test worker of `core.test` ends having written its result")
      val failureMessages = failuresOfCoreTestOnceTheLastTestWorkerEnds(consolidationUnderTest, Seq(EndedWithResult, EndedWithResult))

      Then("the failure for class globs that reached no test result should be attached to `core.test`")
      failureMessages should contain(ClassGlob.noTestMatchedMessage(classGlobs))
    }
  }
}
