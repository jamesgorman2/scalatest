package org.scalatest.tools

import org.scalatest.Suite

private[tools] final case class SuiteWhoseRegistrationThrows(description: String, suiteClass: Class[? <: Suite], message: String) {

  def sampleName: String = suiteClass.getSimpleName

  def newSuite(): Suite = suiteClass.getDeclaredConstructor().newInstance()

  def thrown: String = s"org.scalatest.exceptions.NotAllowedException: $message"
}

private[tools] object SuiteWhoseRegistrationThrows {

  val all: List[SuiteWhoseRegistrationThrows] = List(
    SuiteWhoseRegistrationThrows(
      "a RefSpec whose scope object throws",
      classOf[_root_.samples.ThrowingScopeRefSpec],
      "java.lang.RuntimeException was thrown inside object `a scope`, construction cannot continue."
    ),
    SuiteWhoseRegistrationThrows(
      "a PathAnyFunSpec whose second scope throws",
      classOf[_root_.samples.ThrowingSecondScopePathFunSpec],
      "java.lang.RuntimeException was thrown inside describe(\"b\"), construction cannot continue: \"boom\""
    ),
    SuiteWhoseRegistrationThrows(
      "a PathAnyFreeSpec whose second scope throws",
      classOf[_root_.samples.ThrowingSecondScopePathFreeSpec],
      "java.lang.RuntimeException was thrown inside \"b\" -, construction cannot continue: \"boom\""
    )
  )
}
