package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class WorkerThatCannotStartSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers {

  private val report: String = "report.json"

  Feature("A worker that cannot start") {

    Scenario("A worker that cannot start fails the test command, and the other fork groups' runs are kept") {
      Given("a module of three fork groups, holding B1 and B2, then A1 alone, then A2 alone, with test parallelism off")
      And("B1's test writes a testargs file into the second fork group's processFolder, so Mill cannot start a worker there")
      val modules = new SampleJvmModules
      def suite(name: String)(run: => Unit): SampleSuite =
        SampleSuite(
          name,
          Seq(SampleTest.running("t") {
            run
            None
          })
        )
      val b1 = suite("B1")(modules.launcherOf("core.test").leaveTestargsIn(PathUnderModule("samples.A1")))
      val b2 = suite("B2")(())
      val a1 = suite("A1")(())
      val a2 = suite("A2")(())
      modules.add("core.test", Seq(b1, b2, a1, a2), Some(Seq(Seq(b1, b2), Seq(a1), Seq(a2))))
      val outputFiles = new WorkspaceOutputFiles
      When("the test command runs the module")
      val result = new TestCommandUnderTest(modules.build, outputFiles.targetAt, now = () => modules.now())
        .execute("core.test", "-fJ", outputFiles.pathOf(report).toString)
      val json = outputFiles.jsonRoot(report)
      val coreTest = json.moduleNode(ModuleName("core.test"))

      Then("the module node core.test holds exactly one failure, whose message begins Starting worker 0 of fork group 1 failed:")
      coreTest.failureMessages should have size 1
      coreTest.failureMessages.head should startWith("Starting worker 0 of fork group 1 failed: ")

      And("the JSON output's root holds no failure")
      json.holds("failures") shouldBe false

      And("the module's runs are the first fork group's, holding B1 and B2, then the third's, holding A2")
      coreTest.runs.map(run => (run.forkGroup, run.contents.map(_.name))) shouldBe Seq((Some(0L), Seq("B1", "B2")), (Some(2L), Seq("A2")))

      And("the test command fails")
      result.isLeft shouldBe true
    }
  }
}
