package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.Capture

@Capture
final class OutputOfEachWorkerSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with EveryWorkerFixture {

  private def shouldWriteOneEventLogInEachForkGroupsFolder(build: EveryWorkerBuild, result: TestCommandResult): Unit = {
    And("each fork group's processFolder holds one event log, and no other event log exists")
    withClue(result.debugString) {
      build.eventLogFolders.map(_.last) should contain theSameElementsAs Seq("group-0-samples.B1", "group-1-samples.A1")
    }
  }

  private def shouldStartAWorkerInEachEventLogFolder(build: EveryWorkerBuild): Unit = {
    And("Mill started a worker in each processFolder that holds an event log")
    build.eventLogFolders.filterNot(folder => os.exists(folder / "testargs")) shouldBe empty
  }

  Feature("Each worker of a JVM module has its own event log, output and time") {

    Scenario("Without test parallelism, the module's time spans its runs, and each fork group's worker writes its event log in the group's processFolder") {
      inSharedEveryWorkerBuild(sharedUnchangedEveryWorkerBuild) { build =>
        givenTheModuleHoldsTwoForkGroups()
        And("test parallelism is off")
        When("the test command runs the module")
        val (result, json) = build.resultAndJsonOutputOfTestCommand()

        Then("the module starts no later than its first run, and ends no earlier than its last run")
        val module = json.node(NodeKind.Module, "core.test")
        withClue(result.debugString) {
          module.startedAt should be <= runs(json).map(_.startedAt).min
          module.endedAt should be >= runs(json).map(_.endedAt).max
        }

        shouldWriteOneEventLogInEachForkGroupsFolder(build, result)
        shouldStartAWorkerInEachEventLogFolder(build)
      }
    }
  }
}
