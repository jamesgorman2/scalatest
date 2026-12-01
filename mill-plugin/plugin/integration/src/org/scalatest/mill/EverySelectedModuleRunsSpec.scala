package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.CapturedLine
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.Matcher
import org.scalatest.matchers.should
import org.scalatest.mill.tags.AreaTag
import org.scalatest.mill.tags.CoreTag
import org.scalatest.mill.tags.Modules

import scala.util.matching.Regex

private enum MillFlags(val arguments: Seq[String]) {
  case Empty extends MillFlags(Nil)
  case KeepGoing extends MillFlags(Seq("--keep-going"))

  def description: String = if (arguments.isEmpty) "none" else arguments.mkString(" ")
}

@Modules
final class EverySelectedModuleRunsSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with SeveralModulesFixture {

  protected def givenTheBackground(): Unit = {
    givenABuildThatAddsTheMillPlugin()
    andAlphaTestAndBetaTestUseThatRelease()
    andAlphaTestHoldsAlpha1AndAlpha2AndBetaTestHoldsBeta1()
    And("each of those suites is an AnyFunSuite with two tests, fast and slow, both of which succeed unless the scenario says otherwise")
    And("<markers> is an absolute path at which an empty folder exists, and each test, when it runs, creates the file <suite>.<test> in <markers>")
    And("each test, once it has failed, also creates the file <suite>.<test>.failed in <markers>")
    And("the test command is invoked as mill -j 2 <flags> scalatest/test <selectors> -fJ <report> unless the scenario states its own mill command line")
    andEachArgumentReachesMillAsWritten()
    andNothingExistsAtTheReport()
    andTheJsonOutputIsParsedFromTheReport()
  }

  // The wait has no upstream task, so Mill starts it as soon as the build's tasks start, before the waited-for module has
  // resolved its dependencies or compiled. On a new build, under a full parallel run, that work alone can take more than
  // two minutes, so the wait allows several times that.
  private val markerWaitSeconds: Int = 600

  // Mill evaluates a task's upstream tasks before its body, so the wait is upstream of `allSourceFiles` rather than in
  // `compile`'s body. The compiler then starts only once the marker exists. The wait is a `Task.Input`, which Mill
  // evaluates on every run, so a scenario on a shared build waits even where the compile itself is cached.
  private def compileAfterMarker(marker: String): String =
    s"""def awaitMarker: T[Unit] = Task.Input {
       |  val marker = BuildCtx.workspaceRoot / "markers" / "$marker"
       |  val deadline = System.nanoTime() + ${markerWaitSeconds}L * 1000000000L
       |  while (!os.exists(marker) && System.nanoTime() < deadline) {
       |    Thread.sleep(100)
       |  }
       |  if (os.exists(marker)) mill.api.Result.Success(()) else mill.api.Result.Failure(s"$$marker does not exist after $markerWaitSeconds seconds")
       |}
       |
       |def allSourceFiles: T[Seq[PathRef]] = Task {
       |  awaitMarker()
       |  super.allSourceFiles()
       |}""".stripMargin

  private def addLateTestCompilingAfterAlpha1Fast(build: FixtureBuild): Unit = {
    Given("the build also has the JVM test module late.test, which tests with com.edc::scalatest at the release under test and holds the suite Late1, whose class is samples.Late1")
    And("Late1 is an AnyFunSuite whose test fast creates the file Late1.fast in <markers>")
    And(s"late.test's compile depends on a task that ends once the file Alpha1.fast exists in <markers>, and fails if that file does not exist within $markerWaitSeconds seconds")
    // The wait is upstream of late's compile, which late.test's compile depends on. The scenario therefore also fails
    // where the check before any test starts compiles a module that late.test depends on through moduleDeps.
    build.appendToBuild(
      Seq(
        "object late extends SampleModule {",
        indented(1)(compileAfterMarker("Alpha1.fast")),
        "",
        "  object test extends SampleTests",
        "}"
      ).mkString("\n")
    )
  }

  private def addBrokenTest(build: FixtureBuild)(testModuleMembers: String*): Unit =
    build.appendToBuild(moduleWithTestModuleHolding("broken", testModuleMembers*))

  private def failAlpha1Slow(build: FixtureBuild): Unit = {
    val slow = SampleTest.Slow.source.untagged
    replaceInSuite(build, "alpha", "Alpha1")(slow.withEmptyBody, slow.failing)
  }

  private def addBrokenTestThatDoesNotCompile(build: FixtureBuild): Unit = {
    addBrokenTest(build)()
    val fast = SampleTest.Fast.source.untagged
    replaceInSuite(build, "broken", "Broken1")(fast.withEmptyBody, fast.withBody("notDefinedAnywhere"))
  }

  private def addThrowingToBetaTest(build: FixtureBuild): Unit =
    os.write(
      build.samplesOf("beta") / "Throwing.java",
      Seq(
        "package samples;",
        "",
        "import org.scalatest.funsuite.AnyFunSuite;",
        "",
        "public class Throwing extends AnyFunSuite {",
        "",
        "    static {",
        "        System.out.println(\"loading samples.Throwing\");",
        "        if (true) {",
        "            throw new IllegalStateException(\"samples.Throwing fails to load as the scenario asks\");",
        "        }",
        "    }",
        "",
        "    public Throwing() {",
        "    }",
        "}",
        ""
      ).mkString("\n")
    )

  private def failAlpha1SlowBeforeBetaTestCompiles(build: FixtureBuild): Unit = {
    failAlpha1Slow(build)
    addToTestModule(build, "beta", compileAfterMarker("Alpha1.slow.failed"))
  }

  private def givenAlpha1SlowFailsBeforeBetaTestCompiles(): Unit = {
    Given("Alpha1's test slow fails")
    And(s"beta.test's compile depends on a task that ends once the file Alpha1.slow.failed exists in <markers>, and fails if that file does not exist within $markerWaitSeconds seconds")
  }

  private val brokenTestThatDoesNotCompile: String =
    "the build also has the JVM test module broken.test, which tests with com.edc::scalatest at the release under test and whose sources do not compile"

  private val sharedSeveralModulesWithBetaTestCompilingAfterAlpha1SlowFails: SharedFixtureBuild =
    sharedSeveralModules(failAlpha1SlowBeforeBetaTestCompiles)

  private def addNoisyToAlphaTest(build: FixtureBuild): Unit =
    build.addSuiteFileTo("alpha", build.workspace / "noisy" / "Noisy.java")

  private def setJavaHomeOfAlphaTest(build: FixtureBuild): Unit =
    addToTestModule(build, "alpha", s"def javaHome = Task { Some(PathRef(os.Path(\"\"\"${sys.props("java.home")}\"\"\"))) }")

  private def addGammaTest(build: FixtureBuild): Unit =
    build.appendToBuild(moduleWithEmptyTestModule("gamma"))

  private val classGlobsMatchingAlpha1NoisyThrowingAndFast: Seq[String] = Seq("samples.Alpha1", "samples.Noisy", "samples.Throwing", "samples.Fast")

  private val sharedSeveralModulesWithBrokenTestThatDoesNotCompile: SharedFixtureBuild = sharedSeveralModules(addBrokenTestThatDoesNotCompile)

  private val sharedSeveralModulesRestoringTheirSources: SharedFixtureBuild =
    sharedSeveralModulesRestoringFixtureFiles(os.sub / "alpha", os.sub / "beta", os.sub / "broken")

  private def inSharedSeveralModulesWithBrokenTestThatDoesNotCompile[A](test: FixtureBuild => A): A =
    inSharedBuild(sharedSeveralModulesWithBrokenTestThatDoesNotCompile) { build =>
      Given(brokenTestThatDoesNotCompile)
      test(build)
    }

  private def whenTheTestCommandIsInvokedWithFlagsParsingJsonOutput(build: FixtureBuild, millFlags: MillFlags)(selectors: String*): (TestCommandResult, JsonNode) = {
    whenTheTestCommandIsInvokedWith(s"the flags ${millFlags.description} and ${theModuleSelectors(selectors)}")
    runTestCommandWithTwoJobsParsingJsonOutput(build, millFlags.arguments*)(selectors*)
  }

  private def whenTheTestCommandIsInvokedWithNoFlagsParsingJsonOutput(build: FixtureBuild)(selectors: String*): (TestCommandResult, JsonNode) = {
    whenTheTestCommandIsInvokedWith(s"no flags and ${theModuleSelectors(selectors)}")
    runTestCommandWithTwoJobsParsingJsonOutput(build)(selectors*)
  }

  private def brokenTestShouldAbortWhileAlphaAndBetaRun(build: FixtureBuild, result: TestCommandResult, json: JsonNode, failureText: String): Unit = {
    withClue(result.debugString) {
      Then("the files Alpha1.fast, Alpha1.slow, Beta1.fast and Beta1.slow exist in <markers>")
      build.markers should contain allOf ("Alpha1.fast", "Alpha1.slow", "Beta1.fast", "Beta1.slow")

      And("the JSON output's root holds exactly the module nodes alpha.test, beta.test and broken.test, in that order")
      moduleNodeNames(json) shouldBe Seq("alpha.test", "beta.test", "broken.test")

      And(s"the module node broken.test holds no run node, its outcome is aborted, and its failures holds exactly one entry, whose message contains $failureText")
      runNodesOf(json, "broken.test") shouldBe empty
      shouldBeAbortedWithOneFailureContaining(json, "broken.test", failureText)

      And("the module nodes alpha.test and beta.test have no outcome and no failures")
      Seq("alpha.test", "beta.test").foreach(module => shouldHaveNoKeys(moduleNode(json, module), "outcome", "failures"))

      And("the JSON output's root has no outcome and no failures")
      shouldHaveNoKeys(json, "outcome", "failures")
    }

    And("the test command fails")
    shouldFail(result)
  }

  private def whenTheTestCommandIsInvokedWithClassGlobsParsingJsonOutput(build: FixtureBuild)(selectors: String*): (TestCommandResult, JsonNode) = {
    val classGlobs = classGlobsMatchingAlpha1NoisyThrowingAndFast
    When(s"mill -j 2 scalatest/test ${selectors.mkString(" ")} -fJ <report> -- ${classGlobs.mkString(" ")} is invoked")
    build.resultAndJsonOutput(runTestCommandWithTwoJobs(build)((selectors ++ Seq("-fJ", build.jsonOutputFile.toString, "--") ++ classGlobs)*))
  }

  private def shouldBeAborted(json: JsonNode, module: String): Unit =
    moduleNode(json, module).outcome shouldBe Some("aborted")

  private def shouldHaveOneFailure(json: JsonNode, module: String, message: Matcher[String]): Unit = {
    val failureMessages = moduleNode(json, module).failureMessages
    failureMessages should have size 1
    failureMessages.head should message
  }

  private def moduleOutputShouldBeOneStdoutLine(json: JsonNode, module: String, line: String): Unit = {
    val output = moduleNode(json, module).output
    output.map(_.kind) shouldBe Seq(OutputItemKind.Stdio)
    output.head.capturedLine match {
      case CapturedLine.Stdout(text) => text should fullyMatch regex s"""${Regex.quote(line)}(\\r\\n|\\n|\\r)"""
      case capturedLine => fail(s"$capturedLine is not on stdout")
    }
  }

  Feature("Every selected module runs, whatever happens to the others") {

    for (millFlags <- MillFlags.values) {
      Scenario(s"A test of alpha.test fails, flags ${millFlags.description}", CoreTag.when(millFlags == MillFlags.Empty)*) {
        inSharedBuild(sharedSeveralModulesWithBetaTestCompilingAfterAlpha1SlowFails) { build =>
          givenAlpha1SlowFailsBeforeBetaTestCompiles()
          val (result, _) = whenTheTestCommandIsInvokedWithFlagsParsingJsonOutput(build, millFlags)("alpha.test", "beta.test")

          Then("the files Beta1.fast and Beta1.slow exist in <markers>")
          withClue(result.debugString) {
            build.markers should contain allOf ("Beta1.fast", "Beta1.slow")
          }

          And("the test command fails")
          shouldFail(result)
        }
      }
    }

    Scenario(s"broken.test does not compile, flags ${MillFlags.KeepGoing.description}") {
      inSharedSeveralModulesWithBrokenTestThatDoesNotCompile { build =>
        val (result, json) = whenTheTestCommandIsInvokedWithFlagsParsingJsonOutput(build, MillFlags.KeepGoing)("alpha.test", "broken.test", "beta.test")

        brokenTestShouldAbortWhileAlphaAndBetaRun(build, result, json, "broken.test.compile Compilation failed")
      }
    }

    final case class CauseOfTestsNotStarting(cause: String, testModuleMember: String, failureText: String)

    val causesOfTestsNotStarting = Seq(
      CauseOfTestsNotStarting(
        cause = "whose mvnDeps holds com.example::absent:0.0.1, which no repository the build uses holds",
        testModuleMember = """def mvnDeps = Seq(mvn"com.edc::scalatest::3.2.20", mvn"com.example::absent:0.0.1")""",
        failureText = "com.example:absent_3:0.0.1"
      ),
      CauseOfTestsNotStarting(
        cause = "whose generatedSources task throws an exception whose message is generatedSources throws as the scenario asks",
        testModuleMember = """def generatedSources: T[Seq[PathRef]] = Task { sys.error("generatedSources throws as the scenario asks") }""",
        failureText = "broken.test.generatedSources generatedSources throws as the scenario asks"
      )
    )

    for (notStarting <- causesOfTestsNotStarting) {
      Scenario(s"broken.test's tests cannot start: ${notStarting.cause}") {
        withSeveralModules { build =>
          Given(s"the build also has the JVM test module broken.test, which tests with com.edc::scalatest at the release under test and ${notStarting.cause}")
          addBrokenTest(build)(notStarting.testModuleMember)
          val (result, json) = whenTheTestCommandIsInvokedWithNoFlagsParsingJsonOutput(build)("alpha.test", "broken.test", "beta.test")

          brokenTestShouldAbortWhileAlphaAndBetaRun(build, result, json, notStarting.failureText)
        }
      }
    }

    Scenario("Two of beta.test's fork groups each hold only samples.Beta1", AreaTag.Workers) {
      withSeveralModules { build =>
        Given("beta.test's testForkGrouping gives two fork groups, each holding only samples.Beta1")
        addToTestModule(build, "beta", """def testForkGrouping = Task { Seq(Seq("samples.Beta1"), Seq("samples.Beta1")) }""")
        val (result, json) = whenTheTestCommandIsInvokedWithNoFlagsParsingJsonOutput(build)("alpha.test", "beta.test")

        withClue(result.debugString) {
          Then("the files Alpha1.fast and Alpha1.slow exist in <markers>, and neither Beta1.fast nor Beta1.slow does")
          build.markers should contain allOf ("Alpha1.fast", "Alpha1.slow")
          build.markers should contain noneOf ("Beta1.fast", "Beta1.slow")

          And("the module node beta.test holds no run node, its outcome is aborted, and its failures holds exactly one entry, whose message contains samples.Beta1 and does not contain beta.test")
          runNodesOf(json, "beta.test") shouldBe empty
          shouldBeAbortedWithOneFailureContaining(json, "beta.test", "samples.Beta1")
          moduleNode(json, "beta.test").failureMessages.head should not include "beta.test"

          And("the module node beta.test has no startedAt, endedAt or duration")
          shouldHaveNoKeys(moduleNode(json, "beta.test"), "startedAt", "endedAt", "duration")

          And("Mill started no worker in beta.test's module folder")
          build.anyTestWorkerStartedIn(build.modulesFolder / "beta.test") shouldBe false

          And("the module node alpha.test has no outcome and no failures")
          shouldHaveNoKeys(moduleNode(json, "alpha.test"), "outcome", "failures")

          And("the JSON output's root has no outcome and no failures")
          shouldHaveNoKeys(json, "outcome", "failures")
        }

        And("the test command fails")
        shouldFail(result)
      }
    }

    Scenario("late.test compiles only after a test of alpha.test has run") {
      withSeveralModules { build =>
        addLateTestCompilingAfterAlpha1Fast(build)
        val (result, _) = whenTheTestCommandIsInvokedWithNoFlagsParsingJsonOutput(build)("alpha.test", "late.test")

        Then("the files Alpha1.fast and Late1.fast exist in <markers>")
        withClue(result.debugString) {
          build.markers should contain allOf ("Alpha1.fast", "Late1.fast")
        }

        And("the test command succeeds")
        shouldSucceed(result)
      }
    }

    Scenario("A test of alpha.test fails and broken.test does not compile", CoreTag) {
      inSharedBuild(sharedSeveralModulesRestoringTheirSources) { build =>
        givenAlpha1SlowFailsBeforeBetaTestCompiles()
        failAlpha1SlowBeforeBetaTestCompiles(build)
        And(brokenTestThatDoesNotCompile)
        addBrokenTestThatDoesNotCompile(build)
        val (result, json) = whenTheTestCommandIsInvokedWithNoFlagsParsingJsonOutput(build)("alpha.test", "broken.test", "beta.test")

        Then("Mill reports that the test command failed, with the message The tests of alpha.test and broken.test failed")
        shouldFail(result)
        shouldWriteToTheConsole(result, "The tests of alpha.test and broken.test failed")

        withClue(result.debugString) {
          And("the files Beta1.fast and Beta1.slow exist in <markers>")
          build.markers should contain allOf ("Beta1.fast", "Beta1.slow")

          And("the module node broken.test's outcome is aborted")
          shouldBeAborted(json, "broken.test")

          And("the module node broken.test's failures holds exactly one entry, whose message contains broken.test.compile Compilation failed")
          shouldHaveOneFailure(json, "broken.test", include("broken.test.compile Compilation failed"))
        }
      }
    }

    Scenario("A test of alpha.test fails and the JSON output cannot be written", AreaTag.Json) {
      withSeveralModules { build =>
        Given("Alpha1's test slow fails")
        failAlpha1Slow(build)
        And("a regular file exists at <blocker>")
        val blocker = build.workspace / "blocker"
        os.write(blocker, "a file")
        val reportInsideBlocker = blocker / "report.json"
        When("mill -j 2 scalatest/test alpha.test beta.test -fJ <blocker>/report.json is invoked")
        val result = runTestCommandWithTwoJobs(build)("alpha.test", "beta.test", "-fJ", s"$blocker/report.json")
        val failureLines = result.consoleLines.filter(_.contains("The test command cannot write its JSON output"))

        withClue(result.debugString) {
          Then("Mill reports that the test command failed, with a message naming <blocker>/report.json")
          shouldFail(result)
          failureLines should not be empty
          failureLines.filterNot(_.contains(reportInsideBlocker.toString)) shouldBe empty

          And("that message names neither alpha.test nor beta.test")
          failureLines.filter(line => line.contains("alpha.test") || line.contains("beta.test")) shouldBe empty
          result.consoleText should not include "The tests of"
        }
      }
    }

    Scenario("A static initializer of a beta.test class throws during discovery", AreaTag.Capture, AreaTag.Arguments) {
      inSharedBuild(sharedSeveralModulesRestoringTheirSources) { build =>
        Given("beta.test also holds the class samples.Throwing, a public Java class that extends org.scalatest.funsuite.AnyFunSuite and holds no test")
        And("samples.Throwing's only public constructor takes no argument")
        And(
          "samples.Throwing's static initializer writes the line loading samples.Throwing to stdout, " +
            "then throws an IllegalStateException whose message is samples.Throwing fails to load as the scenario asks"
        )
        addThrowingToBetaTest(build)
        And("alpha.test also holds the class samples.Noisy, a public Java class that extends org.scalatest.funsuite.AnyFunSuite and holds no test")
        And("samples.Noisy's only public constructor takes no argument")
        And("samples.Noisy's static initializer writes the line loading samples.Noisy to stdout")
        addNoisyToAlphaTest(build)
        And("alpha.test's javaHome is set to the path of a JDK of Java 17 or later")
        setJavaHomeOfAlphaTest(build)
        And("the build also has the JVM test module gamma.test, which tests with com.edc::scalatest at the release under test and holds the suite Gamma1, whose class is samples.Gamma1")
        And("Gamma1 is an AnyFunSuite whose test fast creates the file Gamma1.fast in <markers>")
        And("gamma.test also holds the object samples.Fast, which extends org.scalatest.Tag with the name samples.Fast and is not a test class")
        addGammaTest(build)
        val (result, json) = whenTheTestCommandIsInvokedWithClassGlobsParsingJsonOutput(build)("alpha.test", "beta.test", "gamma.test")

        withClue(result.debugString) {
          Then("the files in <markers> are exactly Alpha1.fast and Alpha1.slow")
          build.markers shouldBe Seq("Alpha1.fast", "Alpha1.slow")

          And(
            "the module node beta.test holds no run node, its outcome is aborted, and its failures holds exactly one entry, " +
              "whose message contains samples.Throwing fails to load as the scenario asks"
          )
          runNodesOf(json, "beta.test") shouldBe empty
          shouldBeAbortedWithOneFailureContaining(json, "beta.test", "samples.Throwing fails to load as the scenario asks")

          And(
            "the module node beta.test has an output that holds exactly one item, a stdio item whose stream is stdout " +
              "and whose text is loading samples.Throwing followed by a line terminator"
          )
          moduleOutputShouldBeOneStdoutLine(json, "beta.test", "loading samples.Throwing")

          And(
            "the module node alpha.test has an output that holds exactly one item, a stdio item whose stream is stdout " +
              "and whose text is loading samples.Noisy followed by a line terminator"
          )
          moduleOutputShouldBeOneStdoutLine(json, "alpha.test", "loading samples.Noisy")

          And("the module node alpha.test has no outcome and no failures")
          shouldHaveNoKeys(moduleNode(json, "alpha.test"), "outcome", "failures")

          And("the module node gamma.test's outcome is aborted")
          shouldBeAborted(json, "gamma.test")

          And(s"the module node gamma.test's failures holds exactly one entry, whose message starts with $noTestMatchedMessageStart")
          shouldHaveOneFailure(json, "gamma.test", startWith(noTestMatchedMessageStart))
        }

        And("the test command fails")
        shouldFail(result)
      }
    }
  }
}
