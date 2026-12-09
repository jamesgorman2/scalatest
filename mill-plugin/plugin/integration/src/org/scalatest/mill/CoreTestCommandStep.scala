package org.scalatest.mill

import org.scalatest.GivenWhenThen

trait CoreTestCommandStep { this: GivenWhenThen =>

  protected def whenInvokedWith(arguments: String*)(run: Seq[String] => MillCommandResult): MillCommandResult = {
    val scalatestTestArguments = "core.test" +: arguments
    When(s"mill scalatest/test ${scalatestTestArguments.mkString(" ")} is invoked")
    run(scalatestTestArguments)
  }
}
