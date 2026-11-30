package org.scalatest.consolidation

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class FilteringCharacterSpec extends AnyWordSpec with should.Matchers with BuiltTrees {

  import FilteringCharacter.*

  private def suiteWith(execution: BuiltExecution): AssembledNode = assembledTopLevelSuites(suiteNode("StackSpec", execution)()).head

  private def childOfSuite(child: BuiltNode): AssembledNode = assembledTopLevelSuites(suiteNode("StackSpec")(child)).head.execution.children.head

  private def testWith(execution: BuiltExecution): AssembledNode = childOfSuite(testNode("pushes", execution))

  private def scopeWith(execution: BuiltExecution): AssembledNode = childOfSuite(scopeNode("A stack", execution)())

  private val noOutcome: BuiltExecution = BuiltExecution()

  private def namedByNoFilteringCharacter(subject: String, nodeWith: BuiltExecution => AssembledNode)(executions: (String, BuiltExecution)*): Unit =
    subject when {
      for ((context, execution) <- executions) {
        context should {
          "be named by no filtering character" in {
            FilteringCharacter.values.toVector.filter(_.names(nodeWith(execution))) shouldBe empty
          }
        }
      }
    }

  namedByNoFilteringCharacter("A test", testWith)(
    "it was canceled" -> BuiltExecution.endedAs(NodeOutcome.Canceled),
    "it aborted" -> BuiltExecution.aborted,
    "it did not run" -> BuiltExecution.notRun,
    "it has no outcome" -> noOutcome
  )

  namedByNoFilteringCharacter("A scope", scopeWith)(
    "it did not run" -> BuiltExecution.notRun,
    "it has no outcome" -> noOutcome
  )

  namedByNoFilteringCharacter("A suite", suiteWith)(
    "it completed" -> noOutcome,
    "it aborted" -> BuiltExecution.aborted,
    "it did not run" -> BuiltExecution.notRun
  )

  for (character <- Vector(InfoMessages, MarkupMessages)) {
    s"The message character `${character.character}`" should {
      "name no succeeded, ignored or pending test, nor a pending scope" in {
        val nodesTheNodeCharactersName = Vector(
          testWith(BuiltExecution.succeeded),
          testWith(BuiltExecution.ignored),
          testWith(BuiltExecution.pending),
          scopeWith(BuiltExecution.pending)
        )
        nodesTheNodeCharactersName.filter(node => character.names(node)) shouldBe empty
      }
    }
  }

  "The filtering character `o`" should {
    "name no failed test" in {
      InfoMessages.names(testWith(BuiltExecution.endedAs(NodeOutcome.Failed))) shouldBe false
    }
  }

  "The filtering character `c`" should {
    "name no ignored test" in {
      SucceededTests.names(testWith(BuiltExecution.ignored)) shouldBe false
    }
    "name no pending test" in {
      SucceededTests.names(testWith(BuiltExecution.pending)) shouldBe false
    }
  }

  "The filtering character `x`" should {
    "name no pending scope" in {
      IgnoredTests.names(scopeWith(BuiltExecution.pending)) shouldBe false
    }
  }

  "An info message" should {
    "be named by none of `x`, `e` and `r`" in {
      Vector(IgnoredTests, PendingTests, PendingScopes).filter(_.names(providedInfo("checked"))) shouldBe empty
    }
  }

  "A markup message" should {
    "be named by none of `o`, `x`, `e` and `r`" in {
      Vector(InfoMessages, IgnoredTests, PendingTests, PendingScopes).filter(_.names(providedMarkup("popped"))) shouldBe empty
    }
  }
}
