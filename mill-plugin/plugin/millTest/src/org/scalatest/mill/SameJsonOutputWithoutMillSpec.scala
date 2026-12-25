package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class SameJsonOutputWithoutMillSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with BuildSteps {

  private val coreTest: String = "core.test"

  private val report: String = "report.json"

  Feature("The same JSON output with and without Mill") {

    Scenario("Replaying an evaluation of scalatest/test through the library writes the same JSON text") {
      ScalatestCommandWorld.within { world =>
        Given("mill scalatest/test core.test -fJ <report> was invoked for a module holding CalculatorSuite, whose test prints dividing now")
        world.build.addTestModule(coreTest, ScenarioTestModule(suites = Seq(calculatorSuite)))
        world.scalatestTestWritingJsonOutput(report, Seq(coreTest))

        When(
          "the run's test event log is fed directly to the library as the run of worker 0 of fork group 0, under module core.test, " +
            "with module selector core.test resolving to core.test and build tool Mill at the JSON output's version"
        )
        And("the text of each stdio item of the run node's output is fed as a line captured from that item's stream")
        And("the library's clock gives the root's and the module's start and end times as the JSON output gives them")
        val replayed = JsonOutputReplay.of(ModuleName(coreTest), eventLogOf(world), world.files.jsonRoot(report))

        Then("the JSON value the library writes is the JSON output, written as the same text")
        replayed shouldBe world.files.text(report)
      }
    }
  }

  private def eventLogOf(world: ScalatestCommandWorld): String =
    world.filesInTheModuleDirectory(coreTest).collect { case (file, text) if file.last == "scalatest-event-log.jsonl" => text }.toSeq match {
      case Seq(eventLog) => eventLog
      case eventLogs => fail(s"the module directory holds ${eventLogs.size} event logs, not one")
    }
}
