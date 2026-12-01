package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ForkGroup
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class WorkerThatCannotStartSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with TestCommandInvocationSteps {

  private val report: String = "report.json"

  private val coreTest: ModuleName = ModuleName("core.test")

  Feature("A worker that cannot start") {

    Scenario("A worker that cannot start fails the test command, and the other fork groups' runs are kept") {
      Given("a module of three fork groups, holding B1 and B2, then A1 alone, then A2 alone, with test parallelism off")
      And("B1's test writes a testargs file into the second fork group's processFolder, so Mill cannot start a worker there")
      val modules = new SampleJvmModules
      val b1 = SampleSuite.holdingOneTestThatRuns("B1")(modules.launcherOf(coreTest).leaveTestargsIn(PathUnderModule("samples.A1")))
      val b2 = SampleSuite.holdingOneTest("B2")
      val a1 = SampleSuite.holdingOneTest("A1")
      val a2 = SampleSuite.holdingOneTest("A2")
      modules.addInForkGroups(coreTest, Seq(Seq(b1, b2), Seq(a1), Seq(a2)))
      When("the test command runs the module")
      val result = modules.testCommand.execute(coreTest.value, "-fJ", modules.outputFiles.pathOf(report).toString)
      val json = modules.outputFiles.jsonRoot(report)
      val coreTestNode = json.moduleNode(coreTest)

      Then("the module node core.test holds exactly one failure, whose message begins Starting worker 0 of fork group 1 failed:")
      coreTestNode.failureMessages should have size 1
      coreTestNode.failureMessages.head should startWith("Starting worker 0 of fork group 1 failed: ")

      And("the JSON output's root holds no failure")
      json.holds("failures") shouldBe false

      And("the module's runs are the first fork group's, holding B1 and B2, then the third's, holding A2")
      coreTestNode.runs.map(run => (run.forkGroup, run.contents.map(_.name))) shouldBe
        Seq((Some(ForkGroup.at(0)), Seq("B1", "B2")), (Some(ForkGroup.at(2)), Seq("A2")))

      theTestCommandFails(And, result)
    }
  }
}
