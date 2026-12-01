package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.StubTestCommandBuild.jvmModule
import scala.collection.mutable

final class EveryModuleRunsSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with BuildSteps {

  private enum BrokenTest {
    case CheckFails(message: String)
    case RunFails(failure: String)
  }

  /**
   * The build of alpha.test and beta.test. Each test, when it runs, creates its marker, `<suite>.<test>`. A test fails
   * where the scenario says so.
   */
  private final class SeveralModulesWorld {

    private val createdMarkers = mutable.Buffer.empty[String]
    private var failingTests = Set.empty[String]
    private var brokenTest = Option.empty[BrokenTest]

    val outputFiles: WorkspaceOutputFiles = new WorkspaceOutputFiles

    lazy val testCommand: TestCommandUnderTest = new TestCommandUnderTest(build, outputFiles.targetAt)

    def markers: Seq[String] = createdMarkers.toSeq

    def failTest(suite: String, test: String): Unit = failingTests += s"$suite.$test"

    def addBrokenTest(broken: BrokenTest): Unit = brokenTest = Some(broken)

    private def suite(name: String): SampleSuite =
      SampleSuite(
        name,
        Seq("fast", "slow").map { test =>
          val marker = s"$name.$test"
          SampleTest.running(test) {
            createdMarkers += marker
            Option.when(failingTests.contains(marker))(s"$marker fails as the scenario asks")
          }
        }
      )

    private def build: StubTestCommandBuild = {
      val broken = ModuleName("broken.test")
      new StubTestCommandBuild(
        Seq(jvmModule("alpha.test"), jvmModule("beta.test")) ++ brokenTest.map(_ => jvmModule(broken.value)),
        suites = Map(ModuleName("alpha.test") -> Seq(suite("Alpha1"), suite("Alpha2")), ModuleName("beta.test") -> Seq(suite("Beta1"))),
        checkFailures = brokenTest.collect { case BrokenTest.CheckFails(message) => broken -> message }.toMap,
        runFailures = brokenTest.collect { case BrokenTest.RunFails(failure) => broken -> failure }.toMap,
        selection = StubTestCommandBuild.modulesTheSelectorsName
      )
    }
  }

  private def givenTheSeveralModulesBackground(): SeveralModulesWorld = {
    givenABuildThatAddsThePlugin()
    And("the build's JVM test modules alpha.test and beta.test each test with com.edc::scalatest at that release, and their definitions name nothing of the plugin")
    And("alpha.test holds the suites Alpha1 and Alpha2, whose classes are samples.Alpha1 and samples.Alpha2, and beta.test holds the suite Beta1, whose class is samples.Beta1")
    And("each of those suites is an AnyFunSuite with two tests, fast and slow, both of which succeed unless the scenario says otherwise")
    And("<markers> is an absolute path at which an empty folder exists, and each test, when it runs, creates the file <suite>.<test> in <markers>")
    And("each test, once it has failed, also creates the file <suite>.<test>.failed in <markers>")
    And("the test command is invoked as mill -j 2 <flags> scalatest/test <selectors> -fJ <report> unless the scenario states its own mill command line")
    andEachArgumentReachesMillAsWritten()
    And("<report> is an absolute path at which nothing exists")
    And("the JSON output is the JSON value parsed from the file at <report> once the test command has ended")
    new SeveralModulesWorld
  }

  private val report: String = "report.json"

  private val brokenTestSelectors: Seq[String] = Seq("alpha.test", "broken.test", "beta.test")

  private def whenTheTestCommandIsInvokedWith(world: SeveralModulesWorld, flags: String, selectors: Seq[String]): Either[TestCommandFailure, Unit] = {
    When(s"the test command is invoked with $flags and the module selectors ${selectors.mkString(" ")}")
    world.testCommand.execute(selectors ++ Seq("-fJ", world.outputFiles.pathOf(report).toString)*)
  }

  private def keysOf(holds: String => Boolean, keys: String*): Seq[String] = keys.filter(holds)

  private def brokenTestShouldAbortWhileAlphaAndBetaRun(world: SeveralModulesWorld, result: Either[TestCommandFailure, Unit], failureText: String): Unit = {
    val json = world.outputFiles.jsonRoot(report)

    Then("the files Alpha1.fast, Alpha1.slow, Beta1.fast and Beta1.slow exist in <markers>")
    world.markers should contain allOf ("Alpha1.fast", "Alpha1.slow", "Beta1.fast", "Beta1.slow")

    And("the JSON output's root holds exactly the module nodes alpha.test, beta.test and broken.test, in that order")
    json.moduleNodeNames shouldBe Seq("alpha.test", "beta.test", "broken.test")

    And(s"the module node broken.test holds no run node, its outcome is aborted, and its failures holds exactly one entry, whose message contains $failureText")
    val brokenTest = json.moduleNode("broken.test")
    brokenTest.contents.filter(_.kind == "run") shouldBe empty
    brokenTest.outcome shouldBe Some("aborted")
    brokenTest.failureMessages should have size 1
    brokenTest.failureMessages.head should include(failureText)

    And("the module nodes alpha.test and beta.test have no outcome and no failures")
    Seq("alpha.test", "beta.test").flatMap(module => keysOf(json.moduleNode(module).holds, "outcome", "failures")) shouldBe empty

    And("the JSON output's root has no outcome and no failures")
    keysOf(json.holds, "outcome", "failures") shouldBe empty

    And("the test command fails")
    result.isLeft shouldBe true
  }

  Feature("Every selected module runs, whatever happens to the others") {

    Scenario("broken.test does not compile, flags --keep-going") {
      val world = givenTheSeveralModulesBackground()
      Given("the build also has the JVM test module broken.test, which tests with com.edc::scalatest at the release under test and whose sources do not compile")
      world.addBrokenTest(BrokenTest.RunFails(UpstreamTaskFailure.of("broken.test.compile", "Compilation failed")))
      val result = whenTheTestCommandIsInvokedWith(world, "the flags --keep-going", brokenTestSelectors)

      brokenTestShouldAbortWhileAlphaAndBetaRun(world, result, "broken.test.compile Compilation failed")
    }

    final case class CauseOfTestsNotStarting(cause: String, broken: BrokenTest, failureText: String)

    val causesOfTestsNotStarting = Seq(
      CauseOfTestsNotStarting(
        cause = "whose mvnDeps holds com.example::absent:0.0.1, which no repository the build uses holds",
        broken = BrokenTest.CheckFails("Resolution failed for 1 modules:\n--------------------------------------------\n  com.example:absent_3:0.0.1 \n\tnot found"),
        failureText = "com.example:absent_3:0.0.1"
      ),
      CauseOfTestsNotStarting(
        cause = "whose generatedSources task throws an exception whose message is generatedSources throws as the scenario asks",
        broken = BrokenTest.RunFails(UpstreamTaskFailure.of("broken.test.generatedSources", "generatedSources throws as the scenario asks")),
        failureText = "broken.test.generatedSources generatedSources throws as the scenario asks"
      )
    )

    for (notStarting <- causesOfTestsNotStarting) {
      Scenario(s"broken.test's tests cannot start: ${notStarting.cause}") {
        val world = givenTheSeveralModulesBackground()
        Given(s"the build also has the JVM test module broken.test, which tests with com.edc::scalatest at the release under test and ${notStarting.cause}")
        world.addBrokenTest(notStarting.broken)
        val result = whenTheTestCommandIsInvokedWith(world, "no flags", brokenTestSelectors)

        brokenTestShouldAbortWhileAlphaAndBetaRun(world, result, notStarting.failureText)
      }
    }

    Scenario("A test of alpha.test fails and the JSON output cannot be written") {
      val world = givenTheSeveralModulesBackground()
      Given("Alpha1's test slow fails")
      world.failTest("Alpha1", "slow")
      And("a regular file exists at <blocker>")
      world.outputFiles.addRegularFile("blocker")
      val reportInsideBlocker = world.outputFiles.pathOf(s"blocker/$report").toString
      When("mill -j 2 scalatest/test alpha.test beta.test -fJ <blocker>/report.json is invoked")
      val result = world.testCommand.execute("alpha.test", "beta.test", "-fJ", reportInsideBlocker)
      val message = result.swap.getOrElse(fail("the test command succeeded")).message

      Then("Mill reports that the test command failed, with a message naming <blocker>/report.json")
      message should include(reportInsideBlocker)

      And("that message names neither alpha.test nor beta.test")
      message should (not include "alpha.test" and not include "beta.test")
    }
  }
}
