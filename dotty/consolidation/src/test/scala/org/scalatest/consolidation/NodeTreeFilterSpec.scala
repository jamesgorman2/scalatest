package org.scalatest.consolidation

import org.scalatest.matchers.should
import org.scalatest.wordspec.AnyWordSpec

final class NodeTreeFilterSpec extends AnyWordSpec with should.Matchers with ConsolidatedRuns {

  private val everyFilteringCharacter: Set[FilteringCharacter] = FilteringCharacter.values.toSet

  private def childEntriesOf(filtered: FilteredNode): Vector[Option[AssembledNode]] =
    filtered match {
      case kept: FilteredNode.Kept => kept.children.map(keptNodeOf)
      case FilteredNode.Omitted => fail("the node is omitted")
    }

  private def keptNodeOf(filtered: FilteredNode): Option[AssembledNode] =
    filtered match {
      case kept: FilteredNode.Kept => Some(kept.node)
      case FilteredNode.Omitted => None
    }

  private def isHeaderOf(filtered: FilteredNode): Boolean =
    filtered match {
      case kept: FilteredNode.Kept => kept.isHeader
      case FilteredNode.Omitted => fail("the node is omitted")
    }

  "A node tree filter" when {
    "a filtering character omits the first of a suite's two tests" should {
      "give each test an entry in order: omitted for the first, and holding the unchanged node for the second" in {
        val stackSpec = assembledTopLevelSuites(suiteNode("StackSpec")(testNode("pushes", BuiltExecution.succeeded), testNode("pops", endedByFailure("""TestFailed(message: "empty")"""))))
        val pops = nodeNamedAmong(stackSpec, "pops")
        val filtered = new NodeTreeFilter(Set(FilteringCharacter.SucceededTests)).filtered(stackSpec.head)
        childEntriesOf(filtered) shouldBe Vector(None, Some(pops))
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
        childEntriesOf(filtered) shouldBe Vector(None, Some(read))
      }
    }
    "a filtering character names a scope that holds a kept test" should {
      "keep the scope as a header" in {
        val queueSpec = assembledTopLevelSuites(suiteNode("QueueSpec")(scopeNode("A queue", BuiltExecution.pending)(testNode("enqueues", BuiltExecution.succeeded))))
        val aQueue = nodeNamedAmong(queueSpec, "A queue")
        isHeaderOf(new NodeTreeFilter(Set(FilteringCharacter.PendingScopes)).filtered(aQueue)) shouldBe true
      }
    }
    "no filtering character names a scope that holds a kept test" should {
      "keep the scope, not as a header" in {
        val queueSpec = assembledTopLevelSuites(suiteNode("QueueSpec")(scopeNode("A queue", BuiltExecution.succeeded)(testNode("enqueues", BuiltExecution.succeeded))))
        val aQueue = nodeNamedAmong(queueSpec, "A queue")
        isHeaderOf(new NodeTreeFilter(Set(FilteringCharacter.PendingScopes)).filtered(aQueue)) shouldBe false
      }
    }
    "a run's output holds only captured lines" should {
      "keep every captured line under every filtering character" in {
        val output = Vector(stdout("connecting"), stderr("slow response"))
        new NodeTreeFilter(everyFilteringCharacter).filtered(output) shouldBe output
      }
    }
  }
}
