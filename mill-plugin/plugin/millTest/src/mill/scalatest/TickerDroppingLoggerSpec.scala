package mill.scalatest

import mill.internal.PrefixLogger
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class TickerDroppingLoggerSpec extends AnyWordSpec with should.Matchers {

  private final class LoggerUnderTest(debugOutput: Boolean = false) {

    val millsPrompt: RecordingPrompt = new RecordingPrompt(debugOutput)

    // As Mill builds a nested task's log, under the key `4-7`. Its ticker sets the detail on the task's prompt line.
    private val runTaskLog: PrefixLogger = PrefixLogger(new TestCommandLog(millsPrompt), Seq("7"), message = "Task.Anon")

    val logger: TickerDroppingLogger = new TickerDroppingLogger(runTaskLog)
  }

  private val runTaskKey: Seq[String] = Seq("4", "7")

  "The ticker-dropping logger" when {
    "Mill's test queue names a test class through its ticker" should {
      "pass the name to nothing" in {
        val underTest = new LoggerUnderTest
        underTest.logger.ticker("samples.QueueFlatSpec")
        underTest.millsPrompt.promptDetails shouldBe empty
      }
    }

    "a logger built over it sets its prompt line's detail" should {
      "pass the detail to nothing" in {
        val underTest = new LoggerUnderTest
        underTest.logger.prompt.setPromptDetail(runTaskKey :+ "0", "samples.QueueFlatSpec")
        underTest.millsPrompt.promptDetails shouldBe empty
      }
    }

    "a line is written through its prompt" should {
      "pass the line to the task's log's prompt" in {
        val underTest = new LoggerUnderTest
        underTest.logger.prompt.logPrefixedLine(runTaskKey, LogMessage.from("starting 2 test workers\n"), true)
        underTest.millsPrompt.prefixedLines shouldBe Seq(PrefixedLineCall(runTaskKey, "starting 2 test workers\n", logToOut = true))
      }
    }

    "a prompt line is set through its prompt" should {
      "pass the prompt line to the task's log's prompt" in {
        val underTest = new LoggerUnderTest
        underTest.logger.prompt.setPromptLine(runTaskKey :+ "0", "", "")
        underTest.millsPrompt.promptLines shouldBe Seq(PromptLineCall(runTaskKey :+ "0", "", ""))
      }
    }

    "Mill's debug output is on" should {
      "report debug as enabled" in {
        new LoggerUnderTest(debugOutput = true).logger.debugEnabled shouldBe true
      }
    }

    "Mill's debug output is off" should {
      "report debug as disabled" in {
        new LoggerUnderTest(debugOutput = false).logger.debugEnabled shouldBe false
      }
    }
  }
}
