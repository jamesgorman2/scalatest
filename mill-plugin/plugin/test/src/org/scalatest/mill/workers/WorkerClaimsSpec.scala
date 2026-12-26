package org.scalatest.mill.workers

import org.scalatest.events.TestClassName
import org.scalatest.matchers.should
import org.scalatest.mill.TemporaryFolder
import org.scalatest.mill.filesystem.FilesystemTest
import org.scalatest.wordspec.AnyWordSpec

@FilesystemTest
final class WorkerClaimsSpec extends AnyWordSpec with should.Matchers {

  private def testClassesTaken(writeFiles: os.Path => Unit): Set[TestClassName] =
    TemporaryFolder.within("worker-claims") { workerDirectory =>
      writeFiles(workerDirectory)
      new WorkerClaims(workerDirectory).testClassesTaken
    }

  "The test classes that a worker took" when {
    "only its claim.log names a class, as where another worker took the class at the same time" should {
      "include that class" in {
        testClassesTaken { workerDirectory =>
          os.write(workerDirectory / "claim.log", "CLAIM samples.A1 1000\nCOMPLETED 2000\nCLAIM samples.B1 3000\n")
          os.makeDir(workerDirectory / "claim")
        } shouldBe Set(TestClassName("samples.A1"), TestClassName("samples.B1"))
      }
    }

    "only its claim folder names a class, as where the worker died before it wrote its claim.log" should {
      "include that class" in {
        testClassesTaken { workerDirectory =>
          os.write(workerDirectory / "claim.log", "")
          os.write(workerDirectory / "claim" / "samples.A1", "", createFolders = true)
        } shouldBe Set(TestClassName("samples.A1"))
      }
    }

    "its claim.log and its claim folder name different classes" should {
      "include both" in {
        testClassesTaken { workerDirectory =>
          os.write(workerDirectory / "claim.log", "CLAIM samples.A1 1000\n")
          os.write(workerDirectory / "claim" / "samples.B1", "", createFolders = true)
        } shouldBe Set(TestClassName("samples.A1"), TestClassName("samples.B1"))
      }
    }

    "it has neither a claim.log nor a claim folder, as where it did not start" should {
      "be none" in {
        testClassesTaken(_ => ()) shouldBe empty
      }
    }
  }
}
