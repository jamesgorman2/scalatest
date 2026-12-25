package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ForkGroup
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class WorkerThatCannotStartSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ScalatestCommandInvocationSteps {

  private val report: String = "report.json"

  Feature("A worker that cannot start") {

    Scenario("A worker that cannot start fails scalatest/test, and the other fork groups' runs are kept") {
      ScalatestCommandWorld.within { world =>
        Given("a module of three fork groups, holding B1 and B2, then A1 alone, then A2 alone, with test parallelism off")
        And("B1's test writes a testargs file into the second fork group's processFolder, so Mill cannot start a worker there")
        val b1 = SampleSuite("B1", Seq(SampleTest("succeeds", writesFile = Some("../../samples.A1/testargs"))))
        val otherSuites = Seq("B2", "A1", "A2").map(SampleSuite(_, Seq(SampleTest("succeeds"))))
        world.build.addTestModule("core.test", ScenarioTestModule(suites = b1 +: otherSuites, forkGroups = Some(Seq(Seq("B1", "B2"), Seq("A1"), Seq("A2")))))
        When("scalatest/test runs the module")
        val run = world.scalatestTestWritingJsonOutput(report, Seq("core.test"))
        val json = world.files.jsonRoot(report)
        val coreTestNode = json.moduleNode(ModuleName("core.test"))

        Then("the module node core.test holds exactly one failure, whose message begins Could not run worker 0 of fork group 1:")
        coreTestNode.failureMessages should have size 1
        coreTestNode.failureMessages.head should startWith("Could not run worker 0 of fork group 1: ")

        And("the JSON output's root holds no failure")
        json.holds("failures") shouldBe false

        And("the module's runs are the first fork group's, holding B1 and B2, then the third's, holding A2")
        coreTestNode.runs.map(node => (node.forkGroup, node.contents.map(_.name))) shouldBe
          Seq((Some(ForkGroup.at(0)), Seq("B1", "B2")), (Some(ForkGroup.at(2)), Seq("A2")))

        scalatestTestFails(And, run)
      }
    }
  }
}
