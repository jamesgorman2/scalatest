package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class LibraryWithoutMillSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns {

  private val completedRun = TestRunPart.Events(
    """
    run started
    structure
      suite "SqrtPropSpec", class "samples.SqrtPropSpec"
        test "sqrt of a square is the root", label "- sqrt of a square is the root"
    suite "SqrtPropSpec": SuiteStarting
    test "sqrt of a square is the root": TestStarting
    test "sqrt of a square is the root": TestSucceeded
    suite "SqrtPropSpec": SuiteCompleted
    run ended completed
    """
  )

  Feature("The library writes human-readable output of a consolidation that the caller has ended") {

    Scenario("A completed run whose event stream has ended") {
      Given("an event log of a completed run, every event fed and the event stream ended")
      val output = new HumanReadableLines
      val consolidation = started()
      consolidation.addRunOf(completedRun)

      And("the caller has ended the consolidation")
      consolidation.end()

      When("the caller writes the consolidation")
      consolidation.state.writeTo(output.coloured)

      Then("the library writes the human-readable output")
      output.lines should not be empty
    }
  }
}
