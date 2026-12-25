package org.scalatest.mill

import org.scalatest.matchers.should
import org.scalatest.mill.Scalatest.Consolidation
import org.scalatest.mill.Scalatest.Consolidation.Arguments
import org.scalatest.mill.Scalatest.Consolidation.H
import org.scalatest.mill.Scalatest.Consolidation.J
import org.scalatest.mill.arguments.ConsolidationReporterArgument
import org.scalatest.mill.arguments.ConsolidationReporterArgument.HumanReadable
import org.scalatest.mill.arguments.ConsolidationReporterArgument.Json
import org.scalatest.wordspec.AnyWordSpec

final class ArgumentValueOsPathSpec extends AnyWordSpec with should.Matchers {

  private val coreIt: Arguments = Consolidation.select("core.it")

  private def fileReporters(argumentValue: Arguments): Seq[(ConsolidationReporterArgument, os.FilePath)] = {
    val (consolidationArguments, _) = argumentValue.argumentsResolvedWith(os.pwd / "out" / "smokeTests")
    consolidationArguments.fileOutputArgument.toSeq.flatMap(_.reporters)
  }

  "An argument value given an os-lib path for an -f" should {
    "pass an os.SubPath as a relative path, through .f and .fileReporter" in {
      fileReporters(coreIt.f(J, os.sub / "reports" / "tests.json").fileReporter(os.sub / "reports" / "tests.txt", H)) shouldBe
        Seq((Json(Set.empty), os.sub / "reports" / "tests.json"), (HumanReadable(Set.empty, Set.empty), os.sub / "reports" / "tests.txt"))
    }

    "pass an os.Path as an absolute path, through .f and .fileReporter" in {
      val reports = os.root / "workspace" / "reports"
      fileReporters(coreIt.f(J, reports / "tests.json").fileReporter(reports / "tests.txt", H)) shouldBe
        Seq((Json(Set.empty), reports / "tests.json"), (HumanReadable(Set.empty, Set.empty), reports / "tests.txt"))
    }
  }
}
