package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.workers.JvmTestModuleRunner

final class OutputOfEachWorkerSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers {

  private val report: String = "report.json"

  private def foldersHolding(file: String, files: Iterable[os.SubPath]): Seq[os.SubPath] = files.filter(_.last == file).map(_ / os.up).toSeq

  Feature("Each worker of a JVM module has its own event log, output and time") {

    Scenario("Without test parallelism, the module's time spans its runs, and each fork group's worker writes its event log in the group's processFolder") {
      ScalatestCommandWorld.within { world =>
        Given("a module whose first fork group holds suites B1 and B2, and whose second holds A1 and A2")
        val forkGroups = Seq(Seq("B1", "B2"), Seq("A1", "A2"))
        val suites = forkGroups.flatten.map(SampleSuite(_, Seq(SampleTest("succeeds"))))
        And("test parallelism is off")
        world.build.addTestModule("core.test", ScenarioTestModule(suites = suites, forkGroups = Some(forkGroups)))
        When("scalatest/test runs the module")
        world.scalatestTestWritingJsonOutput(report, Seq("core.test"))
        val module = world.files.jsonRoot(report).moduleNode(ModuleName("core.test"))
        val files = world.filesInTheModuleDirectory("core.test").keys
        val eventLogFolders = foldersHolding(JvmTestModuleRunner.eventLogFileName, files)

        Then("the module starts no later than its first run, and ends no earlier than its last run")
        module.startedAt should be <= module.runs.map(_.startedAt).min
        module.endedAt should be >= module.runs.map(_.endedAt).max

        And("each fork group's processFolder holds one event log, and no other event log exists")
        eventLogFolders.map(_.toString) should contain theSameElementsAs Seq("group-0-samples.B1", "group-1-samples.A1")

        And("Mill started a worker in each processFolder that holds an event log")
        foldersHolding("testargs", files) should contain allElementsOf eventLogFolders
      }
    }
  }
}
