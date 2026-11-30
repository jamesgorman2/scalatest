package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.events.RunOutcome
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class HumanReadableModuleOutputSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns {

  private val sqrtPropSpecRun: AssembledRun =
    assembledRun(assembledEventStream(Vector(suiteNode("SqrtPropSpec")(testNode("sqrt of a square is the root")))))

  private val abortedRun: AssembledRun = assembledRun(assembledEventStream(outcome = Some(RunOutcome.Aborted)))

  private def outputOfModule(runs: Seq[AssembledRun], attachments: Attachments, rootAttachments: Attachments = Attachments.none): ColourMarkedOutput =
    humanReadableOutputOf(consolidatedRoot(Vector(consolidatedModule(runs, attachments = attachments)), attachments = rootAttachments))

  Feature("A module's output and failures") {

    Scenario("A module's captured lines, then its abort with each failure under it, follow the lines for its runs") {
      Given("an event log of a completed run of SqrtPropSpec, consolidated as a run of the module `core.test`")
      And("a failure, a stdout line, a stderr line and a failure of two lines attached to `core.test`, in that order")
      val attachments = Attachments(
        failures = Vector("first failure", "Test selector does not match any test: samples.*\nRun discoveredTestClasses to see available tests"),
        output = Vector(CapturedLine.Stdout("loading samples.Noisy\n"), CapturedLine.Stderr("warn: slow discovery\n"))
      )

      When("the library consolidates it")
      val output = outputOfModule(Vector(sqrtPropSpecRun), attachments)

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
      Given("an event log of a run that ends aborted, consolidated as a run of the module `core.test`")
      And("a stdout line and a failure attached to `core.test`")
      val attachments = Attachments(Vector("no test result"), Vector(CapturedLine.Stdout("loading samples.Noisy")))

      When("the library consolidates it")
      val output = outputOfModule(Vector(abortedRun), attachments)

      Then("the run's line and its abort come first, then the module's captured line and abort, each one level under the module's line")
      output.plainTree shouldBe
        """[core.test]
          |  Run 1:
          |    *** RUN ABORTED ***
          |  [stdout] loading samples.Noisy
          |  *** MODULE ABORTED ***
          |    no test result""".stripExpectedMargin
    }

    Scenario("A module given a failure but no run shows its line and its abort, among the other modules in order by name") {
      Given("an event log of a completed run of SqrtPropSpec, consolidated as a run of the module `core.test`")
      And("a failure attached to the module `app.test`, which has no run, after that run was added")
      When("the library consolidates it")
      val output = colourMarkedOutputAfter { consolidation =>
        addSqrtPropSpecRun(consolidation)
        consolidation.addModuleFailure(ModuleName("app.test"), "app.test.compile failed")
      }

      Then("the line of `app.test` comes first, with its abort and failure under it, and the output holds no root's line")
      output.tree shouldBe
        """{cyan}[app.test]{reset}
          |  {red}*** MODULE ABORTED ***{reset}
          |    {red}app.test.compile failed{reset}
          |{cyan}[core.test]{reset}
          |  {green}SqrtPropSpec:{reset}
          |    {green}- sqrt of a square is the root{reset}""".stripExpectedMargin
    }

    Scenario("A module given output but no run shows its line and its captured lines, without an abort") {
      Given("a stdout line attached to the module `core.test`, which has no run")
      val attachments = Attachments(Vector.empty, Vector(CapturedLine.Stdout("loading samples.Noisy")))

      When("the library consolidates it")
      val output = outputOfModule(Vector.empty, attachments)

      Then("the module's line holds only the captured line")
      output.plainTree shouldBe
        """[core.test]
          |  [stdout] loading samples.Noisy""".stripExpectedMargin
    }

    Scenario("A module's output and abort sit one level deeper under the root's line") {
      Given("a stdout line and a failure attached to the module `core.test`, which has no run, and a failure attached to the root")
      val moduleAttachments = Attachments(Vector("module failure"), Vector(CapturedLine.Stdout("loading samples.Noisy")))
      val rootAttachments = Attachments(Vector("root failure"), Vector.empty)

      When("the library consolidates it")
      val output = outputOfModule(Vector.empty, moduleAttachments, rootAttachments)

      Then("the module's captured line and abort sit under the module's line, itself under the root's line, before the root's abort")
      output.plainTree shouldBe
        """Consolidated tests:
          |  [core.test]
          |    [stdout] loading samples.Noisy
          |    *** MODULE ABORTED ***
          |      module failure
          |  *** CONSOLIDATED TESTS ABORTED ***
          |    root failure""".stripExpectedMargin
    }
  }
}
