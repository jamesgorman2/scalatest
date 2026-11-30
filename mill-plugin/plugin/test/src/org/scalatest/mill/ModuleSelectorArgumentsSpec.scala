package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.SampleSuite.withFastAndSlowSucceeding

final class ModuleSelectorArgumentsSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers {

  private val report: String = "report.json"

  private def givenTheBackground(): TestCommandWorld = {
    Given("a Mill 1.3.1 build that adds the Mill plugin, at the release of this fork under test, as the entry com.edc::scalatest-mill of its build.mill header's mvnDeps")
    And("the build's JVM test modules alpha.test and beta.test each test with com.edc::scalatest at that release, and their definitions name nothing of the plugin")
    And("each of those modules has testParallelism off and testSandboxWorkingDir on, and leaves testForkGrouping, testBatchFrameworkTasks, testArgsDefault and testReportXml unset")
    And("alpha.test holds the suites Alpha1 and Alpha2, whose classes are samples.Alpha1 and samples.Alpha2, and beta.test holds the suite Beta1, whose class is samples.Beta1")
    And("each of those suites is an AnyFunSuite with two tests, fast and slow, both of which succeed")
    val world = TestCommandWorld.withSuites(
      "alpha.test" -> Seq(withFastAndSlowSucceeding("Alpha1"), withFastAndSlowSucceeding("Alpha2")),
      "beta.test" -> Seq(withFastAndSlowSucceeding("Beta1"))
    )
    And("<markers> is an absolute path at which an empty folder exists, and each test, when it runs, appends one line to the file <suite>.<test> in <markers>")
    And("the test command is invoked as mill -j 2 scalatest/test <selectors> -fJ <report> unless the scenario states its own mill command line")
    And("each argument of a mill command line reaches mill exactly as written, with no shell expansion")
    And("<report> is an absolute path at which nothing exists")
    And("the JSON output is the JSON value parsed from the file at <report> once the test command has ended")
    world
  }

  Feature("Several module selectors") {

    Scenario("Module selectors on either side of an output argument") {
      val world = givenTheBackground()
      When("mill -j 2 scalatest/test alpha.test -fJ <report> beta.test is invoked")
      val result = world.testCommand.execute("alpha.test", "-fJ", world.outputFiles.pathOf(report).toString, "beta.test")

      Then("the JSON output's root holds exactly the module nodes alpha.test and beta.test, in that order")
      world.outputFiles.jsonRoot(report).moduleNodeNames shouldBe Seq("alpha.test", "beta.test")

      And("the JSON output's root moduleSelectors holds exactly two entries, whose selector values are alpha.test and beta.test, in that order")
      world.outputFiles.jsonRoot(report).moduleSelectorValues shouldBe Seq("alpha.test", "beta.test")

      And("the test command succeeds")
      result shouldBe Right(())
    }
  }
}
