package org.scalatest.consolidation

import java.time.Duration
import java.time.Instant
import org.scalatest.events.DecodedEvent
import org.scalatest.events.NodeId
import org.scalatest.events.SuiteId
import org.scalatest.events.Summary
import org.scalatest.events.TestEventLogEvent
import org.scalatest.events.TestName
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class RecordedRunSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns {

  private val summary = Summary(1, 2, 3, 4, 5, 6, 7, 8)

  private val closingOfTheFirstEvent = RunClosing(Instant.ofEpochMilli(500L), Some(Duration.ofMillis(400L)), Some(summary))

  private def recordedRunFedWith(events: DecodedEvent*): RecordedRun = recordedRunOf(events.map(TestEventLogEvent.ScalaTestEvent(None, _)))

  private def stackScopeWithPops(popsExecution: BuiltExecution = BuiltExecution()): AssembledNode =
    assembledTopLevelSuites(suiteNode("StackSuite")(scopeNode("A stack")(testNode("pops", popsExecution)))).head.descendants.head

  private val stackScope = stackScopeWithPops()

  private val popsTestId = stackScope.execution.children.head.node.id

  private val stackScopeHoldingPops: String =
    """
    scope "A stack", label "A stack"
      test "pops", label "- pops"
    """

  private def stackScopesExecutionAfter(index: Int, events: String*): RecordedExecution =
    recordedRunOf(eventLogOfStartedSuite("StackSuite", stackScopeHoldingPops, events*)).executions(ExecutionOfNode(stackScope.node.id, ExecutionIndex(index)))

  private val stackScopeOpenedAgain: Vector[String] = Vector(
    """scope "A stack": ScopeOpened""",
    """test "pops": TestStarting""",
    """test "pops": TestSucceeded""",
    """scope "A stack": ScopeClosed""",
    """scope "A stack" execution 2: ScopeOpened"""
  )

  private val rowSuitesAdds = ExecutionOfNode(NodeId.test(NodeId.topLevelSuite(SuiteId("samples.RowSuite"), 0), TestName("adds")), ExecutionIndex(1))

  private def rowSuitesAddsAfter(events: String*): RecordedExecution =
    recordedRunOf(eventLogOfStartedSuite("RowSuite", addsTest, events*)).executions(rowSuitesAdds)

  private def messagesToTheStackScopesSecondExecutionAfter(eventsInIt: String*): Vector[ReceivedMessage] =
    stackScopesExecutionAfter(2, (stackScopeOpenedAgain ++ eventsInIt)*).messages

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

    "fed a DiscoveryStarting but no DiscoveryCompleted" should {
      "have no discovery" in {
        recordedRunOf("run: DiscoveryStarting(timeStamp: 110)").discovery shouldBe None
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

    "fed two structures of a suite, the first holding only a nested suite" should {
      "take the position of the suite's first scope or test from the second" in {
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

  "A test's recorded execution" when {

    "fed only a TestIgnored" should {
      val ignored = rowSuitesAddsAfter("""test "adds": TestIgnored(threadName: "pool-1", timeStamp: 140)""")
      "close at the TestIgnored's time, on its thread" in {
        ignored.closing.map(closing => (closing.at, closing.threadName)) shouldBe Some((Instant.ofEpochMilli(140L), "pool-1"))
      }
      "have no opening" in {
        ignored.opening shouldBe None
      }
    }

    "fed a TestStarting, then the SuiteAborted of the DistributedTestRunnerSuite running it" should {
      "open at the TestStarting's time" in {
        val aborted = rowSuitesAddsAfter(
          """test "adds": TestStarting(timeStamp: 100)""",
          """test "adds": SuiteAborted(message: "no fixture", timeStamp: 140)"""
        )
        aborted.opening.map(_.at) shouldBe Some(Instant.ofEpochMilli(100L))
      }
    }
  }

  "A scope's recorded execution" when {

    "fed a ScopeOpened, then a ScopePending" should {
      "close at the ScopePending's time" in {
        val pending = stackScopesExecutionAfter(
          1,
          """scope "A stack": ScopeOpened(timeStamp: 100)""",
          """scope "A stack": ScopePending(timeStamp: 104)"""
        )
        pending.closing.map(_.at) shouldBe Some(at(104L))
      }
    }
  }

  "A message to a scope's second execution" when {

    "reported before its test ran again" should {
      "count no execution of the test as started before it" in {
        val messages = messagesToTheStackScopesSecondExecutionAfter("""scope "A stack" execution 2: InfoProvided(message: "before pops")""")
        messages.map(_.childrenStarted) shouldBe Vector(Set.empty)
      }
    }

    "reported after its test started in that execution" should {
      "count the test's second execution as started before it" in {
        val messages = messagesToTheStackScopesSecondExecutionAfter(
          """test "pops" execution 2: TestStarting""",
          """scope "A stack" execution 2: InfoProvided(message: "after pops")"""
        )
        messages.map(_.childrenStarted) shouldBe Vector(Set(ExecutionOfNode(popsTestId, ExecutionIndex(2))))
      }
    }
  }

  "A received message" when {

    "the second execution of a scope's test started before it" should {
      "be placed after the test" in {
        val children = stackScopeWithPops(BuiltExecution(index = Some(ExecutionIndex(2)))).execution.children
        val provided = ProvidedMessage(MessageKind.Info, "after pops", Instant.EPOCH, None, None, "main")
        ReceivedMessage(provided, Set(ExecutionOfNode(popsTestId, ExecutionIndex(2)))).placedAmong(children).childrenBefore shouldBe 1
      }
    }
  }
}
