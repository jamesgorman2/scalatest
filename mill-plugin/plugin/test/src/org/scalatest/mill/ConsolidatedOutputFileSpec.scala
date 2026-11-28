package org.scalatest.mill

import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class ConsolidatedOutputFileSpec extends AnyWordSpec with should.Matchers {

  private def withFolder[A](test: Path => A): A = TemporaryFolder.within("consolidated-output-file")(test)

  private def jsonFile(path: Path): ConsolidatedOutputFile = ConsolidatedOutputFile(path, OutputLetter.Json)

  private def read(path: Path): String = new String(Files.readAllBytes(path), StandardCharsets.UTF_8)

  "A consolidated output file" when {
    "deleted" should {
      "remove a file at its path" in {
        withFolder { folder =>
          val path = Files.writeString(folder.resolve("report.json"), "left over")
          jsonFile(path).delete() shouldBe Right(())
          Files.exists(path) shouldBe false
        }
      }

      "succeed where nothing is at its path" in {
        withFolder { folder =>
          jsonFile(folder.resolve("report.json")).delete() shouldBe Right(())
        }
      }

      "succeed, and keep the file, where a parent is a regular file" in {
        withFolder { folder =>
          val blocker = Files.writeString(folder.resolve("blocker"), "a file")
          jsonFile(blocker.resolve("report.json")).delete() shouldBe Right(())
          read(blocker) shouldBe "a file"
        }
      }

      "fail on a folder at its path, and keep the folder with what it holds" in {
        withFolder { folder =>
          val path = Files.createDirectory(folder.resolve("report.json"))
          val kept = Files.writeString(path.resolve("keep.txt"), "kept")
          jsonFile(path).delete() shouldBe Left(TestCommandFailure.OutputPathIsFolder(path, OutputLetter.Json))
          read(kept) shouldBe "kept"
        }
      }

      "fail on an empty folder at its path, and keep the folder" in {
        withFolder { folder =>
          val path = Files.createDirectory(folder.resolve("report.json"))
          jsonFile(path).delete() shouldBe Left(TestCommandFailure.OutputPathIsFolder(path, OutputLetter.Json))
          Files.isDirectory(path) shouldBe true
        }
      }

      "fail on a file it has no permission to delete, naming the output it was to hold, and keep the file" in {
        assume(scala.util.Properties.isWin, "a read-only file can be deleted from a writable folder outside Windows")
        withFolder { folder =>
          val path = Files.writeString(folder.resolve("tests.txt"), "left over")
          Files.setAttribute(path, "dos:readonly", true)
          try {
            ConsolidatedOutputFile(path, OutputLetter.HumanReadable).delete() should matchPattern {
              case Left(TestCommandFailure.OutputFileNotDeleted(`path`, OutputLetter.HumanReadable, _: AccessDeniedException)) =>
            }
            read(path) shouldBe "left over"
          } finally {
            Files.setAttribute(path, "dos:readonly", false)
          }
        }
      }

      "fail on a folder at its path, naming the output it was to hold" in {
        withFolder { folder =>
          val path = Files.createDirectory(folder.resolve("tests.txt"))
          ConsolidatedOutputFile(path, OutputLetter.HumanReadable).delete() shouldBe
            Left(TestCommandFailure.OutputPathIsFolder(path, OutputLetter.HumanReadable))
        }
      }
    }

    "written" should {
      "hold the output in UTF-8, replacing what it held" in {
        withFolder { folder =>
          val path = Files.writeString(folder.resolve("report.json"), "left over, and longer than the output")
          jsonFile(path).write(output => output("""{"name":"café"}""")) shouldBe Right(())
          read(path) shouldBe """{"name":"café"}"""
        }
      }

      "create its missing parent folders" in {
        withFolder { folder =>
          val path = folder.resolve("missing").resolve("nested").resolve("report.json")
          jsonFile(path).write(output => output("{}")) shouldBe Right(())
          read(path) shouldBe "{}"
        }
      }

      "fail with the cause, where a parent is a regular file" in {
        withFolder { folder =>
          val blocker = Files.writeString(folder.resolve("blocker"), "a file")
          val path = blocker.resolve("report.json")
          jsonFile(path).write(output => output("{}")) should matchPattern {
            case Left(OutputFileNotWritten(`path`, OutputLetter.Json, _: IOException, None)) =>
          }
        }
      }

      "fail with the cause, and leave nothing at its path, where the output fails part way through" in {
        withFolder { folder =>
          val path = folder.resolve("report.json")
          val cause = new IOException("no space left")
          val written = jsonFile(path).write { output =>
            output("""{"kind":"root",""")
            throw cause
          }
          written shouldBe Left(OutputFileNotWritten(path, OutputLetter.Json, cause, None))
          Files.exists(path) shouldBe false
        }
      }

      "fail with the cause, naming the output it was to hold" in {
        withFolder { folder =>
          val blocker = Files.writeString(folder.resolve("reports"), "a file")
          val path = blocker.resolve("tests.txt")
          ConsolidatedOutputFile(path, OutputLetter.HumanReadable).write(output => output("Suites: 1 of 1 completed")) should matchPattern {
            case Left(OutputFileNotWritten(`path`, OutputLetter.HumanReadable, _: IOException, None)) =>
          }
        }
      }
    }
  }
}
