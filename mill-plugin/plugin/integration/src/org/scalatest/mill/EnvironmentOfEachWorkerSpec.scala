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

    def daemonDescription(daemonMode: Boolean): String =
      if (daemonMode) "under a Mill daemon started in another environment" else "with no Mill daemon"

    def startDaemonInAnotherEnvironment(build: FixtureBuild): Unit = build.compile()

    def startDaemonThroughMillBat(build: FixtureBuild): Unit = build.compileThroughMillBat()

    val workingDirectoryKey = "cwd"

    def sendingVariablesAndWorkingDirectory(names: Seq[String]): String =
      s"""${sendingVariables(names)} + "\\n$workingDirectoryKey=" + System.getProperty("user.dir")"""

    val forkEnvMember = """def forkEnv = Task { Map("FIXTURE_FORK" -> "from-forkEnv", "FIXTURE_BOTH" -> "from-forkEnv") }"""

    val testReportXmlMember = """def testReportXml: T[Option[String]] = Task { Some("test-report.xml") }"""

    val outerEnvironment = Map("FIXTURE_OUTER" -> "from-outer", "FIXTURE_BOTH" -> "from-outer")

    def variablesShouldBe(variables: Seq[Map[String, String]], expectedOuterValue: String, build: FixtureBuild): Unit = {
      variables.map(_.removedAll(Seq("MILL_WORKSPACE_ROOT", workingDirectoryKey))) shouldBe
        Seq(Map("FIXTURE_OUTER" -> expectedOuterValue, "FIXTURE_FORK" -> "from-forkEnv", "FIXTURE_BOTH" -> "from-forkEnv"))
      variables.map(_.get("MILL_WORKSPACE_ROOT").map(os.FilePath(_))) shouldBe Seq(Some(build.workspace))
    }

    Scenario(s"With propagateEnv false, a worker does not receive FIXTURE_OUTER from the environment in which mill started, ${daemonDescription(daemonMode = false)}") {
      Given("the module's propagateEnv is false")
      And("the module's forkEnv sets FIXTURE_FORK to from-forkEnv and FIXTURE_BOTH to from-forkEnv")
      And("the environment in which mill starts sets FIXTURE_OUTER to from-outer and FIXTURE_BOTH to from-outer")
      And(s"Alpha1's test fast sends an info message holding the environment variables ${EnglishList.of(sentVariables)}, each absent where it is not set")
      When("the test command runs core.test, writing JSON output, with -- samples.Alpha1")
      withMarkingSuites(daemonMode = false) { build =>
        build.addToTestModule("def propagateEnv = false", forkEnvMember)
        makeAlpha1FastSendInfo(build, sendingVariables(sentVariables))
        val (result, json) =
          build.resultAndJsonOutput(build.runTestCommandWritingJsonOutputWith(FixtureBuild.jobsArguments(2), outerEnvironment)("--", "samples.Alpha1"))

        Then("the info message holds FIXTURE_OUTER absent, FIXTURE_FORK and FIXTURE_BOTH from-forkEnv, and MILL_WORKSPACE_ROOT the absolute path of the build's workspace")
        withClue(result.debugString) {
          variablesShouldBe(infoMessages(json).map(variablesIn), "absent", build)
        }

        And("the test command succeeds")
        shouldSucceed(result)
      }
    }

    Scenario(s"With propagateEnv true, a worker receives FIXTURE_OUTER from the environment in which mill started, ${daemonDescription(daemonMode = true)}") {
      val secondModule = "other.test"
      Given("the module's propagateEnv is true")
      And("the module's forkEnv sets FIXTURE_FORK to from-forkEnv and FIXTURE_BOTH to from-forkEnv")
      And(s"a second module, $secondModule, holds the same suites and has the same forkEnv, with propagateEnv false and test sandboxing off")
      And("both modules' testReportXml is Some(\"test-report.xml\")")
      And("a Mill daemon that an earlier mill command started in an environment setting neither FIXTURE_OUTER nor FIXTURE_BOTH")
      And("the environment in which mill starts sets FIXTURE_OUTER to from-outer and FIXTURE_BOTH to from-outer")
      And(s"Alpha1's test fast sends an info message holding the environment variables ${EnglishList.of(sentVariables)}, each absent where it is not set")
      And("that info message also holds the test's working directory")
      When(s"the test command runs core.test and $secondModule, writing JSON output, with -- samples.Alpha1, and then testForked runs $secondModule")
      withMarkingSuites(daemonMode = true) { build =>
        build.addToTestModule("def propagateEnv = true", forkEnvMember, testReportXmlMember)
        build.appendToBuild(
          Seq(
            "object other extends ScalaModule {",
            "  def scalaVersion = \"3.3.8\"",
            "",
            "  object test extends ScalaTests, TestModule.ScalaTest {",
            "    def mvnDeps = Seq(mvn\"com.edc::scalatest::3.2.20\")",
            "    def testParallelism = false",
            "    def testSandboxWorkingDir = false",
            "    def propagateEnv = false",
            "    def forkArgs = Task { Seq(s\"-Dmarkers=${BuildCtx.workspaceRoot / \"markers\"}\") }",
            s"    $forkEnvMember",
            s"    $testReportXmlMember",
            "    def sources = Task.Sources(BuildCtx.workspaceRoot / \"core\" / \"test\" / \"src\")",
            "  }",
            "}"
          ).mkString("\n")
        )
        makeAlpha1FastSendInfo(build, sendingVariablesAndWorkingDirectory(sentVariables))
        startDaemonInAnotherEnvironment(build)
        val (result, json) = build.resultAndJsonOutput(
          build.runTestCommandWithMillArguments(FixtureBuild.jobsArguments(2), outerEnvironment)(
            "core.test",
            secondModule,
            "-fJ",
            build.jsonOutputFile.toString,
            "--",
            "samples.Alpha1"
          )
        )
        val testForked = build.eval(Seq(s"$secondModule.testForked"))
        val secondModuleVariables = json.node(NodeKind.Module, secondModule).infoMessagesInSubtree.map(variablesIn)

        Then("the info message holds FIXTURE_OUTER from-outer, FIXTURE_FORK and FIXTURE_BOTH from-forkEnv, and MILL_WORKSPACE_ROOT the absolute path of the build's workspace")
        withClue(result.debugString) {
          variablesShouldBe(infoMessages(json).map(variablesIn), "from-outer", build)
        }

        And(s"$secondModule's info message holds FIXTURE_OUTER absent, FIXTURE_FORK and FIXTURE_BOTH from-forkEnv, and MILL_WORKSPACE_ROOT the absolute path of the build's workspace")
        withClue(result.debugString) {
          variablesShouldBe(secondModuleVariables, "absent", build)
        }

        And(s"$secondModule's working directory is the one testForked gave its worker")
        val workingDirectoryStart = s"$workingDirectoryKey="
        val testForkedWorkingDirectories =
          testForked.out.linesIterator.filter(_.contains(workingDirectoryStart)).map(line => line.substring(line.indexOf(workingDirectoryStart) + workingDirectoryStart.length).trim).toSeq
        withClue(testForked.debugString) {
          testForkedWorkingDirectories should have size 1
          secondModuleVariables.flatMap(_.get(workingDirectoryKey)) shouldBe testForkedWorkingDirectories
        }

        And("neither module folder holds a JUnit XML report")
        Seq("core.test", secondModule).flatMap(module => JUnitXmlReports.in(build.modulesFolder / module)) shouldBe empty

        And("the test command succeeds")
        shouldSucceed(result)
      }
    }

    for (daemonMode <- Seq(false, true)) {
      val otherThanNoDaemon = if (daemonMode) "" else " other than --no-daemon"
      Scenario(s"On Windows, a worker receives MILL_PARAMS holding the arguments mill.bat was given$otherThanNoDaemon, ${daemonDescription(daemonMode)}") {
        assume(scala.util.Properties.isWin, "mill.bat, which sets MILL_PARAMS, starts Mill on Windows only")
        Given("the build runs on Windows, where mill starts through its mill.bat launcher")
        And("the module's propagateEnv is true")
        And("Alpha1's test fast sends an info message holding the environment variable MILL_PARAMS")
        if (daemonMode) {
          And("a Mill daemon that an earlier mill.bat resolve _ started, in an environment whose MILL_PARAMS is resolve _")
        }
        val noDaemonFirst = if (daemonMode) "" else "--no-daemon first, then "
        When(s"the test command runs core.test through mill.bat, writing JSON output, with $noDaemonFirst-j 2 and -- samples.Alpha1")
        withMarkingSuites(daemonMode) { build =>
          build.addToTestModule("def propagateEnv = true")
          makeAlpha1FastSendInfo(build, """sys.env.getOrElse("MILL_PARAMS", "absent")""")
          if (daemonMode) {
            startDaemonThroughMillBat(build)
          }
          val (result, json) =
            build.resultAndJsonOutput(build.runTestCommandThroughMillBatWritingJsonOutputWith(FixtureBuild.jobsArguments(2))("--", "samples.Alpha1"))

          Then(s"the info message is -j 2 scalatest/test core.test -fJ <report> -- samples.Alpha1, the arguments mill.bat was given$otherThanNoDaemon")
          withClue(result.debugString) {
            infoMessages(json) shouldBe
              Seq(Seq("-j", "2", "scalatest/test", "core.test", "-fJ", build.jsonOutputFile.toString, "--", "samples.Alpha1").mkString(" "))
          }

          And("the test command succeeds")
          shouldSucceed(result)
        }
      }
    }
  }
}
