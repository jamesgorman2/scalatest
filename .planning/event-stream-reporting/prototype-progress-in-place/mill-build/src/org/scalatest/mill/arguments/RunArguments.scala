package org.scalatest.mill.arguments

import org.scalatest.arguments.SuiteTestArgument.SuiteTest
import org.scalatest.arguments.{Arguments, SuiteAndTestSelectionArgument, SuiteTestArgument}
import org.scalatest.mill.arguments.TestArguments.{mergeWith, testAndSuiteFilterArgs, testAndSuiteFilters}

/**
 * The ScalaTest arguments of a module's runs.
 *
 * @param arguments                    the test arguments of `scalatest/test`, merged with the module's own
 * @param mustReturnTests              if true, the suite must have one or more tests selected to run
 * @param moduleTestAndSuiteFilterArgs the arguments of the module's `testArgsDefault` that filter which tests run
 */
private[mill] final class RunArguments private(
  arguments:                        Arguments.Parsed,
  val mustReturnTests:              Boolean,
  val moduleTestAndSuiteFilterArgs: Seq[String],
) {

  val suiteMatchers: SuiteMatchers = SuiteMatchers.from(arguments)

  val testMatchers: TestMatchers = TestMatchers.unattachedIn(arguments)

  // org.scalatest.tools.Framework rejects `-s` so suite matchers are not included.
  val commandLine: Seq[String] =
    arguments
      .copy(
        membersOnlyArgument = None,
        suiteAndTestSelectionArgument = Some(SuiteAndTestSelectionArgument(testMatchers.matchers, suites = Seq.empty)),
        suiteTestArgument = Some(SuiteTestArgument(suiteTests)),
        wildcardArgument = None
      )
      .args

  private def suiteTests: Seq[SuiteTest] =
    for {
      (suite, attached) <- suiteMatchers.testMatchersBySuite(testMatchers)
      testMatcher <- attached.matchers
    } yield {
      SuiteTest(suite.value, testMatcher)
    }
}

private[mill] object RunArguments {

  def from(moduleArguments: Arguments.Parsed, testArguments: Arguments.Parsed): RunArguments =
    new RunArguments(
      testArguments.mergeWith(moduleArguments),
      mustReturnTests = testArguments.testAndSuiteFilters.isEmpty,
      moduleTestAndSuiteFilterArgs = moduleArguments.testAndSuiteFilterArgs,
    )
}
