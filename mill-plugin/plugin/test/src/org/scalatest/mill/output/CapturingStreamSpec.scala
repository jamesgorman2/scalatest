package org.scalatest.mill.output

import java.nio.charset.StandardCharsets
import org.scalatest.consolidation.CapturedIO
import org.scalatest.matchers.should
import org.scalatest.mill.output.lines.PlainTextDecoder
import org.scalatest.wordspec.AnyWordSpec
import scala.collection.mutable

final class CapturingStreamSpec extends AnyWordSpec with should.Matchers {

  private def bytesOf(text: String): Array[Byte] = text.getBytes(StandardCharsets.UTF_8)

  private final class StreamUnderTest {

    private val added = mutable.ArrayBuffer.empty[CapturedIO]

    val stream: CapturingStream = new CapturingStream(CapturedIO.Stderr(_), new PlainTextDecoder(StandardCharsets.UTF_8), line => added += line, new CapturePeriod)

    def write(text: String): Unit = stream.write(bytesOf(text))

    def captured: Seq[CapturedIO] = added.toSeq
  }

  "A capturing stream" when {
    "a line is split across writes" should {
      "capture the line once it is whole" in {
        val underTest = new StreamUnderTest
        underTest.write("starting ")
        underTest.captured shouldBe empty
        underTest.write("2 test workers\n")
        underTest.captured shouldBe Seq(CapturedIO.Stderr("starting 2 test workers\n"))
      }
    }

    "one write holds several lines" should {
      "capture each line on its own, in the order written" in {
        val underTest = new StreamUnderTest
        underTest.write("starting\nclosing\n")
        underTest.captured shouldBe Seq(CapturedIO.Stderr("starting\n"), CapturedIO.Stderr("closing\n"))
      }
    }

    "a line ends in \\r\\n" should {
      "capture the line with its \\r\\n" in {
        val underTest = new StreamUnderTest
        underTest.write("starting\r\n")
        underTest.captured shouldBe Seq(CapturedIO.Stderr("starting\r\n"))
      }
    }

    "a write is part of an array" should {
      "capture only the bytes of that part" in {
        val underTest = new StreamUnderTest
        underTest.stream.write(bytesOf("[starting\n]\n"), 1, 9)
        underTest.captured shouldBe Seq(CapturedIO.Stderr("starting\n"))
      }
    }

    "a line holds colour codes" should {
      "capture the line's plain text" in {
        val underTest = new StreamUnderTest
        underTest.write("[\u001b[33mwarn\u001b[0m] unused import\n")
        underTest.captured shouldBe Seq(CapturedIO.Stderr("[warn] unused import\n"))
      }
    }
  }
}
