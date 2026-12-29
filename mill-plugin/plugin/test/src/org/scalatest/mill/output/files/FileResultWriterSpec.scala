package org.scalatest.mill.output.files

import java.io.IOException
import java.nio.charset.MalformedInputException
import java.nio.file.AccessDeniedException
import java.nio.file.Files
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.ConsolidationUnderTest
import org.scalatest.mill.TemporaryFolder
import org.scalatest.mill.filesystem.FilesystemTest

@FilesystemTest
final class FileResultWriterSpec extends AnyFreeSpec with should.Matchers {

  private val result: ConsolidatedTestResultState = (new ConsolidationUnderTest).end()

  "A file's result writer" - {
    "fails with the cause, and leaves nothing at the path, where closing the file fails" in {
      TemporaryFolder.within("file-result-writer") { folder =>
        val path = folder / "report.json"
        val file = new FileWriter(path)
        // UTF-8 cannot encode a surrogate without its pair. The text stays buffered until the file is closed.
        new FileResultWriter(file, _ => file.print(flush = false)("\ud800x")).write(result) should matchPattern {
          case Left(OutputFileFailure(`path`, _: MalformedInputException, None)) =>
        }
        os.exists(path) shouldBe false
      }
    }

    "fails with the cause, and with why the partly written file was not deleted" in {
      assume(scala.util.Properties.isWin, "a read-only file can be deleted from a writable folder outside Windows")
      TemporaryFolder.within("file-result-writer") { folder =>
        val path = folder / "report.json"
        val file = new FileWriter(path)
        val cause = new IOException("no space left")
        val writer = new FileResultWriter(
          file,
          _ => {
            file.print(flush = true)("{")
            Files.setAttribute(path.toNIO, "dos:readonly", true)
            throw cause
          }
        )
        try {
          writer.write(result) should matchPattern { case Left(OutputFileFailure(`path`, `cause`, Some(_: AccessDeniedException))) => }
        } finally {
          Files.setAttribute(path.toNIO, "dos:readonly", false)
        }
      }
    }
  }
}
