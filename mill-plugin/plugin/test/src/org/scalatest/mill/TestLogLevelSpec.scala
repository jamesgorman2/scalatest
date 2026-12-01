package org.scalatest.mill

import mill.api.daemon.internal.TestReporter.LogLevel
import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.CapturedWorkerOutput.underRunOne

final class TestLogLevelSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers {

  Feature("A run's line holds the worker's output whatever the module's testLogLevel") {

    Scenario("At testLogLevel Debug, the run's line still holds the test's output, and Mill's Running Test Class line is not shown") {
      Given("CalculatorSuite, in a module whose testLogLevel is Debug, at which Mill prints Running Test Class")
      val testLogLevel = LogLevel.Debug
      And("CalculatorSuite's one test, adds two numbers, writes dividing now to stdout and warn: about to divide to stderr")
      When("the test command runs core.test")
      val humanReadableOutput = new CapturedWorkerOutput(SampleSuite.calculatorSuite).ofWorkerAtLogLevel(WorkerLogLevel.clamped(testLogLevel), "dividing now", "warn: about to divide")

      Then("the lines under Run 1: are exactly CalculatorSuite: and - adds two numbers, followed by [stdout] dividing now and [stderr] warn: about to divide in either order")
      val linesUnderRunOne = HumanReadableLines.withoutColourOrIndent(underRunOne(humanReadableOutput))
      linesUnderRunOne.take(2) shouldBe Seq("CalculatorSuite:", "- adds two numbers")
      linesUnderRunOne.drop(2) should contain theSameElementsAs Seq("[stdout] dividing now", "[stderr] warn: about to divide")

      And("no line of the human-readable output holds Running Test Class")
      HumanReadableLines.withoutColourOrIndent(humanReadableOutput).filter(_.contains("Running Test Class")) shouldBe empty
    }
  }
}
