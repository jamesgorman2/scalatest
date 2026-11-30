package org.scalatest.consolidation

import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import scala.util.Try

final class FrameworkRunJsonOutputSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns with JsonOutputs with EmittedRuns {

  // A lone surrogate is malformed input to a UTF-8 encoder, so text that holds one cannot be written as valid UTF-8.
  private def encodesAsValidUtf8(text: String): Boolean =
    Try(StandardCharsets.UTF_8.newEncoder().onMalformedInput(CodingErrorAction.REPORT).encode(CharBuffer.wrap(text))).isSuccess

  Feature("Suites and tests in the JSON output") {

    Scenario("A message sent from another thread records that thread") {
      Given("the module holds the one suite RowSuite, an AnyFunSuite whose test talks calls info(\"away\") on another thread and waits for it")
      val eventLog = eventLogOfFrameworkRun(Seq(classOf[samples.RowSuite]))
      When("the test command is invoked as mill scalatest/test core.test -fJ <report>")
      val json = jsonOutputOfRun(eventLog)

      Then("test talks's output is the message, with a thread other than the test's")
      val test = json.node(NodeKind.Test, "talks")
      val message = test("output").only
      message("message") shouldBe text("away")
      message("threadName") should not be test("threadName")
    }
  }

  Feature("Encoding of the JSON output") {

    Scenario("A message holding characters JSON must escape is written as valid UTF-8 and reads back unchanged") {
      Given("EscapeSuite, whose test `escapes` calls info with a tab, a quote, a backslash, a bell, é, an emoji and a lone surrogate")
      val eventLog = eventLogOfFrameworkRun(Seq(classOf[samples.EscapeSuite]))
      When("the test command is invoked as mill scalatest/test core.test -fJ <report>")
      val json = jsonOutputOfRun(eventLog)

      Then("the file is valid UTF-8 and holds no JSON null")
      encodesAsValidUtf8(json.text) shouldBe true
      // The reader has no null value: it rejects a text that holds one.
      noException should be thrownBy json.root

      And("the file holds the lone surrogate as an escape")
      json.text.toLowerCase should include("\\ud800")

      And("the message of the test's one output item, decoded, is the string the test sent")
      json.node(NodeKind.Test, "escapes")("output").only("message") shouldBe text(samples.EscapeSuite.message)
    }
  }
}
