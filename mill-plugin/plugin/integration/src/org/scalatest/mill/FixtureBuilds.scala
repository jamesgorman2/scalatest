package org.scalatest.mill

import mill.testkit.IntegrationTester
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should

def indented(levels: Int)(code: String): String =
  code.linesIterator.map(line => if (line.isEmpty) line else "  " * levels + line).mkString("\n")

trait FixtureBuilds { this: should.Matchers =>

  protected def withFixtureBuild[A](fixture: FixtureName, daemonMode: Boolean = false)(test: FixtureBuild => A): A = {
    val tester = integrationTester(fixture, daemonMode)
    try {
      test(new FixtureBuild(tester))
    } finally {
      tester.close()
    }
  }

  protected def integrationTester(fixture: FixtureName, daemonMode: Boolean): IntegrationTester =
    IntegrationTester(
      daemonMode = daemonMode,
      workspaceSourcePath = IntegrationEnvironment.fixture(fixture),
      millExecutable = IntegrationEnvironment.millExecutable
    )

  protected def theModuleSelectors(selectors: Seq[String]): String =
    selectors match {
      case Seq(selector) => s"the module selector $selector"
      case _ => s"the module selectors ${selectors.mkString(" ")}"
    }

  protected def runScalatestTestWithTwoJobs(build: FixtureBuild)(arguments: String*): MillCommandResult =
    build.runScalatestTestWithMillArguments(FixtureBuild.jobsArguments(2))(arguments*)

  protected def runScalatestTestWithTwoJobsWritingJsonOutput(build: FixtureBuild)(selectors: String*): MillCommandResult =
    runScalatestTestWithTwoJobs(build)((selectors :+ "-fJ" :+ build.jsonOutputFile.toString)*)

  protected def moduleWithTestModuleHolding(module: String, members: String*): String = moduleWithTestModule(module, "SampleTests", members)

  protected def moduleWithTestModule(module: String, testModuleParents: String, members: Seq[String]): String =
    Seq(
      s"object $module extends SampleModule {",
      s"  object test extends $testModuleParents {",
      indented(2)(members.mkString("\n\n")),
      "  }",
      "}"
    ).mkString("\n")

  protected def moduleWithEmptyTestModule(module: String): String =
    Seq(
      s"object $module extends SampleModule {",
      "  object test extends SampleTests",
      "}"
    ).mkString("\n")

  protected def shouldSucceed(result: MillCommandResult): Unit =
    withClue(result.debugString) {
      result.succeeded shouldBe true
    }

  protected def shouldFail(result: MillCommandResult): Unit =
    withClue(result.debugString) {
      result.succeeded shouldBe false
    }

  protected def shouldHoldNoConsolidatedOutput(result: MillCommandResult): Unit =
    withClue(result.debugString) {
      result.treeLines shouldBe empty
      result.summaryLinesAnywhereOnTheConsole shouldBe empty
    }

  protected def shouldWriteToTheConsole(result: MillCommandResult, text: String): Unit =
    withClue(result.debugString) {
      result.consoleText should include(text)
    }

  protected val noTestMatchedMessageStart: String = "Test selector does not match any test"
}

trait FixtureBuildSteps extends FixtureBuilds { this: should.Matchers & GivenWhenThen =>

  protected def givenABuildThatAddsTheMillPlugin(): Unit =
    Given("a Mill 1.3.1 build that adds the Mill plugin, at the release of this fork under test, as the entry com.edc::scalatest-mill of its build.mill header's mvnDeps")

  protected def andEachArgumentReachesMillAsWritten(): Unit =
    And("each argument of a mill command line reaches mill exactly as written, with no shell expansion")

  protected def andAnEarlierEvaluationOfScalatestTestWroteTheReport(): Unit =
    And("<report> is an absolute path at which a file exists that an earlier evaluation of scalatest/test wrote")

  protected def whenScalatestTestIsInvokedWith(arguments: String): Unit =
    When(s"scalatest/test is invoked with $arguments")

  protected def whenScalatestTestIsInvokedWithTwoJobsWritingJsonOutput(build: FixtureBuild, selectors: String*): MillCommandResult = {
    whenScalatestTestIsInvokedWith(theModuleSelectors(selectors))
    runScalatestTestWithTwoJobsWritingJsonOutput(build)(selectors*)
  }

  protected def andNoFileShouldExistInTheMarkers(build: FixtureBuild): Unit = {
    And("no file exists in <markers>")
    build.markers shouldBe empty
  }

  protected def stdoutShouldHoldNoConsolidatedOutput(keyword: String => Unit, result: MillCommandResult): Unit = {
    keyword("stdout should hold no consolidated output")
    shouldHoldNoConsolidatedOutput(result)
  }

  protected def shouldStartNoTestAndWriteNoConsolidatedOutput(build: FixtureBuild, result: MillCommandResult): Unit = {
    withClue(result.debugString) {
      andNoFileShouldExistInTheMarkers(build)

      And("nothing exists at <report>")
      os.exists(build.jsonOutputFile) shouldBe false
    }

    stdoutShouldHoldNoConsolidatedOutput(And, result)
  }
}
