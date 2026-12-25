package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class JsonOutputFileSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with BuildSteps with ScalatestCommandInvocationSteps {

  private val report: String = "report.json"

  Feature("Deleting and writing the -fJ file") {

    Scenario("A folder at the path fails scalatest/test before any test starts, naming the path, and is kept") {
      ScalatestCommandWorld.within { world =>
        Given("CalculatorSuite, and a folder at <report> holding the file keep.txt")
        world.build.addTestModule("core.test", ScenarioTestModule(suites = Seq(calculatorSuite)))
        world.files.addFolderHolding(report, "keep.txt")
        When("mill scalatest/test core.test -fJ <report> is invoked")
        val run = world.scalatestTestWritingJsonOutput(report, Seq("core.test"))

        Then("scalatest/test fails before any test starts, and its failure names <report>")
        failureMessageOf(run) should include(world.files.pathOf(report).toString)
        world.build.testsRun shouldBe empty

        And("the console holds no line of human-readable output")
        run.stdout shouldBe empty

        And("the folder at <report> still holds the file keep.txt")
        world.files.exists(s"$report/keep.txt") shouldBe true
      }
    }
  }
}
