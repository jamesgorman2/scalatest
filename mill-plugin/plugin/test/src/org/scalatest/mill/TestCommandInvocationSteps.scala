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

  /** @param millFlags how the step names Mill's flags, such as `no flags`; the test command never sees them */
  protected def whenInvokedWithTheModuleSelectors(world: TestCommandWorld, report: String, millFlags: Option[String] = None)(
      selectors: String*
  ): Either[TestCommandFailure, Unit] =
    whenInvokedWithTheModuleSelectors(world.testCommand, world.outputFiles, report, millFlags)(selectors*)

  /** @param millFlags how the step names Mill's flags, such as `no flags`; the test command never sees them */
  protected def whenInvokedWithTheModuleSelectors(
      testCommand: TestCommandUnderTest,
      outputFiles: WorkspaceOutputFiles,
      report: String,
      millFlags: Option[String]
  )(selectors: String*): Either[TestCommandFailure, Unit] = {
    val flags = millFlags.fold("")(named => s"$named and ")
    When(s"the test command is invoked with ${flags}the module selector${if (selectors.size == 1) "" else "s"} ${selectors.mkString(" ")}")
    testCommand.executeWritingJsonOutput(outputFiles.pathOf(report), selectors)
  }

  protected def whenInvokedWithTheArguments(testCommand: TestCommandUnderTest, outputFiles: WorkspaceOutputFiles, report: String, selectors: Seq[String])(
      arguments: String*
  ): Either[TestCommandFailure, Unit] = {
    When(s"the test command is invoked with ${arguments.mkString(" ")}")
    testCommand.executeWritingJsonOutput(outputFiles.pathOf(report), selectors, arguments)
  }

  protected def priyaIsRunningTheTestCommandOn(keyword: String => Unit, world: TestCommandWorld, report: String, modules: String*): TestCommandInvocation = {
    keyword(s"Priya is running the test command on ${TestCommandInvocationSteps.named(modules)}")
    new TestCommandInvocation(world, modules, report)
  }

  protected def whenPriyaRunsTheTestCommandOn(world: TestCommandWorld, report: String, modules: String*): Either[TestCommandFailure, Unit] = {
    When(s"Priya runs the test command on ${TestCommandInvocationSteps.named(modules)}")
    new TestCommandInvocation(world, modules, report).run()
  }

  protected def whenMillsEvaluationThrows(invocation: TestCommandInvocation, description: String, thrown: Throwable): Either[TestCommandFailure, Unit] = {
    When(s"Mill's evaluation of the selected modules' tests throws $description")
    invocation.runWhileTheEvaluationThrows(thrown)
  }

  /** @param module the module that holds `test`, which the step does not name */
  protected def theTestIsRunning(keyword: String => Unit, invocation: TestCommandInvocation, module: String, test: String): Unit = {
    keyword(s"`$test` is running")
    invocation.holdTestRunning(ModuleName(module), test)
  }

  protected def theTestOfTheModuleIsRunning(keyword: String => Unit, world: TestCommandWorld, invocation: TestCommandInvocation, module: String, test: String): Unit = {
    keyword(s"the test `$test` of `$module` is running")
    world.changeBuild(_.withSuites(ModuleName(module), Seq(SampleSuite.stackSuiteHoldingOnly(test))))
    invocation.holdTestRunning(ModuleName(module), test)
  }

  protected def theTestsOfTheModuleHaveStarted(keyword: String => Unit, invocation: TestCommandInvocation, module: String): Unit = {
    keyword(s"the tests of `$module` have started")
    invocation.holdTestsStarted(ModuleName(module))
  }

  /** @param runningModule the module whose tests are running at the failure, which the step does not name */
  protected def theTestsOfTheModuleHaveNotStarted(keyword: String => Unit, invocation: TestCommandInvocation, module: String, runningModule: String): Unit = {
    keyword(s"the tests of `$module` have not started")
    invocation.enterAfterTheFailure(ModuleName(module), ModuleName(runningModule))
  }

  protected def millsEvaluationHasThrown(keyword: String => Unit, invocation: TestCommandInvocation, thrown: Throwable): Unit = {
    keyword("Mill's evaluation of the selected modules' tests has thrown an exception")
    invocation.theEvaluationHasThrown(thrown)
  }

  protected def whenMillsTestDiscoveryThrows(invocation: TestCommandInvocation, module: String, message: String): Either[TestCommandFailure, Unit] = {
    When(s"Mill's test discovery for `$module` throws an exception with the message `$message`")
    invocation.runWhileTheTestsThrow(ModuleName(module), new IllegalStateException(message))
  }

  protected def whenMillThrowsWhileTheTestCommandChecksAModuleForItsOwnFailure(invocation: TestCommandInvocation, module: String): Either[TestCommandFailure, Unit] = {
    When(s"Mill throws an exception while the test command checks `$module` for its own failure")
    invocation.runWhileCheckingAModuleForItsOwnFailureThrows(ModuleName(module), new IllegalStateException("results lost"))
  }

  protected def failureMessageOf(result: Either[TestCommandFailure, Unit]): String =
    result match {
      case Left(failure) => failure.message
      case Right(()) => fail("the test command succeeded")
    }

  protected def theTestCommandShouldFail(
      keyword: String => Unit,
      result: Either[TestCommandFailure, Unit],
      messageDescription: String,
      messageTexts: String*
  ): Unit = {
    keyword(s"Mill should report that the test command failed, with a message $messageDescription")
    failureMessageShouldInclude(result, messageTexts)
  }

  protected def theTestCommandFails(keyword: String => Unit, result: Either[TestCommandFailure, Unit]): Unit = {
    keyword("the test command fails")
    result.isLeft shouldBe true
  }

  protected def millReportsTheTestCommandFailed(
      keyword: String => Unit,
      result: Either[TestCommandFailure, Unit],
      messageDescription: String,
      messageTexts: String*
  ): Unit = {
    keyword(s"Mill reports that the test command failed, with a message $messageDescription")
    failureMessageShouldInclude(result, messageTexts)
  }

  private def failureMessageShouldInclude(result: Either[TestCommandFailure, Unit], texts: Seq[String]): Unit = {
    val message = failureMessageOf(result)
    texts.foreach(text => message should include(text))
  }
}

private object TestCommandInvocationSteps {

  private def named(modules: Seq[String]): String = EnglishList.of(modules.map(module => s"`$module`"))
}
