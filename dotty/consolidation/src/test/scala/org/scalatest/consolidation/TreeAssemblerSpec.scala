package org.scalatest.consolidation

import java.time.Instant
import org.scalatest.events.StructureNode
import org.scalatest.events.TestClassName
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class TreeAssemblerSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns {

  private def topLevelSuitesFrom(eventLog: String): Vector[AssembledNode] = TreeAssembler.topLevelSuitesOf(recordedRunOf(eventLog))

  private val runEndingAbortedAt175: Vector[String] = Vector("""run: RunAborted(message: "out of memory", timeStamp: 175)""", "run ended aborted")

  private def nodeOfRowSuiteRunNamed(name: String, runEnding: Seq[String], afterRowSuiteStarted: String*): AssembledNode = {
    val eventLog = runEndingWith(runEnding, eventLogOfStartedSuite("RowSuite", addsTest, afterRowSuiteStarted*))
    topLevelSuitesFrom(eventLog).flatMap(_.withDescendants).find(_.name == name).getOrElse(fail(s"the assembled tree holds no node named $name"))
  }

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

    "a suite, scope and test are open as the event stream ends with no run outcome" should {
      "abort none of them" in {
        val suites = topLevelSuitesFrom(
          """
          run started
          structure
            suite "StackSpec", class "samples.StackSpec"
              scope "A stack", label "A stack"
                test "pushes", label "- pushes"
          suite "StackSpec": SuiteStarting
          scope "A stack": ScopeOpened
          test "pushes": TestStarting
          """
        )
        suites.flatMap(_.withDescendants).map(node => node.name -> node.execution.outcome) shouldBe
          Vector("StackSpec" -> None, "A stack" -> None, "pushes" -> None)
      }
    }

    "a test failed, then succeeded when run again, each execution sending an info" should {
      val flakyExecutions = topLevelSuitesFrom(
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
      ).flatMap(_.withDescendants).filter(_.name == "flaky").map(_.execution)
      "give each execution its own outcome" in {
        flakyExecutions.map(_.outcome) shouldBe Vector(Some(NodeOutcome.Failed), Some(NodeOutcome.Succeeded))
      }
      "give the failure to the failed execution alone" in {
        flakyExecutions.map(_.ending.flatMap(_.throwable).flatMap(_.message)) shouldBe Vector(Some("not yet"), None)
      }
      "give each execution its own messages" in {
        flakyExecutions.map(_.messages.map(_.message.text)) shouldBe Vector(Vector("first try"), Vector("second try"))
      }
    }

    "a test sent only a message, in a completed run whose suite completed" should {
      "not abort the test" in {
        val adds = nodeOfRowSuiteRunNamed(
          "adds",
          completedRunEnding,
          """test "adds": InfoProvided(message: "adding")""",
          """suite "RowSuite": SuiteCompleted"""
        )
        adds.execution.outcome shouldBe None
      }
    }
  }
}
