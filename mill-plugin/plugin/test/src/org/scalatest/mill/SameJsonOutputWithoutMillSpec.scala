package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class SameJsonOutputWithoutMillSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers {

  private val report: String = "report.json"

  private val module: ModuleName = ModuleName("core.test")

  Feature("The same JSON output with and without Mill") {

    Scenario("Replaying the test command's run through the library writes the same JSON text") {
      Given("the test command was invoked as mill scalatest/test core.test -fJ <report>, for a module holding CalculatorSuite, whose test prints dividing now")
      val modules = new SampleJvmModules
      modules.add(module, Seq(SampleSuite.calculatorSuite))
      modules.testCommand.execute(module.value, "-fJ", modules.outputFiles.pathOf(report).toString)

      When(
        "the run's test event log is fed directly to the library as the run of worker 0 of fork group 0, under module core.test, " +
          "with module selector core.test resolving to core.test and build tool Mill at the JSON output's version"
      )
      And("the text of each stdio item of the run node's output is fed as a line captured from that item's stream")
      And("the library's clock gives the root's and the module's start and end times as the JSON output gives them")
      val replayed = JsonOutputReplay.of(module, modules.eventLogs.text(modules.eventLogs.written.head), modules.outputFiles.jsonRoot(report))

      Then("the JSON value the library writes is the JSON output, written as the same text")
      replayed shouldBe modules.outputFiles.text(report)
    }
  }
}
