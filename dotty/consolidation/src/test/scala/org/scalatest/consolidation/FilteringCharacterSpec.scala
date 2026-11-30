package org.scalatest.consolidation

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class FilteringCharacterSpec extends AnyWordSpec with should.Matchers with BuiltTrees {

  import FilteringCharacter.*

  private def suiteWith(execution: BuiltExecution): AssembledNode = assembledTopLevelSuites(suiteNode("StackSpec", execution)()).head

  private def childOfSuite(child: BuiltNode): AssembledNode = assembledTopLevelSuites(suiteNode("StackSpec")(child)).head.execution.children.head

  private def testWith(execution: BuiltExecution): AssembledNode = childOfSuite(testNode("pushes", execution))

  private def scopeWith(execution: BuiltExecution): AssembledNode = childOfSuite(scopeNode("A stack", execution)())

  private def charactersNaming(node: AssembledNode): Vector[FilteringCharacter] = FilteringCharacter.values.toVector.filter(_.names(node))

  private def charactersNaming(message: ProvidedMessage): Vector[FilteringCharacter] = FilteringCharacter.values.toVector.filter(_.names(message))

  private val noOutcome: BuiltExecution = BuiltExecution()

  private val notRun: BuiltExecution = BuiltExecution.notRun

  private def endedAs(outcome: NodeOutcome): BuiltExecution = BuiltExecution.endedAs(outcome)

  private val unnamedTests = Vector(
    "it failed" -> endedAs(NodeOutcome.Failed),
    "it was canceled" -> endedAs(NodeOutcome.Canceled),
    "it aborted" -> endedAs(NodeOutcome.Aborted),
    "it did not run" -> notRun,
    "it has no outcome" -> noOutcome
  )

  private val unnamedScopes = Vector("it aborted" -> endedAs(NodeOutcome.Aborted), "it did not run" -> notRun, "it has no outcome" -> noOutcome)

  private val unnamedSuites = Vector("it completed" -> noOutcome, "it aborted" -> endedAs(NodeOutcome.Aborted), "it did not run" -> notRun)

  "A test" when {
    for ((context, execution) <- unnamedTests) {
      context should {
        "be named by no filtering character" in {
          charactersNaming(testWith(execution)) shouldBe empty
        }
      }
    }
  }

  "A scope" when {
    for ((context, execution) <- unnamedScopes) {
      context should {
        "be named by no filtering character" in {
          charactersNaming(scopeWith(execution)) shouldBe empty
        }
      }
    }
  }

  "A suite" when {
    for ((context, execution) <- unnamedSuites) {
      context should {
        "be named by no filtering character" in {
          charactersNaming(suiteWith(execution)) shouldBe empty
        }
      }
    }
  }

  for (character <- Vector(InfoMessages, MarkupMessages)) {
    s"The message character `${character.character}`" should {
      "name no succeeded, ignored or pending test, nor a pending scope" in {
        val nodesTheNodeCharactersName = Vector(
          testWith(BuiltExecution.succeeded),
          testWith(BuiltExecution.neverStartedAs(NodeOutcome.Ignored)),
          testWith(endedAs(NodeOutcome.Pending)),
          scopeWith(endedAs(NodeOutcome.Pending))
        )
        nodesTheNodeCharactersName.filter(node => character.names(node)) shouldBe empty
      }
    }
  }

  "An info message" should {
    "be named by `o` alone" in {
      charactersNaming(providedMessage("""InfoProvided(message: "checked")""")) shouldBe Vector(InfoMessages)
    }
  }

  "A markup message" should {
    "be named by `m` alone" in {
      charactersNaming(providedMessage("""MarkupProvided(text: "popped")""")) shouldBe Vector(MarkupMessages)
    }
  }
}
