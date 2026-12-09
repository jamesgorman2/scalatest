package org.scalatest.consolidation

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class OutputFilterSpec extends AnyWordSpec with should.Matchers with BuiltTrees {

  import OutputFilter.*

  private def suiteWith(execution: BuiltExecution): AssembledNode = assembledTopLevelSuites(suiteNode("StackSpec", execution)()).head

  private def childOfSuite(child: BuiltNode): AssembledNode = assembledTopLevelSuites(suiteNode("StackSpec")(child)).head.execution.children.head

  private def testWith(execution: BuiltExecution): AssembledNode = childOfSuite(testNode("pushes", execution))

  private def scopeWith(execution: BuiltExecution): AssembledNode = childOfSuite(scopeNode("A stack", execution)())

  private val noOutcome: BuiltExecution = BuiltExecution()

  private def matchedByNoOutputFilter(subject: String, nodeWith: BuiltExecution => AssembledNode)(executions: (String, BuiltExecution)*): Unit =
    subject when {
      for ((context, execution) <- executions) {
        context should {
          "be matched by no output filter" in {
            OutputFilter.values.toVector.filter(_.matches(nodeWith(execution))) shouldBe empty
          }
        }
      }
    }

  matchedByNoOutputFilter("A test", testWith)(
    "it was canceled" -> BuiltExecution.endedAs(NodeOutcome.Canceled),
    "it aborted" -> BuiltExecution.aborted,
    "it did not run" -> BuiltExecution.notRun,
    "it has no outcome" -> noOutcome
  )

  matchedByNoOutputFilter("A scope", scopeWith)(
    "it did not run" -> BuiltExecution.notRun,
    "it has no outcome" -> noOutcome
  )

  matchedByNoOutputFilter("A suite", suiteWith)(
    "it completed" -> noOutcome,
    "it aborted" -> BuiltExecution.aborted,
    "it did not run" -> BuiltExecution.notRun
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
      Vector(IgnoredTests, PendingTests, PendingScopes).filter(_.matches(providedInfo("checked"))) shouldBe empty
    }
  }

  "A markup message" should {
    "be matched by none of `o`, `x`, `e` and `r`" in {
      Vector(InfoMessages, IgnoredTests, PendingTests, PendingScopes).filter(_.matches(providedMarkup("popped"))) shouldBe empty
    }
  }
}
