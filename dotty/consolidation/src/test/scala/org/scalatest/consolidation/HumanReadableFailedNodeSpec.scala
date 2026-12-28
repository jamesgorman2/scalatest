package org.scalatest.consolidation

import org.scalatest.consolidation.testresults.state.Attachments
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class HumanReadableFailedNodeSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns {

  private val addsFailed: BuiltNode.Test = testNode("adds", endedByFailure("""TestFailed(message: "2 did not equal 3")"""))

  private val calculatorSuiteWhoseAddsFailed: BuiltNode.Suite = suiteNode("CalculatorSuite")(addsFailed)

  private val stateOfModuleWhoseAddsFailed: ConsolidatedTestResultState = stateOfRunHolding(calculatorSuiteWhoseAddsFailed)

  private val failureAndOutput: Attachments =
    Attachments(Vector("compile failed"), Vector(CapturedIO.Stdout("compiling"), CapturedIO.Stderr("deprecated API")))

  private def unindentedLines(state: ConsolidatedTestResultState): Vector[String] = humanReadableOutputOf(state).unindentedTreeLines

  private def stateOfCalculatorSpecHolding(node: BuiltNode): ConsolidatedTestResultState = stateOfRunHolding(suiteNode("CalculatorSpec")(node))

  "The human-readable output in colour" when {

    "a failure is attached to the root" should {
      "print the root's line in red" in {
        val state = consolidationOf(attachments = Attachments(Vector("evaluation threw"), Vector.empty))
        unindentedLines(state) should contain("{red}Consolidated tests:{reset}")
      }
    }

    "the root failed only through a module" should {
      "print no root line" in {
        plainLinesOf(stateOfModuleWhoseAddsFailed) should not contain "Consolidated tests:"
      }
    }

    "a failure is attached to a module" should {
      val module = builtModule(runs = Vector.empty, attachments = failureAndOutput)
      val lines = unindentedLines(consolidationOf(Vector(module)))

      "print the module's line in red" in {
        lines should contain("{red}[core.test]{reset}")
      }

      "keep the colours of the output captured against the module" in {
        lines should contain allOf ("[stdout] compiling", "{yellow}[stderr] deprecated API{reset}")
      }
    }

    "a run that holds captured output failed only through a test" should {
      val run = builtRun(Vector(calculatorSuiteWhoseAddsFailed), output = Vector(stdout("connecting"), stderr("slow query")))
      val lines = unindentedLines(stateOfRuns(run))

      "print the run's line in red" in {
        lines should contain("{red}Run 1:{reset}")
      }

      "keep the colours of the output captured against the run" in {
        lines should contain allOf ("[stdout] connecting", "{yellow}[stderr] slow query{reset}")
      }
    }

    "a run with no outcome and no captured output failed only through a test" should {
      "print no run line" in {
        plainLinesOf(stateOfModuleWhoseAddsFailed) should not contain "Run 1:"
      }
    }

    "a pending scope holds a failed test" should {
      "print the scope's line in red" in {
        val state = stateOfCalculatorSpecHolding(scopeNode("A calculator", BuiltExecution.pending)(addsFailed))
        unindentedLines(state) should contain("{red}A calculator (pending){reset}")
      }
    }

    "a test was canceled with a throwable" should {
      "print the lines of its closing event's throwable in red" in {
        val canceled = endedByFailure("""TestCanceled(message: "no database", throwable: java.lang.IllegalStateException "no database")""")
        val lines = unindentedLines(stateOfCalculatorSpecHolding(testNode("adds", canceled)))
        lines.dropWhile(_ != "{red}- adds !!! CANCELED !!!{reset}").drop(1) shouldBe Vector("{red}java.lang.IllegalStateException: no database{reset}", "{red}...{reset}")
      }
    }

    "durations are shown" should {
      "print a failed suite's line, duration included, in red" in {
        val state = stateOfRunHolding(suiteNode("StackSpec", abortedByRuntimeException("database unreachable").closedAfter(12L))(testNode("pushes", BuiltExecution.succeeded)))
        humanReadableOutputOf(state, showsDurations = true).unindentedTreeLines should contain("{red}StackSpec: (12 milliseconds){reset}")
      }
    }
  }
}
