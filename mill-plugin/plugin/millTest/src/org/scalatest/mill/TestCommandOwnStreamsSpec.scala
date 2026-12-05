package org.scalatest.mill

import java.io.ByteArrayInputStream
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

  private def runTestCommand(console: RecordingConsole)(body: () => Unit): Unit = runTestCommandPassingPartialLines(console)(_ => body())

  private def runTestCommandPassingPartialLines(console: RecordingConsole)(body: ([A] => (() => A) => A) => Unit): Unit =
    TestCommand.withOwnStreamsCaptured(new TaskOutputCapture(console), new TaskLineText(StandardCharsets.UTF_8), DiscardingSystemStreams())(body)

  private def consoleAfterTheTestCommandRuns(body: () => Unit): RecordingConsole = {
    val console = new RecordingConsole
    runTestCommand(console)(body)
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
    "pass a line that the test command prints to SystemStreams.current's stdout to the capture as its own stdout write" in {
      val console = consoleAfterTheTestCommandRuns(() => SystemStreams.current.value.out.println("printed to stdout"))
      console.writes shouldBe Vector(ConsoleWrite(WriteOrigin.TestCommandStreams, LineStream.Stdout, "printed to stdout" + System.lineSeparator()))
    }
    "pass a line that the test command prints to SystemStreams.current's stderr to the capture as its own stderr write" in {
      val console = consoleAfterTheTestCommandRuns(() => SystemStreams.current.value.err.println("printed to stderr"))
      console.writes shouldBe Vector(ConsoleWrite(WriteOrigin.TestCommandStreams, LineStream.Stderr, "printed to stderr" + System.lineSeparator()))
    }
    "pass a subprocess's stdout line, under os.Inherit, to the capture as the test command's own stdout write" in {
      val console = consoleAfterTheTestCommandRuns { () =>
        val subprocessStdout = new os.SubProcess.OutputStream(new ByteArrayInputStream("written by a subprocess\n".getBytes(StandardCharsets.UTF_8)))
        os.Inherit.out.value.processOutput(subprocessStdout).foreach(_.run())
      }
      console.writes shouldBe Vector(ConsoleWrite(WriteOrigin.TestCommandStreams, LineStream.Stdout, "written by a subprocess\n"))
    }
    "pass a last line that has no line ending to the capture when the test command ends" in {
      val console = consoleAfterTheTestCommandRuns(() => print("closing"))
      console.writes shouldBe Vector(ConsoleWrite(WriteOrigin.TestCommandStreams, LineStream.Stdout, "closing"))
    }
    "pass both streams' partial lines to the capture before running an action that the test command gives" in {
      val console = new RecordingConsole
      var writesBeforeTheAction = Vector.empty[ConsoleWrite]
      runTestCommandPassingPartialLines(console) { withPartialLinesPassed =>
        print("wait")
        Console.err.print("clos")
        withPartialLinesPassed(() => writesBeforeTheAction = console.writes)
      }
      writesBeforeTheAction shouldBe Vector(
        ConsoleWrite(WriteOrigin.TestCommandStreams, LineStream.Stdout, "wait"),
        ConsoleWrite(WriteOrigin.TestCommandStreams, LineStream.Stderr, "clos")
      )
    }
    "when the test command throws" - {
      val failure = new IllegalStateException("the test command failed")
      def testCommandThatPrintsAndThrows(): Unit = {
        print("closing")
        throw failure
      }
      "let the exception escape" in {
        the[IllegalStateException] thrownBy consoleAfterTheTestCommandRuns(() => testCommandThatPrintsAndThrows()) shouldBe failure
      }
      "pass a last line that has no line ending to the capture" in {
        val console = new RecordingConsole
        an[IllegalStateException] should be thrownBy runTestCommand(console)(() => testCommandThatPrintsAndThrows())
        console.writes shouldBe Vector(ConsoleWrite(WriteOrigin.TestCommandStreams, LineStream.Stdout, "closing"))
      }
    }
  }
}
