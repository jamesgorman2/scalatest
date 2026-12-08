package org.scalatest.mill

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.Shortcuts

@Shortcuts
final class TestCommandShortcutInlineFormsSpec extends AnyFreeSpec with should.Matchers with TestCommandShortcutBuilds {

  private val crossReports: ShortcutName = ShortcutName("crossReports")

  private val crossModule: String =
    Seq(
      "object foo extends Cross[FooModule](\"3.3.8\")",
      "",
      "trait FooModule extends SampleModule, Cross.Module[String] {",
      "  object test extends SampleTests",
      "}"
    ).mkString("\n")

  private val reportThroughFWithSubPath: os.SubPath = os.sub / "reports" / "f-sub-path.json"

  private val reportThroughFWithPath: os.SubPath = os.sub / "reports" / "f-path.json"

  private val reportThroughFileReporterWithSubPath: os.SubPath = os.sub / "reports" / "file-reporter-sub-path.json"

  private val reportThroughFileReporterWithPath: os.SubPath = os.sub / "reports" / "file-reporter-path.json"

  private val reports: Seq[os.SubPath] =
    Seq(reportThroughFWithSubPath, reportThroughFWithPath, reportThroughFileReporterWithSubPath, reportThroughFileReporterWithPath)

  private def subPathCode(report: os.SubPath): String = s"os.sub / ${report.segments.map(segment => s"\"$segment\"").mkString(" / ")}"

  private def pathCode(report: os.SubPath): String = s"mill.api.BuildCtx.workspaceRoot / ${subPathCode(report)}"

  private val writingEachReport: String =
    Seq(
      "Consolidation.select(foo(\"3.3.8\").test)",
      s"  .f(Consolidation.J, ${subPathCode(reportThroughFWithSubPath)})",
      s"  .f(Consolidation.J, ${pathCode(reportThroughFWithPath)})",
      s"  .fileReporter(${subPathCode(reportThroughFileReporterWithSubPath)}, Consolidation.J)",
      s"  .fileReporter(${pathCode(reportThroughFileReporterWithPath)}, Consolidation.J)"
    ).mkString("\n    ")

  "A test command shortcut that selects a cross module by its reference" - {
    "writes the module's JSON output to each file that .f and .fileReporter name with an os.Path or an os.SubPath" in {
      withFixtureBuild(FixtureName.testCommandShortcut) { build =>
        build.appendToBuild(crossModule)
        defineShortcutWithArgumentsCode(build, crossReports, writingEachReport)

        val result = build.runMill(crossReports.value)

        shouldSucceed(result)
        withClue(result.debugString) {
          reports.map(report => JsonNode.read(build.workspace / report).contents.map(_.name)) shouldBe
            Seq.fill(reports.size)(Seq("foo.3_3_8.test"))
        }
      }
    }
  }
}
