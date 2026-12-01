package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should

private[mill] trait TestCommandInvocationSteps { this: GivenWhenThen & should.Matchers =>

  protected def whenInvokedWith(world: TestCommandWorld)(arguments: String*): Either[TestCommandFailure, Unit] = {
    val testCommandArguments = "core.test" +: arguments
    When(s"mill scalatest/test ${testCommandArguments.mkString(" ")} is invoked")
    world.testCommand.execute(testCommandArguments*)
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
    testCommand.execute((selectors :+ "-fJ" :+ outputFiles.pathOf(report).toString)*)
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
