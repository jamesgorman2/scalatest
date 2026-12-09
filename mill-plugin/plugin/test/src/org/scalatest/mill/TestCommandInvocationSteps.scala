package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.ModuleName
import org.scalatest.matchers.should

private[mill] trait TestCommandInvocationSteps { this: GivenWhenThen & should.Matchers =>

  protected def whenInvokedWith(world: TestCommandWorld)(arguments: String*): Either[TestCommandFailure, Unit] = whenInvokedWith(world.testCommand)(arguments*)

  protected def whenInvokedWith(testCommand: TestCommandUnderTest)(arguments: String*): Either[TestCommandFailure, Unit] = {
    val testCommandArguments = "core.test" +: arguments
    When(s"mill scalatest/test ${testCommandArguments.mkString(" ")} is invoked")
    testCommand.execute(testCommandArguments*)
  }

  /** @param millFlags how the step names Mill's flags, such as `no flags`; `scalatest/test` never sees them */
  protected def whenInvokedWithTheModuleSelectors(world: TestCommandWorld, report: String, millFlags: Option[String] = None)(
      selectors: String*
  ): Either[TestCommandFailure, Unit] =
    whenInvokedWithTheModuleSelectors(world.testCommand, world.outputFiles, report, millFlags)(selectors*)

  /** @param millFlags how the step names Mill's flags, such as `no flags`; `scalatest/test` never sees them */
  protected def whenInvokedWithTheModuleSelectors(
      testCommand: TestCommandUnderTest,
      outputFiles: WorkspaceOutputFiles,
      report: String,
      millFlags: Option[String]
  )(selectors: String*): Either[TestCommandFailure, Unit] = {
    val flags = millFlags.fold("")(named => s"$named and ")
    When(s"scalatest/test is invoked with ${flags}the module selector${if (selectors.size == 1) "" else "s"} ${selectors.mkString(" ")}")
    testCommand.executeWritingJsonOutput(outputFiles.pathOf(report), selectors)
  }

  protected def whenInvokedWithTheArguments(testCommand: TestCommandUnderTest, outputFiles: WorkspaceOutputFiles, report: String, selectors: Seq[String])(
      arguments: String*
  ): Either[TestCommandFailure, Unit] = {
    When(s"scalatest/test is invoked with ${arguments.mkString(" ")}")
    testCommand.executeWritingJsonOutput(outputFiles.pathOf(report), selectors, arguments)
  }

  protected def priyaIsRunningScalatestTestOn[A](keyword: String => Unit, startScalatestTestOn: Seq[String] => A, modules: String*): A = {
    keyword(s"Priya is running `scalatest/test` on ${JvmTestModulesSteps.named(modules)}")
    startScalatestTestOn(modules)
  }

  protected def whenPriyaRunsScalatestTestOn(world: TestCommandWorld, report: String, modules: String*): Either[TestCommandFailure, Unit] = {
    When(s"Priya runs `scalatest/test` on ${JvmTestModulesSteps.named(modules)}")
    new TestCommandInvocation(world, modules, report).run()
  }

  protected def whenMillsEvaluationThrows(invocation: TestCommandInvocation, description: String, thrown: Throwable): Either[TestCommandFailure, Unit] = {
    When(s"Mill's evaluation of the selected modules' tests throws $description")
    invocation.runWhileTheEvaluationThrows(thrown)
  }

  protected def whenMillsEvaluationReturns(invocation: TestCommandInvocation): Either[TestCommandFailure, Unit] = {
    When("Mill's evaluation of the selected modules' tests returns")
    invocation.run()
  }

  protected def theTestIsRunning(keyword: String => Unit, invocation: TestCommandInvocation, test: String): Unit = {
    keyword(s"`$test` is running")
    invocation.holdTestRunning(test)
  }

  protected def theTestOfTheModuleIsRunning(keyword: String => Unit, invocation: TestCommandInvocation, test: String, module: String): Unit = {
    keyword(s"the test `$test` of `$module` is running")
    invocation.holdTestRunningIn(ModuleName(module), test)
  }

  protected def theTestsOfTheModuleAreRunning(keyword: String => Unit, invocation: TestCommandInvocation, module: String): Unit = {
    keyword(s"the tests of `$module` are running")
    invocation.holdTestsStarted(ModuleName(module))
  }

  protected def theTestsOfTheModuleHaveNotStarted(keyword: String => Unit, invocation: TestCommandInvocation, module: String): Unit = {
    keyword(s"the tests of `$module` have not started")
    invocation.leaveTestsNotStarted(ModuleName(module))
  }

  protected def theTestsOfTheModuleHaveEnded(keyword: String => Unit, invocation: TestCommandInvocation, module: String): Unit = {
    keyword(s"the tests of `$module` have ended")
    invocation.endTests(ModuleName(module))
  }

  protected def millsEvaluationHasThrown(keyword: String => Unit, invocation: TestCommandInvocation, thrown: Throwable): Unit = {
    keyword("Mill's evaluation of the selected modules' tests has thrown an exception")
    invocation.throwFromTheEvaluation(thrown)
  }

  protected def whenMillsTestDiscoveryThrows(invocation: TestCommandInvocation, module: String, message: String): Either[TestCommandFailure, Unit] = {
    When(s"Mill's test discovery for `$module` throws an exception with the message `$message`")
    invocation.runWhileTheTestsThrow(ModuleName(module), new IllegalStateException(message))
  }

  protected def whenMillThrowsWhileScalatestTestChecksAModuleForItsOwnFailure(invocation: TestCommandInvocation, module: String): Either[TestCommandFailure, Unit] = {
    When(s"Mill throws an exception while `scalatest/test` checks `$module` for its own failure")
    invocation.runWhileCheckingAModuleForItsOwnFailureThrows(ModuleName(module), new IllegalStateException("results lost"))
  }

  protected def failureMessageOf(result: Either[TestCommandFailure, Unit]): String =
    result match {
      case Left(failure) => failure.message
      case Right(()) => fail("scalatest/test succeeded")
    }

  protected def millShouldReportScalatestTestFailed(
      keyword: String => Unit,
      result: Either[TestCommandFailure, Unit],
      messageDescription: String,
      messageTexts: String*
  ): Unit = {
    keyword(s"Mill should report that scalatest/test failed, with a message $messageDescription")
    failureMessageShouldInclude(result, messageTexts)
  }

  protected def scalatestTestFails(keyword: String => Unit, result: Either[TestCommandFailure, Unit]): Unit = {
    keyword("scalatest/test fails")
    result.isLeft shouldBe true
  }

  protected def millReportsScalatestTestFailed(
      keyword: String => Unit,
      result: Either[TestCommandFailure, Unit],
      messageDescription: String,
      messageTexts: String*
  ): Unit = {
    keyword(s"Mill reports that scalatest/test failed, with a message $messageDescription")
    failureMessageShouldInclude(result, messageTexts)
  }

  protected def millsReportShouldNameTheRootAsFailed(keyword: String => Unit, result: Either[TestCommandFailure, Unit]): Unit = {
    keyword("Mill's report that scalatest/test failed should name the root as failed")
    failureMessageOf(result) should (startWith("The root") and endWith("failed"))
  }

  protected def millsReportShouldNotNameTheRoot(keyword: String => Unit, result: Either[TestCommandFailure, Unit]): Unit = {
    keyword("Mill's report that scalatest/test failed should not name the root")
    failureMessageOf(result) should not include "root"
  }

  private def failureMessageShouldInclude(result: Either[TestCommandFailure, Unit], texts: Seq[String]): Unit = {
    val message = failureMessageOf(result)
    texts.foreach(text => message should include(text))
  }
}
