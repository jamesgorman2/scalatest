package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should

private[mill] trait TestCommandInvocationSteps { this: GivenWhenThen & should.Matchers =>

  protected def whenInvokedWith(world: TestCommandWorld)(arguments: String*): Either[TestCommandFailure, Unit] = {
    val testCommandArguments = "core.test" +: arguments
    When(s"mill scalatest/test ${testCommandArguments.mkString(" ")} is invoked")
    world.testCommand.execute(testCommandArguments*)
  }

  protected def failureMessageOf(result: Either[TestCommandFailure, Unit]): String = result.swap.getOrElse(fail("the test command succeeded")).message

  protected def theTestCommandShouldFail(
      keyword: String => Unit,
      result: Either[TestCommandFailure, Unit],
      messageDescription: String,
      messageTexts: String*
  ): Unit = {
    keyword(s"Mill should report that the test command failed, with a message $messageDescription")
    val message = result.swap.getOrElse(fail("the test command succeeded")).message
    messageTexts.foreach(text => message should include(text))
  }
}
