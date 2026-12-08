package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.matchers.should
import org.scalatest.mill.Scalatest.Consolidation
import org.scalatest.mill.Scalatest.Consolidation.Arguments
import org.scalatest.mill.Scalatest.Consolidation.H
import org.scalatest.mill.Scalatest.Consolidation.J
import org.scalatest.wordspec.AnyWordSpec

final class ArgumentValueOsPathSpec extends AnyWordSpec with should.Matchers {

  private val coreIt: Arguments = Consolidation.select("core.it")

  private def convertedAfterTheSelector(argumentValue: Arguments): Seq[String] =
    argumentValue.forTestCommand(Path.of("out", "smokeTests")).drop(1)

  "An argument value given an os-lib path for an -f" should {
    "pass an os.SubPath as a relative path, through .f and .fileReporter" in {
      convertedAfterTheSelector(coreIt.f(J, os.sub / "reports" / "tests.json").fileReporter(os.sub / "reports" / "tests.txt", H)) shouldBe
        Seq("-fJ", "reports/tests.json", "-fH", "reports/tests.txt")
    }

    "pass an os.Path as an absolute path, through .f and .fileReporter" in {
      val reports = os.root / "workspace" / "reports"
      convertedAfterTheSelector(coreIt.f(J, reports / "tests.json").fileReporter(reports / "tests.txt", H)) shouldBe
        Seq("-fJ", (reports / "tests.json").toString, "-fH", (reports / "tests.txt").toString)
    }
  }
}
