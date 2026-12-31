package org.scalatest.consolidation

import java.time.Instant
import org.scalatest.consolidation.testresults.state.ExecutionNode
import org.scalatest.consolidation.testresults.state.Message
import org.scalatest.consolidation.testresults.state.MessageKind
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class OutputFilterSpec extends AnyWordSpec with should.Matchers with BuiltTrees {

  import OutputFilter.*

  private def onlySuiteOf(run: BuiltRun): ExecutionNode = stateOfRuns(run).onlyRunOfCoreTest.suites.head

  private def suiteWith(execution: BuiltExecution): ExecutionNode = onlySuiteOf(runHolding(suiteNode("StackSpec", execution)()))

  private def childOfSuite(child: BuiltNode): ExecutionNode = onlySuiteOf(runHolding(suiteNode("StackSpec")(child))).children.head

  private def testWith(execution: BuiltExecution): ExecutionNode = childOfSuite(testNode("pushes", execution))

  private def scopeWith(execution: BuiltExecution): ExecutionNode = childOfSuite(scopeNode("A stack", execution)())

  // A test with no closing event has no outcome until its run ends.
  private def testWithNoOutcome(): ExecutionNode =
    onlySuiteOf(builtRun(Vector(suiteNode("StackSpec")(testNode("pushes", BuiltExecution.unclosed))), ending = None, ends = false)).children.head

  private def messageOf(kind: MessageKind, text: String): Message = Message(kind, text, Instant.EPOCH, None, None, "main")

  private def matchedByNoOutputFilter(subject: String)(nodes: (String, () => ExecutionNode)*): Unit =
    subject when {
      for ((context, node) <- nodes) {
        context should {
          "be matched by no output filter" in {
            OutputFilter.values.toVector.filter(_.matches(node())) shouldBe empty
          }
        }
      }
    }

  matchedByNoOutputFilter("A test")(
    "it was canceled" -> (() => testWith(endedByFailure("""TestCanceled(message: "no database")"""))),
    "it aborted" -> (() => testWith(BuiltExecution.unclosed)),
    "it did not run" -> (() => testWith(BuiltExecution.notRun)),
    "it has no outcome" -> (() => testWithNoOutcome())
  )

  matchedByNoOutputFilter("A scope")(
    "it did not run" -> (() => scopeWith(BuiltExecution.notRun)),
    "it has no outcome" -> (() => scopeWith(BuiltExecution()))
  )

  matchedByNoOutputFilter("A suite")(
    "it completed" -> (() => suiteWith(BuiltExecution())),
    "it aborted" -> (() => suiteWith(BuiltExecution.unclosed)),
    "it did not run" -> (() => childOfSuite(suiteNode("QueueSpec", BuiltExecution.notRun)()))
  )

  for (outputFilter <- Vector(InfoMessages, MarkupMessages)) {
    s"The output filter `${outputFilter.character}`" should {
      "match no succeeded, ignored or pending test, nor a pending scope" in {
        val testsAndScope = Vector(
          testWith(BuiltExecution.succeeded),
          testWith(BuiltExecution.ignored),
          testWith(BuiltExecution.pending),
          scopeWith(BuiltExecution.pending)
        )
        testsAndScope.filter(node => outputFilter.matches(node)) shouldBe empty
      }
    }
  }

  "The output filter `c`" should {
    "match no ignored test" in {
      SucceededTests.matches(testWith(BuiltExecution.ignored)) shouldBe false
    }
    "match no pending test" in {
      SucceededTests.matches(testWith(BuiltExecution.pending)) shouldBe false
    }
  }

  "The output filter `x`" should {
    "match no pending scope" in {
      IgnoredTests.matches(scopeWith(BuiltExecution.pending)) shouldBe false
    }
  }

  "An info message" should {
    "be matched by none of `x`, `e` and `r`" in {
      Vector(IgnoredTests, PendingTests, PendingScopes).filter(_.matches(messageOf(MessageKind.Info, "checked"))) shouldBe empty
    }
  }

  "A markup message" should {
    "be matched by none of `o`, `x`, `e` and `r`" in {
      Vector(InfoMessages, IgnoredTests, PendingTests, PendingScopes).filter(_.matches(messageOf(MessageKind.Markup, "popped"))) shouldBe empty
    }
  }
}
