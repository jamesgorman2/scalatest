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

  Feature("The module folder") {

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
  }
}
