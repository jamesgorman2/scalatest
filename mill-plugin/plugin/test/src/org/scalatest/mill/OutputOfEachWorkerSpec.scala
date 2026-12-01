package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class OutputOfEachWorkerSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers {

  private def suiteWithOneTest(name: String): SampleSuite = SampleSuite(name, Seq(SampleTest("t")))

  Feature("Each worker of a JVM module has its own event log, output and time") {

    Scenario("Without test parallelism, the module's time spans its runs, and each fork group's worker writes its event log in the group's processFolder") {
      Given("a module whose first fork group holds suites B1 and B2, and whose second holds A1 and A2")
      val b1 = suiteWithOneTest("B1")
      val b2 = suiteWithOneTest("B2")
      val a1 = suiteWithOneTest("A1")
      val a2 = suiteWithOneTest("A2")
      And("test parallelism is off")
      val modules = new SampleJvmModules
      modules.add("core.test", Seq(b1, b2, a1, a2), Some(Seq(Seq(b1, b2), Seq(a1, a2))))
      When("the test command runs the module")
      val consolidationUnderTest = new ConsolidationUnderTest(() => modules.now())
      modules.run("core.test", consolidationUnderTest.consolidation)
      consolidationUnderTest.consolidation.end()
      val module = consolidationUnderTest.jsonOutput.moduleNode(ModuleName("core.test"))
      val moduleFolder = modules.folderOf("core.test")
      val eventLogFolders = modules.eventLogs.written.map(_.getParent)

      Then("the module starts no later than its first run, and ends no earlier than its last run")
      module.startedAt should be <= module.runs.map(_.startedAt).min
      module.endedAt should be >= module.runs.map(_.endedAt).max

      And("each fork group's processFolder holds one event log, and no other event log exists")
      eventLogFolders.map(folder => moduleFolder.relativize(folder).toString) should contain theSameElementsAs Seq("group-0-samples.B1", "group-1-samples.A1")

      And("Mill started a worker in each processFolder that holds an event log")
      val processFoldersOfWorkersStarted = modules.launcherOf("core.test").launches.map(_.worker.processFolder.under(moduleFolder))
      eventLogFolders.filterNot(processFoldersOfWorkersStarted.contains) shouldBe empty
    }
  }
}
