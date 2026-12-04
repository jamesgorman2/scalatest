package mill.scalatest

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import mill.internal.PrefixLogger
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should

final class TickerDroppingLoggerSpec extends AnyFreeSpec with should.Matchers {

  private final class LoggerUnderTest(debugOutput: Boolean = false) {

    val millsPrompt: RecordingPrompt = new RecordingPrompt(debugOutput)

    // As Mill builds a nested task's log, under the key `4-7`. Its ticker sets the detail on the task's prompt line.
    private val runTaskLog: PrefixLogger = PrefixLogger(new TestCommandLog(millsPrompt), Seq("7"), message = "Task.Anon")

    val logger: TickerDroppingLogger = new TickerDroppingLogger(runTaskLog)
  }

  private val runTaskKey: Seq[String] = Seq("4", "7")

  private def bytesOf(text: String): ByteArrayOutputStream = {
    val bytes = new ByteArrayOutputStream
    bytes.write(text.getBytes(StandardCharsets.UTF_8))
    bytes
  }

  "The ticker-dropping logger" - {
    "when Mill's test queue names a test class through its ticker" - {
      "passes the name to nothing" in {
        val underTest = new LoggerUnderTest
        underTest.logger.ticker("samples.QueueFlatSpec")
        underTest.millsPrompt.promptDetails shouldBe empty
      }
    }

    "when a logger built over it sets its prompt line's detail" - {
      "passes the detail to nothing" in {
        val underTest = new LoggerUnderTest
        underTest.logger.prompt.setPromptDetail(runTaskKey :+ "0", "samples.QueueFlatSpec")
        underTest.millsPrompt.promptDetails shouldBe empty
      }
    }

    "when a line is written through its prompt" - {
      "passes the line to the task's log's prompt" in {
        val underTest = new LoggerUnderTest
        underTest.logger.prompt.logPrefixedLine(runTaskKey, bytesOf("starting 2 test workers\n"), true)
        underTest.millsPrompt.prefixedLines shouldBe Seq(PrefixedLineCall(runTaskKey, "starting 2 test workers\n", logToOut = true))
      }
    }

    "when a prompt line is set through its prompt" - {
      "passes the prompt line to the task's log's prompt" in {
        val underTest = new LoggerUnderTest
        underTest.logger.prompt.setPromptLine(runTaskKey :+ "0", "", "")
        underTest.millsPrompt.promptLines shouldBe Seq(PromptLineCall(runTaskKey :+ "0", "", ""))
      }
    }

    "when Mill's debug output is on" - {
      "reports debug as enabled" in {
        new LoggerUnderTest(debugOutput = true).logger.debugEnabled shouldBe true
      }
    }

    "when Mill's debug output is off" - {
      "reports debug as disabled" in {
        new LoggerUnderTest(debugOutput = false).logger.debugEnabled shouldBe false
      }
    }
  }
}
