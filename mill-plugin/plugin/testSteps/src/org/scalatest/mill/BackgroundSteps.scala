package org.scalatest.mill

import org.scalatest.GivenWhenThen

/** The steps of scenarios' backgrounds that only state text. */
private[mill] trait BackgroundSteps { this: GivenWhenThen =>

  protected def givenABuildThatAddsThePlugin(): Unit =
    Given("a Mill 1.3.1 build that adds the Mill plugin, at the release of this fork under test, as the entry com.edc::scalatest-mill of its build.mill header's mvnDeps")

  protected def andAlphaTestAndBetaTestUseThatRelease(): Unit =
    And("the build's JVM test modules alpha.test and beta.test each test with com.edc::scalatest at that release, and their definitions name nothing of the plugin")

  protected def andAlphaTestHoldsAlpha1AndAlpha2AndBetaTestHoldsBeta1(): Unit =
    And("alpha.test holds the suites Alpha1 and Alpha2, whose classes are samples.Alpha1 and samples.Alpha2, and beta.test holds the suite Beta1, whose class is samples.Beta1")

  protected def andEachArgumentReachesMillAsWritten(): Unit =
    And("each argument of a mill command line reaches mill exactly as written, with no shell expansion")

  protected def andNothingExistsAtTheReport(): Unit =
    And("<report> is an absolute path at which nothing exists")

  protected def andTheJsonOutputIsParsedFromTheReport(): Unit =
    And("the JSON output is the JSON value parsed from the file at <report> once scalatest/test has ended")
}
