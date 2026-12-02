package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.Workers

@Workers
final class EnvironmentOfEachWorkerSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with SingleModuleFixture {

  Feature("The environment of each worker") {

    val sentVariables = Seq("FIXTURE_OUTER", "FIXTURE_FORK", "FIXTURE_BOTH", "MILL_WORKSPACE_ROOT")

    def scalaString(text: String): String = "\"" + text + "\""

    def sendingVariables(names: Seq[String]): String =
      s"""Seq(${names.map(scalaString).mkString(", ")}).map(name => name + "=" + sys.env.getOrElse(name, "absent")).mkString("\\n")"""

    def variablesIn(message: String): Map[String, String] =
      message.linesIterator.map { line =>
        val (name, value) = line.splitAt(line.indexOf('='))
        name -> value.drop(1)
      }.toMap

    def startDaemonInAnotherEnvironment(build: FixtureBuild): Unit = build.compile()

    val workingDirectoryKey = "cwd"

    val workingDirectoryStart = s"$workingDirectoryKey="

    def sendingVariablesAndWorkingDirectory(names: Seq[String]): String =
      s"""${sendingVariables(names)} + "\\n$workingDirectoryStart" + System.getProperty("user.dir")"""

    def workingDirectoryIn(line: String): Option[String] =
      Some(line.indexOf(workingDirectoryStart)).filter(_ >= 0).map(index => line.substring(index + workingDirectoryStart.length).trim)

    val forkEnvMember = """def forkEnv = Task { Map("FIXTURE_FORK" -> "from-forkEnv", "FIXTURE_BOTH" -> "from-forkEnv") }"""

    val testReportXmlMember = """def testReportXml: T[Option[String]] = Task { Some("test-report.xml") }"""

    val outerEnvironment = Map("FIXTURE_OUTER" -> "from-outer", "FIXTURE_BOTH" -> "from-outer")

    def variablesShouldBe(variables: Seq[Map[String, String]], expectedOuterValue: String, build: FixtureBuild): Unit = {
      variables.map(_.removedAll(Seq("MILL_WORKSPACE_ROOT", workingDirectoryKey))) shouldBe
        Seq(Map("FIXTURE_OUTER" -> expectedOuterValue, "FIXTURE_FORK" -> "from-forkEnv", "FIXTURE_BOTH" -> "from-forkEnv"))
      variables.map(_.get("MILL_WORKSPACE_ROOT").map(os.FilePath(_))) shouldBe Seq(Some(build.workspace))
    }

    Scenario("With propagateEnv true, a worker receives FIXTURE_OUTER from the environment in which mill started, under a Mill daemon started in another environment") {
      val secondModule = "other"
      val secondTestModule = s"$secondModule.test"
      Given(
        s"core.test and $secondTestModule have these test settings:" +
          StepTable.of(
            Seq("module", "propagateEnv", "test sandboxing", "forkEnv", "testReportXml"),
            Seq("core.test", "true", "on", "FIXTURE_FORK=from-forkEnv, FIXTURE_BOTH=from-forkEnv", "test-report.xml"),
            Seq(secondTestModule, "false", "off", "FIXTURE_FORK=from-forkEnv, FIXTURE_BOTH=from-forkEnv", "test-report.xml")
          )
      )
      And(s"$secondTestModule holds the same suites as core.test")
      And("a Mill daemon runs that an earlier mill command started in an environment setting neither FIXTURE_OUTER nor FIXTURE_BOTH")
      And("the environment in which mill starts sets FIXTURE_OUTER and FIXTURE_BOTH to from-outer")
      And(
        s"in both modules, Alpha1's test fast sends an info message holding the test's working directory and the environment variables " +
          s"${EnglishList.of(sentVariables)}, each absent where it is not set"
      )
      And(s"testForked has run $secondTestModule")
      When(s"the test command runs core.test and $secondTestModule, writing JSON output, with -- samples.Alpha1")
      withOneMarkingSuiteUnderMillsDaemon { build =>
        build.addToTestModule("def propagateEnv = true", forkEnvMember, testReportXmlMember)
        build.addScalaTestModule(
          secondModule,
          "def testParallelism = false",
          "def testSandboxWorkingDir = false",
          "def propagateEnv = false",
          "def forkArgs = Task { Seq(s\"-Dmarkers=${BuildCtx.workspaceRoot / \"markers\"}\") }",
          forkEnvMember,
          testReportXmlMember,
          "def sources = Task.Sources(BuildCtx.workspaceRoot / \"core\" / \"test\" / \"src\")"
        )
        makeAlpha1FastSendInfo(build, sendingVariablesAndWorkingDirectory(sentVariables))
        startDaemonInAnotherEnvironment(build)
        val testForked = build.eval(Seq(s"$secondTestModule.testForked"))
        val (result, json) = build.resultAndJsonOutput(
          build.runTestCommandWithMillArguments(FixtureBuild.jobsArguments(2), outerEnvironment)(
            "core.test",
            secondTestModule,
            "-fJ",
            build.jsonOutputFile.toString,
            "--",
            "samples.Alpha1"
          )
        )
        val secondModuleVariables = json.node(NodeKind.Module, secondTestModule).infoMessagesInSubtree.map(variablesIn)

        Then("core.test's info message holds FIXTURE_OUTER from-outer, FIXTURE_FORK and FIXTURE_BOTH from-forkEnv, and MILL_WORKSPACE_ROOT the absolute path of the build's workspace")
        withClue(result.debugString) {
          variablesShouldBe(infoMessages(json).map(variablesIn), "from-outer", build)
        }

        And(s"$secondTestModule's info message holds FIXTURE_OUTER absent, FIXTURE_FORK and FIXTURE_BOTH from-forkEnv, and MILL_WORKSPACE_ROOT the absolute path of the build's workspace")
        withClue(result.debugString) {
          variablesShouldBe(secondModuleVariables, "absent", build)
        }

        And(s"$secondTestModule's working directory is the one testForked gave its worker")
        val testForkedWorkingDirectories = testForked.out.linesIterator.flatMap(workingDirectoryIn).toSeq
        withClue(testForked.debugString) {
          testForkedWorkingDirectories should have size 1
          secondModuleVariables.flatMap(_.get(workingDirectoryKey)) shouldBe testForkedWorkingDirectories
        }

        And("neither module folder holds a JUnit XML report")
        Seq("core.test", secondTestModule).flatMap(module => JUnitXmlReports.in(build.modulesFolder / module)) shouldBe empty

        And("the test command succeeds")
        shouldSucceed(result)
      }
    }
  }
}
