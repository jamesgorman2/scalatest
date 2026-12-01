package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class ClassGlobsAndFrameworkArgumentsAcrossModulesSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with BuildSteps with SeveralModulesSteps with ConsolidatedOutputSteps {

  private val report: String = "report.json"

  private def givenTheClassGlobsBackground(): AlphaAndBetaTestModules = {
    givenABuildThatAddsThePlugin()
    andAlphaTestAndBetaTestUseThatRelease()
    andAlphaTestHoldsAlpha1AndAlpha2AndBetaTestHoldsBeta1()
    And("each of those suites is an AnyFunSuite with two tests, fast and slow, both of which succeed, and only fast is tagged samples.Fast")
    And("each of those modules holds the object samples.Fast, which extends org.scalatest.Tag with the name samples.Fast and is not a test class")
    And("<markers> is an absolute path at which an empty folder exists, and each test, when it runs, creates the file <suite>.<test> in <markers>")
    And("the test command is invoked as mill -j 2 scalatest/test alpha.test beta.test -fJ <report> <arguments>, each argument reaching mill exactly as written, with no shell expansion")
    andNothingExistsAtTheReport()
    andTheJsonOutputIsParsedFromTheReport()
    new AlphaAndBetaTestModules
  }

  private def whenTheTestCommandIsInvokedOnBothModules(build: AlphaAndBetaTestModules, arguments: String*): Either[TestCommandFailure, Unit] = {
    When(s"the test command is invoked with ${arguments.mkString(" ")}")
    build.testCommand.execute(Seq("alpha.test", "beta.test", "-fJ", build.outputFiles.pathOf(report).toString) ++ arguments*)
  }

  private def noTestMatchedMessageNaming(classGlobs: String): String =
    s"Test selector does not match any test: $classGlobs\nRun discoveredTestClasses to see available tests"

  private def keysOf(holds: String => Boolean, keys: String*): Seq[String] = keys.filter(holds)

  private def shouldBeAbortedWithOneFailure(module: JsonOutputNode): Unit = {
    module.outcome shouldBe Some("aborted")
    module.failureMessages should have size 1
  }

  Feature("Class globs and framework arguments across modules") {

    Scenario("Class globs that match only alpha.test's classes") {
      val build = givenTheClassGlobsBackground()
      val result = whenTheTestCommandIsInvokedOnBothModules(build, "--", "samples.Alpha*")
      val json = build.outputFiles.jsonRoot(report)
      val betaTest = json.moduleNode(ModuleName("beta.test"))

      Then("the files in <markers> are exactly Alpha1.fast, Alpha1.slow, Alpha2.fast and Alpha2.slow")
      build.markers shouldBe Seq("Alpha1.fast", "Alpha1.slow", "Alpha2.fast", "Alpha2.slow")

      And("in the JSON output, the module node beta.test holds no run node, its outcome is aborted, and its failures holds exactly one entry")
      betaTest.runs shouldBe empty
      shouldBeAbortedWithOneFailure(betaTest)

      And("that entry's message is Test selector does not match any test: samples.Alpha* and Run discoveredTestClasses to see available tests, joined by a line feed")
      betaTest.failureMessages.head shouldBe noTestMatchedMessageNaming("samples.Alpha*")

      And("in the JSON output, the module node alpha.test has no outcome and no failures")
      keysOf(json.moduleNode(ModuleName("alpha.test")).holds, "outcome", "failures") shouldBe empty

      And("the JSON output's root has no outcome and no failures")
      keysOf(json.holds, "outcome", "failures") shouldBe empty

      And("the test command fails")
      result.isLeft shouldBe true
    }

    Scenario("Framework arguments that exclude every test the class globs keep") {
      val build = givenTheClassGlobsBackground()
      val result = whenTheTestCommandIsInvokedOnBothModules(build, "--", "*1", "--", "-z", "nothing-matches")
      val json = build.outputFiles.jsonRoot(report)
      val modules = Seq("alpha.test", "beta.test").map(module => json.moduleNode(ModuleName(module)))

      Then("no file exists in <markers>")
      build.markers shouldBe empty

      And("in the JSON output, the module nodes alpha.test and beta.test each hold one or more run nodes, and each has the outcome aborted and a failures that holds exactly one entry")
      modules.foreach { module =>
        module.runs should not be empty
        shouldBeAbortedWithOneFailure(module)
      }

      And("each of those entries' message is Test selector does not match any test: *1 and Run discoveredTestClasses to see available tests, joined by a line feed")
      modules.map(_.failureMessages.head) shouldBe Seq.fill(2)(noTestMatchedMessageNaming("*1"))

      And("the JSON output's root has no outcome and no failures")
      keysOf(json.holds, "outcome", "failures") shouldBe empty

      And("the test command fails")
      result.isLeft shouldBe true
    }
  }
}
