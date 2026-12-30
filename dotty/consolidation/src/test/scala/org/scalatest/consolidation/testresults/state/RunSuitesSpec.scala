package org.scalatest.consolidation.testresults.state

import java.time.Duration
import org.scalatest.consolidation.WorkerResultEntry
import org.scalatest.consolidation.testresults.state.NodeResultState.AbortCause
import org.scalatest.events.LineInFile
import org.scalatest.events.TestClassName
import org.scalatest.events.TopOfClass
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class RunSuitesSpec extends AnyWordSpec with should.Matchers with RunTrees {

  private val rowSuiteStarted: String =
    """|structure
       |  suite "RowSuite", class "samples.RowSuite"
       |    test "adds", label "- adds"
       |suite "RowSuite": SuiteStarting(timeStamp: 100)"""

  private val runAbortedAt175: String =
    """|run: RunAborted(message: "out of memory", timeStamp: 175)
       |run ended aborted"""

  private def classNamesOfTopLevelSuitesGiven(notations: String*): Vector[TestClassName] =
    stateOfEndedRunGiven(notations*).onlyRunOfCoreTest.suites.map(_.className)

  private val ledgerSuiteOfAnotherClass: String =
    """|structure
       |  suite "samples.LedgerSuite", class "samples.AuditSuite"
       |suite "samples.LedgerSuite": SuiteStarting
       |suite "samples.LedgerSuite": SuiteCompleted"""

  private val startOnLedgerSuite: String = """test class "samples.LedgerSuite" starting"""

  private val namesLedgerSuite: WorkerResultEntry = WorkerResultEntry(TestClassName("samples.LedgerSuite"), "SuiteSelector")

  private def failureMessageOf(node: ExecutionNode): Option[String] =
    node.outcome match {
      case Some(NodeResultState.Failed(_, throwable, _)) => throwable.flatMap(_.message)
      case _                                             => None
    }

  private def labelOf(node: ExecutionNode): String =
    node match {
      case test: TestState   => test.label
      case scope: ScopeState => scope.label
      case suite: SuiteState => fail(s"a suite has no label: ${suite.name}")
    }

  private val sameSuiteStructures: String =
    """|structure
       |  suite "SameSuite", class "a.SameSuite"
       |    test "in a", label "- in a"
       |structure
       |  suite "SameSuite", class "b.SameSuite"
       |    test "in b", label "- in b""""

  private val sameSuiteRegisteredSecondRuns: String =
    """|suite "SameSuite" #2: SuiteStarting
       |test "in b": TestStarting
       |test "in b": TestSucceeded
       |suite "SameSuite" #2: SuiteCompleted"""

  private val flakyFailsThenSucceeds: String =
    """|structure
       |  suite "RetrySuite", class "samples.RetrySuite"
       |    test "flaky", label "- flaky"
       |    test "steady", label "- steady"
       |suite "RetrySuite": SuiteStarting
       |test "flaky": TestStarting
       |test "flaky": InfoProvided(message: "first try")
       |test "flaky": TestFailed(throwable: java.lang.IllegalStateException "not yet")
       |test "steady": TestStarting
       |test "steady": TestSucceeded
       |test "flaky" execution 2: TestStarting
       |test "flaky" execution 2: InfoProvided(message: "second try")
       |test "flaky" execution 2: TestSucceeded
       |suite "RetrySuite": SuiteCompleted"""

  private val stackScopeRanTwiceAroundQueueScope: String =
    """|structure
       |  suite "TwiceFunSpec", class "samples.TwiceFunSpec"
       |    scope "A Stack", label "A Stack"
       |      test "pops", label "- pops"
       |    scope "A Queue", label "A Queue"
       |      test "polls", label "- polls"
       |suite "TwiceFunSpec": SuiteStarting
       |scope "A Stack": ScopeOpened
       |test "pops": TestStarting
       |test "pops": TestFailed(throwable: java.lang.IllegalStateException "not empty")
       |scope "A Stack": ScopeClosed
       |scope "A Queue": ScopeOpened
       |test "polls": TestStarting
       |test "polls": TestSucceeded
       |scope "A Queue": ScopeClosed
       |scope "A Stack" execution 2: ScopeOpened
       |test "pops" execution 2: TestStarting
       |test "pops" execution 2: TestSucceeded
       |scope "A Stack" execution 2: ScopeClosed
       |suite "TwiceFunSpec": SuiteCompleted"""

  private val laterRegistrationReordersRelabelsAndMoves: String =
    """|structure
       |  suite "StackSpec", class "samples.StackSpec"
       |    scope "A Stack", label "A Stack"
       |      test "pops", label "- pops"
       |      test "peeks", label "- peeks"
       |    test "A Stack grows", label "- A Stack grows"
       |suite "StackSpec": SuiteStarting
       |scope "A Stack": ScopeOpened
       |test "pops": TestStarting
       |test "pops": TestFailed(throwable: java.lang.IllegalStateException "not empty")
       |test "peeks": TestStarting
       |test "peeks": TestSucceeded
       |scope "A Stack": ScopeClosed
       |structure
       |  suite "StackSpec", class "samples.StackSpec"
       |    scope "A Stack", label "A Stack"
       |      test "grows", label "- grows"
       |      test "peeks", label "- peeks"
       |      test "pops", label "- must pop"
       |scope "A Stack" execution 2: ScopeOpened
       |test "grows": TestStarting
       |test "grows": TestSucceeded
       |test "pops" execution 2: TestStarting
       |test "pops" execution 2: TestSucceeded
       |scope "A Stack" execution 2: ScopeClosed
       |suite "StackSpec": SuiteCompleted"""

  private val laterRegistrationDropsATestThatRanAndAddsOne: String =
    """|structure
       |  suite "ShrinkFunSpec", class "samples.ShrinkFunSpec"
       |    scope "A Stack", label "A Stack"
       |      test "pops", label "- pops"
       |      test "is empty", label "- is empty"
       |suite "ShrinkFunSpec": SuiteStarting
       |scope "A Stack": ScopeOpened
       |test "pops": TestStarting
       |test "pops": TestSucceeded
       |test "is empty": TestStarting
       |test "is empty": TestSucceeded
       |scope "A Stack": ScopeClosed
       |structure
       |  suite "ShrinkFunSpec", class "samples.ShrinkFunSpec"
       |    scope "A Stack", label "A Stack"
       |      test "is empty", label "- is empty"
       |      test "peeks", label "- peeks"
       |suite "ShrinkFunSpec": SuiteCompleted"""

  private val laterRegistrationReplacesATestThatNeverStarted: String =
    """|structure
       |  suite "ConfigSpec", class "samples.ConfigSpec"
       |    scope "A config", label "A config"
       |      test "local", label "- local"
       |suite "ConfigSpec": SuiteStarting
       |structure
       |  suite "ConfigSpec", class "samples.ConfigSpec"
       |    scope "A config", label "A config"
       |      test "remote", label "- remote"
       |scope "A config": ScopeOpened
       |test "remote": TestStarting
       |test "remote": TestSucceeded
       |scope "A config": ScopeClosed
       |suite "ConfigSpec": SuiteCompleted"""

  private def nestingSuitesWhoseLaterRegistrationHolds(laterTests: String, testsRunAfterTheLaterRegistration: String): String =
    s"""|structure
        |  suite "NestingSuite", class "samples.NestingSuite"
        |    suite "FirstNestedSuite", class "samples.FirstNestedSuite"
        |    suite "SecondNestedSuite", class "samples.SecondNestedSuite"
        |    test "a", label "- a"
        |    test "b", label "- b"
        |suite "NestingSuite": SuiteStarting
        |test "a": TestStarting
        |test "a": TestSucceeded
        |structure
        |  suite "NestingSuite", class "samples.NestingSuite"
        |$laterTests
        |$testsRunAfterTheLaterRegistration
        |suite "FirstNestedSuite": SuiteStarting
        |suite "FirstNestedSuite": SuiteCompleted
        |suite "SecondNestedSuite": SuiteStarting
        |suite "SecondNestedSuite": SuiteCompleted
        |suite "NestingSuite": SuiteCompleted"""

  private val pairSuitesEachRunTheOthersTest: String =
    """|structure
       |  suite "PairSuites", class "samples.PairSuites"
       |    suite "ModeSuite", class "samples.ModeSuite"
       |      test "fast", label "- fast"
       |    suite "ModeSuite", class "samples.ModeSuite"
       |      test "slow", label "- slow"
       |suite "PairSuites": SuiteStarting
       |structure under suite "PairSuites"
       |  suite "ModeSuite" #1, class "samples.ModeSuite"
       |    test "slow", label "- slow"
       |test "slow" #2: TestStarting
       |test "slow" #2: TestSucceeded
       |structure under suite "PairSuites"
       |  suite "ModeSuite" #2, class "samples.ModeSuite"
       |    test "fast", label "- fast"
       |test "fast" #2: TestStarting
       |test "fast" #2: TestSucceeded
       |suite "PairSuites": SuiteCompleted"""

  private val twinSuitesRunAtOnePlace: String =
    """|structure
       |  suite "TwinSuites", class "samples.TwinSuites"
       |    suite "InnerSuite", class "samples.InnerSuite"
       |      scope "A Stack", label "A Stack"
       |        test "pops", label "- pops"
       |    suite "InnerSuite", class "samples.InnerSuite"
       |      scope "A Stack", label "A Stack"
       |        test "pops", label "- pops"
       |suite "TwinSuites": SuiteStarting
       |suite "InnerSuite" #1: SuiteStarting
       |scope "A Stack" #1: ScopeOpened
       |test "pops" #1: TestStarting
       |test "pops" #1: TestSucceeded
       |scope "A Stack" #1: ScopeClosed
       |suite "InnerSuite" #1: SuiteCompleted
       |suite "TwinSuites": SuiteCompleted"""

  private val innerSuiteRegisteredAtTheTopLevel: String =
    """|structure
       |  suite "InnerSuite", class "samples.InnerSuite"
       |    scope "A Stack", label "A Stack"
       |      test "pops", label "- pops""""

  private val unevenSuitesRunAtOnePlace: String =
    """|structure
       |  suite "UnevenSuites", class "samples.UnevenSuites"
       |    suite "InnerSuite", class "samples.InnerSuite"
       |      test "pops", label "- pops"
       |    suite "InnerSuite", class "samples.InnerSuite"
       |      test "pops", label "- pops"
       |      test "peeks", label "- peeks"
       |suite "UnevenSuites": SuiteStarting
       |suite "InnerSuite" #1: SuiteStarting
       |test "pops" #1: TestStarting
       |test "pops" #1: TestSucceeded
       |suite "InnerSuite" #1: SuiteCompleted
       |suite "UnevenSuites": SuiteCompleted"""

  "A test" when {

    "given only a TestIgnored" should {
      "end at the TestIgnored's time, with no start time" in {
        val state = stateOfOpenRunGiven(rowSuiteStarted, """test "adds": TestIgnored(threadName: "pool-1", timeStamp: 140)""")
        state.nodeNamed("adds").duration shouldBe TimeRange(None, at(140L))
      }
      "take its thread from the TestIgnored" in {
        val state = stateOfOpenRunGiven(rowSuiteStarted, """test "adds": TestIgnored(threadName: "pool-1", timeStamp: 140)""")
        state.nodeNamed("adds").threadName shouldBe Some("pool-1")
      }
    }

    "given a TestStarting, then the SuiteAborted of the DistributedTestRunnerSuite running it" should {
      "start at the TestStarting's time and end at the SuiteAborted's" in {
        val state = stateOfOpenRunGiven(
          rowSuiteStarted,
          """|test "adds": TestStarting(timeStamp: 120)
             |test "adds": SuiteAborted(message: "no fixture", timeStamp: 140)"""
        )
        state.nodeNamed("adds").duration shouldBe TimeRange(at(120L), at(140L))
      }
    }

    "open with its suite when the run aborts, in a run that ended" should {
      "end at the RunAborted's time" in {
        val state = stateOfEndedRunGiven(rowSuiteStarted, """test "adds": TestStarting(timeStamp: 120)""", runAbortedAt175)
        state.nodeNamed("adds").duration shouldBe TimeRange(at(120L), at(175L))
      }
    }

    "open as its suite aborts, and the run aborts later, in a run that ended" should {
      "end at the SuiteAborted's time" in {
        val state = stateOfEndedRunGiven(
          rowSuiteStarted,
          """|test "adds": TestStarting(timeStamp: 120)
             |suite "RowSuite": SuiteAborted(message: "boom", timeStamp: 150)""",
          runAbortedAt175
        )
        state.nodeNamed("adds").duration shouldBe TimeRange(at(120L), at(150L))
      }
    }

    "open when the run aborts, in a run whose module ended before it" should {
      "end at the RunAborted's time" in {
        val consolidation = started()
        runOfCoreGiven(consolidation, rowSuiteStarted, """test "adds": TestStarting(timeStamp: 120)""", runAbortedAt175)
        consolidation.module(core).end()
        consolidation.state.nodeNamed("adds").duration shouldBe TimeRange(at(120L), at(175L))
      }
    }

    "given a TestStarting and a TestSucceeded" should {
      "take its reported duration from the TestSucceeded and its thread and location from the TestStarting" in {
        val state = stateOfOpenRunGiven(
          rowSuiteStarted,
          """|test "adds": TestStarting(location: TopOfClass("samples.RowSuite"), threadName: "pool-1")
             |test "adds": TestSucceeded(duration: 5, location: TopOfClass("samples.Other"), threadName: "pool-2")"""
        )
        state.nodeNamed("adds") match {
          case adds: TestState => (adds.reportedDuration, adds.threadName, adds.location) shouldBe
              ((Some(Duration.ofMillis(5L)), Some("pool-1"), Some(TopOfClass("samples.RowSuite"))))
          case other           => fail(s"expected adds to be a test, but it is $other")
        }
      }
    }

    "whose TestStarting's location is SeeStackDepthException" should {
      "take its location from its closing event" in {
        val state = stateOfOpenRunGiven(
          rowSuiteStarted,
          """|test "adds": TestStarting(location: SeeStackDepthException)
             |test "adds": TestFailed(location: LineInFile(12, "RowSuite.scala", None))"""
        )
        state.nodeNamed("adds") match {
          case adds: TestState => adds.location shouldBe Some(LineInFile(12, "RowSuite.scala", None))
          case other           => fail(s"expected adds to be a test, but it is $other")
        }
      }
    }
  }

  "A suite" when {

    "started in a run that completed with neither its SuiteCompleted nor a RunAborted" should {
      "have no end time" in {
        stateOfEndedRunGiven(rowSuiteStarted, runCompletes).nodeNamed("RowSuite").duration shouldBe TimeRange(at(100L), None)
      }
    }

    "given a SuiteStarting and a SuiteCompleted" should {
      "take its reported duration from the SuiteCompleted and its thread from the SuiteStarting" in {
        val state = stateOfOpenRunGiven(
          calculatorStructure,
          """|suite "CalculatorSuite": SuiteStarting(threadName: "main")
             |suite "CalculatorSuite": SuiteCompleted(duration: 30, threadName: "pool-1")"""
        )
        val calculator = state.nodeNamed("CalculatorSuite")
        (calculator.reportedDuration, calculator.threadName) shouldBe ((Some(Duration.ofMillis(30L)), Some("main")))
      }
    }

    "aborted with no node below it executed" should {
      "be collapsed" in {
        val state = stateOfEndedRunGiven(calculatorStructure, """suite "CalculatorSuite": SuiteStarting""", """suite "CalculatorSuite": SuiteAborted(message: "boom")""")
        state.nodeNamed("CalculatorSuite").isCollapsed shouldBe true
      }
    }

    "aborted after a test below it ran" should {
      "not be collapsed" in {
        val state = stateOfEndedRunGiven(
          calculatorStructure,
          """|suite "CalculatorSuite": SuiteStarting
             |test "adds": TestStarting
             |test "adds": TestSucceeded
             |suite "CalculatorSuite": SuiteAborted(message: "boom")"""
        )
        state.nodeNamed("CalculatorSuite").isCollapsed shouldBe false
      }
    }
  }

  "A scope" when {

    "given a ScopeOpened and a ScopeClosed" should {
      "report the time between them as its duration, and have no thread" in {
        val state = stateOfOpenRunGiven(
          """|structure
             |  suite "StackSpec", class "samples.StackSpec"
             |    scope "A stack", label "A stack"
             |      test "pops", label "- pops"
             |suite "StackSpec": SuiteStarting
             |scope "A stack": ScopeOpened(timeStamp: 100)
             |scope "A stack": ScopeClosed(timeStamp: 130)"""
        )
        val stack = state.nodeNamed("A stack")
        (stack.reportedDuration, stack.threadName) shouldBe ((Some(Duration.ofMillis(30L)), None))
      }
      "take its location from the ScopeOpened" in {
        val state = stateOfOpenRunGiven(
          """|structure
             |  suite "StackSpec", class "samples.StackSpec"
             |    scope "A stack", label "A stack"
             |      test "pops", label "- pops"
             |suite "StackSpec": SuiteStarting
             |scope "A stack": ScopeOpened(location: TopOfClass("samples.StackSpec"))
             |scope "A stack": ScopeClosed(location: TopOfClass("samples.Other"))"""
        )
        state.nodeNamed("A stack") match {
          case stack: ScopeState => stack.location shouldBe Some(TopOfClass("samples.StackSpec"))
          case other             => fail(s"expected A stack to be a scope, but it is $other")
        }
      }
    }

    "closed by a ScopePending" should {
      "end at the ScopePending's time" in {
        val state = stateOfOpenRunGiven(
          """|structure
             |  suite "StackSpec", class "samples.StackSpec"
             |    scope "A stack", label "A stack"
             |      test "pops", label "- pops"
             |suite "StackSpec": SuiteStarting
             |scope "A stack": ScopeOpened(timeStamp: 100)
             |scope "A stack": ScopePending(timeStamp: 104)"""
        )
        state.nodeNamed("A stack").duration shouldBe TimeRange(at(100L), at(104L))
      }
    }
  }

  "A run's top-level suites" when {

    "two share a name and never started" should {
      "be in the order the structures first held them" in {
        classNamesOfTopLevelSuitesGiven(
          """|structure
             |  suite "Same", class "samples.Second"
             |structure
             |  suite "Same", class "samples.First"""",
          runCompletes
        ) shouldBe Vector(TestClassName("samples.Second"), TestClassName("samples.First"))
      }
    }

    "two share a name and the one registered second started first" should {
      "be in the order they started" in {
        classNamesOfTopLevelSuitesGiven(
          sameSuiteStructures,
          sameSuiteRegisteredSecondRuns,
          """|suite "SameSuite" #1: SuiteStarting
             |test "in a": TestStarting
             |test "in a": TestSucceeded
             |suite "SameSuite" #1: SuiteCompleted""",
          runCompletes
        ) shouldBe Vector(TestClassName("b.SameSuite"), TestClassName("a.SameSuite"))
      }
    }

    "a suite ran, then a suite of its name, then the first suite again" should {
      "keep the first suite's executions apart, in the order they started" in {
        classNamesOfTopLevelSuitesGiven(
          sameSuiteStructures,
          """|suite "SameSuite" #1: SuiteStarting
             |test "in a": TestStarting
             |test "in a": TestSucceeded
             |suite "SameSuite" #1: SuiteCompleted""",
          sameSuiteRegisteredSecondRuns,
          """|suite "SameSuite" #1 execution 2: SuiteStarting
             |test "in a" execution 2: TestStarting
             |test "in a" execution 2: TestSucceeded
             |suite "SameSuite" #1 execution 2: SuiteCompleted""",
          runCompletes
        ) shouldBe Vector(TestClassName("a.SameSuite"), TestClassName("b.SameSuite"), TestClassName("a.SameSuite"))
      }
    }

    "two share a name and only the one registered second started" should {
      "put the suite that started first" in {
        classNamesOfTopLevelSuitesGiven(sameSuiteStructures, sameSuiteRegisteredSecondRuns, runCompletes) shouldBe
          Vector(TestClassName("b.SameSuite"), TestClassName("a.SameSuite"))
      }
    }
  }

  "A test class that a run started on, and did not build a top-level suite from" should {
    "have no outcome while the run is open" in {
      stateOfOpenRunGiven(startOnLedgerSuite).nodeNamed("samples.LedgerSuite").outcome shouldBe None
    }
    "be aborted with cause incomplete, even if the run had halted on a failure" in {
      stateOfEndedRunGiven(startOnLedgerSuite, "run halted on failure", "run ended stopped").nodeNamed("samples.LedgerSuite").outcome shouldBe
        Some(NodeResultState.Aborted(AbortCause.Incomplete))
    }
    "be aborted with cause incomplete if the run's module ended before the run did" in {
      val consolidation = started()
      runOfCoreGiven(consolidation, startOnLedgerSuite)
      consolidation.module(core).end()
      consolidation.state.nodeNamed("samples.LedgerSuite").outcome shouldBe Some(NodeResultState.Aborted(AbortCause.Incomplete))
    }
    "not abort a run that completed" in {
      stateOfEndedRunGiven(startOnLedgerSuite, runCompletes).onlyRunOfCoreTest.outcome shouldBe None
    }
    "fail the module of a run that completed" in {
      stateOfEndedRunGiven(startOnLedgerSuite, runCompletes).coreTest.failed shouldBe true
    }
    "end at the RunAborted's time, with no start time, in a run that aborted" in {
      stateOfEndedRunGiven(startOnLedgerSuite, runAbortedAt175).nodeNamed("samples.LedgerSuite").duration shouldBe TimeRange(None, at(175L))
    }
    "come after a suite of the same name that started before the run started on the test class" in {
      classNamesOfTopLevelSuitesGiven(ledgerSuiteOfAnotherClass, startOnLedgerSuite) shouldBe
        Vector(TestClassName("samples.AuditSuite"), TestClassName("samples.LedgerSuite"))
    }
    "come before a suite of the same name that started after the run started on the test class" in {
      classNamesOfTopLevelSuitesGiven(startOnLedgerSuite, ledgerSuiteOfAnotherClass) shouldBe
        Vector(TestClassName("samples.LedgerSuite"), TestClassName("samples.AuditSuite"))
    }
    "be shown once if the run started on it twice" in {
      stateOfEndedRunGiven(startOnLedgerSuite, startOnLedgerSuite).outline shouldBe Vector("samples.LedgerSuite")
    }
    "be shown at the top level even if it is also a nested suite of the run" in {
      stateOfEndedRunGiven(twinSuitesRunAtOnePlace, """test class "samples.InnerSuite" starting""").outline shouldBe
        Vector("TwinSuites", "  InnerSuite", "    A Stack", "      pops", "samples.InnerSuite")
    }
  }

  "A test class that the worker's result names, if its run's test event log is lost and does not show a top-level suite built from the class" should {
    "come after every other suite of the same name, even one that never started, if the log does not show that the run started on it" in {
      stateOfRunWithLostLogGiven(
        ledgerSuiteOfAnotherClass,
        """|structure
           |  suite "samples.LedgerSuite", class "samples.OrderSuite""""
      )(namesLedgerSuite).onlyRunOfCoreTest.suites.map(_.className) shouldBe
        Vector("samples.AuditSuite", "samples.OrderSuite", "samples.LedgerSuite").map(TestClassName(_))
    }
    "be shown once, before a suite of the same name that started later, if the log shows that the run started on it" in {
      stateOfRunWithLostLogGiven(startOnLedgerSuite, ledgerSuiteOfAnotherClass)(namesLedgerSuite).onlyRunOfCoreTest.suites.map(_.className) shouldBe
        Vector("samples.LedgerSuite", "samples.AuditSuite").map(TestClassName(_))
    }
  }

  "A test that only the worker's result names, in a run whose test event log is lost" should {
    "make the scope that contains it incomplete" in {
      stateOfRunWithLostLogGiven(innerSuiteRegisteredAtTheTopLevel)(WorkerResultEntry(TestClassName("samples.InnerSuite"), "A Stack pops"))
        .nodeNamed("A Stack").outcome shouldBe Some(NodeResultState.Aborted(AbortCause.Incomplete))
    }
    "be shown even if the log shows a test with the same name and suite ID running at another place" in {
      stateOfRunWithLostLogGiven(twinSuitesRunAtOnePlace)(WorkerResultEntry(TestClassName("samples.TwinSuites"), "samples.InnerSuite.A Stack pops")).outline shouldBe
        Vector("TwinSuites", "  InnerSuite", "    A Stack", "      pops", "  InnerSuite", "    A Stack", "      pops")
    }
    "leave out a test that never ran and has the same name and suite ID at another place" in {
      stateOfRunWithLostLogGiven(
        """|structure
           |  suite "AuditSuites", class "samples.AuditSuites"
           |    suite "InnerSuite", class "samples.InnerSuite"
           |      test "pops", label "- pops"""",
        """|structure
           |  suite "LedgerSuites", class "samples.LedgerSuites"
           |    suite "InnerSuite", class "samples.InnerSuite"
           |      test "pops", label "- pops""""
      )(WorkerResultEntry(TestClassName("samples.LedgerSuites"), "samples.InnerSuite.pops")).outline shouldBe
        Vector("AuditSuites", "LedgerSuites", "  InnerSuite", "    pops")
    }
  }

  "A node's children" when {

    "declared out of name order and run out of declared order" should {
      "be in declared order" in {
        val state = stateOfEndedRunGiven(
          """|structure
             |  suite "OrderFunSpec", class "samples.OrderFunSpec"
             |    scope "B", label "B"
             |      test "z", label "- z"
             |      test "a", label "- a"
             |    scope "A", label "A"
             |      test "m", label "- m"
             |suite "OrderFunSpec": SuiteStarting
             |scope "B": ScopeOpened
             |test "a": TestStarting
             |test "a": TestSucceeded
             |test "z": TestStarting
             |test "z": TestSucceeded
             |scope "B": ScopeClosed
             |scope "A": ScopeOpened
             |test "m": TestStarting
             |test "m": TestSucceeded
             |scope "A": ScopeClosed
             |suite "OrderFunSpec": SuiteCompleted""",
          runCompletes
        )
        state.outline shouldBe Vector("OrderFunSpec", "  B", "    z", "    a", "  A", "    m")
      }
    }

    "suites that a test ran in descending order by name" should {
      "be in ascending lexicographic order by name" in {
        val state = stateOfEndedRunGiven(
          """|structure
             |  suite "OuterSuite", class "samples.OuterSuite"
             |    test "uses helpers", label "- uses helpers"
             |suite "OuterSuite": SuiteStarting
             |test "uses helpers": TestStarting
             |structure under test "uses helpers"
             |  suite "ZetaHelper", class "a.ZetaHelper"
             |    test "zeta", label "- zeta"
             |test "zeta": TestStarting
             |test "zeta": TestSucceeded
             |structure under test "uses helpers"
             |  suite "AlphaHelper", class "z.AlphaHelper"
             |    test "alpha", label "- alpha"
             |test "alpha": TestStarting
             |test "alpha": TestSucceeded
             |test "uses helpers": TestSucceeded
             |suite "OuterSuite": SuiteCompleted""",
          runCompletes
        )
        state.outline shouldBe Vector("OuterSuite", "  uses helpers", "    AlphaHelper", "      alpha", "    ZetaHelper", "      zeta")
      }
    }

    "suites that a suite ran without declaring them, before its declared children" should {
      "follow its declared children, in ascending lexicographic order by name" in {
        val state = stateOfEndedRunGiven(
          """|structure
             |  suite "OuterSuites", class "samples.OuterSuites"
             |    suite "DeclaredSuite", class "samples.DeclaredSuite"
             |      test "declared", label "- declared"
             |    test "own", label "- own"
             |suite "OuterSuites": SuiteStarting
             |structure under suite "OuterSuites"
             |  suite "ZetaSuite", class "a.ZetaSuite"
             |    test "zeta", label "- zeta"
             |test "zeta": TestStarting
             |test "zeta": TestSucceeded
             |structure under suite "OuterSuites"
             |  suite "AlphaSuite", class "z.AlphaSuite"
             |    test "alpha", label "- alpha"
             |test "alpha": TestStarting
             |test "alpha": TestSucceeded
             |test "declared": TestStarting
             |test "declared": TestSucceeded
             |test "own": TestStarting
             |test "own": TestSucceeded
             |suite "OuterSuites": SuiteCompleted""",
          runCompletes
        )
        state.nodeNamed("OuterSuites").children.map(_.name) shouldBe Vector("DeclaredSuite", "own", "AlphaSuite", "ZetaSuite")
      }
    }

    "two scopes that share a name each ran a test" should {
      "keep the scopes apart, each holding its own test" in {
        val state = stateOfEndedRunGiven(
          """|structure
             |  suite "DupFunSpec", class "samples.DupFunSpec"
             |    scope "A Stack", label "A Stack"
             |      test "is empty", label "- is empty"
             |    scope "A Stack", label "A Stack"
             |      test "pops", label "- pops"
             |suite "DupFunSpec": SuiteStarting
             |scope "A Stack" #1: ScopeOpened
             |test "is empty": TestStarting
             |test "is empty": TestSucceeded
             |scope "A Stack" #1: ScopeClosed
             |scope "A Stack" #2: ScopeOpened
             |test "pops": TestStarting
             |test "pops": TestSucceeded
             |scope "A Stack" #2: ScopeClosed
             |suite "DupFunSpec": SuiteCompleted""",
          runCompletes
        )
        state.outline shouldBe Vector("DupFunSpec", "  A Stack", "    is empty", "  A Stack", "    pops")
      }
    }

    "a nested suite ran twice in one run of its parent, before the second nested suite" should {
      "place its second run directly after the last sibling sharing its suite ID" in {
        val state = stateOfEndedRunGiven(
          """|structure
             |  suite "OuterSuites", class "samples.OuterSuites"
             |    suite "Inner1Suite", class "samples.Inner1Suite"
             |      test "inner one", label "- inner one"
             |      test "inner more", label "- inner more"
             |    suite "Inner2Suite", class "samples.Inner2Suite"
             |      test "inner two", label "- inner two"
             |suite "OuterSuites": SuiteStarting
             |test "inner one" #1: TestStarting
             |test "inner one" #1: TestSucceeded
             |test "inner more": TestStarting
             |test "inner more": TestSucceeded
             |structure under suite "OuterSuites"
             |  suite "Inner1Suite" #2, class "samples.Inner1Suite"
             |    test "inner one", label "- inner one"
             |test "inner one" #2: TestStarting
             |test "inner one" #2: TestSucceeded
             |test "inner two": TestStarting
             |test "inner two": TestSucceeded
             |suite "OuterSuites": SuiteCompleted""",
          runCompletes
        )
        state.outline shouldBe
          Vector("OuterSuites", "  Inner1Suite", "    inner one", "    inner more", "  Inner1Suite", "    inner one", "  Inner2Suite", "    inner two")
      }
    }

    "a suite has nested suites, and a later registration replaces a test that ran" should {
      "be the nested suites, then the replacing test, then the replaced test, then the rest" in {
        val state = stateOfEndedRunGiven(
          nestingSuitesWhoseLaterRegistrationHolds(
            """|    test "c", label "- c"
               |    test "b", label "- b"""".stripMargin,
            """|test "b": TestStarting
               |test "b": TestSucceeded""".stripMargin
          ),
          runCompletes
        )
        state.nodeNamed("NestingSuite").children.map(_.name) shouldBe Vector("FirstNestedSuite", "SecondNestedSuite", "c", "a", "b")
      }
    }

    "a suite has nested suites, and every registration holds the same tests" should {
      "be the nested suites, then the tests in declared order" in {
        val state = stateOfEndedRunGiven(
          nestingSuitesWhoseLaterRegistrationHolds(
            """|    test "a", label "- a"
               |    test "b", label "- b"""".stripMargin,
            """|test "b": TestStarting
               |test "b": TestSucceeded""".stripMargin
          ),
          runCompletes
        )
        state.nodeNamed("NestingSuite").children.map(_.name) shouldBe Vector("FirstNestedSuite", "SecondNestedSuite", "a", "b")
      }
    }
  }

  "A node that ran more than once" when {

    "a test that failed, then succeeded when run again" should {
      "give the failure to the failed execution alone" in {
        stateOfEndedRunGiven(flakyFailsThenSucceeds, runCompletes).nodesNamed("flaky").map(failureMessageOf) shouldBe Vector(Some("not yet"), None)
      }
      "give each execution its own messages" in {
        stateOfEndedRunGiven(flakyFailsThenSucceeds, runCompletes).nodesNamed("flaky").map(_.messages.map(_.message.text)) shouldBe
          Vector(Vector("first try"), Vector("second try"))
      }
      "place both executions together at its declared position, in the order they started" in {
        stateOfEndedRunGiven(flakyFailsThenSucceeds, runCompletes).nodeNamed("RetrySuite").children.map(_.name) shouldBe Vector("flaky", "flaky", "steady")
      }
    }

    "a scope and its test that ran twice, either side of a sibling scope" should {
      "place both executions of the scope before the sibling" in {
        stateOfEndedRunGiven(stackScopeRanTwiceAroundQueueScope, runCompletes).outline shouldBe
          Vector("TwiceFunSpec", "  A Stack", "    pops", "  A Stack", "    pops", "  A Queue", "    polls")
      }
      "give each execution of the scope the test's execution that ran in it" in {
        stateOfEndedRunGiven(stackScopeRanTwiceAroundQueueScope, runCompletes).nodesNamed("A Stack").map(_.children.map(_.failed)) shouldBe
          Vector(Vector(true), Vector(false))
      }
    }

    "a scope opened twice before either execution of its test starts" should {
      "give each execution of the scope the test's execution its events name" in {
        val state = stateOfEndedRunGiven(
          """|structure
             |  suite "OverlapFunSpec", class "samples.OverlapFunSpec"
             |    scope "A Stack", label "A Stack"
             |      test "pops", label "- pops"
             |suite "OverlapFunSpec": SuiteStarting
             |scope "A Stack": ScopeOpened
             |scope "A Stack" execution 2: ScopeOpened
             |test "pops", in scope "A Stack" execution 1: TestStarting
             |test "pops" execution 2, in scope "A Stack" execution 2: TestStarting
             |test "pops" execution 2, in scope "A Stack" execution 2: TestSucceeded
             |test "pops", in scope "A Stack" execution 1: TestFailed(throwable: java.lang.IllegalStateException "not empty")
             |scope "A Stack" execution 2: ScopeClosed
             |scope "A Stack": ScopeClosed
             |suite "OverlapFunSpec": SuiteCompleted""",
          runCompletes
        )
        state.nodesNamed("A Stack").map(_.children.map(_.failed)) shouldBe Vector(Vector(true), Vector(false))
      }
    }

    "a scope that ran twice, one test running in both, one in the second only and one never" should {
      "hold in each execution the tests that ran in it, and the test that never started once, in the latest" in {
        val state = stateOfEndedRunGiven(
          """|structure
             |  suite "PartFunSpec", class "samples.PartFunSpec"
             |    scope "A Stack", label "A Stack"
             |      test "pops", label "- pops"
             |      test "peeks", label "- peeks"
             |      test "grows", label "- grows"
             |suite "PartFunSpec": SuiteStarting
             |scope "A Stack": ScopeOpened
             |test "pops": TestStarting
             |test "pops": TestSucceeded
             |scope "A Stack": ScopeClosed
             |scope "A Stack" execution 2: ScopeOpened
             |test "pops" execution 2: TestStarting
             |test "pops" execution 2: TestSucceeded
             |test "peeks": TestStarting
             |test "peeks": TestSucceeded
             |scope "A Stack" execution 2: ScopeClosed
             |suite "PartFunSpec": SuiteCompleted""",
          runCompletes
        )
        state.nodesNamed("A Stack").map(_.children.map(_.name)) shouldBe Vector(Vector("pops"), Vector("pops", "peeks", "grows"))
      }
    }

    "a test that ran a helper suite in each of its two executions" should {
      "hold the helper suite under each execution, with the helper's execution that ran in it" in {
        val state = stateOfEndedRunGiven(
          """|structure
             |  suite "OuterSuite", class "samples.OuterSuite"
             |    test "flaky", label "- flaky"
             |suite "OuterSuite": SuiteStarting
             |test "flaky": TestStarting
             |structure under test "flaky"
             |  suite "HelperSuite", class "samples.HelperSuite"
             |    scope "A helper", label "A helper"
             |      test "helps", label "- helps"
             |scope "A helper": ScopeOpened
             |test "helps": TestStarting
             |test "helps": TestSucceeded
             |scope "A helper": ScopeClosed
             |test "flaky": TestFailed
             |test "flaky" execution 2: TestStarting
             |scope "A helper" execution 2, in suite "HelperSuite" execution 2: ScopeOpened
             |test "helps" execution 2: TestStarting
             |test "helps" execution 2: TestSucceeded
             |scope "A helper" execution 2: ScopeClosed
             |test "flaky" execution 2: TestSucceeded
             |suite "OuterSuite": SuiteCompleted""",
          runCompletes
        )
        state.outline shouldBe Vector(
          "OuterSuite",
          "  flaky",
          "    HelperSuite",
          "      A helper",
          "        helps",
          "  flaky",
          "    HelperSuite",
          "      A helper",
          "        helps"
        )
      }
    }

    "a test that ran a helper suite twice in one execution" should {
      "hold an execution of the helper suite for each, in the order they started" in {
        val state = stateOfEndedRunGiven(
          """|structure
             |  suite "OuterSuite", class "samples.OuterSuite"
             |    test "uses a helper", label "- uses a helper"
             |suite "OuterSuite": SuiteStarting
             |test "uses a helper": TestStarting
             |structure under test "uses a helper"
             |  suite "HelperSuite", class "samples.HelperSuite"
             |    scope "A helper", label "A helper"
             |      test "helps", label "- helps"
             |scope "A helper": ScopeOpened
             |test "helps": TestStarting
             |test "helps": TestSucceeded
             |scope "A helper": ScopeClosed
             |scope "A helper" execution 2, in suite "HelperSuite" execution 2: ScopeOpened
             |test "helps" execution 2: TestStarting
             |test "helps" execution 2: TestSucceeded
             |scope "A helper" execution 2: ScopeClosed
             |test "uses a helper": TestSucceeded
             |suite "OuterSuite": SuiteCompleted""",
          runCompletes
        )
        state.outline shouldBe Vector(
          "OuterSuite",
          "  uses a helper",
          "    HelperSuite",
          "      A helper",
          "        helps",
          "    HelperSuite",
          "      A helper",
          "        helps"
        )
      }
    }

    "two tests that each ran a helper suite of one class" should {
      "hold a helper suite under each test" in {
        val state = stateOfEndedRunGiven(
          """|structure
             |  suite "OuterSuite", class "samples.OuterSuite"
             |    test "first", label "- first"
             |    test "second", label "- second"
             |suite "OuterSuite": SuiteStarting
             |test "first": TestStarting
             |structure under test "first"
             |  suite "HelperSuite", class "samples.HelperSuite"
             |    scope "A helper", label "A helper"
             |      test "helps", label "- helps"
             |scope "A helper" #1: ScopeOpened
             |test "helps" #1: TestStarting
             |test "helps" #1: TestSucceeded
             |scope "A helper" #1: ScopeClosed
             |test "first": TestSucceeded
             |test "second": TestStarting
             |structure under test "second"
             |  suite "HelperSuite", class "samples.HelperSuite"
             |    scope "A helper", label "A helper"
             |      test "helps", label "- helps"
             |scope "A helper" #2: ScopeOpened
             |test "helps" #2: TestStarting
             |test "helps" #2: TestSucceeded
             |scope "A helper" #2: ScopeClosed
             |test "second": TestSucceeded
             |suite "OuterSuite": SuiteCompleted""",
          runCompletes
        )
        state.outline shouldBe Vector(
          "OuterSuite",
          "  first",
          "    HelperSuite",
          "      A helper",
          "        helps",
          "  second",
          "    HelperSuite",
          "      A helper",
          "        helps"
        )
      }
    }

    "a top-level suite that aborted after its test ran, then ran again and completed" should {
      "be two suites in the order they started, each with its own test and outcome" in {
        val state = stateOfEndedRunGiven(
          """|structure
             |  suite "TwiceSuite", class "samples.TwiceSuite"
             |    test "connects", label "- connects"
             |suite "TwiceSuite": SuiteStarting
             |test "connects": TestStarting
             |test "connects": TestSucceeded
             |suite "TwiceSuite": SuiteAborted(message: "database unreachable")
             |suite "TwiceSuite" execution 2: SuiteStarting
             |test "connects" execution 2: TestStarting
             |test "connects" execution 2: TestSucceeded
             |suite "TwiceSuite" execution 2: SuiteCompleted""",
          runCompletes
        )
        state.onlyRunOfCoreTest.suites.map(suite => (suite.children.map(_.name), suite.outcome)) shouldBe Vector(
          (Vector("connects"), Some(NodeResultState.Aborted(AbortCause.Reported(Some("database unreachable"), None)))),
          (Vector("connects"), None)
        )
      }
    }
  }

  "A suite that registers its scopes and tests more than once" when {

    "a later registration reorders a scope's tests, relabels one and moves one under the scope" should {
      "place every execution at the parent and position the last registration gives" in {
        stateOfEndedRunGiven(laterRegistrationReordersRelabelsAndMoves, runCompletes).outline shouldBe
          Vector("StackSpec", "  A Stack", "    peeks", "    pops", "  A Stack", "    grows", "    pops")
      }
      "give every execution the label the last registration gives" in {
        stateOfEndedRunGiven(laterRegistrationReordersRelabelsAndMoves, runCompletes).nodesNamed("pops").map(labelOf) shouldBe
          Vector("- must pop", "- must pop")
      }
    }

    "a later registration drops a test that ran, and adds one that never starts" should {
      "place the dropped test after the test now at its position, then the added test" in {
        stateOfEndedRunGiven(laterRegistrationDropsATestThatRanAndAddsOne, runCompletes).nodeNamed("A Stack").children.map(_.name) shouldBe
          Vector("is empty", "pops", "peeks")
      }
      "give the added test the outcome aborted, with cause not run" in {
        stateOfEndedRunGiven(laterRegistrationDropsATestThatRanAndAddsOne, runCompletes).nodeNamed("peeks").outcome shouldBe Some(NodeResultState.Aborted(AbortCause.NotRun))
      }
    }

    "a later registration drops a scope whose test ran" should {
      "place the dropped scope after the scope now at its position" in {
        val state = stateOfEndedRunGiven(
          """|structure
             |  suite "DropFunSpec", class "samples.DropFunSpec"
             |    scope "A Stack", label "A Stack"
             |      test "pops", label "- pops"
             |    scope "A Queue", label "A Queue"
             |      test "polls", label "- polls"
             |suite "DropFunSpec": SuiteStarting
             |scope "A Stack": ScopeOpened
             |test "pops": TestStarting
             |test "pops": TestSucceeded
             |scope "A Stack": ScopeClosed
             |structure
             |  suite "DropFunSpec", class "samples.DropFunSpec"
             |    scope "A Queue", label "A Queue"
             |      test "polls", label "- polls"
             |scope "A Queue": ScopeOpened
             |test "polls": TestStarting
             |test "polls": TestSucceeded
             |scope "A Queue": ScopeClosed
             |suite "DropFunSpec": SuiteCompleted""",
          runCompletes
        )
        state.outline shouldBe Vector("DropFunSpec", "  A Queue", "    polls", "  A Stack", "    pops")
      }
    }

    "a later registration replaces a test that never started with one that runs" should {
      "place the replaced test after the test the last registration holds" in {
        stateOfEndedRunGiven(laterRegistrationReplacesATestThatNeverStarted, runCompletes).nodeNamed("A config").children.map(_.name) shouldBe
          Vector("remote", "local")
      }
      "give the replaced test the outcome aborted, with cause not run" in {
        stateOfEndedRunGiven(laterRegistrationReplacesATestThatNeverStarted, runCompletes).nodeNamed("local").outcome shouldBe Some(NodeResultState.Aborted(AbortCause.NotRun))
      }
    }
  }

  "A registered test that ran at another place" when {

    "two sibling suites sharing a suite ID run in reverse order, each running the test the other registered" should {
      "leave in each suite only the test it ran" in {
        stateOfEndedRunGiven(pairSuitesEachRunTheOthersTest, runCompletes).outline shouldBe
          Vector("PairSuites", "  ModeSuite", "    slow", "  ModeSuite", "    fast")
      }
    }

    "a suite registered at two places runs at one" should {
      "leave out the suite at the other place" in {
        stateOfEndedRunGiven(twinSuitesRunAtOnePlace, runCompletes).outline shouldBe Vector("TwinSuites", "  InnerSuite", "    A Stack", "      pops")
      }
      "not abort the run that completed" in {
        stateOfEndedRunGiven(twinSuitesRunAtOnePlace, runCompletes).onlyRunOfCoreTest.outcome shouldBe None
      }
    }

    "a nested suite runs, and the run then starts on the nested suite's own test class but reports no event of that class" should {
      "also show the suite at the top level, without its test" in {
        stateOfEndedRunGiven(twinSuitesRunAtOnePlace, innerSuiteRegisteredAtTheTopLevel).outline shouldBe
          Vector("InnerSuite", "TwinSuites", "  InnerSuite", "    A Stack", "      pops")
      }
    }

    "a nested suite runs, the run then starts on the nested suite's own test class but halts on a failure before that class's suite starts" should {
      "leave out the suite at the top level" in {
        stateOfEndedRunGiven(twinSuitesRunAtOnePlace, innerSuiteRegisteredAtTheTopLevel, "run halted on failure", "run ended stopped").outline shouldBe
          Vector("TwinSuites", "  InnerSuite", "    A Stack", "      pops")
      }
    }

    "a suite registered at two places runs at one, and only the other place registers a further test" should {
      "keep the suite at the other place, holding only the test that never ran" in {
        stateOfEndedRunGiven(unevenSuitesRunAtOnePlace, runCompletes).outline shouldBe
          Vector("UnevenSuites", "  InnerSuite", "    pops", "  InnerSuite", "    peeks")
      }
      "give the suite at the other place the outcome aborted, with cause not run" in {
        stateOfEndedRunGiven(unevenSuitesRunAtOnePlace, runCompletes).nodesNamed("InnerSuite").map(_.outcome) shouldBe Vector(None, Some(NodeResultState.Aborted(AbortCause.NotRun)))
      }
    }
  }
}
