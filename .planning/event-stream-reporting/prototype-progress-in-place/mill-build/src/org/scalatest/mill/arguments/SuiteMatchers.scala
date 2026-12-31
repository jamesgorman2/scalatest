package org.scalatest.mill.arguments

import org.scalatest.arguments.Arguments
import org.scalatest.arguments.SuiteAndTestSelectionArgument.Suite
import org.scalatest.events.TestClassName

private[mill] final case class SuiteMatchers(matchers: Seq[SuiteMatcher]) {

  def isEmpty: Boolean = matchers.isEmpty

  def nonEmpty: Boolean = matchers.nonEmpty

  def matches(testClass: TestClassName): Boolean = isEmpty || matchers.exists(_.matches(testClass))

  /**
   * Give the test matchers that apply to each suite named by a `-s`, and to no other suite.
   *
   * @param unattached the test matchers that apply to every suite
   */
  def testMatchersBySuite(unattached: TestMatchers): Seq[(TestClassName, TestMatchers)] =
    matchers.flatMap(_.suiteName).distinct.map(suite => suite -> attachedTestMatchers(suite, unattached))

  private def attachedTestMatchers(suite: TestClassName, unattached: TestMatchers): TestMatchers = {
    val attached = matchers.flatMap(_.testMatchersFor(suite))
    // ScalaTest runs every test of a suite only where it is given no test matcher for it.
    if (unattached.isEmpty && attached.exists(_.isEmpty))
      TestMatchers.none
    else
      TestMatchers(attached.flatMap(_.matchers).distinct)
  }
}

private[mill] object SuiteMatchers {

  def from(arguments: Arguments.Parsed): SuiteMatchers =
    SuiteMatchers(
      arguments.wildcardArgument.toSeq.flatMap(_.packageNames).map(SuiteMatcher.Wildcard(_)) ++
        arguments.membersOnlyArgument.toSeq.flatMap(_.packageNames).map(SuiteMatcher.MembersOnly(_)) ++
        arguments.suiteAndTestSelectionArgument.toSeq.flatMap(_.suites).map(suiteMatcherOf)
    )

  // Only a module's `testArgsDefault` can have an `-i`. It is dropped, as is every other flag that `scalatest/test` does
  // not accept, which leaves the test matchers after it attached to the `-s`.
  private def suiteMatcherOf(suite: Suite): SuiteMatcher =
    SuiteMatcher.Suite(suite.name, TestMatchers(suite.tests ++ suite.nestedSuites.flatMap(_.tests)))
}
