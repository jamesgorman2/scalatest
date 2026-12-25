package mill.scalatest

import mill.internal.PrefixLogger
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class TickerDroppingLoggerSpec extends AnyWordSpec with should.Matchers {

  private final class LoggerUnderTest(debugOutput: Boolean = false) {

    val millsPrompt: RecordingPrompt = new RecordingPrompt(debugOutput)

    // Built as Mill builds a nested task's log, under the key `4-7`. Its ticker sets the detail on the task's prompt line.
    private val runTaskLog: PrefixLogger = PrefixLogger(new ScalatestCommandLog(millsPrompt), Seq("7"), message = "Task.Anon")

    val logger: TickerDroppingLogger = new TickerDroppingLogger(runTaskLog)

    // Built as Mill builds a `Task.fork.async` body's log over the logger.
    val forkBodyLog: PrefixLogger = PrefixLogger(logger, Seq("0"), message = "Task.fork.async")
  }

  private val runTaskKey: Seq[String] = Seq("4", "7")

  private val forkBodyKey: Seq[String] = runTaskKey :+ "0"

  "The ticker-dropping logger" when {
    "Mill's test queue names a test class through its ticker" should {
      "drop the name" in {
        val underTest = new LoggerUnderTest
        underTest.logger.ticker("samples.QueueFlatSpec")
        underTest.millsPrompt.promptDetails shouldBe empty
      }
    }

    "a logger built over it sets its prompt line's detail" should {
      "drop the detail" in {
        val underTest = new LoggerUnderTest
        underTest.forkBodyLog.ticker("samples.QueueFlatSpec")
        underTest.millsPrompt.promptDetails shouldBe empty
      }
    }

    "a logger built over it logs a line" should {
      "show the line on Mill's prompt under that logger's key" in {
        val underTest = new LoggerUnderTest
        underTest.forkBodyLog.info("starting 2 test workers")
        underTest.millsPrompt.prefixedLines shouldBe Seq(PrefixedLineCall(forkBodyKey, "starting 2 test workers\n", logToOut = false))
      }
    }

    "a logger built over it runs with its prompt line" should {
      "show that logger's prompt line on Mill's prompt" in {
        val underTest = new LoggerUnderTest
        underTest.forkBodyLog.withPromptLine(())
        underTest.millsPrompt.promptLines shouldBe Seq(PromptLineCall(forkBodyKey, "", "Task.fork.async"))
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
