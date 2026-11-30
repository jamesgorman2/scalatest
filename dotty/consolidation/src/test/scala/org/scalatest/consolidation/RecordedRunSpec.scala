package org.scalatest.consolidation

import java.time.Duration
import java.time.Instant
import org.scalatest.events.DecodedEvent
import org.scalatest.events.NodeId
import org.scalatest.events.SuiteId
import org.scalatest.events.Summary
import org.scalatest.events.TestEventLogEvent
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class RecordedRunSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns {

  private val summary = Summary(1, 2, 3, 4, 5, 6, 7, 8)

  private val closingOfTheFirstEvent = RunClosing(Instant.ofEpochMilli(500L), Some(Duration.ofMillis(400L)), Some(summary))

  private def recordedRunFedWith(events: DecodedEvent*): RecordedRun = recordedRunOf(events.map(TestEventLogEvent.ScalaTestEvent(None, _)))

  private val stackSuite = assembledTopLevelSuites(suiteNode("StackSuite")(scopeNode("A stack")(testNode("pops")))).head

  private val stackScope = stackSuite.descendants.head

  private val stackScopeOpenedAgain: Vector[String] = Vector(
    structureOf(
      "StackSuite",
      """
      scope "A stack", label "A stack"
        test "pops", label "- pops"
      """
    ),
    """suite "StackSuite": SuiteStarting""",
    """scope "A stack": ScopeOpened""",
    """test "pops": TestStarting""",
    """test "pops": TestSucceeded""",
    """scope "A stack": ScopeClosed""",
    """scope "A stack" execution 2: ScopeOpened"""
  )

  private def messagesToTheStackScopesSecondExecutionAfter(eventsInIt: String*): Vector[ReceivedMessage] =
    recordedRunOf((stackScopeOpenedAgain ++ eventsInIt).mkString("\n")).executions(ExecutionOfNode(stackScope.node.id, ExecutionIndex(2))).messages

  "A recorded run" when {

    "fed two RunStarting events" should {
      "keep the first" in {
        val recorded = recordedRunOf(
          """
          run: RunStarting(timeStamp: 100)
          run: RunStarting(timeStamp: 200)
          """
        )
        recorded.starting.map(_.timeStamp) shouldBe Some(100L)
      }
    }

    "fed two DiscoveryStarting events" should {
      "time its discovery from the first" in {
        val recorded = recordedRunOf(
          """
          run: DiscoveryStarting(timeStamp: 110)
          run: DiscoveryStarting(timeStamp: 120)
          run: DiscoveryCompleted(duration: 15, timeStamp: 125)
          """
        )
        recorded.discovery.map(_.startedAt) shouldBe Some(Instant.ofEpochMilli(110L))
      }
    }

    "fed two DiscoveryCompleted events" should {
      "take its discovery's duration from the first" in {
        val recorded = recordedRunOf(
          """
          run: DiscoveryStarting(timeStamp: 110)
          run: DiscoveryCompleted(duration: 15, timeStamp: 125)
          run: DiscoveryCompleted(duration: 30, timeStamp: 140)
          """
        )
        recorded.discovery.flatMap(_.duration) shouldBe Some(Duration.ofMillis(15L))
      }
    }

    "closed by a RunCompleted" should {
      "take its closing's time, duration and summary from it" in {
        recordedRunFedWith(DecodedEvent.RunCompleted(Some(400L), Some(summary), None, "main", 500L)).closing shouldBe
          Some(closingOfTheFirstEvent)
      }
    }

    "closed by a RunStopped" should {
      "take its closing's time, duration and summary from it" in {
        recordedRunFedWith(DecodedEvent.RunStopped(Some(400L), Some(summary), None, "main", 500L)).closing shouldBe
          Some(closingOfTheFirstEvent)
      }
    }

    "closed by a RunAborted" should {
      "take its closing's time, duration and summary from it" in {
        recordedRunFedWith(DecodedEvent.RunAborted("boom", None, Some(400L), Some(summary), None, "main", 500L)).closing shouldBe
          Some(closingOfTheFirstEvent)
      }
    }

    "closed by a RunCompleted, then fed a RunStopped and a RunAborted" should {
      val recorded = recordedRunFedWith(
        DecodedEvent.RunCompleted(Some(400L), Some(summary), None, "main", 500L),
        DecodedEvent.RunStopped(Some(600L), None, None, "main", 700L),
        DecodedEvent.RunAborted("boom", None, Some(800L), None, None, "main", 900L)
      )
      "keep the RunCompleted's closing" in {
        recorded.closing shouldBe Some(closingOfTheFirstEvent)
      }
      "hold the RunAborted as its abort" in {
        recorded.abort.map(_.message) shouldBe Some("boom")
      }
    }

    "fed a structure of a suite holding only a nested suite, then a structure holding the suite's test" should {
      "take the position of the suite's first scope or test from the later structure" in {
        val recorded = recordedRunOf(
          """
          structure
            suite "OuterSuite", class "samples.OuterSuite"
              suite "InnerSuite", class "samples.InnerSuite"
          structure
            suite "OuterSuite", class "samples.OuterSuite"
              test "adds", label "- adds"
          """
        )
        recorded.firstScopeOrTestPosition.get(NodeId.topLevelSuite(SuiteId("samples.OuterSuite"), 0)) shouldBe Some(1)
      }
    }
  }

  "A message to a scope's second execution" when {

    "reported before its test ran again, though the test ran in the scope's first execution" should {
      "count no execution of the test as started before it" in {
        val messages = messagesToTheStackScopesSecondExecutionAfter("""scope "A stack" execution 2: InfoProvided(message: "before pops")""")
        messages.map(_.childrenStarted) shouldBe Vector(Set.empty)
      }
    }

    "reported after its test started in that execution" should {
      "be placed after the test's second execution" in {
        val messages = messagesToTheStackScopesSecondExecutionAfter(
          """test "pops" execution 2: TestStarting""",
          """scope "A stack" execution 2: InfoProvided(message: "after pops")"""
        )
        val popsAgain = suiteNode("StackSuite")(scopeNode("A stack")(testNode("pops", BuiltExecution(index = Some(ExecutionIndex(2))))))
        val children = assembledTopLevelSuites(popsAgain).head.descendants.head.execution.children
        messages.map(_.placedAmong(children).childrenBefore) shouldBe Vector(1)
      }
    }
  }
}
