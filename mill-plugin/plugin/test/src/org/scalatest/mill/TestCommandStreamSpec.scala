package org.scalatest.mill

import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.scalatest.consolidation.CapturedLine
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec
import scala.collection.immutable.ArraySeq

final class TestCommandStreamSpec extends AnyWordSpec with should.Matchers {

  private def bytesOf(text: String): Array[Byte] = text.getBytes(StandardCharsets.UTF_8)

  private def consoleWriteOf(text: String, stream: LineStream = LineStream.Stdout): (WriteOrigin, TaskWrite) =
    WriteOrigin.TestCommandStreams -> TaskWrite(ArraySeq.unsafeWrapArray(bytesOf(text)), stream)

  /** A test command stream over a capture whose consolidation has not started, so every line reaches `console`. */
  private final class StreamBeforeTheConsolidation(stream: LineStream = LineStream.Stdout) {

    val console: RecordingTaskOutputConsole = new RecordingTaskOutputConsole

    val testCommandStream: TestCommandStream = new TestCommandStream(stream, TaskOutputWorld.lineText, new TaskOutputCapture(console))

    def write(text: String): Unit = testCommandStream.write(bytesOf(text))
  }

  /** A console that, on its first write, first does what `effect` does. */
  private final class ConsoleFirstDoing(effect: () => Unit) extends TaskOutputConsole {

    private var effectDone = false

    override def write(origin: WriteOrigin, taskWrite: TaskWrite): Unit =
      if (!effectDone) {
        effectDone = true
        effect()
      }
  }

  "A test command stream" when {
    "a line is split across writes" should {
      "pass the line once it is whole" in {
        val stream = new StreamBeforeTheConsolidation
        stream.write("starting ")
        stream.write("2 test workers\n")
        stream.console.written shouldBe Seq(consoleWriteOf("starting 2 test workers\n"))
      }
    }

    "one write holds several lines" should {
      "pass each line as a write of its own, in the order written" in {
        val stream = new StreamBeforeTheConsolidation
        stream.write("starting\nclosing\n")
        stream.console.written shouldBe Seq(consoleWriteOf("starting\n"), consoleWriteOf("closing\n"))
      }
    }

    "a line ends in \\r\\n" should {
      "pass the line with its \\r\\n" in {
        val stream = new StreamBeforeTheConsolidation
        stream.write("starting\r\n")
        stream.console.written shouldBe Seq(consoleWriteOf("starting\r\n"))
      }
    }

    "a write is part of an array" should {
      "pass only the bytes of that part" in {
        val stream = new StreamBeforeTheConsolidation
        stream.testCommandStream.write(bytesOf("[starting\n]"), 1, 9)
        stream.console.written shouldBe Seq(consoleWriteOf("starting\n"))
      }
    }

    "the last line has no line ending" should {
      "pass nothing before the stream ends" in {
        val stream = new StreamBeforeTheConsolidation
        stream.write("closing")
        stream.console.written shouldBe empty
      }

      "pass the line, with no line ending, when the stream ends" in {
        val stream = new StreamBeforeTheConsolidation
        stream.write("closing")
        stream.testCommandStream.end()
        stream.console.written shouldBe Seq(consoleWriteOf("closing"))
      }
    }

    "its partial line is passed on" should {
      "pass the bytes written since the last line ending, with no line ending" in {
        val stream = new StreamBeforeTheConsolidation
        stream.write("starting\nclos")
        stream.testCommandStream.passPartialLine()
        stream.console.written shouldBe Seq(consoleWriteOf("starting\n"), consoleWriteOf("clos"))
      }
      "start a new line with the bytes written afterwards" in {
        val stream = new StreamBeforeTheConsolidation
        stream.write("clos")
        stream.testCommandStream.passPartialLine()
        stream.write("ing\n")
        stream.console.written shouldBe Seq(consoleWriteOf("clos"), consoleWriteOf("ing\n"))
      }
      "pass nothing where every line has ended" in {
        val stream = new StreamBeforeTheConsolidation
        stream.write("starting\n")
        stream.testCommandStream.passPartialLine()
        stream.console.written shouldBe Seq(consoleWriteOf("starting\n"))
      }
    }

    "it ends holding no bytes" should {
      "pass nothing" in {
        val stream = new StreamBeforeTheConsolidation
        stream.write("starting\n")
        stream.testCommandStream.end()
        stream.console.written shouldBe Seq(consoleWriteOf("starting\n"))
      }
    }

    "it has ended" should {
      "pass each later write at once as one write" in {
        val stream = new StreamBeforeTheConsolidation
        stream.testCommandStream.end()
        stream.write("closing\nworker 1")
        stream.write("closed")
        stream.console.written shouldBe Seq(consoleWriteOf("closing\nworker 1"), consoleWriteOf("closed"))
      }
    }

    "it is stderr" should {
      "pass each line on stderr" in {
        val stream = new StreamBeforeTheConsolidation(LineStream.Stderr)
        stream.write("starting\n")
        stream.console.written shouldBe Seq(consoleWriteOf("starting\n", LineStream.Stderr))
      }
    }

    "the consolidation is open" should {
      "capture each line against the root as one captured line, with its line ending" in {
        val world = new TaskOutputWorld
        world.addJvmTestModules(Seq("app.test"))
        world.openConsolidationOn("app.test")
        val stream = new TestCommandStream(LineStream.Stderr, TaskOutputWorld.lineText, world.capture)
        stream.write(bytesOf("starting\r\n"))
        world.endTestCommand().capturedLines shouldBe Seq(CapturedLine.Stderr("starting\r\n"))
      }
    }

    "another thread writes to it while a line is being passed" should {
      "let that thread write" in {
        val lineBeingPassed = new CountDownLatch(1)
        val otherWriterWrote = new CountDownLatch(1)
        var otherWriterWroteWhileTheLineWasPassed = false
        val console = new ConsoleFirstDoing(() => {
          lineBeingPassed.countDown()
          otherWriterWroteWhileTheLineWasPassed = otherWriterWrote.await(TestThreads.timeout.toMillis, TimeUnit.MILLISECONDS)
        })
        val testCommandStream = new TestCommandStream(LineStream.Stdout, TaskOutputWorld.lineText, new TaskOutputCapture(console))
        TestThreads.start("other writer") {
          TestThreads.await(lineBeingPassed, "the line was never passed")
          testCommandStream.write(bytesOf("closing"))
          otherWriterWrote.countDown()
        }
        testCommandStream.write(bytesOf("starting\n"))
        otherWriterWroteWhileTheLineWasPassed shouldBe true
      }
    }
  }
}
