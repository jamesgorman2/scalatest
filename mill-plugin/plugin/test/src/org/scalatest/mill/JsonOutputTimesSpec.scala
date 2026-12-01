package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.RunnerArgument
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class JsonOutputTimesSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers {

  private val report: String = "report.json"

  Feature("The root, the module and the run in the JSON output") {

    Scenario("The root's times enclose the module's, the module's enclose the run's, and no test event log records the root's or the module's times") {
      Given("CalculatorSuite, whose test adds two numbers succeeds")
      val modules = new SampleJvmModules
      modules.add("core.test", Seq(SampleSuite.calculatorSuite))
      val outputFiles = new WorkspaceOutputFiles
      When("the test command is invoked as mill scalatest/test core.test -fJ <report>")
      new TestCommandUnderTest(modules.build, outputFiles.targetAt, now = () => modules.now()).execute("core.test", "-fJ", outputFiles.pathOf(report).toString)
      val json = outputFiles.jsonRoot(report)
      val module = json.moduleNode(ModuleName("core.test"))
      val run = module.runs.head

      Then("the root's startedAt is no later than the module's, and the module's is no later than the run's")
      json.startedAt should be <= module.startedAt
      module.startedAt should be <= run.startedAt

      And("the run's endedAt is no later than the module's, and the module's is no later than the root's")
      run.endedAt should be <= module.endedAt
      module.endedAt should be <= json.endedAt

      And("the root's duration is its endedAt less its startedAt, and so is the module's")
      json.duration shouldBe json.endedAt - json.startedAt
      module.duration shouldBe module.endedAt - module.startedAt

      And("the run's test event log holds no event for the root or the module")
      // The worker's emitter writes the event log, and records only what its runner arguments give it: here, the file.
      modules.launcherOf("core.test").launches.map(_.runnerArguments) shouldBe modules.eventLogs.written.map(RunnerArgument.forEventLogFile)
    }
  }
}
