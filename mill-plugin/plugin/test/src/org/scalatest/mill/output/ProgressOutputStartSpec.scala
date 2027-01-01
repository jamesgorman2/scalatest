package org.scalatest.mill.output

import java.io.BufferedWriter
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.BreakableFiles
import org.scalatest.mill.CalculatorSuiteEvaluation
import org.scalatest.mill.SteppedTickScheduler
import org.scalatest.mill.TemporaryFolder
import org.scalatest.mill.filesystem.FilesystemTest
import org.scalatest.mill.output.files.FileHandles
import org.scalatest.mill.output.files.FileOutput
import org.scalatest.mill.output.files.FileWriter
import scala.concurrent.duration.DurationInt

@FilesystemTest
final class ProgressOutputStartSpec extends AnyFreeSpec with should.Matchers {

  private val fatal: OutOfMemoryError = new OutOfMemoryError("Java heap space")

  private val tickScheduler: SteppedTickScheduler = new SteppedTickScheduler

  private def progressFile(path: os.Path, open: os.Path => BufferedWriter): FileOutput = {
    val file = new FileWriter(path, open)
    val countsLines = new CountsLines(file, interval = 1.second, () => tickScheduler.now, coloured = false, humanReadableOutputFollows = false)
    new FileOutput(file, Some(countsLines), resultWriter = None)
  }

  private def openThenBreak(files: BreakableFiles)(path: os.Path): BufferedWriter = {
    val writer = files.open(path)
    files.breakWith(path, fatal)
    writer
  }

  /** Starts progress output to two files, which must throw the fatal error, and checks that neither file is left. */
  private def startShouldThrowAndLeaveNoFile(openFirst: os.Path => BufferedWriter, openSecond: os.Path => BufferedWriter): Unit =
    TemporaryFolder.within("progress-output") { folder =>
      val files = Seq(progressFile(folder / "first.txt", openFirst), progressFile(folder / "second.txt", openSecond))
      val progressOutput = new ProgressOutput(files, otherWriters = Nil, tickScheduler)
      try {
        the[OutOfMemoryError] thrownBy progressOutput.start(new CalculatorSuiteEvaluation(testCount = 1).consolidation) shouldBe fatal
        os.list(folder) shouldBe empty
      } finally {
        // Windows cannot delete the folder while a file is open.
        FileHandles(files).close()
      }
    }

  "The start of progress output leaves no file that it created" - {
    "if a fatal error stops the creation of a later file" in {
      startShouldThrowAndLeaveNoFile(openFirst = FileWriter.openNew, openSecond = _ => throw fatal)
    }

    "if a fatal error stops the first write to a file" in {
      startShouldThrowAndLeaveNoFile(openFirst = openThenBreak(new BreakableFiles), openSecond = FileWriter.openNew)
    }
  }
}
