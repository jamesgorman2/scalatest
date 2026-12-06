package org.scalatest.consolidation

import org.scalatest.events.RunOutcome
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class HumanReadableFailedNodeSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns {

  private val addsFailed: BuiltNode.Test = testNode("adds", endedByFailure("""TestFailed(message: "2 did not equal 3")"""))

  private val calculatorSuiteWhoseAddsFailed: BuiltNode.Suite = suiteNode("CalculatorSuite")(addsFailed)

  private val rootOfModuleWhoseAddsFailed: ConsolidatedRoot = rootOfRuns(runHolding(calculatorSuiteWhoseAddsFailed))

  private val failureAndOutput: Attachments =
    Attachments(Vector("compile failed"), Vector(CapturedLine.Stdout("compiling"), CapturedLine.Stderr("deprecated API")))

  private def unindentedLines(root: ConsolidatedRoot, filteringCharacters: FilteringCharacter*): Vector[String] =
    humanReadableOutputOf(root, filteringCharacters = filteringCharacters.toSet).unindentedTreeLines

  private def plainLines(root: ConsolidatedRoot, filteringCharacters: FilteringCharacter*): Vector[String] = {
    val lines = humanReadableOutputOf(root, filteringCharacters = filteringCharacters.toSet).plainTreeLines.map(_.trim)
    shouldHoldALine(lines)
    lines
  }

  private def rootOfRunHolding(suite: BuiltNode.Suite): ConsolidatedRoot = rootOfRuns(runHolding(suite))

  private def rootOfCalculatorSpecHolding(node: BuiltNode): ConsolidatedRoot = rootOfRunHolding(suiteNode("CalculatorSpec")(node))

  "The human-readable output in colour" when {

    "a failure is attached to the root" should {
      "print the root's line in red" in {
        val root = consolidatedRoot(outcome = Some(NodeOutcome.Aborted), attachments = Attachments(Vector("evaluation threw"), Vector.empty))
        unindentedLines(root) should contain("{red}Consolidated tests:{reset}")
      }
    }

    "the root failed only through a module" should {
      "print no root line" in {
        plainLines(rootOfModuleWhoseAddsFailed) should not contain "Consolidated tests:"
      }
    }

    "a failure is attached to a module" should {
      val module = consolidatedModule(Vector.empty, outcome = Some(NodeOutcome.Aborted), attachments = failureAndOutput)
      val lines = unindentedLines(consolidatedRoot(Vector(module)))

      "print the module's line in red" in {
        lines should contain("{red}[core.test]{reset}")
      }

      "print the output captured against the module as it does for a module that has not failed" in {
        lines should contain allOf ("[stdout] compiling", "{yellow}[stderr] deprecated API{reset}")
      }
    }

    "a module failed only through a run" should {
      "print the module's line in red" in {
        unindentedLines(rootOfModuleWhoseAddsFailed) should contain("{red}[core.test]{reset}")
      }
    }

    "a run aborted" should {
      "print the run's line in red" in {
        val root = rootOfRuns(runEndedAs(RunOutcome.Aborted)(suiteNode("CalculatorSuite")(testNode("adds", BuiltExecution.succeeded))))
        unindentedLines(root) should contain("{red}Run 1:{reset}")
      }
    }

    "a run with output captured against it failed only through a test" should {
      val run = assembledRun(assembledEventStream(Vector(calculatorSuiteWhoseAddsFailed)), output = Vector(stdout("connecting"), stderr("slow query")))
      val lines = unindentedLines(rootOfRuns(run))

      "print the run's line in red" in {
        lines should contain("{red}Run 1:{reset}")
      }

      "print the output captured against the run as it does for a run that has not failed" in {
        lines should contain allOf ("[stdout] connecting", "{yellow}[stderr] slow query{reset}")
      }
    }

    "a run whose line is not shown failed only through a test" should {
      "print no run line" in {
        plainLines(rootOfModuleWhoseAddsFailed) should not contain "Run 1:"
      }
    }

    "a pending scope holds a failed test" should {
      "print the scope's line in red" in {
        val root = rootOfCalculatorSpecHolding(scopeNode("A calculator", BuiltExecution.pending)(addsFailed))
        unindentedLines(root) should contain("{red}A calculator (pending){reset}")
      }
    }

    "a test was canceled with a throwable" should {
      "print the lines of its closing event's throwable in red" in {
        val canceled = endedByFailure("""TestCanceled(message: "no database", throwable: java.lang.IllegalStateException "no database")""")
        val lines = unindentedLines(rootOfCalculatorSpecHolding(testNode("adds", canceled)))
        lines.dropWhile(_ != "{red}- adds !!! CANCELED !!!{reset}").drop(1) shouldBe Vector("{red}java.lang.IllegalStateException: no database{reset}", "{red}...{reset}")
      }
    }

    "a test that succeeded ran a suite that aborted" should {
      "print the test's line in red" in {
        val delegates = testNodeRunning("delegates", BuiltExecution.succeeded)(suiteNode("InnerSuite", BuiltExecution.aborted)(testNode("helps", BuiltExecution.succeeded)))
        unindentedLines(rootOfCalculatorSpecHolding(delegates)) should contain("{red}- delegates{reset}")
      }
    }

    "durations are shown" should {
      "print a failed suite's line, duration included, in red" in {
        val root = rootOfRunHolding(suiteNode("StackSpec", abortedByRuntimeException("database unreachable").closedAfter(12L))(testNode("pushes", BuiltExecution.succeeded)))
        humanReadableOutputOf(root, showsDurations = true).unindentedTreeLines should contain("{red}StackSpec: (12 milliseconds){reset}")
      }
    }
  }

  "The human-readable output with `c`" when {

    "a scope holds a failed scope, whose tests all succeeded, and a succeeded test" should {
      "keep both scopes" in {
        val repoSpec = suiteNode("RepoSpec", BuiltExecution.aborted)(
          scopeNode("A repo")(
            scopeNode("when connected", BuiltExecution.aborted)(testNode("reads", BuiltExecution.succeeded)),
            testNode("writes", BuiltExecution.succeeded)
          )
        )
        plainLines(rootOfRuns(runEndedAs(RunOutcome.Aborted)(repoSpec)), FilteringCharacter.SucceededTests) should contain allOf ("A repo", "when connected *** ABORTED ***")
      }
    }

    "a scope that has not failed holds only a scope whose tests all succeeded" should {
      "omit both scopes" in {
        val setSpec = suiteNode("SetSpec")(scopeNode("A set")(scopeNode("when empty")(testNode("has size 0", BuiltExecution.succeeded))))
        plainLines(rootOfRunHolding(setSpec), FilteringCharacter.SucceededTests) should contain noneOf ("A set", "when empty")
      }
    }

    "a scope that has not failed holds a pending test and a succeeded test" should {
      "keep the scope" in {
        val stackSpec = suiteNode("StackSpec")(scopeNode("A stack")(testNode("clears", BuiltExecution.pending), testNode("pushes", BuiltExecution.succeeded)))
        plainLines(rootOfRunHolding(stackSpec), FilteringCharacter.SucceededTests) should contain("A stack")
      }
    }

    "a scope that has not failed holds no scope or test" should {
      "keep the scope" in {
        val queueSpec = suiteNode("QueueSpec")(scopeNode("A queue", BuiltExecution.pending)())
        plainLines(rootOfRunHolding(queueSpec), FilteringCharacter.SucceededTests) should contain("A queue (pending)")
      }
    }
  }
}
