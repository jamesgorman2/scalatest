package org.scalatest.mill.output.files

import java.io.IOException
import java.nio.charset.MalformedInputException
import java.nio.file.AccessDeniedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.BreakableFiles
import org.scalatest.mill.CalculatorSuiteEvaluation
import org.scalatest.mill.ConsolidationUnderTest
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.TemporaryFolder
import org.scalatest.mill.filesystem.FilesystemTest
import org.scalatest.mill.output.CountsLines
import org.scalatest.mill.output.ProgressWriter
import scala.concurrent.duration.Duration
import scala.concurrent.duration.DurationInt

@FilesystemTest
final class FileOutputSpec extends AnyFreeSpec with should.Matchers {

  private val result: ConsolidatedTestResultState = (new ConsolidationUnderTest).end()

  private def outputOfResult(file: FileWriter)(writeResult: => Unit): FileOutput =
    new FileOutput(file, unguardedProgressWriter = None, resultWriter = Some(_ => writeResult))

  private def outputOfProgress(file: FileWriter)(writeResult: => Unit): FileOutput =
    new FileOutput(
      file,
      unguardedProgressWriter =
        Some(new CountsLines(file, interval = 1.second, now = () => Duration.Zero, coloured = false, humanReadableOutputFollows = false)),
      resultWriter = Some(_ => writeResult)
    )

  /** A file that holds the discovery message, and whose counts have changed since. */
  private final class ProgressFile(folder: os.Path) {

    val path: os.Path = folder / "progress.txt"

    val evaluation: CalculatorSuiteEvaluation = new CalculatorSuiteEvaluation(testCount = 1)

    val files: BreakableFiles = new BreakableFiles

    val output: FileOutput =
      outputOfProgress(new FileWriter(path, files.open))(throw new IllegalStateException("the result was written"))

    val progressWriter: ProgressWriter = output.progressWriter.getOrElse(fail("the output has no progress output"))

    progressWriter.write(evaluation.consolidation.state)
    evaluation.addTestClasses()

    def writeProgress(): Unit = progressWriter.write(evaluation.consolidation.state)

    def failToWriteProgress(error: IOException): Unit = {
      files.breakWith(path, error)
      writeProgress()
    }
  }

  private def withProgressFile(test: ProgressFile => Unit): Unit =
    TemporaryFolder.within("file-output") { folder =>
      val progressFile = new ProgressFile(folder)
      try {
        test(progressFile)
      } finally {
        // Windows cannot delete the folder while the file is open.
        progressFile.output.discard()
      }
    }

  /** The output of a file whose close throws the error, because the text still buffered can no longer be written. */
  private def withFileThatCannotBeClosed(error: Throwable)(test: (FileOutput, os.Path) => Unit): Unit =
    TemporaryFolder.within("file-output") { folder =>
      val path = folder / "report.json"
      val files = new BreakableFiles
      val file = new FileWriter(path, files.open)
      file.print(flush = false)("{")
      files.breakWith(path, error)
      test(outputOfResult(file)(()), path)
    }

  "The output of an -f" - {
    "fails with the cause, and leaves nothing at the path, where closing the file fails" in {
      TemporaryFolder.within("file-output") { folder =>
        val path = folder / "report.json"
        val file = new FileWriter(path, FileWriter.openNew)
        // UTF-8 cannot encode a surrogate without its pair. The text stays buffered until the file is closed.
        outputOfResult(file)(file.print(flush = false)("\ud800x")).write(result) should matchPattern {
          case Left(OutputFileFailure(`path`, _: MalformedInputException, None)) =>
        }
        os.exists(path) shouldBe false
      }
    }

    "fails with the cause, and with why the partly written file was not deleted" in {
      assume(scala.util.Properties.isWin, "a read-only file can be deleted from a writable folder outside Windows")
      TemporaryFolder.within("file-output") { folder =>
        val path = folder / "report.json"
        val file = new FileWriter(path, FileWriter.openNew)
        val cause = new IOException("no space left")
        val output = outputOfResult(file) {
          file.print(flush = true)("{")
          Files.setAttribute(path.toNIO, "dos:readonly", true)
          throw cause
        }
        try {
          output.write(result) should matchPattern { case Left(OutputFileFailure(`path`, `cause`, Some(_: AccessDeniedException))) => }
        } finally {
          Files.setAttribute(path.toNIO, "dos:readonly", false)
        }
      }
    }

    "fails to create its file, naming the path and the cause, where something else has put a file at the path" in {
      TemporaryFolder.within("file-output") { folder =>
        val path = folder / "progress.txt"
        os.write(path, "put there since the file was cleared")
        val output = outputOfProgress(new FileWriter(path, FileWriter.openNew))(())

        output.create() should matchPattern {
          case Left(ScalatestCommandException.OutputFileNotCreated(`path`, _: FileAlreadyExistsException)) =>
        }
      }
    }

    "once writing progress has failed," - {
      val cause = new IOException("no space left")

      "writes no more progress, even if the file can be written again" in {
        withProgressFile { progressFile =>
          import progressFile.*
          failToWriteProgress(cause)
          files.repair(path)

          progressWriter.canWrite shouldBe false
          progressWriter.end(evaluation.end())
          os.read.lines(path) shouldBe Seq("Discovering Suites to run...")
        }
      }

      "does not write the result, and fails with what stopped the progress" in {
        withProgressFile { progressFile =>
          import progressFile.*
          failToWriteProgress(cause)

          output.write(evaluation.end()) shouldBe Left(OutputFileFailure(path, cause, deleteFailure = None))
        }
      }

      "leaves nothing at the path when closed, even if the evaluation did not end" in {
        withProgressFile { progressFile =>
          import progressFile.*
          failToWriteProgress(cause)

          output.close()
          os.exists(path) shouldBe false
        }
      }
    }

    "keeps the progress that it has when closed, if the evaluation did not end and no write failed" in {
      withProgressFile { progressFile =>
        import progressFile.*

        output.close()
        os.read.lines(path) shouldBe Seq("Discovering Suites to run...")
      }
    }

    "when closing the file fails," - {
      "leaves nothing at the path, and does not throw the error" in {
        withFileThatCannotBeClosed(new IOException("no space left")) { (output, path) =>
          noException should be thrownBy output.close()
          os.exists(path) shouldBe false
        }
      }

      "leaves nothing at the path, and throws a fatal error" in {
        val fatal = new OutOfMemoryError("Java heap space")
        withFileThatCannotBeClosed(fatal) { (output, path) =>
          the[OutOfMemoryError] thrownBy output.close() shouldBe fatal
          os.exists(path) shouldBe false
        }
      }
    }

    "throws a fatal error in writing the result, and then leaves nothing at the path when closed" in {
      TemporaryFolder.within("file-output") { folder =>
        val path = folder / "report.json"
        val file = new FileWriter(path, FileWriter.openNew)
        val fatal = new OutOfMemoryError("Java heap space")
        val output = outputOfResult(file) {
          file.print(flush = true)("{")
          throw fatal
        }

        the[OutOfMemoryError] thrownBy output.write(result) shouldBe fatal
        output.close()
        os.exists(path) shouldBe false
      }
    }

    "throws a fatal error in writing progress, and later fails with that error instead of writing the result" in {
      withProgressFile { progressFile =>
        import progressFile.*
        val fatal = new OutOfMemoryError("Java heap space")
        files.breakWith(path, fatal)

        the[OutOfMemoryError] thrownBy writeProgress() shouldBe fatal
        output.write(evaluation.end()) shouldBe Left(OutputFileFailure(path, fatal, deleteFailure = None))
      }
    }
  }
}
