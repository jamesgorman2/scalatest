package org.scalatest.mill.output

import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import org.scalatest.consolidation.CapturedIO
import org.scalatest.matchers.should
import org.scalatest.mill.RunnerOutputCaptureWriter.writeStderr
import org.scalatest.mill.RunnerOutputCaptureWriter.writeStdout
import org.scalatest.wordspec.AnyWordSpec
import scala.collection.mutable

final class RunnerOutputCaptureSpec extends AnyWordSpec with should.Matchers {

  private def linesOfNodeAddedTo(capture: RunnerOutputCapture): mutable.ArrayBuffer[CapturedIO] = {
    val lines = mutable.ArrayBuffer.empty[CapturedIO]
    capture.addTo(line => lines += line)
    lines
  }

  "A runner's output capture" when {
    "lines are completed before it has a node" should {
      "add them to the node once it has one, tagged with their streams, in the order they were completed" in {
        val capture = new RunnerOutputCapture(StandardCharsets.UTF_8)
        writeStderr(capture, "warn: about")
        writeStdout(capture, "dividing now\n")
        writeStderr(capture, " to divide\n")
        val lines = linesOfNodeAddedTo(capture)
        lines shouldBe Seq(CapturedIO.Stdout("dividing now\n"), CapturedIO.Stderr("warn: about to divide\n"))
      }
    }

    "lines are completed after it has a node" should {
      "add each to the node as it is completed, after those held" in {
        val capture = new RunnerOutputCapture(StandardCharsets.UTF_8)
        writeStdout(capture, "before\n")
        val lines = linesOfNodeAddedTo(capture)
        writeStderr(capture, "after\n")
        lines shouldBe Seq(CapturedIO.Stdout("before\n"), CapturedIO.Stderr("after\n"))
      }
    }

    "it is flushed and stopped once it has a node" should {
      "add each stream's unterminated last line to the node, giving no line back" in {
        val capture = new RunnerOutputCapture(StandardCharsets.UTF_8)
        val lines = linesOfNodeAddedTo(capture)
        writeStdout(capture, "last out")
        writeStderr(capture, "last err")
        lines shouldBe empty
        capture.flushAndStop() shouldBe empty
        lines shouldBe Seq(CapturedIO.Stdout("last out"), CapturedIO.Stderr("last err"))
      }
      "drop each line completed after, adding none to the node" in {
        val capture = new RunnerOutputCapture(StandardCharsets.UTF_8)
        val lines = linesOfNodeAddedTo(capture)
        writeStdout(capture, "before\n")
        capture.flushAndStop()
        writeStdout(capture, "after\n")
        writeStderr(capture, "after\n")
        lines shouldBe Seq(CapturedIO.Stdout("before\n"))
      }
    }

    "it is flushed and stopped before it has a node" should {
      "give the text of each line it held, each stream's unterminated last line included, in the order they were completed" in {
        val capture = new RunnerOutputCapture(StandardCharsets.UTF_8)
        writeStdout(capture, "first\nlast out")
        writeStderr(capture, "last err")
        capture.flushAndStop() shouldBe Seq("first", "last out", "last err")
      }
      "drop the lines it held and each line written after, holding none for a node added later" in {
        val capture = new RunnerOutputCapture(StandardCharsets.UTF_8)
        writeStdout(capture, "held\n")
        capture.flushAndStop()
        writeStdout(capture, "after\n")
        writeStderr(capture, "after")
        capture.flushAndStop() shouldBe empty
        linesOfNodeAddedTo(capture) shouldBe empty
      }
    }
  }

  "The native charset" when {
    "Mill's JVM names a native encoding" should {
      "be that encoding" in {
        RunnerOutputCapture.nativeCharset(Map("native.encoding" -> "UTF-16LE").get) shouldBe StandardCharsets.UTF_16LE
      }
    }

    "Mill's JVM names no native encoding" should {
      "be that JVM's default charset" in {
        RunnerOutputCapture.nativeCharset(_ => None) shouldBe Charset.defaultCharset()
      }
    }
  }
}
