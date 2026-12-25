package org.scalatest.mill.arguments

import org.scalatest.events.TestClassName

/** Match a suite by package or class name. */
private[mill] enum SuiteMatcher {
  case Wildcard(packageName: String)
  case MembersOnly(packageName: String)
  case Suite(className: String, testMatchers: TestMatchers)

  // `-w` and `-m` compare the start of the name as ScalaTest's `Framework` does, so `-w samples.Al` matches `samples.Alpha`.
  def matches(testClass: TestClassName): Boolean =
    this match {
      case Wildcard(packageName) => testClass.value.startsWith(packageName)
      case MembersOnly(packageName) => testClass.value.startsWith(packageName) && testClass.value.drop(packageName.length).lastIndexOf('.') <= 0
      case Suite(className, _) => testClass.value == className
    }

  def suiteName: Option[TestClassName] =
    this match {
      case Suite(className, _) => Some(TestClassName(className))
      case Wildcard(_) | MembersOnly(_) => None
    }

  /** @return `None` where this does not match the test class */
  def testMatchersFor(testClass: TestClassName): Option[TestMatchers] =
    Option.when(matches(testClass)) {
      this match {
        case Suite(_, testMatchers) => testMatchers
        case Wildcard(_) | MembersOnly(_) => TestMatchers.none
      }
    }
}
