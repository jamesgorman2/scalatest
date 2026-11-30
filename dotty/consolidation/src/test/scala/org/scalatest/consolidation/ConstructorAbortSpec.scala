package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class ConstructorAbortSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns with JsonOutputs with EmittedRuns {

  private def colouredOutputOfRun(suiteClasses: Class[?]*): ColourMarkedOutput =
    colourMarkedOutputAfter(_.addRunOf(eventLogOfFrameworkRun(suiteClasses)))

  Feature("A suite whose constructor throws is aborted, and the module's other suites still run") {

    Scenario("A suite whose constructor throws is shown aborted with its exception, and the other suite still runs") {
      Given("suite BrokenCtorSpec, class samples.BrokenCtorSpec, an AnyFunSuite whose constructor throws IllegalStateException(\"no config\")")
      And("suite SqrtPropSpec, an AnyPropSpec whose one property, sqrt of a square is the root, succeeds")
      And("Mill colours its console output")
      When("the test command runs core.test")
      val output = colouredOutputOfRun(classOf[samples.BrokenCtorSpec], classOf[samples.SqrtPropSpec])

      Then("the lines for BrokenCtorSpec begin with BrokenCtorSpec: and samples.BrokenCtorSpec *** ABORTED ***")
      val brokenLines = output.plainSubtreeAt("BrokenCtorSpec:").split('\n').toVector
      withClue(output.plainTree) {
        brokenLines.take(2) shouldBe Vector("BrokenCtorSpec:", "  samples.BrokenCtorSpec *** ABORTED ***")
      }

      And("a line under the abort is the exception")
      brokenLines.drop(2).map(_.trim) should contain("java.lang.IllegalStateException: no config")

      And("SqrtPropSpec's lines are those of a module holding it alone")
      output.plainSubtreeAt("SqrtPropSpec:") shouldBe colouredOutputOfRun(classOf[samples.SqrtPropSpec]).plainSubtreeAt("SqrtPropSpec:")
    }
  }
}
