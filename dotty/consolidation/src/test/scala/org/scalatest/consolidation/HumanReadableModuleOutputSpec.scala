package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HumanReadableModuleOutputSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns {

  private val aborted: Option[NodeOutcome] = Some(NodeOutcome.Aborted)

  private val stdoutLineAndFailure = AttachedInOrder(Attached.Line(CapturedLine.Stdout("loading samples.Noisy")), Attached.Failure("core.test.compile failed"))

  private val failuresAndCapturedLines = AttachedInOrder(
    Attached.Failure("Starting worker 0 of fork group 1 failed: java.io.IOException: Cannot run program java"),
    Attached.Line(CapturedLine.Stdout("loading samples.Noisy\n")),
    Attached.Line(CapturedLine.Stderr("warn: slow discovery\n")),
    Attached.Failure("Test selector does not match any test: samples.*\nRun discoveredTestClasses to see available tests")
  )

  Feature("A module's output and failures") {

    Scenario("A module's captured lines, then its abort with each failure under it, sit under its line in the order attached") {
      Given("the module `core.test` has the outcome aborted")
      And(s"`core.test` has these attached, in this order:\n${failuresAndCapturedLines.table}")

      When("the library consolidates it")
      val output = outputOfModule(consolidatedModule(Vector.empty, outcome = aborted, attachments = failuresAndCapturedLines.attachments))

      Then("the module's captured lines sit one level under its line, in the order attached")
      output should showLines(
        """[core.test]
          |  [stdout] loading samples.Noisy
          |  [stderr] warn: slow discovery""".stripExpectedMargin
      )
      And("`*** MODULE ABORTED ***` follows them in red at that level, with each failure's lines in red one level deeper, in the order attached")
      output should showLines(
        """[stderr] warn: slow discovery
          |*** MODULE ABORTED ***
          |  Starting worker 0 of fork group 1 failed: java.io.IOException: Cannot run program java
          |  Test selector does not match any test: samples.*
          |  Run discoveredTestClasses to see available tests""".stripExpectedMargin
      )
      output.unindentedTreeLines should contain allOf (
        "{red}*** MODULE ABORTED ***{reset}",
        "{red}Starting worker 0 of fork group 1 failed: java.io.IOException: Cannot run program java{reset}",
        "{red}Test selector does not match any test: samples.*{reset}",
        "{red}Run discoveredTestClasses to see available tests{reset}"
      )
    }

    Scenario("A module's captured lines and abort follow the lines of a run that shows its line") {
      Given("a run of the module `core.test` has the outcome aborted")
      And("`core.test` has the outcome aborted")
      And(s"`core.test` has these attached:\n${stdoutLineAndFailure.table}")

      When("the library consolidates it")
      val output = outputOfModule(consolidatedModule(Vector(runEndedAborted), outcome = aborted, attachments = stdoutLineAndFailure.attachments))

      Then("the run's line and its abort come first, then the module's captured line and abort, each one level under the module's line")
      output.plainTree shouldBe
        """[core.test]
          |  Run 1:
          |    *** RUN ABORTED ***
          |  [stdout] loading samples.Noisy
          |  *** MODULE ABORTED ***
          |    core.test.compile failed""".stripExpectedMargin
    }

    Scenario("A module given output but no run shows its line and its captured lines, without an abort") {
      Given("a stdout line attached to the module `core.test`, which has no run")
      And("`core.test` has no outcome")
      val attachments = Attachments(Vector.empty, Vector(CapturedLine.Stdout("loading samples.Noisy")))

      When("the library consolidates it")
      val output = outputOfModule(consolidatedModule(Vector.empty, attachments = attachments))

      Then("the module's line holds only the captured line")
      output.plainTree shouldBe
        """[core.test]
          |  [stdout] loading samples.Noisy""".stripExpectedMargin
    }

    Scenario("A module's output and abort sit one level deeper under the root's line") {
      Given("the module `core.test` has the outcome aborted")
      And(s"`core.test` has these attached:\n${stdoutLineAndFailure.table}")
      And("the root has the stdout line `discovering tests` attached")
      val rootAttachments = Attachments(Vector.empty, Vector(CapturedLine.Stdout("discovering tests")))

      When("the library consolidates it")
      val output = outputOfModule(consolidatedModule(Vector.empty, outcome = aborted, attachments = stdoutLineAndFailure.attachments), rootAttachments)

      Then("the module's captured line and abort should sit under the module's line, itself under the root's line")
      output should showLines(
        """Consolidated tests:
          |  [core.test]
          |    [stdout] loading samples.Noisy
          |    *** MODULE ABORTED ***
          |      core.test.compile failed""".stripExpectedMargin
      )
    }
  }
}
