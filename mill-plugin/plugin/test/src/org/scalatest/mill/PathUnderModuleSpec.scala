package org.scalatest.mill

import java.nio.file.Path
import java.nio.file.Paths
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class PathUnderModuleSpec extends AnyWordSpec with should.Matchers {

  private val moduleFolder: Path = Paths.get("out", "org.scalatest.mill.TestCommandModule", "modules", "core.test").toAbsolutePath

  "A path under the module folder" when {
    "each segment is a folder name" should {
      "be that folder inside the module folder" in {
        PathUnderModule("group-0-samples.A1", "worker-0").under(moduleFolder) shouldBe moduleFolder.resolve("group-0-samples.A1").resolve("worker-0")
      }
    }

    "it has no segment" should {
      "be the module folder" in {
        PathUnderModule().under(moduleFolder) shouldBe moduleFolder
      }
    }

    "a segment would place it outside the module folder" should {
      "be refused" in {
        for (segment <- Seq("..", "../../elsewhere")) {
          an[IllegalArgumentException] should be thrownBy PathUnderModule("worker-0", segment).under(moduleFolder)
        }
      }
    }

    "a segment names no folder" should {
      "be refused" in {
        for (segment <- Seq("", ".")) {
          an[IllegalArgumentException] should be thrownBy PathUnderModule(segment).under(moduleFolder)
        }
      }
    }

    "a segment holds a separator" should {
      "be refused" in {
        an[IllegalArgumentException] should be thrownBy PathUnderModule("group-0/worker-0").under(moduleFolder)
      }

      "be refused when the separator ends the segment" in {
        an[IllegalArgumentException] should be thrownBy PathUnderModule("worker-0/").under(moduleFolder)
      }
    }

    "a segment is an absolute path" should {
      "be refused" in {
        an[IllegalArgumentException] should be thrownBy PathUnderModule(moduleFolder.getRoot.resolve("elsewhere").toString).under(moduleFolder)
      }
    }
  }
}
