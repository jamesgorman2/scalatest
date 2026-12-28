package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.testresults.state.NodeResultState.{ AbortCause, NotRunReason }
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class NodeResultStateSpec extends AnyWordSpec with should.Matchers with StateBuilders {

  private val addsSucceedsAndPopsLeftOpen: String =
    """|suite "CalculatorSuite": SuiteStarting
       |test "adds": TestStarting
       |test "adds": TestSucceeded
       |test "pops": TestStarting"""

  private val stackAndQueueStructure: String =
    """|structure
       |  suite "StackSpec", class "samples.StackSpec"
       |    scope "A Stack", label "A Stack"
       |      test "pops", label "- pops"
       |    scope "A Queue", label "A Queue"
       |      test "polls", label "- polls""""

  private val ledgerSuitesStructure: String =
    """|structure
       |  suite "LedgerSuites", class "samples.LedgerSuites"
       |    suite "AuditSuite", class "samples.AuditSuite"
       |      test "audits", label "- audits"
       |    test "posts", label "- posts""""

  private val pathSpecInTwoSuitesStructure: String =
    """|structure
       |  suite "LedgerSuites", class "samples.LedgerSuites"
       |    test "posts", label "- posts"
       |    suite "BranchSuites", class "samples.BranchSuites"
       |      test "opens", label "- opens"
       |      suite "AuditSuites", class "samples.AuditSuites"
       |        suite "AuditPathSpec", class "samples.AuditPathSpec"
       |          test "audits", label "- audits""""

  private val postsFailsAndHaltsTheRun: String =
    """|suite "LedgerSuites": SuiteStarting
       |test "posts": TestStarting
       |test "posts": TestFailed
       |run halted on failure"""

  private val auditPathSpecRuns: String =
    """|suite "AuditPathSpec": SuiteStarting
       |test "audits": TestStarting
       |test "audits": TestFailed
       |suite "AuditPathSpec": SuiteCompleted"""

  private val addsFailsAndHaltsTheRun: String =
    """|suite "CalculatorSuite": SuiteStarting
       |test "adds": TestStarting
       |test "adds": TestFailed
       |run halted on failure"""

  private def outcomesOf(state: ConsolidatedTestResultState, names: String*): Vector[Option[NodeResultState]] = names.toVector.map(state.nodeNamed(_).outcome)

  "A suite, scope or test" when {
    "its run has not ended" should {
      "have no outcome while it has no closing event" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, addsSucceedsAndPopsLeftOpen)
        outcomesOf(consolidation.state, "CalculatorSuite", "pops") shouldBe Vector(None, None)
      }
      "have no outcome while it has not run" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure)
        outcomesOf(consolidation.state, "CalculatorSuite", "adds") shouldBe Vector(None, None)
      }
      "keep the outcome that its closing event reported" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, addsSucceedsAndPopsLeftOpen)
        consolidation.state.nodeNamed("adds").outcome shouldBe Some(NodeResultState.Succeeded)
      }
      "be ignored if its structure marks it as ignored" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure)
        consolidation.state.nodeNamed("divides").outcome shouldBe Some(NodeResultState.Ignored)
      }
    }

    "its run never ended" should {
      "be aborted with cause not ended if it started but has no closing event" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, addsSucceedsAndPopsLeftOpen)
        consolidation.module(core).end()
        outcomesOf(consolidation.state, "CalculatorSuite", "pops") shouldBe Vector.fill(2)(Some(NodeResultState.Aborted(AbortCause.NotEnded)))
      }
      "be aborted with cause not ended if only a node below it started" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, stackAndQueueStructure, """test "pops": TestStarting""")
        consolidation.end()
        outcomesOf(consolidation.state, "StackSpec", "A Stack") shouldBe Vector.fill(2)(Some(NodeResultState.Aborted(AbortCause.NotEnded)))
      }
      "be not run if it did not start" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure)
        consolidation.end()
        outcomesOf(consolidation.state, "CalculatorSuite", "adds") shouldBe Vector.fill(2)(Some(NodeResultState.NotRun(NotRunReason.Other)))
      }
      "be not run if it did not start but another node in its suite did" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, stackAndQueueStructure, """test "pops": TestStarting""")
        consolidation.module(core).end()
        outcomesOf(consolidation.state, "A Queue", "polls") shouldBe Vector.fill(2)(Some(NodeResultState.NotRun(NotRunReason.Other)))
      }
      "keep the outcome that its closing event reported" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, addsSucceedsAndPopsLeftOpen)
        consolidation.end()
        consolidation.state.nodeNamed("adds").outcome shouldBe Some(NodeResultState.Succeeded)
      }
      "have no outcome if its closing event did not report one" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, """suite "CalculatorSuite": SuiteStarting""", """suite "CalculatorSuite": SuiteCompleted""")
        consolidation.end()
        consolidation.state.nodeNamed("CalculatorSuite").outcome shouldBe None
      }
      "stay ignored if its structure marks it as ignored" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure)
        consolidation.end()
        consolidation.state.nodeNamed("divides").outcome shouldBe Some(NodeResultState.Ignored)
      }
      "not be a test result" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, """test "pops": TestStarting""")
        consolidation.end()
        consolidation.state.nodeNamed("pops").hasTestResult shouldBe false
      }
    }

    "its run ended" should {
      "be aborted with cause no closing event if it started but has no closing event" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, addsSucceedsAndPopsLeftOpen, runCompletes).end()
        consolidation.state.nodeNamed("pops").outcome shouldBe Some(NodeResultState.Aborted(AbortCause.NoClosingEvent))
      }
      "be aborted with cause suite aborted around if its suite reported that it aborted" in {
        val consolidation = started()
        runOfCoreGiven(
          consolidation,
          calculatorStructure,
          """|suite "CalculatorSuite": SuiteStarting
             |test "pops": TestStarting
             |suite "CalculatorSuite": SuiteAborted(message: "database unreachable", timeStamp: 70)""",
          runCompletes
        ).end()
        consolidation.state.nodeNamed("pops").outcome shouldBe Some(NodeResultState.Aborted(AbortCause.SuiteAbortedAround))
      }
      "end when its suite aborted if it is aborted with cause suite aborted around" in {
        val consolidation = started()
        runOfCoreGiven(
          consolidation,
          calculatorStructure,
          """|suite "CalculatorSuite": SuiteStarting
             |test "pops": TestStarting(timeStamp: 40)
             |suite "CalculatorSuite": SuiteAborted(message: "database unreachable", timeStamp: 70)""",
          runCompletes
        ).end()
        consolidation.state.nodeNamed("pops").duration shouldBe TimeRange(at(40L), at(70L))
      }
      "be aborted with the reported message if it is a suite that reported that it aborted" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, """suite "CalculatorSuite": SuiteStarting""", """suite "CalculatorSuite": SuiteAborted(message: "database unreachable")""")
        consolidation.state.nodeNamed("CalculatorSuite").outcome shouldBe Some(NodeResultState.Aborted(AbortCause.Reported(Some("database unreachable"), None)))
      }
      "be aborted with cause never opened if it is a suite with no opening or closing event" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, """test "adds": TestStarting""", """test "adds": TestSucceeded""", runCompletes).end()
        consolidation.state.nodeNamed("CalculatorSuite").outcome shouldBe Some(NodeResultState.Aborted(AbortCause.NeverOpened))
      }
      "be not run if it is a test that did not run in a suite that ran" in {
        val consolidation = started()
        runOfCoreGiven(
          consolidation,
          calculatorStructure,
          """|suite "CalculatorSuite": SuiteStarting
             |test "adds": TestStarting
             |test "adds": TestSucceeded
             |suite "CalculatorSuite": SuiteCompleted""",
          runCompletes
        ).end()
        consolidation.state.nodeNamed("pops").outcome shouldBe Some(NodeResultState.NotRun(NotRunReason.Other))
      }
      "stay ignored if its structure marks it as ignored" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, runCompletes).end()
        consolidation.state.nodeNamed("divides").outcome shouldBe Some(NodeResultState.Ignored)
      }
      "be not run if it did not start" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, runCompletes).end()
        outcomesOf(consolidation.state, "CalculatorSuite", "adds") shouldBe Vector.fill(2)(Some(NodeResultState.NotRun(NotRunReason.Other)))
      }
      "be failed with the message that its closing event reported" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, """test "adds": TestStarting""", """test "adds": TestFailed(message: "1 did not equal 2")""")
        consolidation.state.nodeNamed("adds").outcome match {
          case Some(NodeResultState.Failed(message, None, analysis)) => (message, analysis) shouldBe (("1 did not equal 2", Vector.empty))
          case other                                                 => fail(s"expected the test to have failed, but its outcome is $other")
        }
      }
    }

    "its run halted on a failure" should {
      "be not run, with the reason halt on failure, if it did not start and its worker died before its suite ended" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, addsFailsAndHaltsTheRun).end()
        consolidation.state.nodeNamed("pops").outcome shouldBe Some(NodeResultState.NotRun(NotRunReason.HaltOnFailure))
      }
      "be not run, with the reason halt on failure, if it did not start and its module ended before its run" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, addsFailsAndHaltsTheRun)
        consolidation.module(core).end()
        consolidation.state.nodeNamed("pops").outcome shouldBe Some(NodeResultState.NotRun(NotRunReason.HaltOnFailure))
      }
      "be not run, with the reason halt on failure, if it did not start and its top-level suite was running for the second time" in {
        val consolidation = started()
        runOfCoreGiven(
          consolidation,
          calculatorStructure,
          """|suite "CalculatorSuite": SuiteStarting
             |suite "CalculatorSuite": SuiteCompleted
             |suite "CalculatorSuite" execution 2: SuiteStarting
             |test "adds", in suite "CalculatorSuite" execution 2: TestStarting
             |test "adds", in suite "CalculatorSuite" execution 2: TestFailed
             |run halted on failure
             |suite "CalculatorSuite" execution 2: SuiteCompleted""",
          "run ended stopped"
        ).end()
        consolidation.state.nodeNamed("pops").outcome shouldBe Some(NodeResultState.NotRun(NotRunReason.HaltOnFailure))
      }
      "be not run for another reason if the failure was that its nested suite aborted" in {
        val consolidation = started()
        runOfCoreGiven(
          consolidation,
          ledgerSuitesStructure,
          """|suite "LedgerSuites": SuiteStarting
             |suite "AuditSuite": SuiteStarting
             |suite "AuditSuite": SuiteAborted
             |run halted on failure
             |suite "LedgerSuites": SuiteCompleted""",
          "run ended stopped"
        ).end()
        consolidation.state.nodeNamed("audits").outcome shouldBe Some(NodeResultState.NotRun(NotRunReason.Other))
      }
      "be not run for another reason if its nested suite aborted after the failure" in {
        val consolidation = started()
        runOfCoreGiven(
          consolidation,
          ledgerSuitesStructure,
          """|suite "LedgerSuites": SuiteStarting
             |suite "AuditSuite": SuiteStarting
             |test "posts": TestStarting
             |test "posts": TestFailed
             |run halted on failure
             |suite "AuditSuite": SuiteAborted
             |suite "LedgerSuites": SuiteCompleted""",
          "run ended stopped"
        ).end()
        consolidation.state.nodeNamed("audits").outcome shouldBe Some(NodeResultState.NotRun(NotRunReason.Other))
      }
      "be not run, with the reason halt on failure, if it is a suite and only its nested suites, at any depth, ran after the failure" in {
        val consolidation = started()
        runOfCoreGiven(
          consolidation,
          pathSpecInTwoSuitesStructure,
          postsFailsAndHaltsTheRun,
          auditPathSpecRuns,
          """suite "LedgerSuites": SuiteCompleted""",
          "run ended stopped"
        ).end()
        outcomesOf(consolidation.state, "BranchSuites", "AuditSuites", "AuditPathSpec") shouldBe
          Vector(Some(NodeResultState.NotRun(NotRunReason.HaltOnFailure)), Some(NodeResultState.NotRun(NotRunReason.HaltOnFailure)), None)
      }
      "be not run, with the reason halt on failure, if it is a suite whose nested suite ran after the failure and whose module ended before its run" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, pathSpecInTwoSuitesStructure, postsFailsAndHaltsTheRun, auditPathSpecRuns)
        consolidation.module(core).end()
        consolidation.state.nodeNamed("AuditSuites").outcome shouldBe Some(NodeResultState.NotRun(NotRunReason.HaltOnFailure))
      }
      "be aborted with cause never opened if it is a suite whose nested suite started before the failure" in {
        val consolidation = started()
        runOfCoreGiven(
          consolidation,
          pathSpecInTwoSuitesStructure,
          """|suite "LedgerSuites": SuiteStarting
             |suite "AuditPathSpec": SuiteStarting
             |test "audits": TestStarting
             |test "audits": TestFailed
             |run halted on failure
             |suite "AuditPathSpec": SuiteCompleted
             |suite "LedgerSuites": SuiteCompleted""",
          "run ended stopped"
        ).end()
        consolidation.state.nodeNamed("AuditSuites").outcome shouldBe Some(NodeResultState.Aborted(AbortCause.NeverOpened))
      }
      "be aborted with cause never opened if it is a suite whose own test started after the failure" in {
        val consolidation = started()
        runOfCoreGiven(
          consolidation,
          pathSpecInTwoSuitesStructure,
          postsFailsAndHaltsTheRun,
          """|test "opens": TestStarting
             |test "opens": TestSucceeded""",
          """suite "LedgerSuites": SuiteCompleted""",
          "run ended stopped"
        ).end()
        consolidation.state.nodeNamed("BranchSuites").outcome shouldBe Some(NodeResultState.Aborted(AbortCause.NeverOpened))
      }
      "be aborted with cause never opened if it is a suite that sent a message after the failure" in {
        val consolidation = started()
        runOfCoreGiven(
          consolidation,
          pathSpecInTwoSuitesStructure,
          postsFailsAndHaltsTheRun,
          """suite "BranchSuites": InfoProvided(message: "opening the branch")""",
          """suite "LedgerSuites": SuiteCompleted""",
          "run ended stopped"
        ).end()
        consolidation.state.nodeNamed("BranchSuites").outcome shouldBe Some(NodeResultState.Aborted(AbortCause.NeverOpened))
      }
      "stay ignored if its structure marks it as ignored" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, addsFailsAndHaltsTheRun, """suite "CalculatorSuite": SuiteCompleted""", "run ended stopped").end()
        consolidation.state.nodeNamed("divides").outcome shouldBe Some(NodeResultState.Ignored)
      }
    }

    "it has no closing event in a run that completed" should {
      "abort the run if its cause is no closing event" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, addsSucceedsAndPopsLeftOpen, """suite "CalculatorSuite": SuiteCompleted""", runCompletes).end()
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe Some(NodeResultState.Aborted(AbortCause.NodeNotClosed))
      }
      "not abort the run if its cause is suite aborted around" in {
        val consolidation = started()
        runOfCoreGiven(
          consolidation,
          calculatorStructure,
          """|suite "CalculatorSuite": SuiteStarting
             |test "pops": TestStarting
             |suite "CalculatorSuite": SuiteAborted(message: "database unreachable")""",
          runCompletes
        ).end()
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe None
      }
      "not abort the run if its cause is never opened" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, calculatorStructure, """test "adds": TestStarting""", """test "adds": TestSucceeded""", runCompletes).end()
        consolidation.state.onlyRunOfCoreTest.outcome shouldBe None
      }
    }
  }
}
