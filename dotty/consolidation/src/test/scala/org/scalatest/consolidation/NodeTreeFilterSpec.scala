package org.scalatest.consolidation

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class NodeTreeFilterSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns {

  private val everyFilteringCharacter: Set[FilteringCharacter] = FilteringCharacter.values.toSet

  private def keptOf(filtered: FilteredNode): FilteredNode.Kept =
    filtered match {
      case kept: FilteredNode.Kept => kept
      case FilteredNode.Omitted => fail("the node is omitted")
    }

  private def keptNodeOf(filtered: FilteredNode): Option[AssembledNode] =
    filtered match {
      case kept: FilteredNode.Kept => Some(kept.node)
      case FilteredNode.Omitted => None
    }

  "A node tree filter" when {
    "a filtering character omits the first of a suite's two tests" should {
      "give each test an entry in order: omitted for the first, and holding the unchanged node for the second" in {
        val stackSpec = assembledTopLevelSuites(suiteNode("StackSpec")(testNode("pushes", BuiltExecution.succeeded), testNode("pops", endedByFailure("""TestFailed(message: "empty")"""))))
        val pops = nodeNamedAmong(stackSpec, "pops")
        val filtered = new NodeTreeFilter(Set(FilteringCharacter.SucceededTests)).filtered(stackSpec.head)
        keptOf(filtered).children.map(keptNodeOf) shouldBe Vector(None, Some(pops))
      }
    }
    "a filtering character omits the first of a collapsed scope's two tests" should {
      "give each test an entry in order: omitted for the first, and holding the unchanged node for the second" in {
        val partlyRunSpec = assembledTopLevelSuites(
          suiteNode("PartlyRunSpec", abortedByRuntimeException("database unreachable"))(
            scopeNode("A repo", BuiltExecution.aborted)(testNode("peeks", BuiltExecution.ignored).copy(ignored = true), testNode("read", BuiltExecution.notRun))
          )
        )
        val aRepo = nodeNamedAmong(partlyRunSpec, "A repo")
        val read = nodeNamedAmong(partlyRunSpec, "read")
        val filtered = new NodeTreeFilter(Set(FilteringCharacter.IgnoredTests)).filtered(aRepo)
        keptOf(filtered).children.map(keptNodeOf) shouldBe Vector(None, Some(read))
      }
    }
    "a filtering character names a scope that holds a kept test" should {
      "keep the scope as a header" in {
        val queueSpec = assembledTopLevelSuites(suiteNode("QueueSpec")(scopeNode("A queue", BuiltExecution.pending)(testNode("enqueues", BuiltExecution.succeeded))))
        val aQueue = nodeNamedAmong(queueSpec, "A queue")
        keptOf(new NodeTreeFilter(Set(FilteringCharacter.PendingScopes)).filtered(aQueue)).isHeader shouldBe true
      }
    }
    "no filtering character names a scope that holds a kept test" should {
      "keep the scope, not as a header" in {
        val queueSpec = assembledTopLevelSuites(suiteNode("QueueSpec")(scopeNode("A queue")(testNode("enqueues", BuiltExecution.succeeded))))
        val aQueue = nodeNamedAmong(queueSpec, "A queue")
        keptOf(new NodeTreeFilter(Set(FilteringCharacter.PendingScopes)).filtered(aQueue)).isHeader shouldBe false
      }
    }
    "a filtering character names the middle of a kept test's three messages" should {
      "show the other two, in order" in {
        val stackSpec = assembledTopLevelSuites(
          suiteNode("StackSpec")(testNode("pops", endedByFailure("""TestFailed(message: "the stack is empty")""").withMessages(providedNote("noted"), providedInfo("loaded"), providedAlert("alerted"))))
        )
        val pops = nodeNamedAmong(stackSpec, "pops")
        keptOf(new NodeTreeFilter(Set(FilteringCharacter.InfoMessages)).filtered(pops)).shownMessages.map(_.message.text) shouldBe Vector("noted", "alerted")
      }
    }
    "a filtering character omits one of the two tests of a scope that has not failed" should {
      "keep the scope" in {
        val stackSpec = assembledTopLevelSuites(suiteNode("StackSpec")(scopeNode("A stack")(testNode("clears", BuiltExecution.pending), testNode("pushes", BuiltExecution.succeeded))))
        val aStack = nodeNamedAmong(stackSpec, "A stack")
        new NodeTreeFilter(Set(FilteringCharacter.SucceededTests)).filtered(aStack).isKept shouldBe true
      }
    }
    "every filtering character filters a run's output holding an info beside captured lines" should {
      "keep only the captured lines" in {
        val connecting = stdout("connecting")
        val slowResponse = stderr("slow response")
        val output = Vector(runMessage("""InfoProvided(message: "discovered 1 suite")"""), connecting, slowResponse)
        new NodeTreeFilter(everyFilteringCharacter).filtered(output) shouldBe Vector(connecting, slowResponse)
      }
    }
  }
}
