package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class OutputOfEachWorkerSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers {

  private val coreTest: ModuleName = ModuleName("core.test")

  Feature("Each worker of a JVM module has its own event log, output and time") {

    Scenario("Without test parallelism, the module's time spans its runs, and each fork group's worker writes its event log in the group's processFolder") {
      Given("a module whose first fork group holds suites B1 and B2, and whose second holds A1 and A2")
      val forkGroups = Seq(Seq("B1", "B2"), Seq("A1", "A2")).map(_.map(SampleSuite.holdingOneTest))
      And("test parallelism is off")
      val modules = new SampleJvmModules
      modules.addInForkGroups(coreTest, forkGroups)
      When("the test command runs the module")
      val module = modules.consolidationAfterRunning(coreTest).jsonOutput.moduleNode(coreTest)
      val moduleFolder = modules.folderOf(coreTest)
      val eventLogFolders = modules.eventLogs.written.map(_.getParent)

      Then("the module starts no later than its first run, and ends no earlier than its last run")
      module.startedAt should be <= module.runs.map(_.startedAt).min
      module.endedAt should be >= module.runs.map(_.endedAt).max

      And("each fork group's processFolder holds one event log, and no other event log exists")
      eventLogFolders.map(folder => moduleFolder.relativize(folder).toString) should contain theSameElementsAs Seq("group-0-samples.B1", "group-1-samples.A1")

      And("Mill started a worker in each processFolder that holds an event log")
      val processFoldersOfWorkersStarted = modules.launcherOf(coreTest).launchedWorkers.map(_.processFolder.under(moduleFolder))
      eventLogFolders.filterNot(processFoldersOfWorkersStarted.contains) shouldBe empty
    }
  }
}
