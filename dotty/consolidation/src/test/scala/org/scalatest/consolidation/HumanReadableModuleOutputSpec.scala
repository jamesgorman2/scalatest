package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HumanReadableModuleOutputSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns {

  private val aborted: Option[NodeOutcome] = Some(NodeOutcome.Aborted)

  private val stdoutLineAndFailure: Attachments = Attachments(Vector("module failure"), Vector(CapturedLine.Stdout("loading samples.Noisy")))

  private val stdoutLineAndFailureTable: String =
    DataTable.of("attachment", "text")(Vector("stdout line", "loading samples.Noisy"), Vector("failure", "module failure"))

  private val failuresAndCapturedLinesTable: String =
    DataTable.of("attachment", "text")(
      Vector("failure", "first failure"),
      Vector("stdout line", "loading samples.Noisy"),
      Vector("stderr line", "warn: slow discovery"),
      Vector("failure", "Test selector does not match any test: samples.*\\nRun discoveredTestClasses to see available tests")
    )

  Feature("A module's output and failures") {

    Scenario("A module's captured lines, then its abort with each failure under it, sit under its line in the order attached") {
      Given("the module `core.test` carries the outcome aborted")
      And(s"`core.test` has these attached, in this order:\n$failuresAndCapturedLinesTable")
      val attachments = Attachments(
        failures = Vector("first failure", "Test selector does not match any test: samples.*\nRun discoveredTestClasses to see available tests"),
        output = Vector(CapturedLine.Stdout("loading samples.Noisy\n"), CapturedLine.Stderr("warn: slow discovery\n"))
      )

      When("the library consolidates it")
      val output = outputOfModule(consolidatedModule(Vector.empty, outcome = aborted, attachments = attachments))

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
          |  first failure
          |  Test selector does not match any test: samples.*
          |  Run discoveredTestClasses to see available tests""".stripExpectedMargin
      )
      output.unindentedTreeLines should contain allOf (
        "{red}*** MODULE ABORTED ***{reset}",
        "{red}first failure{reset}",
        "{red}Test selector does not match any test: samples.*{reset}",
        "{red}Run discoveredTestClasses to see available tests{reset}"
      )
    }

    Scenario("A module's captured lines and abort follow the lines of a run that shows its line") {
      Given("a run of the module `core.test` that carries the outcome aborted")
      And("`core.test` carries the outcome aborted")
      And(s"`core.test` has these attached:\n$stdoutLineAndFailureTable")

      When("the library consolidates it")
      val output = outputOfModule(moduleOfRunsCarrying(Vector(aborted -> runEndedAborted), aborted, stdoutLineAndFailure))

      Then("the run's line and its abort come first, then the module's captured line and abort, each one level under the module's line")
      output.plainTree shouldBe
        """[core.test]
          |  Run 1:
          |    *** RUN ABORTED ***
          |  [stdout] loading samples.Noisy
          |  *** MODULE ABORTED ***
          |    module failure""".stripExpectedMargin
    }

    Scenario("A module given output but no run shows its line and its captured lines, without an abort") {
      Given("a stdout line attached to the module `core.test`, which has no run")
      And("`core.test` carries no outcome")
      val attachments = Attachments(Vector.empty, Vector(CapturedLine.Stdout("loading samples.Noisy")))

      When("the library consolidates it")
      val output = outputOfModule(consolidatedModule(Vector.empty, attachments = attachments))

      Then("the module's line holds only the captured line")
      output.plainTree shouldBe
        """[core.test]
          |  [stdout] loading samples.Noisy""".stripExpectedMargin
    }

    Scenario("A module's output and abort sit one level deeper under the root's line") {
      Given("the module `core.test` carries the outcome aborted")
      And(s"`core.test` has these attached:\n$stdoutLineAndFailureTable")
      And("the root has the stdout line `discovering tests` attached")
      val rootAttachments = Attachments(Vector.empty, Vector(CapturedLine.Stdout("discovering tests")))

      When("the library consolidates it")
      val output = outputOfModule(consolidatedModule(Vector.empty, outcome = aborted, attachments = stdoutLineAndFailure), rootAttachments)

      Then("the module's captured line and abort should sit under the module's line, itself under the root's line")
      output should showLines(
        """Consolidated tests:
          |  [core.test]
          |    [stdout] loading samples.Noisy
          |    *** MODULE ABORTED ***
          |      module failure""".stripExpectedMargin
      )
    }
  }
}
