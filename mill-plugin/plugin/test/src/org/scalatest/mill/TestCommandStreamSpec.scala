package org.scalatest.mill

import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import org.scalatest.consolidation.CapturedLine
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec
import scala.collection.immutable.ArraySeq

final class TestCommandStreamSpec extends AnyWordSpec with should.Matchers {

  private def bytesOf(text: String): Array[Byte] = text.getBytes(StandardCharsets.UTF_8)

  private def consoleWriteOf(text: String, stream: LineStream = LineStream.Stdout): (WriteOrigin, TaskWrite) =
    WriteOrigin.TestCommandStreams -> TaskWrite(ArraySeq.unsafeWrapArray(bytesOf(text)), stream)

  /**
   * `scalatest/test`'s stdout and stderr streams over a capture whose consolidation has not started, so every line
   * reaches `console`.
   */
  private final class StreamsBeforeTheConsolidation(console: TaskOutputConsole) {

    private val capture = new TaskOutputCapture(console)

    val stdout: TestCommandStream = new TestCommandStream(LineStream.Stdout, TaskOutputWorld.lineText, capture)

    val stderr: TestCommandStream = new TestCommandStream(LineStream.Stderr, TaskOutputWorld.lineText, capture)

    def withPartialLinesPassed[A](action: => A): A = TestCommandStream.withPartialLinesPassed(stdout, stderr)(action)
  }

  /** The stdout stream of `StreamsBeforeTheConsolidation`, over a recording console. */
  private final class StreamBeforeTheConsolidation {

    val console: RecordingTaskOutputConsole = new RecordingTaskOutputConsole

    private val streams = new StreamsBeforeTheConsolidation(console)

    val testCommandStream: TestCommandStream = streams.stdout

    val stderr: TestCommandStream = streams.stderr

    def write(text: String): Unit = testCommandStream.write(bytesOf(text))

    def passPartialLines(): Unit = streams.withPartialLinesPassed(())
  }

  /**
   * A console that, on its first write, tells `writeStarted`, then waits for `writeMayEnd` before it records the write.
   * It records each write, and each event the test adds, in `events`.
   */
  private final class ConsoleHoldingItsFirstWrite extends TaskOutputConsole {

    val writeStarted: CountDownLatch = new CountDownLatch(1)

    val writeMayEnd: CountDownLatch = new CountDownLatch(1)

    private val recorded = new ConcurrentLinkedQueue[String]

    override def write(origin: WriteOrigin, taskWrite: TaskWrite): Unit = {
      if (writeStarted.getCount > 0) {
        writeStarted.countDown()
        TestThreads.await(writeMayEnd, "the first write was never let end")
      }
      recorded.add(new String(taskWrite.bytes.toArray, StandardCharsets.UTF_8))
    }

    def add(event: String): Unit = recorded.add(event)

    def events: Seq[String] = recorded.toArray(Array.empty[String]).toSeq
  }

  private def isBlockedOrEnded(thread: Thread): Boolean = Set(Thread.State.BLOCKED, Thread.State.TERMINATED).contains(thread.getState)

  "One of scalatest/test's own streams" when {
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
        stream.passPartialLines()
        stream.console.written shouldBe Seq(consoleWriteOf("starting\n"), consoleWriteOf("clos"))
      }
      "start a new line with the bytes written afterwards" in {
        val stream = new StreamBeforeTheConsolidation
        stream.write("clos")
        stream.passPartialLines()
        stream.write("ing\n")
        stream.console.written shouldBe Seq(consoleWriteOf("clos"), consoleWriteOf("ing\n"))
      }
      "pass nothing where every line has ended" in {
        val stream = new StreamBeforeTheConsolidation
        stream.write("starting\n")
        stream.passPartialLines()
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
        val stream = new StreamBeforeTheConsolidation
        stream.stderr.write(bytesOf("starting\n"))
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
        world.endScalatestTest().capturedLines shouldBe Seq(CapturedLine.Stderr("starting\r\n"))
      }
    }

    "a line cut on another thread is still being passed when the partial lines are asked for" should {
      "run the action only once every line of that write has been passed" in {
        val console = new ConsoleHoldingItsFirstWrite
        val streams = new StreamsBeforeTheConsolidation(console)
        val writer = TestThreads.start("writer")(streams.stdout.write(bytesOf("starting\nclosing\n")))
        TestThreads.await(console.writeStarted, "the line was never passed")
        val actionRunner = TestThreads.start("action runner")(streams.withPartialLinesPassed(console.add("action ran")))
        TestThreads.awaitCondition(actionRunner.getState == Thread.State.BLOCKED || console.events.contains("action ran"))
        console.writeMayEnd.countDown()
        Seq(writer, actionRunner).foreach(_.join(TestThreads.timeout.toMillis))
        console.events shouldBe Seq("starting\n", "closing\n", "action ran")
      }
    }

    "another thread writes to either stream while the action runs" should {
      "make that write wait until the action returns" in {
        val console = new RecordingTaskOutputConsole
        val streams = new StreamsBeforeTheConsolidation(console)
        val writers = Seq(streams.stdout, streams.stderr)
        val writes = new CountDownLatch(writers.size)
        var writesWhileTheActionRan = Seq.empty[(WriteOrigin, TaskWrite)]
        streams.withPartialLinesPassed {
          val writerThreads = writers.map { stream =>
            TestThreads.start("writer") {
              stream.write(bytesOf("closing\n"))
              writes.countDown()
            }
          }
          TestThreads.awaitCondition(writerThreads.forall(isBlockedOrEnded))
          writesWhileTheActionRan = console.written
        }
        TestThreads.await(writes, "a write never ended")
        writesWhileTheActionRan shouldBe empty
      }
    }
  }
}
