package org.scalatest.mill.arguments

import org.scalatest.arguments.Arguments

private[mill] final case class TestMatchers(matchers: Seq[TestMatcher]) {

  def isEmpty: Boolean = matchers.isEmpty
}

private[mill] object TestMatchers {

  val none: TestMatchers = TestMatchers(Nil)

  def unattachedIn(arguments: Arguments.Parsed): TestMatchers =
    TestMatchers(arguments.suiteAndTestSelectionArgument.toSeq.flatMap(_.tests))
}
