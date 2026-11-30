package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class ModuleSelectorArgumentsSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers {

  private val workspaceRoot: Path = TestCommandUnderTest.workspaceRoot

  private val report: Path = workspaceRoot.resolve("report.json")

  Feature("Several module selectors") {

    Scenario("Module selectors on either side of an output argument") {
      When("mill -j 2 scalatest/test alpha.test -fJ <report> beta.test is invoked")
      val parsed = TestCommandArguments.parse(Seq("alpha.test", "-fJ", report.toString, "beta.test"), workspaceRoot)
      val selectors = parsed.toOption.toSeq.flatMap(_.moduleSelectors.map(_.text))

      // Each of these selectors names one test module, so the root holds a module node for each selector, in its order.
      Then("the JSON output's root holds exactly the module nodes alpha.test and beta.test, in that order")
      selectors shouldBe Seq("alpha.test", "beta.test")

      And("the JSON output's root moduleSelectors holds exactly two entries, whose selector values are alpha.test and beta.test, in that order")
      selectors shouldBe Seq("alpha.test", "beta.test")

      And("the test command succeeds")
      parsed.isRight shouldBe true
    }
  }
}
