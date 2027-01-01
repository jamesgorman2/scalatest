package org.scalatest.mill.output.files

import org.scalatest.matchers.should
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.TemporaryFolder
import org.scalatest.mill.filesystem.FilesystemTest
import org.scalatest.wordspec.AnyWordSpec

@FilesystemTest
final class FileHandlesSpec extends AnyWordSpec with should.Matchers {

  private def outputTo(file: FileWriter): FileOutput = new FileOutput(file, unguardedProgressWriter = None, resultWriter = None)

  private def outputTo(path: os.Path): FileOutput = outputTo(new FileWriter(path, FileWriter.openNew))

  "File handles" when {
    "cleared" should {
      "delete each file" in {
        TemporaryFolder.within("file-handles") { folder =>
          val paths = Seq(folder / "tests.txt", folder / "report.json")
          paths.foreach(path => os.write(path, "left over"))

          FileHandles(paths.map(outputTo(_))).clear() shouldBe Right(())
          os.list(folder) shouldBe empty
        }
      }

      "fail on the first that cannot be deleted, naming it, and delete none after it" in {
        TemporaryFolder.within("file-handles") { folder =>
          val deleted = folder / "deleted.txt"
          val undeletable = folder / "tests.txt"
          val kept = folder / "report.json"
          Seq(deleted, kept).foreach(path => os.write(path, "left over"))
          os.makeDir(undeletable)

          FileHandles(Seq(deleted, undeletable, kept).map(outputTo(_))).clear() shouldBe
            Left(ScalatestCommandException.OutputPathIsDirectory(undeletable))
          os.list(folder) should contain theSameElementsAs Seq(undeletable, kept)
        }
      }
    }

    "closed" should {
      "leave each file holding the text printed to it without a flush" in {
        TemporaryFolder.within("file-handles") { folder =>
          val paths = Seq(folder / "tests.txt", folder / "report.json")
          val writers = paths.map(path => new FileWriter(path, FileWriter.openNew))
          writers.foreach(writer => writer.print(flush = false)(s"written to ${writer.path.last}"))

          FileHandles(writers.map(outputTo(_))).close()

          paths.map(path => os.read(path)) shouldBe Seq("written to tests.txt", "written to report.json")
        }
      }
    }
  }
}
