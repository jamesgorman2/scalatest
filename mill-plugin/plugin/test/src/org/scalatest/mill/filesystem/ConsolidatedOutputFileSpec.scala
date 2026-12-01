package org.scalatest.mill.filesystem

import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.ConsolidatedOutputFile
import org.scalatest.mill.OutputFileNotWritten
import org.scalatest.mill.OutputLetter
import org.scalatest.mill.TemporaryFolder
import org.scalatest.mill.TestCommandFailure

@FilesystemTest
final class ConsolidatedOutputFileSpec extends AnyFreeSpec with should.Matchers {

  private def withFolder[A](test: Path => A): A = TemporaryFolder.within("consolidated-output-file")(test)

  private def jsonFile(path: Path): ConsolidatedOutputFile = ConsolidatedOutputFile(path, OutputLetter.Json)

  private val writtenLetters: Seq[OutputLetter] = Seq(OutputLetter.Json, OutputLetter.HumanReadable)

  "A consolidated output file" - {
    "when deleted" - {
      "removes a file at its path" in {
        withFolder { folder =>
          val path = Files.writeString(folder.resolve("report.json"), "left over")
          jsonFile(path).delete() shouldBe Right(())
          Files.exists(path) shouldBe false
        }
      }

      "succeeds where nothing is at its path" in {
        withFolder { folder =>
          jsonFile(folder.resolve("report.json")).delete() shouldBe Right(())
        }
      }

      "succeeds, and keeps the file, where a parent is a regular file" in {
        withFolder { folder =>
          val blocker = Files.writeString(folder.resolve("blocker"), "a file")
          jsonFile(blocker.resolve("report.json")).delete() shouldBe Right(())
          Files.readString(blocker) shouldBe "a file"
        }
      }

      "fails on a folder at its path, and keeps the folder with what it holds" in {
        withFolder { folder =>
          val path = Files.createDirectory(folder.resolve("report.json"))
          val kept = Files.writeString(path.resolve("keep.txt"), "kept")
          val file = jsonFile(path)
          file.delete() shouldBe Left(TestCommandFailure.OutputPathIsFolder(file))
          Files.readString(kept) shouldBe "kept"
        }
      }

      for (letter <- writtenLetters) {
        s"fails on an empty folder at its path, and keeps the folder, for its ${letter.outputName}" in {
          withFolder { folder =>
            val path = Files.createDirectory(folder.resolve("output"))
            val file = ConsolidatedOutputFile(path, letter)
            file.delete() shouldBe Left(TestCommandFailure.OutputPathIsFolder(file))
            Files.isDirectory(path) shouldBe true
          }
        }
      }

      "fails on a file it has no permission to delete, and keeps the file" in {
        assume(scala.util.Properties.isWin, "a read-only file can be deleted from a writable folder outside Windows")
        withFolder { folder =>
          val path = Files.writeString(folder.resolve("tests.txt"), "left over")
          Files.setAttribute(path, "dos:readonly", true)
          try {
            ConsolidatedOutputFile(path, OutputLetter.HumanReadable).delete() should matchPattern {
              case Left(TestCommandFailure.OutputFileNotDeleted(ConsolidatedOutputFile(`path`, OutputLetter.HumanReadable), _: AccessDeniedException)) =>
            }
            Files.readString(path) shouldBe "left over"
          } finally {
            Files.setAttribute(path, "dos:readonly", false)
          }
        }
      }

      "fails on a file in a folder without write permission, and keeps the file" in {
        assume(!scala.util.Properties.isWin, "Windows does not apply POSIX permissions")
        withFolder { folder =>
          val parent = Files.createDirectory(folder.resolve("reports"))
          val path = Files.writeString(parent.resolve("tests.txt"), "left over")
          val parentPermissions = Files.getPosixFilePermissions(parent)
          Files.setPosixFilePermissions(parent, PosixFilePermissions.fromString("r-xr-xr-x"))
          try {
            assume(!Files.isWritable(parent), "this user can write to a folder without write permission, as root can")
            ConsolidatedOutputFile(path, OutputLetter.HumanReadable).delete() should matchPattern {
              case Left(TestCommandFailure.OutputFileNotDeleted(ConsolidatedOutputFile(`path`, OutputLetter.HumanReadable), _: AccessDeniedException)) =>
            }
            Files.readString(path) shouldBe "left over"
          } finally {
            Files.setPosixFilePermissions(parent, parentPermissions)
          }
        }
      }
    }

    "when written" - {
      "holds the output in UTF-8" in {
        withFolder { folder =>
          val path = folder.resolve("report.json")
          jsonFile(path).write(output => output("""{"name":"café"}""")) shouldBe Right(())
          Files.readString(path) shouldBe """{"name":"café"}"""
        }
      }

      "fails with the cause, and keeps the file, where a file was put at its path after it was deleted" in {
        withFolder { folder =>
          val path = Files.writeString(folder.resolve("report.json"), "put there since")
          jsonFile(path).write(output => output("{}")) should matchPattern {
            case Left(OutputFileNotWritten(ConsolidatedOutputFile(`path`, OutputLetter.Json), _: FileAlreadyExistsException, None)) =>
          }
          Files.readString(path) shouldBe "put there since"
        }
      }

      "fails with the cause, and leaves the link's target as it was, where a symbolic link was put at its path after it was deleted" in {
        withFolder { folder =>
          val target = Files.writeString(folder.resolve("target.txt"), "the link's target")
          val path = folder.resolve("report.json")
          try {
            Files.createSymbolicLink(path, target)
          } catch {
            case cannotLink: IOException => cancel(s"this machine cannot create a symbolic link: $cannotLink")
          }
          jsonFile(path).write(output => output("{}")) should matchPattern {
            case Left(OutputFileNotWritten(ConsolidatedOutputFile(`path`, OutputLetter.Json), _: FileAlreadyExistsException, None)) =>
          }
          Files.readString(target) shouldBe "the link's target"
        }
      }

      "creates its missing parent folders" in {
        withFolder { folder =>
          val path = folder.resolve("missing").resolve("nested").resolve("report.json")
          jsonFile(path).write(output => output("{}")) shouldBe Right(())
          Files.readString(path) shouldBe "{}"
        }
      }

      for (letter <- writtenLetters) {
        s"fails with the cause where a parent is a regular file, for its ${letter.outputName}" in {
          withFolder { folder =>
            val blocker = Files.writeString(folder.resolve("blocker"), "a file")
            val path = blocker.resolve("output")
            ConsolidatedOutputFile(path, letter).write(output => output("{}")) should matchPattern {
              case Left(OutputFileNotWritten(ConsolidatedOutputFile(`path`, `letter`), _: IOException, None)) =>
            }
          }
        }
      }

      "fails with the cause, and leaves nothing at its path, where the output fails part way through" in {
        withFolder { folder =>
          val path = folder.resolve("report.json")
          val file = jsonFile(path)
          val cause = new IOException("no space left")
          val written = file.write { output =>
            output("""{"kind":"root",""")
            throw cause
          }
          written shouldBe Left(OutputFileNotWritten(file, cause, None))
          Files.exists(path) shouldBe false
        }
      }

      "fails with the cause, and with why the partly written file was not deleted, where the output fails part way through and its folder has no write permission" in {
        assume(!scala.util.Properties.isWin, "Windows does not apply POSIX permissions")
        withFolder { folder =>
          val parent = Files.createDirectory(folder.resolve("reports"))
          val file = jsonFile(parent.resolve("report.json"))
          val parentPermissions = Files.getPosixFilePermissions(parent)
          val cause = new IOException("no space left")
          try {
            val written = file.write { output =>
              output("""{"kind":"root",""")
              Files.setPosixFilePermissions(parent, PosixFilePermissions.fromString("r-xr-xr-x"))
              throw cause
            }
            assume(!Files.isWritable(parent), "this user can write to a folder without write permission, as root can")
            written should matchPattern {
              case Left(OutputFileNotWritten(`file`, `cause`, Some(_: AccessDeniedException))) =>
            }
          } finally {
            Files.setPosixFilePermissions(parent, parentPermissions)
          }
        }
      }
    }
  }
}
