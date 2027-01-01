package org.scalatest.mill.output.files

import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.TemporaryFolder
import org.scalatest.mill.filesystem.FilesystemTest

@FilesystemTest
final class FileWriterSpec extends AnyFreeSpec with should.Matchers {

  private def withFolder[A](test: os.Path => A): A = TemporaryFolder.within("file-writer")(test)

  private def write(path: os.Path)(writeOutput: FileWriter => Unit): Unit = {
    val writer = new FileWriter(path, FileWriter.openNew)
    try {
      writeOutput(writer)
    } finally {
      writer.close()
    }
  }

  "A file writer" - {
    "when cleared" - {
      "removes a file at its path" in {
        withFolder { folder =>
          val path = folder / "report.json"
          os.write(path, "left over")
          new FileWriter(path, FileWriter.openNew).clear() shouldBe Right(())
          os.exists(path) shouldBe false
        }
      }

      "succeeds where nothing is at its path" in {
        withFolder { folder =>
          new FileWriter(folder / "report.json", FileWriter.openNew).clear() shouldBe Right(())
        }
      }

      "fails, naming the file in the way, and keeps that file, where the folder above its parent is a regular file" in {
        withFolder { folder =>
          val blocker = folder / "blocker"
          val path = blocker / "reports" / "report.json"
          os.write(blocker, "a file")
          new FileWriter(path, FileWriter.openNew).clear() shouldBe Left(ScalatestCommandException.OutputPathParentIsFile(path, blocker))
          os.read(blocker) shouldBe "a file"
        }
      }

      "fails on a folder at its path, and keeps the folder with what it holds" in {
        withFolder { folder =>
          val path = folder / "report.json"
          os.write(path / "keep.txt", "kept", createFolders = true)
          new FileWriter(path, FileWriter.openNew).clear() shouldBe Left(ScalatestCommandException.OutputPathIsDirectory(path))
          os.read(path / "keep.txt") shouldBe "kept"
        }
      }

      "fails on an empty folder at its path, and keeps the folder" in {
        withFolder { folder =>
          val path = folder / "output"
          os.makeDir(path)
          new FileWriter(path, FileWriter.openNew).clear() shouldBe Left(ScalatestCommandException.OutputPathIsDirectory(path))
          os.isDir(path) shouldBe true
        }
      }

      "fails on a file it has no permission to delete, and keeps the file" in {
        assume(scala.util.Properties.isWin, "a read-only file can be deleted from a writable folder outside Windows")
        withFolder { folder =>
          val path = folder / "tests.txt"
          os.write(path, "left over")
          Files.setAttribute(path.toNIO, "dos:readonly", true)
          try {
            new FileWriter(path, FileWriter.openNew).clear() should matchPattern {
              case Left(ScalatestCommandException.OutputFileNotDeleted(`path`, _: AccessDeniedException)) =>
            }
            os.read(path) shouldBe "left over"
          } finally {
            Files.setAttribute(path.toNIO, "dos:readonly", false)
          }
        }
      }

      "fails on a file in a folder without write permission, and keeps the file" in {
        assume(!scala.util.Properties.isWin, "Windows does not apply POSIX permissions")
        withFolder { folder =>
          val parent = folder / "reports"
          val path = parent / "tests.txt"
          os.write(path, "left over", createFolders = true)
          val parentPermissions = os.perms(parent)
          os.perms.set(parent, "r-xr-xr-x")
          try {
            assume(!Files.isWritable(parent.toNIO), "this user can write to a folder without write permission, as root can")
            new FileWriter(path, FileWriter.openNew).clear() should matchPattern {
              case Left(ScalatestCommandException.OutputFileNotDeleted(`path`, _: AccessDeniedException)) =>
            }
            os.read(path) shouldBe "left over"
          } finally {
            os.perms.set(parent, parentPermissions)
          }
        }
      }
    }

    "when discarded after it failed to create its file" - {
      "keeps the file that something else has put at its path" in {
        withFolder { folder =>
          val path = folder / "progress.txt"
          os.write(path, "put there since the file was cleared")
          val writer = new FileWriter(path, FileWriter.openNew)
          writer.create()

          writer.discard() shouldBe Right(())
          os.read(path) shouldBe "put there since the file was cleared"
        }
      }
    }

    "when discarded a second time" - {
      "keeps a file that something else has put at its path since the first time" in {
        withFolder { folder =>
          val path = folder / "progress.txt"
          val writer = new FileWriter(path, FileWriter.openNew)
          writer.create() shouldBe Right(())
          writer.discard() shouldBe Right(())
          os.write(path, "put there since")

          writer.discard() shouldBe Right(())
          os.read(path) shouldBe "put there since"
        }
      }
    }

    "when written" - {
      "holds the printed text in UTF-8" in {
        withFolder { folder =>
          val path = folder / "report.json"
          write(path) { writer =>
            writer.print(flush = false)("""{"name":""")
            writer.print(flush = true)(""""café"}""")
          }
          os.read(path) shouldBe """{"name":"café"}"""
        }
      }

      "ends each printed line with the platform's line separator" in {
        withFolder { folder =>
          val path = folder / "tests.txt"
          write(path) { writer =>
            writer.println("StackSuite:")
            writer.println("- pushes")
          }
          os.read(path) shouldBe s"StackSuite:${System.lineSeparator()}- pushes${System.lineSeparator()}"
        }
      }

      "fails with the cause, and keeps the file, where a file was put at its path after it was cleared" in {
        withFolder { folder =>
          val path = folder / "report.json"
          os.write(path, "put there since")
          a[FileAlreadyExistsException] should be thrownBy write(path)(_.print(flush = true)("{}"))
          os.read(path) shouldBe "put there since"
        }
      }

      "fails with the cause, and leaves the link's target as it was, where a symbolic link was put at its path after it was cleared" in {
        withFolder { folder =>
          val target = folder / "target.txt"
          os.write(target, "the link's target")
          val path = folder / "report.json"
          try {
            os.symlink(path, target)
          } catch {
            case cannotLink: IOException => cancel(s"this machine cannot create a symbolic link: $cannotLink")
          }
          a[FileAlreadyExistsException] should be thrownBy write(path)(_.print(flush = true)("{}"))
          os.read(target) shouldBe "the link's target"
        }
      }

      "creates its missing parent folders" in {
        withFolder { folder =>
          val path = folder / "missing" / "nested" / "report.json"
          write(path)(_.print(flush = true)("{}"))
          os.read(path) shouldBe "{}"
        }
      }

      "fails with the cause where a parent is a regular file" in {
        withFolder { folder =>
          val blocker = folder / "blocker"
          os.write(blocker, "a file")
          an[IOException] should be thrownBy write(blocker / "output")(_.print(flush = true)("{}"))
        }
      }
    }
  }
}
