package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.Workers

@Workers
final class ModuleFolderIntegrationSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with should.Matchers
    with SingleModuleFixture {

  private def makeAlpha1FastCreateFileInWorkingDirectory(build: FixtureBuild, fileName: String): Unit =
    build.replaceInSample(s"${SampleSuite.Alpha1}.scala", SampleTest.Fast.source.withEmptyBody, SampleTest.Fast.source.creatingFileInWorkingDirectory(fileName))

  Feature("The module folder") {

    def filesIn(folder: os.Path): Seq[os.Path] = os.walk(folder).filter(os.isFile)

    val leftover = "leftover.txt"

    val sharedLeftoverBuild = sharedMarkingSuites(makeAlpha1FastCreateFileInWorkingDirectory(_, leftover))

    def givenAnEarlierTestCommandLeftTheLeftoverInTheModuleFolder(build: FixtureBuild): Unit = {
      Given(s"Alpha1's test fast creates the file $leftover in its working directory when it runs")
      And(s"the test command has run core.test with no arguments, and $leftover exists in a folder inside the module folder")
      And("the JSON output file has since been deleted")
      val earlierResult = runWritingJsonOutput(build)
      withClue(earlierResult.debugString) {
        filesIn(build.moduleFolder).map(_.last) should contain(leftover)
      }
      os.remove(build.jsonOutputFile)
    }

    final case class ReportSettingAndArguments(setting: String, arguments: Seq[String])

    val reportSettingsAndArguments = Seq(
      ReportSettingAndArguments("""Some("junit-results.xml")""", Seq("--", "samples.Alpha*")),
      ReportSettingAndArguments("""Some("test-report.xml")""", Seq("--", "--", "-n", "samples.Fast")),
      ReportSettingAndArguments("""Some("test-report.xml")""", Seq("--", "samples.Gamma*")),
      ReportSettingAndArguments("None", Seq("--", "*", "--", "-l", "samples.Fast"))
    )

    val sharedBuildByReportSetting = reportSettingsAndArguments.map(_.setting).distinct.map { setting =>
      setting -> sharedMarkingSuites { build =>
        build.addToTestModule(s"def testReportXml: T[Option[String]] = Task { $setting }")
        build.replaceInSample(s"${SampleSuite.Beta1}.scala", SampleTest.Slow.source.withEmptyBody, SampleTest.Slow.source.failing)
      }
    }.toMap

    for (report <- reportSettingsAndArguments) {
      val writtenArguments = report.arguments.mkString(" ")
      Scenario(s"With testReportXml ${report.setting} and $writtenArguments, the module folder holds no JUnit XML report") {
        Given(s"the module's testReportXml is ${report.setting}")
        And("Beta1's test slow fails")
        When(s"the test command runs core.test, writing JSON output, with $writtenArguments")
        sharedBuildByReportSetting(report.setting).use { build =>
          val result = runWritingJsonOutput(build, report.arguments*)

          Then("no file in the module folder or in any folder inside it is an XML document whose root element is testsuites or testsuite")
          withClue(result.debugString) {
            os.isDir(build.moduleFolder) shouldBe true
            JUnitXmlReports.in(build.moduleFolder) shouldBe empty
          }
        }
      }
    }

    Scenario("A test command whose class globs match no test class deletes the file an earlier test command left in the module folder") {
      sharedLeftoverBuild.use { build =>
        givenAnEarlierTestCommandLeftTheLeftoverInTheModuleFolder(build)
        When("the test command runs core.test, writing JSON output, with -- samples.Gamma*")
        val result = runWritingJsonOutput(build, "--", "samples.Gamma*")

        Then("no file leftover.txt exists in the module folder or in any folder inside it")
        withClue(result.debugString) {
          filesIn(build.moduleFolder).map(_.last) should not contain leftover
        }
      }
    }

    Scenario("A test command that fails on a framework argument leaves the file an earlier test command left in the module folder") {
      sharedLeftoverBuild.use { build =>
        def filesAndContents: Map[os.Path, Seq[Byte]] = filesIn(build.moduleFolder).map(file => file -> os.read.bytes(file).toSeq).toMap
        givenAnEarlierTestCommandLeftTheLeftoverInTheModuleFolder(build)
        val earlierFilesAndContents = filesAndContents
        When("the test command runs core.test, writing JSON output, with -- -- foo")
        val result = runWritingJsonOutput(build, "--", "--", "foo")

        Then("the test command fails with a message naming foo")
        shouldFail(result)
        shouldWriteToTheConsole(result, TestCommandFailure.FrameworkArgumentNotPassedOn("foo").message)

        And("the module folder and every folder inside it hold the files they held before the test command ran, leftover.txt among them, each with the content it had")
        withClue(result.debugString) {
          filesAndContents shouldBe earlierFilesAndContents
        }
      }
    }
  }
}
