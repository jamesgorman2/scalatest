package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should

trait HumanReadableOutputSteps { this: GivenWhenThen & should.Matchers =>

  protected val failedPopsLine: String = "- pops *** FAILED ***"

  protected def theFailedPopsLineShouldBeRed(keyword: String => Unit, place: HumanReadableOutputPlace, build: FixtureBuild, result: TestCommandResult): Unit = {
    keyword(s"in the human-readable output ${place.location}, the line $failedPopsLine should be red")
    withClue(result.debugString) {
      place.colourMarkedLines(build, result).map(_.trim).filter(_.contains(failedPopsLine)) shouldBe Seq(s"{red}$failedPopsLine{reset}")
    }
  }

  protected def noLineShouldCarryAColour(keyword: String => Unit, place: HumanReadableOutputPlace, build: FixtureBuild, result: TestCommandResult): Unit = {
    keyword(s"no line of the human-readable output ${place.location} should carry a colour")
    val lines = place.colourMarkedLines(build, result)
    withClue(result.debugString) {
      lines.map(_.trim) should contain(failedPopsLine)
      lines.filter(TestCommandResult.carriesAColour) shouldBe empty
    }
  }

  protected def theOutputShouldHoldTheLine(
      keyword: String => Unit,
      place: HumanReadableOutputPlace,
      build: FixtureBuild,
      result: TestCommandResult,
      line: String
  ): Unit = {
    keyword(s"the human-readable output ${place.location} should hold the line $line")
    withClue(result.debugString) {
      place.trimmedUncolouredLines(build, result) should contain(line)
    }
  }

  protected def theOutputShouldHoldNoLine(
      keyword: String => Unit,
      place: HumanReadableOutputPlace,
      build: FixtureBuild,
      result: TestCommandResult,
      line: String
  ): Unit = {
    keyword(s"the human-readable output ${place.location} should hold no line $line")
    val lines = place.trimmedUncolouredLines(build, result)
    withClue(result.debugString) {
      // With no human-readable output there, the check below would pass trivially.
      lines should not be empty
      lines should not contain line
    }
  }
}
