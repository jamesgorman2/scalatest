package mill.scalatest

import org.scalatest.matchers.should
import org.scalatest.mill.MillsConsole
import org.scalatest.mill.OpensMillsConsoles
import org.scalatest.mill.Terminal
import org.scalatest.wordspec.AnyWordSpec
import scala.concurrent.duration.DurationInt

final class ProgressLineLoggerSpec extends AnyWordSpec with should.Matchers with OpensMillsConsoles {

  private final class LoggerUnderTest(terminal: Terminal = Terminal.live) {

    private val console: MillsConsole = openConsole(terminal)

    val logger: ProgressLineLogger = new ProgressLineLogger(console.log)

    /** Long enough for Mill to show each line that was added, and to hide each line that was removed. */
    def linesBelowHeader: Seq[String] = {
      console.advance(1.second)
      console.promptLines.drop(1).map(_.trim).filter(_.nonEmpty)
    }
  }

  private val red: String = "\u001b[31m"

  private val reset: String = "\u001b[0m"

  "The progress-line logger" when {
    "an evaluation ends, and Mill clears its prompt" should {
      "show the progress line again, with its latest text" in {
        val underTest = new LoggerUnderTest
        underTest.logger.show("1 of 9")
        underTest.logger.show("2 of 9")
        underTest.logger.prompt.clearPromptStatuses()
        underTest.linesBelowHeader shouldBe Seq("1s 2 of 9")
      }
    }

    "the progress line was removed before Mill clears its prompt" should {
      "not show the progress line again" in {
        val underTest = new LoggerUnderTest
        underTest.logger.show("1 of 9")
        underTest.logger.remove()
        underTest.logger.prompt.clearPromptStatuses()
        underTest.linesBelowHeader shouldBe empty
      }
    }

    "the terminal is too short for every line of the prompt" should {
      "show the progress line above the tasks' lines" in {
        // Mill has 3 lines below its header on a terminal of 12 rows.
        val underTest = new LoggerUnderTest(Terminal.live.copy(size = Some((120, 12))))
        (1 to 5).foreach(number => underTest.logger.prompt.setPromptLine(Seq("1", number.toString), keySuffix = "/5", message = s"task$number"))
        underTest.logger.show("1 of 9")
        underTest.linesBelowHeader shouldBe Seq("1s 1 of 9", "1-1] task1 1s", "... and 4 more threads")
      }
    }

    "a coloured text is wider than the terminal" should {
      "be cut by Mill where the same text without colour is cut" in {
        def shownText(colour: String => String): String = {
          val underTest = new LoggerUnderTest(Terminal.live.copy(size = Some((30, 40))))
          underTest.logger.show(s"Suites: 12/40+: ${ colour("2 failed") }. Tests: 820/850+")
          underTest.linesBelowHeader.mkString.replaceAll("\u001b\\[[0-9;]*m", "")
        }
        shownText(colour = text => s"$red$text$reset") shouldBe shownText(colour = identity)
      }
    }
  }
}
