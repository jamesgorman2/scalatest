package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.tags.AreaTag

final class TestMatcherAfterASuiteMatcherSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with SeveralModulesFixture {

  protected def givenTheBackground(): Unit = {
    givenABuildThatAddsThePlugin()
    And("the build's JVM test module alpha.test tests with com.edc::scalatest at that release")
    And("alpha.test holds the suites samples.Alpha1 and samples.Alpha2, each an AnyFunSuite with two tests, fast and slow")
    And("<markers> is an absolute path at which an empty folder exists, and each test, when it runs, creates the file <suite>.<test> in <markers>")
    andEachArgumentReachesMillAsWritten()
  }

  private val sharedUnchangedSeveralModules: SharedFixtureBuild = sharedSeveralModules()

  Feature("A test matcher after a suite matcher") {

    Scenario("A -t after the first of two -s leaves the second suite to run in full", AreaTag.Arguments) {
      inSharedBuild(sharedUnchangedSeveralModules) { build =>
        When("mill scalatest/test alpha.test -- -s samples.Alpha1 -t fast -s samples.Alpha2 is invoked")
        val result = build.runScalatestTest("alpha.test", "--", "-s", "samples.Alpha1", "-t", "fast", "-s", "samples.Alpha2")

        Then("the files in <markers> are exactly Alpha1.fast, Alpha2.fast and Alpha2.slow")
        withClue(result.debugString) {
          build.markers shouldBe Seq("Alpha1.fast", "Alpha2.fast", "Alpha2.slow")
        }

        And("scalatest/test succeeds")
        shouldSucceed(result)
      }
    }
  }
}
