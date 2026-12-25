package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.AreaTag

final class SeveralModuleSelectorsSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with SeveralModulesFixture {

  protected def givenTheBackground(): Unit = {
    givenABuildThatAddsThePlugin()
    andAlphaTestAndBetaTestUseThatRelease()
    And("each of those modules has testParallelism off and testSandboxWorkingDir on, and leaves testForkGrouping, testBatchFrameworkTasks, testArgsDefault and testReportXml unset")
    andAlphaTestHoldsAlpha1AndAlpha2AndBetaTestHoldsBeta1()
    And("each of those suites is an AnyFunSuite with two tests, fast and slow, both of which succeed")
    And("<markers> is an absolute path at which an empty folder exists, and each test, when it runs, appends one line to the file <suite>.<test> in <markers>")
    And("scalatest/test is invoked as mill -j 2 scalatest/test <selectors> -fJ <report> unless the scenario states its own mill command line")
    andEachArgumentReachesMillAsWritten()
    andNothingExistsAtTheReport()
    andTheJsonOutputIsParsedFromTheReport()
  }

  private val sharedUnchangedSeveralModules: SharedFixtureBuild = sharedSeveralModules()

  private final case class ModuleSelectorEntry(selector: String, modules: Seq[String])

  private def moduleSelectorsOf(json: JsonNode): Seq[ModuleSelectorEntry] =
    json("moduleSelectors").arr.toSeq.map(entry => ModuleSelectorEntry(entry("selector").str, entry("modules").arr.toSeq.map(_.str)))

  private final case class NoSuchTestThenEveryModule(noSuchTest: MillCommandResult, everyModule: MillCommandResult, json: JsonNode)

  private def addCrossedTest(build: FixtureBuild): Unit = {
    build.addSuiteFileTo("crossed", build.samplesOf("beta") / "Beta1.scala")
    build.appendToBuild(
      Seq(
        "object crossed extends Cross[CrossedModule](\"3.3.8\")",
        "",
        "trait CrossedModule extends SampleModule, Cross.Module[String] {",
        "  object test extends SampleTests",
        "}"
      ).mkString("\n")
    )
  }

  // nosuch.test runs first, so that the file at <report> once both have ended is the one __'s invocation wrote.
  private def whenScalatestTestIsInvokedWithNoSuchTestThenEveryModule(build: FixtureBuild): NoSuchTestThenEveryModule = {
    whenScalatestTestIsInvokedWith(s"${theModuleSelectors(Seq("nosuch.test"))}, then with ${theModuleSelectors(Seq("__"))}")
    val noSuchTest = runScalatestTestWithTwoJobsWritingJsonOutput(build)("nosuch.test")
    val (everyModule, json) = runScalatestTestWithTwoJobsParsingJsonOutput(build)("__")
    NoSuchTestThenEveryModule(noSuchTest, everyModule, json)
  }

  private def reasonsAfter(result: MillCommandResult, rejection: String): Seq[String] =
    result.consoleLines
      .filter(_.contains(rejection))
      .map(line => line.drop(line.indexOf(rejection) + rejection.length).trim)
      .filter(_.nonEmpty)

  Feature("Several module selectors") {

    Scenario("A module selector that resolves to test modules and other modules", AreaTag.Modules) {
      inSharedBuild(sharedUnchangedSeveralModules) { build =>
        Given("the build's modules alpha and beta, which hold alpha.test and beta.test, are JVM modules that are not test modules")
        And("the build also has the cross module crossed at 3.3.8, whose JVM test module tests with com.edc::scalatest at the release under test")
        And("crossed's test module has a copy of the suite Beta1")
        And("Mill names that test module crossed.3_3_8.test in a task name")
        addCrossedTest(build)
        val run = whenScalatestTestIsInvokedWithNoSuchTestThenEveryModule(build)

        Then("Mill reports that scalatest/test invoked with nosuch.test failed, with a message that holds failed to resolve nosuch.test: followed by the reason Mill gives")
        shouldFail(run.noSuchTest)
        withClue(run.noSuchTest.debugString) {
          reasonsAfter(run.noSuchTest, "failed to resolve nosuch.test: ") should not be empty
        }

        withClue(run.everyModule.debugString) {
          And("the root of the JSON output of scalatest/test invoked with __ holds exactly the module nodes alpha.test, beta.test and crossed.3_3_8.test, in that order")
          moduleNodeNames(run.json) shouldBe Seq("alpha.test", "beta.test", "crossed.3_3_8.test")

          And("the root moduleSelectors of the JSON output of scalatest/test invoked with __ holds exactly one entry, whose selector is __ and whose modules holds exactly alpha.test, beta.test and crossed.3_3_8.test")
          val moduleSelectors = moduleSelectorsOf(run.json)
          moduleSelectors.map(_.selector) shouldBe Seq("__")
          moduleSelectors.head.modules should contain theSameElementsAs Seq("alpha.test", "beta.test", "crossed.3_3_8.test")
        }

        And("scalatest/test invoked with __ succeeds")
        shouldSucceed(run.everyModule)
      }
    }
  }
}
