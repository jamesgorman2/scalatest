package org.scalatest.consolidation

import org.scalatest.GivenWhenThen
import org.scalatest.consolidation.testresults.state.NodeKind
import org.scalatest.events.JsonValue
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should

final class JsonOutputTreeSpec extends AnyFeatureSpec with GivenWhenThen with should.Matchers with ConsolidatedRuns with JsonOutputs {

  private val outcomeMarkers: Map[JsonValue, String] =
    Map(
      text("failed") -> "*** FAILED ***",
      text("canceled") -> "!!! CANCELED !!!",
      text("ignored") -> "!!! IGNORED !!!",
      text("pending") -> "(pending)"
    )

  private val kindsShownInTheTree: Set[JsonValue] = Set(NodeKind.Suite, NodeKind.Scope, NodeKind.Test).map(kind => text(kind.word))

  private def suitesScopesAndTests(json: RecordingJsonWriter): List[JsonValue] =
    json.allNodes.filter(node => kindsShownInTheTree.contains(node("kind"))).toList

  private def isLineOf(node: JsonValue)(line: String): Boolean = {
    val unindented = line.dropWhile(_ == ' ')
    if (node("kind") == text(NodeKind.Suite.word)) unindented == s"${textOf(node("name"))}:" else unindented.startsWith(textOf(node("label")))
  }

  private def textOf(value: JsonValue): String =
    value match {
      case JsonValue.Text(found) => found
      case other => fail(s"expected text, but found $other")
    }

  private def shouldMarkOutcome(node: JsonValue, line: String): Unit = {
    val marker = node.get("outcome").flatMap(outcomeMarkers.get)
    withClue(s"the line $line of node $node: ") {
      outcomeMarkers.values.filter(line.contains).toSeq shouldBe marker.toSeq
    }
  }

  private def shouldWalkInOrder(treeNodes: List[JsonValue], lines: List[String]): Unit =
    treeNodes match {
      case Nil => ()
      case node :: rest => {
        val index = lines.indexWhere(isLineOf(node))
        withClue(s"no line for node $node among the remaining lines\n${lines.mkString("\n")}\n") {
          index should be >= 0
        }
        shouldMarkOutcome(node, lines(index))
        shouldWalkInOrder(rest, lines.drop(index + 1))
      }
    }

  Feature("The JSON output and the human-readable output hold one node tree") {

    Scenario("Both outputs hold the same suites, scopes and tests in the same order") {
      Given("suites holding a nested suite, scopes nested in scopes, a pending scope, and tests of every outcome except aborted")
      val nestingSuite = suiteNode("NestingSuite")(suiteNode("NestedSuite")(testNode("adds", BuiltExecution.succeeded)))
      val outcomesSpec = suiteNode("OutcomesSpec")(
        scopeNode("A calculator")(
          scopeNode("when adding")(
            testNode("adds", BuiltExecution.succeeded),
            testNode("fails", endedByFailure("""TestFailed(message: "2 did not equal 3")""")),
            testNode("cancels", endedByFailure("""TestCanceled(message: "no database")""")),
            testNode("is ignored", BuiltExecution.ignored).copy(ignored = true),
            testNode("is pending", BuiltExecution.pending)
          )
        ),
        scopeNode("A queue", BuiltExecution.pending)()
      )
      And("a suite wrapped with ConfigMapWrapperSuite, holding a scope whose tests two instances of the suite register")
      val wrappedSpec = suiteNode("WrappedSpec")(
        scopeNode("A wrapped scope")(testNode("succeeds", BuiltExecution.succeeded), testNode("also succeeds", BuiltExecution.succeeded))
      )
      When("mill scalatest/test core.test -fJ <report> is invoked")
      val humanReadable = new HumanReadableLines
      val json = new RecordingJsonWriter
      stateOfRunHolding(nestingSuite, outcomesSpec, wrappedSpec).writeTo(humanReadable.uncoloured, json)

      Then("the human-readable output holds a line for each suite, scope and test of the JSON output, in the order of a depth-first walk")
      And("each suite's line is its name followed by a colon, and each scope's and test's starts with its label")
      And("a line marks its node's outcome as failed, canceled, ignored or pending, and only then")
      shouldWalkInOrder(suitesScopesAndTests(json), humanReadable.linesWithoutSummaryLine.toList)
    }
  }
}
