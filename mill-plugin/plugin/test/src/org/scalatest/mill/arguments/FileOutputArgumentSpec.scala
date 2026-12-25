package org.scalatest.mill.arguments

import org.scalatest.matchers.should
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.arguments.ConsolidationReporterArgument.HumanReadable
import org.scalatest.mill.arguments.ConsolidationReporterArgument.Json
import org.scalatest.wordspec.AnyWordSpec

final class FileOutputArgumentSpec extends AnyWordSpec with should.Matchers {

  private val workspaceRoot: os.Path = os.pwd / "workspace"

  private val json: Json = Json(Set.empty)

  private val humanReadable: HumanReadable = HumanReadable(Set.empty, Set.empty)

  private def resolved(
      reporters: (ConsolidationReporterArgument, String)*
  ): Either[ScalatestCommandException, Seq[(ConsolidationReporterArgument, os.Path)]] =
    FileOutputArgument(reporters.map((reporter, path) => (reporter, os.FilePath(path)))).resolvedAgainst(workspaceRoot)

  "Resolving the paths of the -f output arguments" when {
    "the paths are relative and absolute" should {
      "resolve each relative path against the workspace root and keep each absolute path, in the order given" in {
        val absolute = os.pwd / "elsewhere" / "report.json"
        resolved(humanReadable -> "reports/tests.txt", json -> absolute.toString) shouldBe
          Right(Seq((humanReadable, workspaceRoot / "reports" / "tests.txt"), (json, absolute)))
      }
    }

    "two paths name one file" should {
      "fail, naming the file" in {
        resolved(json -> "report.json", json -> "report.json") shouldBe
          Left(ScalatestCommandException.DuplicateOutputFile(workspaceRoot / "report.json"))
      }

      "fail where the paths differ only in . and .. segments" in {
        resolved(humanReadable -> "./tests.txt", json -> "reports/../tests.txt") shouldBe
          Left(ScalatestCommandException.DuplicateOutputFile(workspaceRoot / "tests.txt"))
      }

      "fail where a relative path resolves to the other, absolute path" in {
        resolved(humanReadable -> "tests.txt", json -> (workspaceRoot / "tests.txt").toString) shouldBe
          Left(ScalatestCommandException.DuplicateOutputFile(workspaceRoot / "tests.txt"))
      }
    }

    "a relative path resolves above the filesystem root" should {
      "fail, naming the path" in {
        val aboveRoot = "../" * (workspaceRoot.segmentCount + 1) + "tests.txt"
        resolved(humanReadable -> aboveRoot) shouldBe
          Left(ScalatestCommandException.OutputPathInvalid(aboveRoot, "resolves above the filesystem root"))
      }
    }
  }
}
