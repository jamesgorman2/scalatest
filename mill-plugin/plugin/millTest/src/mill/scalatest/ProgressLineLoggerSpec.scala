package mill.scalatest

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.HumanReadableLines
import org.scalatest.mill.MillsConsole
import org.scalatest.mill.OpensMillsConsoles
import org.scalatest.mill.Terminal
import org.scalatest.mill.TestThreads

final class ProgressLineLoggerSpec extends AnyFreeSpec with should.Matchers with OpensMillsConsoles {

  private final class LoggerUnderTest(terminal: Terminal = Terminal.live) {

    private val console: MillsConsole = openConsole(terminal)

    val logger: ProgressLineLogger = new ProgressLineLogger(console.log)

    def linesBelowHeader: Seq[String] = {
      console.showPromptChanges()
      console.promptLines.drop(1).filter(_.nonEmpty)
    }
  }

  private val red: String = "\u001b[31m"

  private val reset: String = "\u001b[0m"

  "The progress-line logger" - {
    "when it shows a text" - {
      "shows the line's age between the prefix and the text" in {
        val underTest = new LoggerUnderTest
        underTest.logger.show("1 of 9")
        underTest.linesBelowHeader shouldBe Seq("scalatest] 1s 1 of 9")
      }
    }

    "when an evaluation ends, and Mill clears its prompt" - {
      "shows the progress line again, with its latest text" in {
        val underTest = new LoggerUnderTest
        underTest.logger.show("1 of 9")
        underTest.logger.show("2 of 9")
        underTest.logger.prompt.clearPromptStatuses()
        underTest.linesBelowHeader shouldBe Seq("scalatest] 1s 2 of 9")
      }

      "keeps a newer text that another thread shows while the line is added again" in {
        val millsPrompt = new RecordingPrompt
        val logger = new ProgressLineLogger(new ScalatestCommandLog(millsPrompt))
        logger.show("1 of 9")
        val otherThread = new Thread(() => logger.show("2 of 9"))
        otherThread.setDaemon(true)
        millsPrompt.onPromptLine = { () =>
          otherThread.start()
          TestThreads.awaitBlockedOrEnded(otherThread)
        }
        logger.prompt.clearPromptStatuses()
        otherThread.join(10000)
        millsPrompt.promptDetails.last.detail shouldBe "2 of 9"
      }
    }

    "when the progress line was removed before Mill clears its prompt" - {
      "does not show the progress line again" in {
        val underTest = new LoggerUnderTest
        underTest.logger.show("1 of 9")
        underTest.logger.remove()
        underTest.logger.prompt.clearPromptStatuses()
        underTest.linesBelowHeader shouldBe empty
      }
    }

    "when the terminal is too short for every line of the prompt" - {
      "shows the progress line above the tasks' lines" in {
        // Mill has 3 lines below its header on a terminal of 12 rows.
        val underTest = new LoggerUnderTest(Terminal.live.copy(size = Some((120, 12))))
        (1 to 5).foreach(number => underTest.logger.prompt.setPromptLine(Seq("1", number.toString), keySuffix = "/5", message = s"task$number"))
        underTest.logger.show("1 of 9")
        underTest.linesBelowHeader shouldBe Seq("scalatest] 1s 1 of 9", "1-1] task1 1s", "... and 4 more threads")
      }
    }

    "when a coloured text is wider than the terminal" - {
      "shows the same characters as it does for the text without colour" in {
        def shownText(colour: String => String): Seq[String] = {
          // At this width, Mill cuts the line inside the coloured text. If Mill counted colour
          // sequences as width, the cut would move.
          val underTest = new LoggerUnderTest(Terminal.live.copy(size = Some((54, 40))))
          underTest.logger.show(s"Suites: 12/40+: ${ colour("2 failed") }. Tests: 820/850+")
          HumanReadableLines.withoutColourOrIndent(underTest.linesBelowHeader)
        }
        shownText(colour = text => s"$red$text$reset") shouldBe shownText(colour = identity)
      }
    }
  }
}
