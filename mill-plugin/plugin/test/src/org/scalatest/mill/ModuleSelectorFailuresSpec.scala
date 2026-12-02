package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.ResolvingTestCommandBuild.notATestModule
import org.scalatest.mill.ResolvingTestCommandBuild.testModule

final class ModuleSelectorFailuresSpec
    extends AnyFeatureSpec
    with GivenWhenThen
    with should.Matchers
    with TestCommandInvocationSteps {

  Feature("The test command fails before any test starts unless given module selectors that each resolve to JVM test modules") {

    Scenario("The test command given nosuch.test, one resolving to no module, fails before any test starts") {
      Given("the JVM module core, which is not a test module, and its JVM test module core.test, holding AddSuite")
      val world = TestCommandWorld.selectingAmong(
        Seq(notATestModule("core"), testModule("core.test")),
        "core.test" -> Seq(SampleSuite("AddSuite", Seq(SampleTest("adds"))))
      )
      When("the test command is given nosuch.test")
      val result = world.testCommand.execute("nosuch.test")

      Then("the test command fails before any test starts")
      result.isLeft shouldBe true
      world.build.askedToRun shouldBe empty

      And("the console holds the test command's rejection: Module selector nosuch.test resolves to no module: ")
      failureMessageOf(result) should include("Module selector nosuch.test resolves to no module: ")

      And("the console holds no line of human-readable output")
      world.testCommand.stdout shouldBe empty
    }
  }
}
