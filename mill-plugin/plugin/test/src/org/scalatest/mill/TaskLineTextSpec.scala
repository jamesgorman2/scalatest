package org.scalatest.mill

import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import org.scalatest.consolidation.CapturedLine
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec
import scala.collection.immutable.ArraySeq

final class TaskLineTextSpec extends AnyWordSpec with should.Matchers {

  private def capturedLinesOf(text: String, stream: LineStream = LineStream.Stderr, charset: Charset = StandardCharsets.UTF_8): Seq[CapturedLine] =
    new TaskLineText(charset).capturedLinesOf(TaskWrite(ArraySeq.unsafeWrapArray(text.getBytes(charset)), stream))

  "A task's line text" when {
    "given a write of lines with different line endings" should {
      "keep each line's own line ending" in {
        capturedLinesOf("first\r\nsecond\n") shouldBe Seq(CapturedLine.Stderr("first\r\n"), CapturedLine.Stderr("second\n"))
      }
    }

    "given a write whose last line has no line ending" should {
      "capture that line with no line ending" in {
        capturedLinesOf("first\nlast") shouldBe Seq(CapturedLine.Stderr("first\n"), CapturedLine.Stderr("last"))
      }
    }

    "given a write that is only a line ending" should {
      "capture one empty line with its line ending" in {
        capturedLinesOf("\n") shouldBe Seq(CapturedLine.Stderr("\n"))
      }
    }

    "given a write with no bytes" should {
      "capture no line" in {
        capturedLinesOf("") shouldBe empty
      }
    }

    "given a line holding a lone carriage return" should {
      "keep it in the line" in {
        capturedLinesOf("50%\r100%\n") shouldBe Seq(CapturedLine.Stderr("50%\r100%\n"))
      }
    }

    "given a multi-byte character next to a line ending" should {
      "decode the character whole on each side of the line ending" in {
        capturedLinesOf("café\n€uro\n") shouldBe Seq(CapturedLine.Stderr("café\n"), CapturedLine.Stderr("€uro\n"))
      }
    }

    "given a charset other than UTF-8" should {
      "decode each line with it" in {
        capturedLinesOf("naïve € line\n", charset = Charset.forName("windows-1252")) shouldBe Seq(CapturedLine.Stderr("naïve € line\n"))
      }
    }

    "given a line written to stdout" should {
      "capture it as stdout output" in {
        capturedLinesOf("compiled 3 sources\n", LineStream.Stdout) shouldBe Seq(CapturedLine.Stdout("compiled 3 sources\n"))
      }
    }

    "given a line holding escape sequences other than colour" should {
      "remove a control sequence" in {
        capturedLinesOf("\u001b[2K\u001b[1Gcompiling\n") shouldBe Seq(CapturedLine.Stderr("compiling\n"))
      }
      "remove a hyperlink and keep its text" in {
        capturedLinesOf("see \u001b]8;;https://example.com\u0007the docs\u001b]8;;\u001b\\\n") shouldBe Seq(CapturedLine.Stderr("see the docs\n"))
      }
      "remove a two-character escape" in {
        capturedLinesOf("\u001b7saved\u001bM\n") shouldBe Seq(CapturedLine.Stderr("saved\n"))
      }
      "remove a character set selection" in {
        capturedLinesOf("\u001b(Bplain\n") shouldBe Seq(CapturedLine.Stderr("plain\n"))
      }
    }
  }
}
