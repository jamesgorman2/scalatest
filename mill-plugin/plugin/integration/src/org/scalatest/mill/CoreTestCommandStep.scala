package org.scalatest.mill

import org.scalatest.GivenWhenThen

trait CoreTestCommandStep { this: GivenWhenThen =>

  protected def whenInvokedWith(arguments: String*)(run: Seq[String] => TestCommandResult): TestCommandResult = {
    val testCommandArguments = "core.test" +: arguments
    When(s"mill scalatest/test ${testCommandArguments.mkString(" ")} is invoked")
    run(testCommandArguments)
  }
}
