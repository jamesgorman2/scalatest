package org.scalatest.consolidation.testresults.state

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class RunReadSideSpec extends AnyWordSpec with should.Matchers with StateBuilders {

  private val adderStructure: String =
    """|structure
       |  suite "AdderSuite", class "samples.AdderSuite"
       |    test "adds", label "- adds""""

  private val adderSuiteStarts: String = """suite "AdderSuite": SuiteStarting"""

  private val adderSuiteCompletes: String = """suite "AdderSuite": SuiteCompleted"""

  private val addsSucceeds: String =
    """|suite "AdderSuite": SuiteStarting
       |test "adds": TestStarting
       |test "adds": TestSucceeded
       |suite "AdderSuite": SuiteCompleted"""

  private val addsSendsOnlyAMessage: Vector[String] =
    Vector(adderStructure, adderSuiteStarts, """test "adds": InfoProvided(message: "adding")""", adderSuiteCompletes, runCompletes)

  private def stateAfterEndedRunOf(notations: String*): ConsolidatedTestResultState = {
    val consolidation = started()
    runOfCoreGiven(consolidation, notations*).end()
    consolidation.state
  }

  private def stateWhileAddingRunOf(notations: String*): ConsolidatedTestResultState = {
    val consolidation = started()
    runOfCoreGiven(consolidation, notations*)
    consolidation.state
  }

  private def coreHasTestResultAfterRunsOf(runs: Vector[String]*): Boolean = {
    val consolidation = started()
    runs.foreach(run => runOfCoreGiven(consolidation, run*).end())
    consolidation.state.coreTest.hasTestResult
  }

  private def coreHasTestResultWhereAddsSent(addsEvents: String*): Boolean =
    coreHasTestResultAfterRunsOf((adderStructure +: adderSuiteStarts +: addsEvents.map(event => s"""test "adds": $event""") :+ adderSuiteCompletes :+ runCompletes).toVector)

  private val runReportingNoSuite: Vector[String] = Vector(runCompletes)

  private val runWithAddsSucceeded: Vector[String] = Vector(adderStructure, addsSucceeds, runCompletes)

  private val runWithOnlyAScope: Vector[String] = Vector(
    """|structure
       |  suite "CalculatorSuite", class "samples.CalculatorSuite"
       |    scope "A calculator", label "A calculator"
       |suite "CalculatorSuite": SuiteStarting
       |scope "A calculator": ScopeOpened
       |scope "A calculator": ScopeClosed
       |suite "CalculatorSuite": SuiteCompleted""",
    runCompletes
  )

  private val runWithNestedAdderSuiteNotRun: Vector[String] = Vector(
    """|structure
       |  suite "MathsSuites", class "samples.MathsSuites"
       |    suite "AdderSuite", class "samples.AdderSuite"
       |      test "adds", label "- adds"
       |suite "MathsSuites": SuiteStarting
       |suite "MathsSuites": SuiteCompleted""",
    runCompletes
  )

  "A run whose suites have not failed" should {
    "have failed where it reported that it aborted" in {
      stateAfterEndedRunOf(adderStructure, addsSucceeds, "run: RunAborted", "run ended aborted").onlyRunOfCoreTest.failed shouldBe true
    }
    "have failed where it reported that it stopped" in {
      stateAfterEndedRunOf(adderStructure, addsSucceeds, "run: RunStopped", "run ended stopped").onlyRunOfCoreTest.failed shouldBe true
    }
    "not have failed where it reported that it completed" in {
      stateAfterEndedRunOf(adderStructure, addsSucceeds, runCompletes).onlyRunOfCoreTest.failed shouldBe false
    }
  }

  "A run that has not ended" should {
    "fail itself, its module and the consolidation once a test has failed" in {
      val state = stateWhileAddingRunOf(adderStructure, adderSuiteStarts, """test "adds": TestStarting""", """test "adds": TestFailed""")
      Vector(state.onlyRunOfCoreTest.failed, state.coreTest.failed, state.failed) shouldBe Vector.fill(3)(true)
    }
    for (ending <- Vector("aborted", "stopped")) {
      s"have failed where its runEnded event records that it $ending, though its test succeeded" in {
        stateWhileAddingRunOf(adderStructure, addsSucceeds, s"run ended $ending").onlyRunOfCoreTest.failed shouldBe true
      }
    }
    "not have failed where a SuiteAborted names no node, as a DiscoverySuite's does" in {
      stateWhileAddingRunOf("run: SuiteAborted").onlyRunOfCoreTest.failed shouldBe false
    }
    "have a test result where a SuiteAborted names no node, as a DiscoverySuite's does" in {
      stateWhileAddingRunOf("run: SuiteAborted").onlyRunOfCoreTest.hasTestResult shouldBe true
    }
  }

  "A run that reported that it completed, whose only test sent only a message" should {
    "fail itself and its module" in {
      val state = stateAfterEndedRunOf(addsSendsOnlyAMessage*)
      (state.onlyRunOfCoreTest.failed, state.coreTest.failed) shouldBe ((true, true))
    }
    "have no test result" in {
      stateAfterEndedRunOf(addsSendsOnlyAMessage*).onlyRunOfCoreTest.hasTestResult shouldBe false
    }
  }

  "A run that reported that it stopped" should {
    "stay stopped where a test it opened has no closing event" in {
      stateAfterEndedRunOf(adderStructure, adderSuiteStarts, """test "adds": TestStarting""", "run ended stopped").onlyRunOfCoreTest.outcome shouldBe
        Some(NodeResultState.Stopped)
    }
    "stay stopped where its worker then ended without writing its result" in {
      val consolidation = started()
      val run = runOfCoreGiven(consolidation, adderStructure, addsSucceeds, "run: RunStopped", "run ended stopped")
      run.workerEnded(wroteResult = false)
      run.end()
      consolidation.state.onlyRunOfCoreTest.outcome shouldBe Some(NodeResultState.Stopped)
    }
  }

  "A module" should {
    for ((outcome, addsEvents) <- Vector(
      "failed"   -> Vector("TestStarting", "TestFailed"),
      "ignored"  -> Vector("TestIgnored"),
      "pending"  -> Vector("TestStarting", "TestPending"),
      "canceled" -> Vector("TestStarting", "TestCanceled")
    )) {
      s"have a test result where its run reports a test as $outcome" in {
        coreHasTestResultWhereAddsSent(addsEvents*) shouldBe true
      }
    }
    "have a test result where its run reports a suite as aborted" in {
      coreHasTestResultAfterRunsOf(Vector(adderStructure, adderSuiteStarts, """suite "AdderSuite": SuiteAborted""", runCompletes)) shouldBe true
    }
    "have no test result where its run's suite completed holding only a scope" in {
      coreHasTestResultAfterRunsOf(runWithOnlyAScope) shouldBe false
    }
    "have no test result where its run's suite did not run" in {
      coreHasTestResultAfterRunsOf(runWithNestedAdderSuiteNotRun) shouldBe false
    }
    "have no test result where its run reported no suite" in {
      coreHasTestResultAfterRunsOf(runReportingNoSuite) shouldBe false
    }
    "have no test result where its run aborted while a test was running" in {
      coreHasTestResultAfterRunsOf(Vector(adderStructure, adderSuiteStarts, """test "adds": TestStarting""", "run: RunAborted", "run ended aborted")) shouldBe false
    }
    "have no test result where it has no run, though another module has one" in {
      val consolidation = started()
      consolidation.module(core).start()
      val run = consolidation.module(api).addRun(None)
      runEventsOf(runWithAddsSucceeded*).foreach(run.add)
      val state = consolidation.state
      (state.coreTest.hasTestResult, state.moduleNamed(api).hasTestResult) shouldBe ((false, true))
    }
    "have no test result where one run reported no suite and another completed a suite holding only a scope" in {
      coreHasTestResultAfterRunsOf(runReportingNoSuite, runWithOnlyAScope) shouldBe false
    }
    "have a test result where a run that reported no suite is added before a run that reports a test as succeeded" in {
      coreHasTestResultAfterRunsOf(runReportingNoSuite, runWithAddsSucceeded) shouldBe true
    }
    "have a test result where a run that reported no suite is added after a run that reports a test as succeeded" in {
      coreHasTestResultAfterRunsOf(runWithAddsSucceeded, runReportingNoSuite) shouldBe true
    }
  }
}
