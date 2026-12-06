package org.scalatest.consolidation

import java.time.Instant
import org.scalatest.events.StructureNode
import org.scalatest.events.TestClassName
import org.scalatest.matchers.should
import org.scalatest.tools.DistributedTestRunnerSuite
import org.scalatest.wordspec.AnyWordSpec

final class TreeAssemblerSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns {

  private def topLevelSuitesBeforeTheEventStreamEndsFrom(eventLog: String): Vector[AssembledNode] =
    TreeAssembler.topLevelSuitesOf(recordedRunOf(eventLog))

  private val runEndingAbortedAt175: Vector[String] = Vector("""run: RunAborted(message: "out of memory", timeStamp: 175)""", "run ended aborted")

  private def nodesNamed(name: String, eventLog: String): Vector[AssembledNode] =
    topLevelSuitesFrom(eventLog).flatMap(_.withDescendants).filter(_.name == name)

  private def nodeNamed(name: String, eventLog: String): AssembledNode =
    nodesNamed(name, eventLog).headOption.getOrElse(fail(s"the assembled tree holds no node named $name"))

  private def outcomeOf(name: String, eventLog: String): Option[NodeOutcome] = nodeNamed(name, eventLog).execution.outcome

  private val stackSpecStructure: String =
    structureOf(
      "StackSpec",
      """
      scope "A stack", label "A stack"
        test "pushes", label "- pushes"
      """
    )

  private def stackSpecRunOf(events: String*): String = runEndingWith(Vector.empty, (stackSpecStructure +: events)*)

  private def completedStackSpecRunOf(events: String*): String = completedRunOf((stackSpecStructure +: events)*)

  private def abortsACompletedRun(name: String, eventLog: String): Boolean = nodeNamed(name, eventLog).execution.abortsACompletedRun

  private def outerSpecRunOfHelperSpecWhose(helperEvents: String*): String =
    s"""
    run started
    structure
      suite "OuterSpec", class "samples.OuterSpec"
        test "runs the helper", label "- runs the helper"
    suite "OuterSpec": SuiteStarting
    test "runs the helper": TestStarting
    structure under test "runs the helper"
      suite "HelperSpec", class "samples.HelperSpec"
        test "helps", label "- helps"
    ${helperEvents.mkString("\n    ")}
    test "runs the helper": TestSucceeded
    suite "OuterSpec": SuiteCompleted
    run ended completed
    """

  private def nodeOfRowSuiteRunNamed(name: String, runEnding: Seq[String], afterRowSuiteStarted: String*): AssembledNode =
    nodeNamed(name, runEndingWith(runEnding, eventLogOfStartedSuite("RowSuite", addsTest, afterRowSuiteStarted*)))

  "The tree assembler" when {

    "a test is open as its suite aborts, and the run aborts later" should {
      "end the test at the SuiteAborted's time" in {
        val adds = nodeOfRowSuiteRunNamed(
          "adds",
          runEndingAbortedAt175,
          """test "adds": TestStarting(timeStamp: 100)""",
          """suite "RowSuite": SuiteAborted(message: "boom", timeStamp: 150)"""
        )
        adds.execution.abortedAt shouldBe Some(Instant.ofEpochMilli(150L))
      }
    }

    "a test and its suite are open when the run aborts" should {
      "end the test at the RunAborted's time" in {
        val adds = nodeOfRowSuiteRunNamed(
          "adds",
          runEndingAbortedAt175,
          """test "adds": TestStarting(timeStamp: 100)"""
        )
        adds.execution.abortedAt shouldBe Some(Instant.ofEpochMilli(175L))
      }
    }

    "a suite started and its run completed with neither its SuiteCompleted nor a RunAborted" should {
      "give the suite no abort time" in {
        val suite = nodeOfRowSuiteRunNamed("RowSuite", completedRunEnding)
        suite.execution.abortedAt shouldBe None
      }
    }

    "two top-level suites of one name never started" should {
      "order them as their structures first held them" in {
        val suites = topLevelSuitesFrom(
          """
          run started
          structure
            suite "Same", class "samples.Second"
          structure
            suite "Same", class "samples.First"
          run ended completed
          """
        )
        suites.map(_.node).collect { case suite: StructureNode.Suite => suite.className } shouldBe
          Vector(TestClassName("samples.Second"), TestClassName("samples.First"))
      }
    }

    "a test failed, then succeeded when run again, each execution sending an info" should {
      val flakyExecutions = nodesNamed(
        "flaky",
        """
        run started
        structure
          suite "RetrySuite", class "samples.RetrySuite"
            test "flaky", label "- flaky"
        suite "RetrySuite": SuiteStarting
        test "flaky": TestStarting
        test "flaky": InfoProvided(message: "first try")
        test "flaky": TestFailed(throwable: java.lang.IllegalStateException "not yet")
        test "flaky" execution 2: TestStarting
        test "flaky" execution 2: InfoProvided(message: "second try")
        test "flaky" execution 2: TestSucceeded
        suite "RetrySuite": SuiteCompleted
        run ended completed
        """
      ).map(_.execution)
      "give the failure to the failed execution alone" in {
        flakyExecutions.map(_.ending.flatMap(_.throwable).flatMap(_.message)) shouldBe Vector(Some("not yet"), None)
      }
      "give each execution its own messages" in {
        flakyExecutions.map(_.messages.map(_.message.text)) shouldBe Vector(Vector("first try"), Vector("second try"))
      }
    }

    "a scope opened and has no closing event, in a run that does not finish" should {
      "abort the scope" in {
        val eventLog = stackSpecRunOf(
          """suite "StackSpec": SuiteStarting""",
          """scope "A stack": ScopeOpened""",
          """test "pushes": TestStarting""",
          """test "pushes": TestSucceeded"""
        )
        outcomeOf("A stack", eventLog) shouldBe Some(NodeOutcome.Aborted)
      }
    }

    "a scope ran without opening and has no closing event, in a run that does not finish" should {
      "abort the scope" in {
        val eventLog = stackSpecRunOf("""suite "StackSpec": SuiteStarting""", """test "pushes": TestStarting""", """test "pushes": TestSucceeded""")
        outcomeOf("A stack", eventLog) shouldBe Some(NodeOutcome.Aborted)
      }
    }

    "a suite opened and has no closing event, in a run that does not finish" should {
      "abort the suite" in {
        outcomeOf("StackSpec", stackSpecRunOf("""suite "StackSpec": SuiteStarting""")) shouldBe Some(NodeOutcome.Aborted)
      }
    }

    "a suite ran without opening and has no closing event, in a run that does not finish" should {
      "abort the suite" in {
        val eventLog = stackSpecRunOf("""test "pushes": TestStarting""", """test "pushes": TestSucceeded""")
        outcomeOf("StackSpec", eventLog) shouldBe Some(NodeOutcome.Aborted)
      }
    }

    "a test ran without starting and has no closing event, in a run that does not finish" should {
      "abort the test" in {
        val eventLog = stackSpecRunOf("""suite "StackSpec": SuiteStarting""", """test "pushes": InfoProvided(message: "pushing 3")""")
        outcomeOf("pushes", eventLog) shouldBe Some(NodeOutcome.Aborted)
      }
    }

    "a test started and has no closing event, in a run that aborted" should {
      "abort the test" in {
        val eventLog = stackSpecRunOf("""suite "StackSpec": SuiteStarting""", """test "pushes": TestStarting""", "run: RunAborted", "run ended aborted")
        outcomeOf("pushes", eventLog) shouldBe Some(NodeOutcome.Aborted)
      }
    }

    "a test ran without starting and has no closing event, in a run that stopped" should {
      "abort the test" in {
        val eventLog = stackSpecRunOf(
          """suite "StackSpec": SuiteStarting""",
          """test "pushes": InfoProvided(message: "pushing 3")""",
          """suite "StackSpec": SuiteCompleted""",
          "run: RunStopped",
          "run ended stopped"
        )
        outcomeOf("pushes", eventLog) shouldBe Some(NodeOutcome.Aborted)
      }
    }

    "a DistributedTestRunnerSuite ran and has no closing event" should {
      "give it no outcome" in {
        val eventLog =
          s"""
          run started
          structure
            suite "DistributedTestRunnerSuite", class "${classOf[DistributedTestRunnerSuite].getName}"
              test "pushes", label "- pushes"
          test "pushes": TestStarting
          test "pushes": TestSucceeded
          run ended completed
          """
        outcomeOf("DistributedTestRunnerSuite", eventLog) shouldBe None
      }
    }

    "a test sent only a message and has no closing event, in a run that completed" should {
      "abort the completed run" in {
        val eventLog = completedStackSpecRunOf(
          """suite "StackSpec": SuiteStarting""",
          """test "pushes": InfoProvided(message: "pushing 3")""",
          """suite "StackSpec": SuiteCompleted"""
        )
        abortsACompletedRun("pushes", eventLog) shouldBe true
      }
    }

    "a suite opened and has no closing event, in a run that completed" should {
      "abort the completed run" in {
        abortsACompletedRun("StackSpec", completedStackSpecRunOf("""suite "StackSpec": SuiteStarting""")) shouldBe true
      }
    }

    "a suite that a test ran was never opened and has no closing event, in a run that completed" should {
      "not abort the completed run" in {
        val eventLog = outerSpecRunOfHelperSpecWhose("""test "helps": TestStarting""", """test "helps": TestSucceeded""")
        abortsACompletedRun("HelperSpec", eventLog) shouldBe false
      }
    }

    "a test opened below a suite that was never opened and has no closing event, in a run that completed" should {
      "abort the completed run" in {
        abortsACompletedRun("helps", outerSpecRunOfHelperSpecWhose("""test "helps": TestStarting""")) shouldBe true
      }
    }

    "a suite reported that it aborted, in a run that completed" should {
      "not abort the completed run" in {
        val eventLog = completedStackSpecRunOf("""suite "StackSpec": SuiteStarting""", """suite "StackSpec": SuiteAborted""")
        abortsACompletedRun("StackSpec", eventLog) shouldBe false
      }
    }

    "a scope was open when its suite reported that it aborted, in a run that completed" should {
      "not abort the completed run" in {
        val eventLog =
          completedStackSpecRunOf("""suite "StackSpec": SuiteStarting""", """scope "A stack": ScopeOpened""", """suite "StackSpec": SuiteAborted""")
        abortsACompletedRun("A stack", eventLog) shouldBe false
      }
    }

    "a suite and its test were open when the suite nesting them reported that it aborted, in a run that completed" should {
      "not abort the completed run" in {
        val eventLog =
          """
          run started
          structure
            suite "OuterSuites", class "samples.OuterSuites"
              suite "InnerSuite", class "samples.InnerSuite"
                test "inner", label "- inner"
          suite "OuterSuites": SuiteStarting
          suite "InnerSuite": SuiteStarting
          test "inner": TestStarting
          suite "OuterSuites": SuiteAborted
          run ended completed
          """
        Vector("InnerSuite", "inner").map(abortsACompletedRun(_, eventLog)) shouldBe Vector(false, false)
      }
    }

    "a DistributedTestRunnerSuite opened and has no closing event, in a run that completed" should {
      "not abort the completed run" in {
        val eventLog =
          s"""
          run started
          structure
            suite "DistributedTestRunnerSuite", class "${classOf[DistributedTestRunnerSuite].getName}"
              test "pushes", label "- pushes"
          suite "DistributedTestRunnerSuite": SuiteStarting
          test "pushes": TestStarting
          test "pushes": TestSucceeded
          run ended completed
          """
        abortsACompletedRun("DistributedTestRunnerSuite", eventLog) shouldBe false
      }
    }

    "a suite, scope and test ran with no closing event, and the event stream has not ended" should {
      "abort none of them" in {
        val eventLog = stackSpecRunOf(
          """suite "StackSpec": SuiteStarting""",
          """scope "A stack": ScopeOpened""",
          """test "pushes": TestStarting""",
          "run ended completed"
        )
        topLevelSuitesBeforeTheEventStreamEndsFrom(eventLog).flatMap(_.withDescendants).map(node => node.name -> node.execution.outcome) shouldBe
          Vector("StackSpec" -> None, "A stack" -> None, "pushes" -> None)
      }
    }

    "a suite, scope and test are in the run's test structure and never ran, and the event stream has not ended" should {
      "give none of them an outcome" in {
        topLevelSuitesBeforeTheEventStreamEndsFrom(stackSpecRunOf()).flatMap(_.withDescendants).map(node => node.name -> node.execution.outcome) shouldBe
          Vector("StackSpec" -> None, "A stack" -> None, "pushes" -> None)
      }
    }

    "a suite, scope and test are in the run's test structure and never ran, and the event stream has ended" should {
      "give each of them the outcome not run" in {
        topLevelSuitesFrom(stackSpecRunOf()).flatMap(_.withDescendants).map(node => node.name -> node.execution.outcome) shouldBe
          Vector("StackSpec" -> Some(NodeOutcome.NotRun), "A stack" -> Some(NodeOutcome.NotRun), "pushes" -> Some(NodeOutcome.NotRun))
      }
      "fail the suite" in {
        nodeNamed("StackSpec", stackSpecRunOf()).failed shouldBe true
      }
    }

    "a test succeeded after running a suite whose test failed" should {
      "fail the test" in {
        val eventLog = outerSpecRunOfHelperSpecWhose(
          """suite "HelperSpec": SuiteStarting""",
          """test "helps": TestStarting""",
          """test "helps": TestFailed""",
          """suite "HelperSpec": SuiteCompleted"""
        )
        nodeNamed("runs the helper", eventLog).failed shouldBe true
      }
    }
  }
}
