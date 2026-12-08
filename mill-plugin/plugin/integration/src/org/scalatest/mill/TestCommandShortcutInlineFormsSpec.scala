package org.scalatest.mill

import org.scalatest.freespec.AnyFreeSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.Shortcuts

@Shortcuts
final class TestCommandShortcutInlineFormsSpec extends AnyFreeSpec with should.Matchers with TestCommandShortcutBuilds {

  private val crossModule: String =
    Seq(
      "object foo extends Cross[FooModule](\"3.3.8\")",
      "",
      "trait FooModule extends SampleModule, Cross.Module[String] {",
      "  object test extends SampleTests",
      "}"
    ).mkString("\n")

  private val reportsThroughF: Seq[os.SubPath] = Seq(os.sub / "reports" / "f-sub-path.json", os.sub / "reports" / "f-path.json")

  private val reportsThroughFileReporter: Seq[os.SubPath] =
    Seq(os.sub / "reports" / "file-reporter-sub-path.json", os.sub / "reports" / "file-reporter-path.json")

  private def asSubPath(report: os.SubPath): String = s"os.sub / ${report.segments.map(segment => s"\"$segment\"").mkString(" / ")}"

  private def asPath(report: os.SubPath): String = s"mill.api.BuildCtx.workspaceRoot / ${asSubPath(report)}"

  private val writingEachReport: String =
    Seq(
      "Consolidation.select(foo(\"3.3.8\").test)",
      s"  .f(Consolidation.J, ${asSubPath(reportsThroughF(0))})",
      s"  .f(Consolidation.J, ${asPath(reportsThroughF(1))})",
      s"  .fileReporter(${asSubPath(reportsThroughFileReporter(0))}, Consolidation.J)",
      s"  .fileReporter(${asPath(reportsThroughFileReporter(1))}, Consolidation.J)"
    ).mkString("\n    ")

  "A test command shortcut that selects a cross module by its reference" - {
    "writes the module's JSON output to each file that .f and .fileReporter name with an os.Path or an os.SubPath" in {
      withFixtureBuild(FixtureName.testCommandShortcut) { build =>
        build.appendToBuild(crossModule)
        defineShortcut(build, "crossReports", writingEachReport)

        val result = runMill(build, "crossReports")

        shouldSucceed(result)
        withClue(result.debugString) {
          (reportsThroughF ++ reportsThroughFileReporter).map(report => JsonNode.read(build.workspace / report).contents.map(_.name)) shouldBe
            Seq.fill(4)(Seq("foo.3_3_8.test"))
        }
      }
    }
  }
}
