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
    executeWritingJsonOutput(testCommand, outputFiles, report, selectors, Nil)
  }

  protected def whenInvokedWithTheArguments(testCommand: TestCommandUnderTest, outputFiles: WorkspaceOutputFiles, report: String, selectors: Seq[String])(
      arguments: String*
  ): Either[TestCommandFailure, Unit] = {
    When(s"the test command is invoked with ${arguments.mkString(" ")}")
    executeWritingJsonOutput(testCommand, outputFiles, report, selectors, arguments)
  }

  private def executeWritingJsonOutput(
      testCommand: TestCommandUnderTest,
      outputFiles: WorkspaceOutputFiles,
      report: String,
      selectors: Seq[String],
      arguments: Seq[String]
  ): Either[TestCommandFailure, Unit] =
    testCommand.execute(((selectors :+ "-fJ" :+ outputFiles.pathOf(report).toString) ++ arguments)*)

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

  protected def whenMillThrowsWhileTheTestCommandChecksForTheOwnFailureOf(invocation: TestCommandInvocation, module: String): Either[TestCommandFailure, Unit] = {
    When(s"Mill throws an exception while the test command checks `$module` for its own failure")
    invocation.runWhileReadingTheFailureOfThrows(ModuleName(module), new IllegalStateException("results lost"))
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
