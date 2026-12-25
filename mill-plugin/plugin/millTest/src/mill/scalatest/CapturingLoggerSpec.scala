package mill.scalatest

import java.nio.charset.StandardCharsets
import org.scalatest.consolidation.CapturedIO
import org.scalatest.consolidation.ModuleName
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.ConsolidatedTaskOutput
import org.scalatest.mill.output.lines.PlainTextDecoder

final class CapturingLoggerSpec extends AnyFreeSpec with should.Matchers {

  private val appTest: ModuleName = ModuleName("app.test")

  private val libTest: ModuleName = ModuleName("lib.test")

  private val appTestCompile: String = "app.test.compile"

  private val libTestCompile: String = "lib.test.compile"

  private val nestedTaskKey: Seq[String] = Seq("4", "12")

  private final class LoggerUnderTest {

    val millsPrompt: RecordingPrompt = new RecordingPrompt

    val captured: ConsolidatedTaskOutput = new ConsolidatedTaskOutput(Map(appTest -> Seq(appTestCompile), libTest -> Seq(libTestCompile)))

    val logger: CapturingLogger = new CapturingLogger(new ScalatestCommandLog(millsPrompt), captured.nodes, new PlainTextDecoder(StandardCharsets.UTF_8), captured.period)

    def promptLineIsSet(key: Seq[String], label: String): Unit = logger.prompt.setPromptLine(key, "/57", label)

    def nestedTaskWrites(text: String, key: Seq[String] = nestedTaskKey, logToOut: Boolean = false): Unit =
      logger.prompt.logPrefixedLine(key, LogMessage.from(text), logToOut)

    def neitherShownNorCaptured(): Unit = {
      millsPrompt.prefixedLines shouldBe empty
      captured.ofEveryNode shouldBe empty
    }
  }

  private def loggerWhileAppTestCompiles(): LoggerUnderTest = {
    val underTest = new LoggerUnderTest
    underTest.promptLineIsSet(nestedTaskKey, appTestCompile)
    underTest
  }

  "The capturing logger" - {
    "when a nested task writes a line" - {
      "captures the line against the node of the task whose key it is written under" in {
        val underTest = loggerWhileAppTestCompiles()
        underTest.nestedTaskWrites("[warn] unused import\n")
        underTest.captured.of(appTest) shouldBe Seq(CapturedIO.Stderr("[warn] unused import\n"))
      }
      "does not pass the write to Mill's prompt" in {
        val underTest = loggerWhileAppTestCompiles()
        underTest.nestedTaskWrites("[warn] unused import\n")
        underTest.millsPrompt.prefixedLines shouldBe empty
      }
    }

    "when a nested task writes to stdout" - {
      "captures the line as stdout output" in {
        val underTest = loggerWhileAppTestCompiles()
        underTest.nestedTaskWrites("starting 2 test workers\n", logToOut = true)
        underTest.captured.of(appTest) shouldBe Seq(CapturedIO.Stdout("starting 2 test workers\n"))
      }
    }

    "when a nested task writes several lines in one call" - {
      "captures each line on its own, with its line ending, in the order written" in {
        val underTest = loggerWhileAppTestCompiles()
        underTest.nestedTaskWrites("[error] not found: value bar\n[error] one error found\r\n[error] stopped")
        underTest.captured.of(appTest) shouldBe
          Seq(CapturedIO.Stderr("[error] not found: value bar\n"), CapturedIO.Stderr("[error] one error found\r\n"), CapturedIO.Stderr("[error] stopped"))
      }
    }

    "when a nested task writes a line that is only a line ending" - {
      "captures one empty line" in {
        val underTest = loggerWhileAppTestCompiles()
        underTest.nestedTaskWrites("\n")
        underTest.captured.of(appTest) shouldBe Seq(CapturedIO.Stderr("\n"))
      }
    }

    "when the bytes of a write change after the call" - {
      "captures the bytes as they were written" in {
        val underTest = loggerWhileAppTestCompiles()
        val bytes = LogMessage.from("[warn] unused import\n")
        underTest.logger.prompt.logPrefixedLine(nestedTaskKey, bytes, false)
        bytes.reset()
        bytes.write("reused by Mill\n".getBytes(StandardCharsets.UTF_8))
        underTest.captured.of(appTest) shouldBe Seq(CapturedIO.Stderr("[warn] unused import\n"))
      }
    }

    "when a nested task's prompt line is set" - {
      "passes the prompt line on to Mill's prompt" in {
        val underTest = new LoggerUnderTest
        underTest.logger.prompt.setPromptLine(nestedTaskKey, "/57", appTestCompile)
        underTest.millsPrompt.promptLines shouldBe Seq(PromptLineCall(nestedTaskKey, "/57", appTestCompile))
      }
    }

    "when a write's key starts with several keys that have a prompt line" - {
      "captures the write against the node of the longest one whose label is a task's" in {
        val underTest = new LoggerUnderTest
        underTest.promptLineIsSet(Seq("1"), libTestCompile)
        underTest.promptLineIsSet(Seq("1", "3"), appTestCompile)
        underTest.promptLineIsSet(Seq("1", "3", "zinc"), "zinc")
        underTest.nestedTaskWrites("compiling 3 Scala sources\n", key = Seq("1", "3", "zinc"))
        underTest.captured.of(appTest) shouldBe Seq(CapturedIO.Stderr("compiling 3 Scala sources\n"))
      }
    }

    "when a write's key, such as `1-12`, starts with the text of a key that has a prompt line, such as `1-1`, but not with its parts" - {
      "captures the write against the root" in {
        val underTest = new LoggerUnderTest
        underTest.promptLineIsSet(Seq("1", "1"), appTestCompile)
        underTest.nestedTaskWrites("compiling 3 Scala sources\n", key = Seq("1", "12"))
        underTest.captured.ofTheRoot shouldBe Seq(CapturedIO.Stderr("compiling 3 Scala sources\n"))
      }
    }

    "when a key's prompt line is set again" - {
      "captures a later write against the node of the latest label" in {
        val underTest = new LoggerUnderTest
        underTest.promptLineIsSet(nestedTaskKey, libTestCompile)
        underTest.promptLineIsSet(nestedTaskKey, appTestCompile)
        underTest.nestedTaskWrites("compiling 3 Scala sources\n")
        underTest.captured.of(appTest) shouldBe Seq(CapturedIO.Stderr("compiling 3 Scala sources\n"))
      }
    }

    "when Mill reports that the writing task failed" - {
      "drops a coloured line" in {
        val underTest = loggerWhileAppTestCompiles()
        underTest.nestedTaskWrites("[\u001b[31merror\u001b[0m] app.test.compile task failed\n")
        underTest.neitherShownNorCaptured()
      }
      "drops an uncoloured line that ends in `\\r\\n`" in {
        val underTest = loggerWhileAppTestCompiles()
        underTest.nestedTaskWrites("[error] app.test.compile task failed\r\n")
        underTest.neitherShownNorCaptured()
      }
    }

    "when a write of several lines starts with the text of Mill's line that its task failed" - {
      "captures every line" in {
        val underTest = loggerWhileAppTestCompiles()
        underTest.nestedTaskWrites("[error] app.test.compile task failed\n[error] one error found\n")
        underTest.captured.of(appTest) shouldBe Seq(CapturedIO.Stderr("[error] app.test.compile task failed\n"), CapturedIO.Stderr("[error] one error found\n"))
      }
    }

    "when Mill's line that a task failed is written under a longer key than the task's" - {
      "captures it" in {
        val underTest = loggerWhileAppTestCompiles()
        underTest.nestedTaskWrites("[error] app.test.compile task failed\n", key = nestedTaskKey :+ "zinc")
        underTest.captured.of(appTest) shouldBe Seq(CapturedIO.Stderr("[error] app.test.compile task failed\n"))
      }
    }

    "when a line reports that a task other than the writing task failed" - {
      "captures it" in {
        val underTest = loggerWhileAppTestCompiles()
        underTest.nestedTaskWrites("[error] lib.test.compile task failed\n")
        underTest.captured.of(appTest) shouldBe Seq(CapturedIO.Stderr("[error] lib.test.compile task failed\n"))
      }
    }

    "when a nested task writes after the consolidation has ended" - {
      Seq("stdout" -> true, "stderr" -> false).foreach { (stream, logToOut) =>
        s"drops every line of a write to $stream, without throwing" in {
          val underTest = loggerWhileAppTestCompiles()
          underTest.captured.end()
          noException should be thrownBy underTest.nestedTaskWrites("closing worker 1\r\nclosing worker 2\n", logToOut = logToOut)
          underTest.neitherShownNorCaptured()
        }
      }
    }
  }
}
