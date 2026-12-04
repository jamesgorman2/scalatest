package mill.scalatest

import java.nio.charset.StandardCharsets
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.LineStream
import org.scalatest.mill.PromptKey
import org.scalatest.mill.RecordedNestedTaskWrites

final class CapturingLoggerSpec extends AnyFreeSpec with should.Matchers {

  private final class LoggerUnderTest {

    val millsPrompt: RecordingPrompt = new RecordingPrompt

    val passedOn: RecordedNestedTaskWrites = new RecordedNestedTaskWrites

    val logger: CapturingLogger = new CapturingLogger(new TestCommandLog(millsPrompt), passedOn.nestedTaskLines)

    def nestedTaskWrites(text: String, logToOut: Boolean = false): Unit = logger.prompt.logPrefixedLine(nestedTaskKey, LogMessage.from(text), logToOut)

    def textsPassedOn: Seq[String] = passedOn.writes.map((_, taskWrite) => new String(taskWrite.bytes.toArray, StandardCharsets.UTF_8))
  }

  private val nestedTaskKey: Seq[String] = Seq("4", "12")

  "The capturing logger" - {
    "when a nested task writes a line" - {
      "passes the write to `NestedTaskLines` under the nested task's key" in {
        val underTest = new LoggerUnderTest
        underTest.nestedTaskWrites("[warn] unused import\n")
        underTest.passedOn.writes.map((key, _) => key) shouldBe Seq(PromptKey(nestedTaskKey))
      }
      "does not pass the write to Mill's prompt" in {
        val underTest = new LoggerUnderTest
        underTest.nestedTaskWrites("[warn] unused import\n")
        underTest.millsPrompt.prefixedLines shouldBe empty
      }
    }

    "when a nested task writes to stdout" - {
      "passes the write on as stdout" in {
        val underTest = new LoggerUnderTest
        underTest.nestedTaskWrites("starting 2 test workers\n", logToOut = true)
        underTest.passedOn.writes.map((_, taskWrite) => taskWrite.stream) shouldBe Seq(LineStream.Stdout)
      }
    }

    "when a nested task writes to stderr" - {
      "passes the write on as stderr" in {
        val underTest = new LoggerUnderTest
        underTest.nestedTaskWrites("[error] one error found\n", logToOut = false)
        underTest.passedOn.writes.map((_, taskWrite) => taskWrite.stream) shouldBe Seq(LineStream.Stderr)
      }
    }

    "when a nested task writes several lines in one call" - {
      "passes them on as one write" in {
        val underTest = new LoggerUnderTest
        underTest.nestedTaskWrites("[error] not found: value bar\n[error] one error found\r\n")
        underTest.textsPassedOn shouldBe Seq("[error] not found: value bar\n[error] one error found\r\n")
      }
    }

    "when the bytes of a write change after the call" - {
      "passes on the bytes as they were written" in {
        val underTest = new LoggerUnderTest
        val bytes = LogMessage.from("[warn] unused import\n")
        underTest.logger.prompt.logPrefixedLine(nestedTaskKey, bytes, false)
        bytes.reset()
        bytes.write("reused by Mill\n".getBytes(StandardCharsets.UTF_8))
        underTest.textsPassedOn shouldBe Seq("[warn] unused import\n")
      }
    }

    "when a nested task's prompt line is set" - {
      "passes the prompt line on to Mill's prompt" in {
        val underTest = new LoggerUnderTest
        underTest.logger.prompt.setPromptLine(nestedTaskKey, "/57", "app.test.compile")
        underTest.millsPrompt.promptLines shouldBe Seq(PromptLineCall(nestedTaskKey, "/57", "app.test.compile"))
      }
      "records the task's label, so Mill's line that the task failed is withheld" in {
        val underTest = new LoggerUnderTest
        underTest.logger.prompt.setPromptLine(nestedTaskKey, "/57", "app.test.compile")
        underTest.nestedTaskWrites("[error] app.test.compile task failed\n")
        underTest.passedOn.writes shouldBe empty
      }
    }
  }
}
