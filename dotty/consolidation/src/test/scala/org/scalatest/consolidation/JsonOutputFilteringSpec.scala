package org.scalatest.consolidation

import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.consolidation.testresults.state.NodeKind
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class JsonOutputFilteringSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns with JsonOutputs {

  import OutputFilter.*

  private val popsFails: BuiltExecution = endedByFailure("""TestFailed(message: "the stack is empty")""")

  private def jsonOutputOfStackSpecWith(outputFilter: OutputFilter)(tests: BuiltNode*): JsonOutputRoot =
    jsonOutputWith(outputFilter)(stateOfRunHolding(suiteNode("StackSpec")(tests*)))

  private def endedState: ConsolidatedTestResultState = endedStateOf(builtModule())

  "The JSON output with an output filter" when {

    "a run sent only messages the output filter omits" should {
      "write the run without output" in {
        val run = builtRun(output = Vector(runMessage("""InfoProvided(message: "discovered 1 suite")""")))
        jsonOutputWith(InfoMessages)(stateOfRuns(run)).runNode.get("output") shouldBe None
      }
    }

    "a kept test sent only messages the output filter omits" should {
      "write the test without output" in {
        val pops = testNode("pops", popsFails.withMessages(providedInfo("loaded")))
        jsonOutputOfStackSpecWith(InfoMessages)(pops).node(NodeKind.Test, "pops").get("output") shouldBe None
      }
    }

    "the output filter omits a test between two kept tests" should {
      "hold only the kept tests in their parent's contents, in order" in {
        val json = jsonOutputOfStackSpecWith(SucceededTests)(testNode("pops", popsFails), testNode("pushes", BuiltExecution.succeeded), testNode("peeks", popsFails))
        json.node(NodeKind.Suite, "StackSpec")("contents").items.map(_("name")) shouldBe Vector(text("pops"), text("peeks"))
      }
    }
  }

  "The JSON root" when {

    "written with every output filter" should {
      "record each of them, in the order c, x, e, o, m, r" in {
        val json = jsonOutputWith(OutputFilter.values.reverse*)(endedState)
        json.schemaValidRoot("filteringCharacters") shouldBe arrayOf(text("c"), text("x"), text("e"), text("o"), text("m"), text("r"))
      }
    }

    "written with one output filter" should {
      "record that output filter alone" in {
        jsonOutputWith(PendingScopes)(endedState).schemaValidRoot("filteringCharacters") shouldBe arrayOf(text("r"))
      }
    }
  }
}
