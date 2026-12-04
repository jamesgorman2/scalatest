package org.scalatest.mill

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.PrintStream
import java.nio.charset.StandardCharsets
import mill.api.SystemStreams
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should

final class TestCommandOwnStreamsSpec extends AnyFreeSpec with should.Matchers {

  private final case class ConsoleWrite(origin: WriteOrigin, stream: LineStream, text: String)

  private final class RecordingConsole extends TaskOutputConsole {

    @volatile var writes: Vector[ConsoleWrite] = Vector.empty

    override def write(origin: WriteOrigin, taskWrite: TaskWrite): Unit =
      writes :+= ConsoleWrite(origin, taskWrite.stream, new String(taskWrite.bytes.toArray, StandardCharsets.UTF_8))
  }

  private def consoleAfterTheTestCommandRuns(body: () => Unit): RecordingConsole = {
    val console = new RecordingConsole
    val originalStreams = new SystemStreams(new PrintStream(new ByteArrayOutputStream), new PrintStream(new ByteArrayOutputStream), InputStream.nullInputStream())
    TestCommand.withOwnStreamsCaptured(new TaskOutputCapture(console), originalStreams)(body())
    console
  }

  "The test command's own streams" - {
    "pass a line that the test command prints with Scala's println to the capture as its own stdout write" in {
      val console = consoleAfterTheTestCommandRuns(() => println("printed with println"))
      console.writes shouldBe Vector(ConsoleWrite(WriteOrigin.TestCommandStreams, LineStream.Stdout, "printed with println" + System.lineSeparator()))
    }
    "pass a line that the test command prints to Scala's Console.err to the capture as its own stderr write" in {
      val console = consoleAfterTheTestCommandRuns(() => Console.err.println("printed to Console.err"))
      console.writes shouldBe Vector(ConsoleWrite(WriteOrigin.TestCommandStreams, LineStream.Stderr, "printed to Console.err" + System.lineSeparator()))
    }
  }
}
