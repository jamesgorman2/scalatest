package org.scalatest.consolidation

import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.events.RunOutcome
import org.scalatest.events.TestClassName
import org.scalatest.events.TestRunPart
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class HumanReadableNotRunSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns {

  private def linesWithEveryOutputFilter(state: ConsolidatedTestResultState): Vector[String] =
    humanReadableOutputWith(OutputFilter.values.toSeq*)(state).treeLines

  "The coloured human-readable output with every output filter" when {

    "a module did not start because of a failure elsewhere" should {
      "show the module in yellow as not run" in {
        val consolidation = started()
        consolidation.module(api).endAsNotRun()
        linesWithEveryOutputFilter(consolidation.state) shouldBe Vector("{yellow}[api.test] *** NOT RUN *** (halt on failure){reset}")
      }
    }

    "a test class did not run" should {
      "show the class name in yellow as not run, below the module and after its runs" in {
        val consolidation = started()
        val module = consolidation.module(core)
        module.start()
        module.addTestClasses(Vector(TestClassName("samples.QueueSuite")))
        runEndedAs(RunOutcome.Stopped)(suiteNode("StackSuite")()).addedTo(module)
        module.workersEnded(halted = true)
        linesWithEveryOutputFilter(consolidation.state) shouldBe Vector(
          "{red}[core.test]{reset}",
          "  {red}Run 1:{reset}",
          "    {green}StackSuite:{reset}",
          "    {red}*** RUN STOPPED ***{reset}",
          "  {yellow}samples.QueueSuite *** NOT RUN *** (halt on failure){reset}"
        )
      }
    }

    "a run halted on a failure" should {
      val lines = linesWithEveryOutputFilter(stateOfHaltedCalculatorSuite)

      "show a test that did not start in yellow as not run" in {
        lines should contain("      {yellow}- divides *** NOT RUN *** (halt on failure){reset}")
      }

      "show a scope that did not start in yellow as not run, with a count of the scopes and tests in it" in {
        lines should contain inOrder (
          "      {yellow}A memory *** NOT RUN *** (halt on failure){reset}",
          "        {yellow}(1 scope, 2 tests not run){reset}"
        )
      }

      "show a nested suite that did not start in yellow as not run, with a count of the tests in it" in {
        lines should contain inOrder (
          "      {yellow}RoundingSuite:{reset}",
          "        {yellow}samples.RoundingSuite *** NOT RUN *** (halt on failure){reset}",
          "        {yellow}(1 test not run){reset}"
        )
      }
    }

    "a run halted on a failure before a suite started, but a suite nested in it ran and failed" should {
      "show the outer suite in red, list its contents without a count, and show in yellow that it did not run" in {
        linesWithEveryOutputFilter(stateOfNotRunSuiteWithFailedPathSpec) should contain inOrder (
          "      {red}AuditSuites:{reset}",
          "        {yellow}- opens *** NOT RUN *** (halt on failure){reset}",
          "        {red}AuditPathSpec:{reset}",
          "          {red}- audits *** FAILED ***{reset}",
          "        {yellow}samples.AuditSuites *** NOT RUN *** (halt on failure){reset}"
        )
      }
    }

    "a suite completed without running a suite nested in it" should {
      "show the count of the tests in the nested suite in red" in {
        val mathsSuites = suiteNode("MathsSuites")(suiteNode("RoundingSuite", BuiltExecution.notRun)(testNode("rounds", BuiltExecution.notRun)))
        linesWithEveryOutputFilter(stateOfRuns(runHolding(mathsSuites))) should contain("      {red}(1 test not run){reset}")
      }
    }

    "a run halted on a failure, and its worker died before an open scope started its tests" should {
      "show the scope in red as incomplete, and the count of the tests in it in yellow" in {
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
        linesWithEveryOutputFilter(stateOfRunFrom(TestRunPart.Events(haltedRun))) should contain inOrder (
          "      {red}A memory *** ABORTED *** (incomplete){reset}",
          "        {yellow}(1 test not run){reset}"
        )
      }
    }
  }
}
