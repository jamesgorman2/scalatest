package org.scalatest.consolidation

import org.scalatest.consolidation.testresults.state.ExecutionNode
import org.scalatest.consolidation.testresults.state.RunOutput
import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class NodeTreeFilterSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns {

  private val everyOutputFilter: Set[OutputFilter] = OutputFilter.values.toSet

  private def topLevelSuitesOf(suite: BuiltNode.Suite): Vector[ExecutionNode] = stateOfRunHolding(suite).topLevelSuites

  private def keptOf(filtered: FilteredNode): FilteredNode.Kept =
    filtered match {
      case kept: FilteredNode.Kept => kept
      case FilteredNode.Omitted => fail("the node is omitted")
    }

  private def keptNodeOf(filtered: FilteredNode): Option[ExecutionNode] =
    filtered match {
      case kept: FilteredNode.Kept => Some(kept.node)
      case FilteredNode.Omitted => None
    }

  "A node tree filter" when {
    "an output filter omits the first of a suite's two tests" should {
      "give each test an entry in order: omitted for the first, and holding the unchanged node for the second" in {
        val stackSpec = topLevelSuitesOf(suiteNode("StackSpec")(testNode("pushes", BuiltExecution.succeeded), testNode("pops", endedByFailure("""TestFailed(message: "empty")"""))))
        val pops = nodeNamedAmong(stackSpec, "pops")
        val filtered = new NodeTreeFilter(Set(OutputFilter.SucceededTests)).filtered(stackSpec.head)
        keptOf(filtered).children.map(keptNodeOf) shouldBe Vector(None, Some(pops))
      }
    }
    "an output filter omits the first of a collapsed scope's two tests" should {
      "give each test an entry in order: omitted for the first, and holding the unchanged node for the second" in {
        val partlyRunSpec = topLevelSuitesOf(
          suiteNode("PartlyRunSpec", abortedByRuntimeException("database unreachable"))(
            scopeNode("A repo", BuiltExecution.unclosed)(testNode("peeks", BuiltExecution.ignored), testNode("read", BuiltExecution.notRun))
          )
        )
        val aRepo = nodeNamedAmong(partlyRunSpec, "A repo")
        val read = nodeNamedAmong(partlyRunSpec, "read")
        val filtered = new NodeTreeFilter(Set(OutputFilter.IgnoredTests)).filtered(aRepo)
        keptOf(filtered).children.map(keptNodeOf) shouldBe Vector(None, Some(read))
      }
    }
    "an output filter matches the middle of a kept test's three messages" should {
      "show the other two, in order" in {
        val stackSpec = topLevelSuitesOf(
          suiteNode("StackSpec")(testNode("pops", endedByFailure("""TestFailed(message: "the stack is empty")""").withMessages(providedNote("noted"), providedInfo("loaded"), providedAlert("alerted"))))
        )
        val pops = nodeNamedAmong(stackSpec, "pops")
        keptOf(new NodeTreeFilter(Set(OutputFilter.InfoMessages)).filtered(pops)).shownMessages.map(_.message.text) shouldBe Vector("noted", "alerted")
      }
    }
    "an output filter omits one of the two tests of a scope that has not failed" should {
      "keep the scope" in {
        val stackSpec = topLevelSuitesOf(suiteNode("StackSpec")(scopeNode("A stack")(testNode("clears", BuiltExecution.pending), testNode("pushes", BuiltExecution.succeeded))))
        val aStack = nodeNamedAmong(stackSpec, "A stack")
        new NodeTreeFilter(Set(OutputFilter.SucceededTests)).filtered(aStack).isKept shouldBe true
      }
    }
    "an output filter omits the only test of a scope that is not run" should {
      "keep the scope" in {
        val aHistory = nodeNamedAmong(stateOfCalculatorSuiteHaltedByAdds.topLevelSuites, "A history")
        new NodeTreeFilter(Set(OutputFilter.IgnoredTests)).filtered(aHistory).isKept shouldBe true
      }
    }
    "every output filter filters a run's output holding an info beside captured lines" should {
      "keep only the captured lines" in {
        val connecting = stdout("connecting")
        val slowResponse = stderr("slow response")
        val output = stateOfRuns(builtRun(output = Vector(runMessage("""InfoProvided(message: "discovered 1 suite")"""), connecting, slowResponse))).onlyRunOfCoreTest.output
        new NodeTreeFilter(everyOutputFilter).filtered(output) shouldBe Vector(RunOutput.Captured(connecting), RunOutput.Captured(slowResponse))
      }
    }
  }
}
