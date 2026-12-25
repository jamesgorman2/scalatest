package org.scalatest.mill.workers

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.TemporaryFolder
import org.scalatest.mill.filesystem.FilesystemTest

@FilesystemTest
final class FilesystemCaseSpec extends AnyFreeSpec with should.Matchers {

  "Checking whether the filesystem ignores case" - {
    "gives whether a file is found under its name in upper case, and leaves the directory empty" in {
      TemporaryFolder.within("case-check") { directory =>
        val ignoresCase = FilesystemCase.ignored(testWith = directory)
        val emptied = os.list(directory).isEmpty
        os.write(directory / "file", "")
        val foundInUpperCase = os.exists(directory / "FILE")
        (ignoresCase, emptied) shouldBe ((foundInUpperCase, true))
      }
    }
  }
}
