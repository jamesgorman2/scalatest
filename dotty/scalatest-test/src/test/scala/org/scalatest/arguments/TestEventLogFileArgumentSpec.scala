package org.scalatest.arguments

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

final class TestEventLogFileArgumentSpec extends AnyWordSpec with Matchers with ArgumentParsing {

  "The test event log argument" when {

    "given a file name" should {
      "give the file name" in {
        parsed("--test-event-log", "events.log").testEventLogFileArgument shouldBe Some(TestEventLogFileArgument("events.log"))
      }
    }

    "given no file name" should {
      "reject it" in {
        parse("--test-event-log") shouldBe
          Arguments.Invalid("--test-event-log", Seq.empty, "--test-event-log must be followed by the path of the test event log file")
      }
    }

    "repeated" should {
      "reject the repeat" in {
        parse("--test-event-log", "first.log", "--test-event-log", "second.log") shouldBe
          Arguments.Invalid("--test-event-log", Seq("second.log"), "Only one --test-event-log allowed")
      }
    }

    "given after the graphic reporter argument" should {
      "reject the test event log" in {
        parse("-g", "--test-event-log", "events.log") shouldBe
          Arguments.Invalid("--test-event-log", Seq("events.log"), "The graphic reporter (-g) is not supported with --test-event-log.")
      }
    }

    "rendered" should {
      "parse back to the same argument" in {
        rendersArgsThatParseBack("--test-event-log", "events.log")
      }
    }
  }

  "Graphic reporter and test event log parsers that allow each other" when {

    "given both, in either order" should {
      "keep both" in {
        val parser = new ArgumentParser(
          new GraphicReporterArgument.Parser(rejectsTestEventLog = false),
          new TestEventLogFileArgument.Parser(rejectsGraphicReporter = false)
        )
        val both = Arguments.Parsed(
          graphicReporterArgument = Some(GraphicReporterArgument(Seq.empty)),
          testEventLogFileArgument = Some(TestEventLogFileArgument("events.log"))
        )
        parser.split(List("-g", "--test-event-log", "events.log")) shouldBe both
        parser.split(List("--test-event-log", "events.log", "-g")) shouldBe both
      }
    }
  }
}
