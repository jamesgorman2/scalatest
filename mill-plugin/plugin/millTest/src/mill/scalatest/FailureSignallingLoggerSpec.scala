package mill.scalatest

import java.util.concurrent.atomic.AtomicInteger
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class FailureSignallingLoggerSpec extends AnyWordSpec with should.Matchers {

  private final class LoggerUnderTest {

    private val calls = new AtomicInteger

    private val millsPrompt = new RecordingPrompt

    private val logger = new FailureSignallingLogger(new ScalatestCommandLog(millsPrompt), () => calls.incrementAndGet())

    def setHeaders(headers: String*): Unit = headers.foreach(logger.prompt.setPromptHeaderPrefix)

    def signalCount: Int = calls.get

    def headersOnMillsPrompt: Seq[String] = millsPrompt.headers
  }

  private val colouredHeader: String = "3/8, 5 left, \u001b[31m1 failing\u001b[39m"

  "The failure-signalling logger" when {
    "a header shows a coloured count of failed tasks" should {
      "signal a failure" in {
        val underTest = new LoggerUnderTest
        underTest.setHeaders(colouredHeader)
        underTest.signalCount shouldBe 1
      }
    }

    "a header shows ten failed tasks" should {
      "signal a failure" in {
        val underTest = new LoggerUnderTest
        underTest.setHeaders("12/20, 8 left, 10 failing")
        underTest.signalCount shouldBe 1
      }
    }

    "a header shows zero failed tasks" should {
      "not signal a failure" in {
        val underTest = new LoggerUnderTest
        underTest.setHeaders("3/8, 5 left, 0 failing")
        underTest.signalCount shouldBe 0
      }
    }

    "a second header shows failed tasks" should {
      "signal a failure again" in {
        val underTest = new LoggerUnderTest
        underTest.setHeaders("3/8, 5 left, 1 failing", "4/8, 4 left, 2 failing")
        underTest.signalCount shouldBe 2
      }
    }

    "it receives headers with and without failed tasks" should {
      "pass each header to Mill's prompt unchanged" in {
        val underTest = new LoggerUnderTest
        underTest.setHeaders("2/8, 6 left", colouredHeader)
        underTest.headersOnMillsPrompt shouldBe Seq("2/8, 6 left", colouredHeader)
      }
    }
  }
}
