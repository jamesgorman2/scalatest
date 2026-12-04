package mill.scalatest

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.PrintStream
import java.nio.charset.StandardCharsets
import mill.api.Logger
import mill.api.SystemStreams
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.LineStream
import org.scalatest.mill.PromptKey
import org.scalatest.mill.TaskWrite
import org.scalatest.mill.WriteOrigin
import scala.collection.immutable.ArraySeq

final class MillTaskOutputConsoleSpec extends AnyFreeSpec with should.Matchers {

  private final case class PrefixedLineCall(key: Seq[String], text: String, logToOut: Boolean)

  private final class RecordingPrompt extends Logger.Prompt.NoOp {

    @volatile var calls: Vector[PrefixedLineCall] = Vector.empty

    override private[mill] def logPrefixedLine(key: Seq[String], logMsg: ByteArrayOutputStream, logToOut: Boolean): Unit =
      calls :+= PrefixedLineCall(key, logMsg.toString(StandardCharsets.UTF_8), logToOut)
  }

  private final class TestCommandLog(val recordingPrompt: RecordingPrompt) extends Logger {

    def streams: SystemStreams = Logger.DummyLogger.streams

    override private[mill] def logKey: Seq[String] = Seq("4")

    private[mill] def prompt: Logger.Prompt = recordingPrompt

    def info(s: String): Unit = ()

    def debug(s: String): Unit = ()

    def warn(s: String): Unit = ()

    def error(s: String): Unit = ()

    def ticker(s: String): Unit = ()
  }

  private final class ConsoleUnderTest {

    val prompt: RecordingPrompt = new RecordingPrompt

    val originalStdout: ByteArrayOutputStream = new ByteArrayOutputStream

    val originalStderr: ByteArrayOutputStream = new ByteArrayOutputStream

    val console: MillTaskOutputConsole = new MillTaskOutputConsole(
      new TestCommandLog(prompt),
      new SystemStreams(new PrintStream(originalStdout), new PrintStream(originalStderr), InputStream.nullInputStream())
    )
  }

  private def taskWrite(text: String, stream: LineStream): TaskWrite = TaskWrite(ArraySeq.unsafeWrapArray(text.getBytes(StandardCharsets.UTF_8)), stream)

  private val nestedTaskKey: PromptKey = PromptKey(Seq("4", "12"))

  "Mill's task output console" - {
    "when a nested task writes to stdout" - {
      "passes the write to Mill's prompt under the nested task's key, with its bytes, on stdout" in {
        val underTest = new ConsoleUnderTest
        underTest.console.write(WriteOrigin.NestedTask(nestedTaskKey), taskWrite("[warn] unused import\n", LineStream.Stdout))
        underTest.prompt.calls shouldBe Seq(PrefixedLineCall(Seq("4", "12"), "[warn] unused import\n", logToOut = true))
      }
    }

    "when a nested task writes to stderr" - {
      "passes the write to Mill's prompt on stderr" in {
        val underTest = new ConsoleUnderTest
        underTest.console.write(WriteOrigin.NestedTask(nestedTaskKey), taskWrite("[error] cannot compile\n", LineStream.Stderr))
        underTest.prompt.calls shouldBe Seq(PrefixedLineCall(Seq("4", "12"), "[error] cannot compile\n", logToOut = false))
      }
    }

    "when a nested task's write holds several lines" - {
      "passes the whole write to Mill's prompt in one call" in {
        val underTest = new ConsoleUnderTest
        underTest.console.write(WriteOrigin.NestedTask(nestedTaskKey), taskWrite("[error] one\n[error] two\r\n[error] three", LineStream.Stderr))
        underTest.prompt.calls shouldBe Seq(PrefixedLineCall(Seq("4", "12"), "[error] one\n[error] two\r\n[error] three", logToOut = false))
      }
    }

    "when the test command writes to its own stdout" - {
      "writes the bytes to the original stdout only" in {
        val underTest = new ConsoleUnderTest
        underTest.console.write(WriteOrigin.TestCommandStreams, taskWrite("résumé\r\n", LineStream.Stdout))
        (underTest.originalStdout.toByteArray.toSeq, underTest.originalStderr.size, underTest.prompt.calls) shouldBe
          ((taskWrite("résumé\r\n", LineStream.Stdout).bytes, 0, Vector.empty))
      }
    }

    "when the test command writes to its own stderr" - {
      "writes the bytes to the original stderr only" in {
        val underTest = new ConsoleUnderTest
        underTest.console.write(WriteOrigin.TestCommandStreams, taskWrite("Warning: failed\n", LineStream.Stderr))
        (underTest.originalStderr.toByteArray.toSeq, underTest.originalStdout.size, underTest.prompt.calls) shouldBe
          ((taskWrite("Warning: failed\n", LineStream.Stderr).bytes, 0, Vector.empty))
      }
    }
  }
}
