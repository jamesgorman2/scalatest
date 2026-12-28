package org.scalatest.consolidation

import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.events.RunOutcome
import org.scalatest.events.TestClassName
import org.scalatest.events.TestRunPart
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class HumanReadableNotRunSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns {

  private def linesUnderEveryFilteringCharacter(state: ConsolidatedTestResultState): Vector[String] =
    humanReadableOutputWith(OutputFilter.values.toSeq*)(state).treeLines

  "The human-readable output in colour, under every filtering character" when {

    "a module did not start because of a failure elsewhere" should {
      "print the module's line, as not run, in yellow" in {
        val consolidation = started()
        consolidation.module(api).endAsNotRun()
        linesUnderEveryFilteringCharacter(consolidation.state) shouldBe Vector("{yellow}[api.test] *** NOT RUN *** (halt on failure){reset}")
      }
    }

    "a test class of a module did not run" should {
      "print the class name, as not run, in yellow, one level below the module and after its runs" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.start()
        module.addTestClassesNotRun(Vector(TestClassName("samples.QueueSuite")))
        runEndedAs(RunOutcome.Stopped)(suiteNode("StackSuite")()).addedTo(module)
        linesUnderEveryFilteringCharacter(consolidation.state) shouldBe Vector(
          "{red}[core.test]{reset}",
          "  {red}Run 1:{reset}",
          "    {green}StackSuite:{reset}",
          "    {red}*** RUN STOPPED ***{reset}",
          "  {yellow}samples.QueueSuite *** NOT RUN *** (halt on failure){reset}"
        )
      }
    }

    "a run halted on a failure" should {
      val lines = linesUnderEveryFilteringCharacter(stateOfCalculatorSuiteHaltedByAdds)

      "print a test that had not started, as not run, in yellow" in {
        lines should contain("      {yellow}- divides *** NOT RUN *** (halt on failure){reset}")
      }

      "print a scope that had not started, as not run, with a count of what is below it, in yellow" in {
        lines should contain inOrder (
          "      {yellow}A memory *** NOT RUN *** (halt on failure){reset}",
          "        {yellow}(1 scope, 2 tests not run){reset}"
        )
      }

      "print a nested suite that had not started, as not run, with a count of what is below it, in yellow" in {
        lines should contain inOrder (
          "      {yellow}RoundingSuite:{reset}",
          "        {yellow}samples.RoundingSuite *** NOT RUN *** (halt on failure){reset}",
          "        {yellow}(1 test not run){reset}"
        )
      }
    }

    "a run halted on a failure before a suite started, and a suite nested in it had run its tests" should {
      "print the name of the suite in red and that it was not run in yellow, and list what is below it with no count" in {
        linesUnderEveryFilteringCharacter(stateOfSuiteNotRunAroundAFailedPathSpec) should contain inOrder (
          "      {red}AuditSuites:{reset}",
          "        {yellow}- opens *** NOT RUN *** (halt on failure){reset}",
          "        {red}AuditPathSpec:{reset}",
          "          {red}- audits *** FAILED ***{reset}",
          "        {yellow}samples.AuditSuites *** NOT RUN *** (halt on failure){reset}"
        )
      }
    }

    "a run halted on a failure and its worker died with a scope open, before any of the scope's tests started" should {
      "print the scope, as aborted, in red, and the count of what is below it in yellow" in {
        val haltedRun = runEndingWith(
          Vector.empty,
          eventLogOfStartedSuite(
            "CalculatorSuite",
            """
            test "adds", label "- adds"
            scope "A memory", label "A memory"
              test "stores", label "- stores"
            """,
            """test "adds": TestStarting""",
            """scope "A memory": ScopeOpened""",
            """test "adds": TestFailed(message: "2 did not equal 3")""",
            "run halted on failure"
          )
        )
        linesUnderEveryFilteringCharacter(stateOfRunFrom(TestRunPart.Events(haltedRun))) should contain inOrder (
          "      {red}A memory *** ABORTED ***{reset}",
          "        {yellow}(1 test not run){reset}"
        )
      }
    }
  }
}
