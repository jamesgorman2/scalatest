package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.events.TestRunPart
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class SeveralModuleSelectorsSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns with JsonOutputs {

  private val fastAndSlow: Seq[String] = Seq("fast", "slow")

  private def givenTheBackground(): Unit = {
    Given("a Mill 1.3.1 build that adds the Mill plugin, at the release of this fork under test, as the entry com.edc::scalatest-mill of its build.mill header's mvnDeps")
    And("the build's JVM test modules alpha.test and beta.test each test with com.edc::scalatest at that release, and their definitions name nothing of the plugin")
    And("each of those modules has testParallelism off and testSandboxWorkingDir on, and leaves testForkGrouping, testBatchFrameworkTasks, testArgsDefault and testReportXml unset")
    And("alpha.test holds the suites Alpha1 and Alpha2, whose classes are samples.Alpha1 and samples.Alpha2, and beta.test holds the suite Beta1, whose class is samples.Beta1")
    And("each of those suites is an AnyFunSuite with two tests, fast and slow, both of which succeed")
    And("<markers> is an absolute path at which an empty folder exists, and each test, when it runs, appends one line to the file <suite>.<test> in <markers>")
    And("the test command is invoked as mill -j 2 scalatest/test <selectors> -fJ <report> unless the scenario states its own mill command line")
    And("each argument of a mill command line reaches mill exactly as written, with no shell expansion")
    And("<report> is an absolute path at which nothing exists")
    And("the JSON output is the JSON value parsed from the file at <report> once the test command has ended")
  }

  private def jsonOutputOfModulesInOrder(runsByModule: Seq[(ModuleName, Seq[TestRunPart])]): RecordingJsonWriter = {
    val json = new RecordingJsonWriter
    val selectors = runsByModule.map((module, _) => ModuleSelector(module.value, Vector(module)))
    consolidateInto(Vector(json), selectors) { consolidation =>
      for ((module, run) <- runsByModule) {
        consolidation.startModule(module)
        consolidation.addRun(module)(_.addAll(run*))
        consolidation.endModule(module)
      }
    }
    json
  }

  Feature("Several module selectors") {

    Scenario("Module names that sort by character code") {
      givenTheBackground()
      Given("the build also has the JVM test modules B1.test, b10.test and b2.test, each testing with com.edc::scalatest at the release under test and holding one AnyFunSuite whose one test succeeds")
      val runsByModule = Seq(
        ModuleName("b2.test") -> runOfSuites("B2Suite" -> Seq("succeeds")),
        ModuleName("beta.test") -> runOfSuites("Beta1" -> fastAndSlow),
        ModuleName("b10.test") -> runOfSuites("B10Suite" -> Seq("succeeds")),
        ModuleName("alpha.test") -> runOfSuites("Alpha1" -> fastAndSlow, "Alpha2" -> fastAndSlow),
        ModuleName("B1.test") -> runOfSuites("B1Suite" -> Seq("succeeds"))
      )

      When(s"the test command is invoked with the module selectors ${runsByModule.map((module, _) => module.value).mkString(" ")}")
      val json = jsonOutputOfModulesInOrder(runsByModule)

      Then("the JSON output's root holds exactly the module nodes B1.test, alpha.test, b10.test, b2.test and beta.test, in that order")
      json.root("contents").items.map(_("name")) shouldBe Vector("B1.test", "alpha.test", "b10.test", "b2.test", "beta.test").map(text)
    }
  }
}
