package org.scalatest.mill

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should
import org.scalatest.mill.StubTestCommandBuild.jvmModule

final class OutputFilesSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with StackSuiteSteps {

  Feature("Output files") {

    Scenario("Under a bare -o, only the file holds the human-readable output") {
      givenTheBackground()
      val invocation = whenInvokedWith("-o", "-fH", "tests.txt")

      stdoutShouldHoldNoConsolidatedOutput(Then, invocation)
      theFileShouldHoldTheHumanReadableOutput(And, invocation, "tests.txt")
    }

    Scenario("Each of two -fH files receives the human-readable output") {
      givenTheBackground()
      val invocation = whenInvokedWith("-fH", "tests.txt", "-fH", "other.txt")

      theFileShouldHoldTheHumanReadableOutput(Then, invocation, "tests.txt")
      theFileShouldHoldTheSameHumanReadableOutputAs(And, invocation, "other.txt", "tests.txt")
    }

    Scenario("An -fH as the last argument fails the test command before any test starts") {
      givenTheBackground()
      val invocation = whenInvokedWith("-fH")

      theTestCommandShouldFail(Then, invocation, "saying that -fH takes a path", "-fH takes a path")
      neitherTestShouldHaveRun(And, invocation)
      stdoutShouldHoldNoConsolidatedOutput(And, invocation)
    }

    Scenario("A file that the test command has no permission to delete at the -fH path fails the test command before any test starts") {
      givenTheBackground()
      val testsTxt = workspaceRoot.resolve("tests.txt")
      And("a file that the test command has no permission to delete exists at tests.txt")
      val build = new StubTestCommandBuild(Seq(jvmModule("core.test")))
      val testCommand = new TestCommandUnderTest(build, new RecordingOutputTargets(withoutDeletePermission = Set(testsTxt)).at)
      When("mill scalatest/test core.test -fH tests.txt is invoked")
      val result = testCommand.execute("core.test", "-fH", "tests.txt")

      Then("Mill should report that the test command failed, with a message naming tests.txt")
      result.swap.getOrElse(fail("the test command succeeded")).message should include(testsTxt.toString)
      And("neither pushes nor pops should have run")
      build.ran shouldBe empty
      And("stdout should hold no consolidated output")
      testCommand.stdout shouldBe empty
    }

    val charactersOnAnFj = Seq("c", "w", "d")

    for (character <- charactersOnAnFj) {
      Scenario(s"An -fJ with the character $character writes the JSON output") {
        givenTheBackground()
        val invocation = whenInvokedWith(s"-fJ$character", "report.json")

        theFileShouldHoldJsonOutputHoldingCoreTest(Then, invocation, "report.json")
      }
    }

    Scenario("-fJwd writes the JSON output that -fJ writes") {
      givenTheBackground()
      val invocation = whenInvokedWith("-fJwd", "report.json", "-fJ", "other.json")

      Then("the file report.json should hold the same JSON output as the file other.json")
      invocation.fileText("report.json") shouldBe invocation.fileText("other.json")
    }
  }
}
