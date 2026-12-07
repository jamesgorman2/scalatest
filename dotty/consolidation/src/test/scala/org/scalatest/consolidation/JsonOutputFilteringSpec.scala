package org.scalatest.consolidation

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class JsonOutputFilteringSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns with JsonOutputs {

  import FilteringCharacter.*

  private val popsFails: BuiltExecution = endedByFailure("""TestFailed(message: "the stack is empty")""")

  private def jsonOutputOfStackSpecWith(filteringCharacter: FilteringCharacter)(tests: BuiltNode*): JsonOutputRoot =
    jsonOutputWith(filteringCharacter)(rootOfRunHolding(suiteNode("StackSpec")(tests*)))

  "The JSON output under a filtering character" when {

    "a run sent only messages the filtering character omits" should {
      "write the run without output" in {
        val run = assembledRun(output = Vector(runMessage("""InfoProvided(message: "discovered 1 suite")""")))
        jsonOutputWith(InfoMessages)(rootOfRuns(run)).runNode.get("output") shouldBe None
      }
    }

    "a kept test sent only messages the filtering character omits" should {
      "write the test without output" in {
        val pops = testNode("pops", popsFails.withMessages(providedInfo("loaded")))
        jsonOutputOfStackSpecWith(InfoMessages)(pops).node(NodeKind.Test, "pops").get("output") shouldBe None
      }
    }

    "the filtering character omits a test between two kept tests" should {
      "hold only the kept tests in their parent's contents, in order" in {
        val json = jsonOutputOfStackSpecWith(SucceededTests)(testNode("pops", popsFails), testNode("pushes", BuiltExecution.succeeded), testNode("peeks", popsFails))
        json.node(NodeKind.Suite, "StackSpec")("contents").items.map(_("name")) shouldBe Vector(text("pops"), text("peeks"))
      }
    }
  }

  "The JSON root" when {
    val root = timedRootOf(consolidatedModule())

    "written under every filtering character" should {
      "record each of them, in the order c, x, e, o, m, r" in {
        val json = jsonOutputWith(FilteringCharacter.values.reverse*)(root)
        json.schemaValidRoot("filteringCharacters") shouldBe arrayOf(text("c"), text("x"), text("e"), text("o"), text("m"), text("r"))
      }
    }

    "written under one filtering character" should {
      "record that filtering character alone" in {
        jsonOutputWith(PendingScopes)(root).schemaValidRoot("filteringCharacters") shouldBe arrayOf(text("r"))
      }
    }
  }
}
