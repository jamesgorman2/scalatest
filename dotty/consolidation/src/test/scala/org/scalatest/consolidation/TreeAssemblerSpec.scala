package org.scalatest.consolidation

import java.time.Instant
import org.scalatest.events.StructureNode
import org.scalatest.events.TestClassName
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class TreeAssemblerSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns {

  private def topLevelSuitesFrom(eventLog: String): Vector[AssembledNode] = TreeAssembler.topLevelSuitesOf(recordedRunOf(eventLog))

  private def nodeNamed(name: String, eventLog: String): AssembledNode =
    topLevelSuitesFrom(eventLog).flatMap(_.withDescendants).find(_.name == name).getOrElse(fail(s"the assembled tree holds no node named $name"))

  "The tree assembler" when {

    "a test is open when its suite aborts, and the run aborts later" should {
      "end the test at the SuiteAborted's time" in {
        val adds = nodeNamed(
          "adds",
          """
          run started
          structure
            suite "RowSuite", class "samples.RowSuite"
              test "adds", label "- adds"
          suite "RowSuite": SuiteStarting(timeStamp: 90)
          test "adds": TestStarting(timeStamp: 100)
          suite "RowSuite": SuiteAborted(message: "boom", timeStamp: 150)
          run: RunAborted(message: "out of memory", timeStamp: 175)
          run ended aborted
          """
        )
        adds.execution.abortedAt shouldBe Some(Instant.ofEpochMilli(150L))
      }
    }

    "a test and its suite are open when the run aborts" should {
      "end the test at the RunAborted's time" in {
        val adds = nodeNamed(
          "adds",
          """
          run started
          structure
            suite "RowSuite", class "samples.RowSuite"
              test "adds", label "- adds"
          suite "RowSuite": SuiteStarting(timeStamp: 90)
          test "adds": TestStarting(timeStamp: 100)
          run: RunAborted(message: "out of memory", timeStamp: 175)
          run ended aborted
          """
        )
        adds.execution.abortedAt shouldBe Some(Instant.ofEpochMilli(175L))
      }
    }

    "a suite started and its run completed with neither its SuiteCompleted nor a RunAborted" should {
      "give the suite no time it was aborted at" in {
        val suite = nodeNamed(
          "RowSuite",
          """
          run started
          structure
            suite "RowSuite", class "samples.RowSuite"
              test "adds", label "- adds"
          suite "RowSuite": SuiteStarting(timeStamp: 100)
          run ended completed
          """
        )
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

    "a suite, scope and test are still open when the run's event stream ends without the run's outcome" should {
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

    "a test sent only a message, in a completed run whose suite completed" should {
      "not abort the test" in {
        val adds = nodeNamed(
          "adds",
          """
          run started
          structure
            suite "RowSuite", class "samples.RowSuite"
              test "adds", label "- adds"
          suite "RowSuite": SuiteStarting
          test "adds": InfoProvided(message: "adding")
          suite "RowSuite": SuiteCompleted
          run ended completed
          """
        )
        adds.execution.outcome shouldBe None
      }
    }
  }
}
