package org.scalatest.mill

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.PrintStream
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.concurrent.CompletableFuture
import mill.api.SystemStreams
import mill.api.SystemStreamsUtils
import org.scalatest.consolidation.BuildTool
import org.scalatest.consolidation.Consolidation

/** The test command's own streams, bound over Mill's console, with another task running on a thread of its own. */
private[mill] final class TestCommandStreamsWorld {

  private val millsStdout = new ByteArrayOutputStream

  private val millsStderr = new ByteArrayOutputStream

  private val millsStreams = new SystemStreams(
    new PrintStream(millsStdout, true, StandardCharsets.UTF_8),
    new PrintStream(millsStderr, true, StandardCharsets.UTF_8),
    InputStream.nullInputStream()
  )

  private val capture = new TaskOutputCapture((_, taskWrite) => millsStreamOf(taskWrite.stream).write(taskWrite.bytes.toArray))

  @volatile private var anotherTask: Option[AnotherTask] = None

  def nameAnotherTask(): Unit = anotherTask = Some(new AnotherTask)

  def openConsolidation(): Unit = capture.consolidationStarted(Consolidation.start(Vector.empty, BuildTool("Mill", "1.3.1"), () => Instant.EPOCH))

  def anotherTaskWritesWhileTheTestCommandRuns(line: String): Unit = {
    val task = anotherTask.getOrElse(throw new IllegalStateException("no other task was named"))
    TestCommand.withOwnStreamsCaptured(capture, millsStreams)(task.writes(line))
  }

  def millsConsoleLines: Seq[String] = Seq(millsStdout, millsStderr).flatMap(_.toString(StandardCharsets.UTF_8).linesIterator)

  private def millsStreamOf(stream: LineStream): ByteArrayOutputStream =
    stream match {
      case LineStream.Stdout => millsStdout
      case LineStream.Stderr => millsStderr
    }

  /** Runs on a thread that the test command did not start, with Mill's streams bound, as Mill's executor runs a task. */
  private final class AnotherTask {

    private val line = new CompletableFuture[String]

    // Mill's `System.out` forwards each write to the writing thread's `SystemStreams.current`.
    private val thread = new Thread(() => SystemStreamsUtils.withStreams(millsStreams)(SystemStreams.current.value.out.println(line.get())))

    thread.start()

    def writes(text: String): Unit = {
      line.complete(text)
      thread.join()
    }
  }
}
