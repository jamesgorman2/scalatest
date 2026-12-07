package org.scalatest.consolidation

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class JsonOutputFilteringSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns with JsonOutputs {

  import FilteringCharacter.*

  private val popsFails: BuiltExecution = endedByFailure("""TestFailed(message: "the stack is empty")""")

  private def jsonOutputOfStackSpecUnder(filteringCharacter: FilteringCharacter)(tests: BuiltNode*): JsonOutputRoot =
    jsonOutputUnder(filteringCharacter)(rootOfRunHolding(suiteNode("StackSpec")(tests*)))

  "The JSON output under a filtering character" when {

    "a run sent an info beside a captured line" should {
      "keep the captured line in the run's output" in {
        val run = assembledRun(output = Vector(runMessage("""InfoProvided(message: "discovered 1 suite")"""), stdout("connecting\n")))
        jsonOutputUnder(InfoMessages)(rootOfRuns(run)).runNode("output") shouldBe arrayOf(
          objectOf("kind" -> text("stdio"), "stream" -> text("stdout"), "text" -> text("connecting\n"))
        )
      }
    }

    "a run sent only messages the filtering character omits" should {
      "write the run without output" in {
        val run = assembledRun(output = Vector(runMessage("""InfoProvided(message: "discovered 1 suite")""")))
        jsonOutputUnder(InfoMessages)(rootOfRuns(run)).runNode.get("output") shouldBe None
      }
    }

    "a kept test sent an omitted message between two kept messages" should {
      "hold only the kept messages in the test's output, in order" in {
        val pops = testNode("pops", popsFails.withMessages(providedNote("noted"), providedInfo("loaded"), providedAlert("alerted")))
        val output = jsonOutputOfStackSpecUnder(InfoMessages)(pops).node(NodeKind.Test, "pops")("output")
        output.items.map(_("message")) shouldBe Vector(text("noted"), text("alerted"))
      }
    }

    "a kept test sent only messages the filtering character omits" should {
      "write the test without output" in {
        val pops = testNode("pops", popsFails.withMessages(providedInfo("loaded")))
        jsonOutputOfStackSpecUnder(InfoMessages)(pops).node(NodeKind.Test, "pops").get("output") shouldBe None
      }
    }

    "the filtering character omits a test between two kept tests" should {
      "hold only the kept tests in their parent's contents, in order" in {
        val json = jsonOutputOfStackSpecUnder(SucceededTests)(testNode("pops", popsFails), testNode("pushes", BuiltExecution.succeeded), testNode("peeks", popsFails))
        json.node(NodeKind.Suite, "StackSpec")("contents").items.map(_("name")) shouldBe Vector(text("pops"), text("peeks"))
      }
    }
  }

  "The JSON root" when {
    // The schema requires a root's times, which the consolidation always gives its root.
    val root = consolidatedRoot(times = timesBetween(at(0L), at(0L)))

    "written under every filtering character" should {
      "record each of them, in the order c, x, e, o, m, r" in {
        val json = jsonOutputUnder(FilteringCharacter.values.reverse*)(root)
        json.schemaValidRoot("filteringCharacters") shouldBe arrayOf(text("c"), text("x"), text("e"), text("o"), text("m"), text("r"))
      }
    }

    "written under one filtering character" should {
      "record that filtering character alone" in {
        jsonOutputUnder(PendingScopes)(root).schemaValidRoot("filteringCharacters") shouldBe arrayOf(text("r"))
      }
    }
  }
}
