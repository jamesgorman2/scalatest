package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.CapturedWorkerOutput.underRunOne

final class CapturedWorkerOutputSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers {

  private val chattySuite: SucceedingSuite = new SucceedingSuite("samples.ChattySuite", Seq("chats"))

  private val calculatorSuite: SucceedingSuite = new SucceedingSuite("samples.CalculatorSuite", Seq("adds two numbers"))

  Feature("A run's line holds what its worker wrote to stdout and stderr") {

    Scenario("Each stream's lines keep their order, with Mill's daemon") {
      Given("ChattySuite, whose one test writes out 1 to out 2000 to stdout and err 1 to err 2000 to stderr, alternating")
      And("Mill colours its console output")
      When("scalatest/test runs core.test")
      val output = new CapturedWorkerOutput(chattySuite).ofWorkerWritingToBothStreamsAtOnce(2000)
      val underRunLines = HumanReadableLines.withoutColourOrIndent(underRunOne(output))

      Then("the [stdout] lines under Run 1: are out 1 to out 2000, in that order")
      underRunLines.filter(_.startsWith("[stdout] ")) shouldBe (1 to 2000).map(index => s"[stdout] out $index")

      And("the [stderr] lines under Run 1: are err 1 to err 2000, in that order")
      underRunLines.filter(_.startsWith("[stderr] ")) shouldBe (1 to 2000).map(index => s"[stderr] err $index")
    }

    Scenario("A test's line and the JVM's own line take one form") {
      Given("CalculatorSuite, in a module whose forkArgs make the worker's JVM write a line ending Using Serial to stdout")
      val jvmLine = "[0.004s][info][gc] Using Serial"
      And("Mill colours its console output")
      When("scalatest/test runs core.test")
      val output = new CapturedWorkerOutput(calculatorSuite).ofWorkerWritingToStdout(jvmLine, "dividing now")
      val written = underRunOne(output).map(_.trim)

      Then("the lines under Run 1: hold [stdout] dividing now and a line [stdout] <text> whose text ends Using Serial")
      val underRunLines = HumanReadableLines.withoutColourOrIndent(underRunOne(output))
      underRunLines should contain("[stdout] dividing now")
      underRunLines.filter(line => line.startsWith("[stdout] ") && line.endsWith("Using Serial")) should have size 1

      And("each of those two lines is [stdout] followed by nothing but the line written")
      written should contain allOf ("[stdout] dividing now", s"[stdout] $jvmLine")
    }
  }
}
