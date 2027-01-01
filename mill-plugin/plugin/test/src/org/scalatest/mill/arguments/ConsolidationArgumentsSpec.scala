package org.scalatest.mill.arguments

import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.OutputFormatting
import org.scalatest.consolidation.Writer
import org.scalatest.matchers.should
import org.scalatest.mill.ConsolidationUnderTest
import org.scalatest.mill.RecordingProgressLine
import org.scalatest.mill.RecordingWriter
import org.scalatest.mill.SteppedTickScheduler
import org.scalatest.mill.TemporaryFolder
import org.scalatest.mill.arguments.ConsolidationReporterArgument.HumanReadable
import org.scalatest.mill.arguments.ConsolidationReporterArgument.Json
import org.scalatest.mill.arguments.ConsolidationReporterArgument.Progress
import org.scalatest.mill.filesystem.FilesystemTest
import org.scalatest.mill.output.ProgressLine
import org.scalatest.mill.output.ResultWriters
import org.scalatest.mill.output.files.FileHandles
import org.scalatest.mill.output.files.FileWriter
import org.scalatest.mill.output.files.OutputFileFailure
import org.scalatest.wordspec.AnyWordSpec

@FilesystemTest
final class ConsolidationArgumentsSpec extends AnyWordSpec with should.Matchers {

  private val humanReadable: ConsolidationReporterArgument = HumanReadable(Set(OutputFormatting.WithoutColour), Set.empty)
  private val json: ConsolidationReporterArgument = Json(Set.empty)

  private def withWorkspace[A](test: os.Path => A): A = TemporaryFolder.within("consolidation-arguments")(test)

  private def endedConsolidation(startFailure: String = "the module failed to compile"): ConsolidationUnderTest = {
    val consolidation = new ConsolidationUnderTest
    consolidation.module(ModuleName("core.test")).failedToStart(startFailure)
    consolidation.end()
    consolidation
  }

  private final class ThrowingWriter extends Writer {

    override def print(flush: Boolean)(text: String): Unit = throw new IllegalStateException("a defect in the stdout writer")

    override def println(line: String): Unit = throw new IllegalStateException("a defect in the stdout writer")

    override def flush(): Unit = ()
  }

  private def writersOf(workspace: os.Path, fileOutputs: (ConsolidationReporterArgument, String)*): (FileHandles, ResultWriters) =
    writersWithStdout(new RecordingWriter, workspace, fileOutputs*)

  private def writersWithStdout(
      stdout: Writer,
      workspace: os.Path,
      fileOutputs: (ConsolidationReporterArgument, String)*
  ): (FileHandles, ResultWriters) =
    fileOutputs
      .foldLeft(ConsolidationArguments()) { case (arguments, (reporter, file)) => arguments.withFileOutput(reporter, os.FilePath(file)) }
      .writers(stdout, progressLine = None, workspace, new SteppedTickScheduler, FileWriter.openNew) match {
      case Right((files, _, resultWriters)) => (files, resultWriters)
      case Left(failure) => fail(failure.message)
    }

  private def startProgressOutput(formatting: Set[OutputFormatting], stdout: Writer, progressLine: Option[ProgressLine]): Unit =
    ConsolidationArguments(consoleOutputArgument = Some(ConsoleOutputArgument(Progress(formatting))))
      .writers(stdout, progressLine, os.pwd, new SteppedTickScheduler, FileWriter.openNew) match {
      case Right((_, progressOutput, _)) => progressOutput.start(new ConsolidationUnderTest().consolidation)
      case Left(failure) => fail(failure.message)
    }

  private def writeAndClose(files: FileHandles, resultWriters: ResultWriters, consolidation: ConsolidationUnderTest): Seq[OutputFileFailure] =
    try {
      resultWriters.write(consolidation.consolidation.state)
    } finally {
      files.close()
    }

  private def writtenBy(consolidation: ConsolidationUnderTest): String = consolidation.output.map(_ + System.lineSeparator()).mkString

  "The writers of consolidation arguments" when {
    "the console has progress output without a formatting character" should {
      "write progress output in colour" in {
        val stdout = new RecordingWriter
        startProgressOutput(formatting = Set.empty, stdout, progressLine = None)
        stdout.lines shouldBe Seq("\u001b[36mDiscovering Suites to run...\u001b[0m")
      }
    }

    "Mill can redraw the console, which has progress output" should {
      "show the progress line in colour, if `-o` has no formatting character" in {
        val progressLine = new RecordingProgressLine
        startProgressOutput(formatting = Set.empty, new RecordingWriter, Some(progressLine))
        progressLine.shownText shouldBe Some("\u001b[36mDiscovering Suites to run...\u001b[0m")
      }

      "show the progress line without colour, if `-o` has the formatting character `w`" in {
        val progressLine = new RecordingProgressLine
        startProgressOutput(formatting = Set(OutputFormatting.WithoutColour), new RecordingWriter, Some(progressLine))
        progressLine.shownText shouldBe Some("Discovering Suites to run...")
      }
    }

    "their files are cleared" should {
      "delete the file of a human-readable output and the file of a JSON output" in {
        withWorkspace { workspace =>
          Seq("tests.txt", "report.json").foreach(file => os.write(workspace / file, "left over"))
          val (files, _) = writersOf(workspace, humanReadable -> "tests.txt", json -> "report.json")

          files.clear() shouldBe Right(())
          os.list(workspace) shouldBe empty
        }
      }
    }

    "written" should {
      "write to each file the output its reporter gives" in {
        withWorkspace { workspace =>
          val consolidation = endedConsolidation()
          val (files, resultWriters) = writersOf(workspace, humanReadable -> "tests.txt", json -> "report.json")

          writeAndClose(files, resultWriters, consolidation)

          os.read(workspace / "tests.txt") shouldBe writtenBy(consolidation)
          os.read(workspace / "report.json") shouldBe consolidation.jsonText
        }
      }

      "write every file before what the stdout writer throws escapes" in {
        withWorkspace { workspace =>
          val consolidation = endedConsolidation()
          val (files, resultWriters) = writersWithStdout(new ThrowingWriter, workspace, humanReadable -> "tests.txt", json -> "report.json")

          an[IllegalStateException] should be thrownBy writeAndClose(files, resultWriters, consolidation)

          os.list(workspace) should contain theSameElementsAs Seq(workspace / "tests.txt", workspace / "report.json")
          os.read(workspace / "tests.txt") shouldBe writtenBy(consolidation)
          os.read(workspace / "report.json") shouldBe consolidation.jsonText
        }
      }

      "write every other file where one cannot be written" in {
        withWorkspace { workspace =>
          val consolidation = endedConsolidation()
          os.write(workspace / "report.json", "put there since")
          val (files, resultWriters) = writersOf(workspace, json -> "report.json", humanReadable -> "tests.txt")

          writeAndClose(files, resultWriters, consolidation)

          os.exists(workspace / "tests.txt") shouldBe true
          os.read(workspace / "tests.txt") shouldBe writtenBy(consolidation)
        }
      }

      "name only the file that cannot be written, not one that is written" in {
        withWorkspace { workspace =>
          os.write(workspace / "tests.txt", "put there since")
          val (files, resultWriters) = writersOf(workspace, humanReadable -> "tests.txt", json -> "report.json")

          writeAndClose(files, resultWriters, endedConsolidation()).map(_.path) shouldBe Seq(workspace / "tests.txt")
        }
      }

      "name each file that cannot be written, in the order given" in {
        withWorkspace { workspace =>
          val unwritable = Seq("report.json", "tests.txt")
          unwritable.foreach(file => os.write(workspace / file, "put there since"))
          val (files, resultWriters) = writersOf(workspace, json -> "report.json", humanReadable -> "tests.txt")

          writeAndClose(files, resultWriters, endedConsolidation()).map(_.path) shouldBe unwritable.map(workspace / _)
        }
      }

      "leave nothing at the path of a file whose output fails part way through" in {
        withWorkspace { workspace =>
          // UTF-8 cannot encode a surrogate without its pair, so writing the line that holds it fails.
          val consolidation = endedConsolidation(startFailure = "unpaired \ud800")
          val (files, resultWriters) = writersOf(workspace, humanReadable -> "tests.txt")

          writeAndClose(files, resultWriters, consolidation).map(_.path) shouldBe Seq(workspace / "tests.txt")
          os.exists(workspace / "tests.txt") shouldBe false
        }
      }
    }
  }
}
