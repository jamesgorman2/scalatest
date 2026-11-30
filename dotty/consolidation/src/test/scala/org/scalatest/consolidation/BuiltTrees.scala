package org.scalatest.consolidation

import java.time.Instant
import org.scalatest.events.DecodedEvent
import org.scalatest.events.NodeId
import org.scalatest.events.RunOutcome
import org.scalatest.events.StructureNode
import org.scalatest.events.SuiteId
import org.scalatest.events.TestClassName
import org.scalatest.events.TestName

/** A node of a built tree before it is placed: placing it gives it, and each node below it, a `NodeId` and a position. */
private[consolidation] enum BuiltNode {
  case Suite(name: String, className: TestClassName, execution: AssembledExecution, children: Vector[BuiltNode])
  case Scope(name: String, label: String, execution: AssembledExecution, children: Vector[BuiltNode])
  case Test(name: String, label: String, ignored: Boolean, execution: AssembledExecution)
}

private[consolidation] object BuiltNode {

  private final case class Parent(id: NodeId, suite: NodeId, scopeNames: Vector[String])

  def placedAtTopLevel(suites: Vector[Suite]): Vector[AssembledNode] =
    suites.zipWithIndex.map { (suite, position) =>
      val id = NodeId.topLevelSuite(suiteIdOf(suite), suites.take(position).count(sharesSuiteId(suite)))
      placedSuite(suite, id, parent = None, position = None)
    }

  // Numbered as the emitter numbers them: positions count every child of the parent, and a NodeId's index counts the
  // earlier siblings that share its suite ID or scope name.
  private def placedUnder(parent: Parent, children: Vector[BuiltNode]): Vector[AssembledNode] =
    children.zipWithIndex.map { (child, position) =>
      val earlier = children.take(position)
      child match {
        case suite: Suite => {
          val id = NodeId.nestedSuite(parent.id, suiteIdOf(suite), earlier.count(sharesSuiteId(suite)))
          placedSuite(suite, id, Some(parent.id), Some(position))
        }
        case scope: Scope => {
          val id = NodeId.scope(parent.id, scope.name, earlier.count(sharesScopeName(scope)))
          val structure = StructureNode.Scope(id, parent.id, position, scope.name, scope.label)
          AssembledNode(structure, withChildren(scope.execution, Parent(id, parent.suite, parent.scopeNames :+ scope.name), scope.children))
        }
        case test: Test => {
          val id = NodeId.test(parent.suite, TestName((parent.scopeNames :+ test.name).mkString(" ")))
          AssembledNode(StructureNode.Test(id, parent.id, position, test.name, test.label, test.ignored), test.execution)
        }
      }
    }

  private def placedSuite(suite: Suite, id: NodeId, parent: Option[NodeId], position: Option[Int]): AssembledNode = {
    val structure = StructureNode.Suite(id, parent, position, suite.name, suiteIdOf(suite), suite.className)
    AssembledNode(structure, withChildren(suite.execution, Parent(id, id, Vector.empty), suite.children))
  }

  private def withChildren(execution: AssembledExecution, parent: Parent, children: Vector[BuiltNode]): AssembledExecution =
    execution.copy(children = placedUnder(parent, children))

  private def suiteIdOf(suite: Suite): SuiteId = SuiteId(suite.className.value)

  private def sharesSuiteId(suite: Suite)(sibling: BuiltNode): Boolean =
    sibling match {
      case other: Suite => suiteIdOf(other) == suiteIdOf(suite)
      case _ => false
    }

  private def sharesScopeName(scope: Scope)(sibling: BuiltNode): Boolean =
    sibling match {
      case other: Scope => other.name == scope.name
      case _ => false
    }
}

/**
 * Builds `AssembledNode` trees, `AssembledRun`s and `ConsolidatedRoot`s in code, with no event fed. Every value has a
 * default, so a test states only what it asserts on. A suite's class is `samples.<name>`, and its suite ID is its class;
 * a scope's label is its name, and a test's is `- <name>`. Change any other field of a `BuiltNode` with `copy`.
 */
private[consolidation] trait BuiltTrees {

  val module: ModuleName = ModuleName("core.test")

  val buildTool: BuildTool = BuildTool("Mill", "1.3.1")

  def suiteNode(name: String, execution: AssembledExecution = assembledExecution())(children: BuiltNode*): BuiltNode.Suite =
    BuiltNode.Suite(name, TestClassName(s"samples.$name"), execution, children.toVector)

  def scopeNode(name: String, execution: AssembledExecution = assembledExecution())(children: BuiltNode*): BuiltNode.Scope =
    BuiltNode.Scope(name, name, execution, children.toVector)

  def testNode(name: String, execution: AssembledExecution = assembledExecution()): BuiltNode.Test =
    BuiltNode.Test(name, s"- $name", ignored = false, execution)

  /** An execution, without children: the node it is given to places its children in it. */
  def assembledExecution(
    outcome: Option[NodeOutcome] = None,
    index: Option[ExecutionIndex] = Some(ExecutionIndex(1)),
    ending: Option[FailureEnding] = None,
    opening: Option[NodeEvent] = None,
    closing: Option[NodeEvent] = None,
    abortedAt: Option[Instant] = None,
    messages: Vector[PlacedMessage] = Vector.empty
  ): AssembledExecution =
    AssembledExecution(index, outcome, ending, opening, closing, abortedAt, messages, Vector.empty)

  def assembledTopLevelSuites(suites: BuiltNode.Suite*): Vector[AssembledNode] = BuiltNode.placedAtTopLevel(suites.toVector)

  def assembledEventStream(
    topLevelSuites: Seq[BuiltNode.Suite] = Vector.empty,
    outcome: Option[RunOutcome] = Some(RunOutcome.Completed),
    starting: Option[DecodedEvent.RunStarting] = None,
    discovery: Option[RunDiscovery] = None,
    closing: Option[RunClosing] = None,
    abort: Option[DecodedEvent.RunAborted] = None
  ): AssembledEventStream = {
    val suites = assembledTopLevelSuites(topLevelSuites*)
    val suiteClasses = suites.flatMap(_.withDescendants).map(_.node).collect { case suite: StructureNode.Suite => suite.className }.toSet
    AssembledEventStream(starting, discovery, closing, outcome, abort, suiteClasses, suites)
  }

  def assembledRun(
    eventStream: AssembledEventStream = assembledEventStream(),
    worker: Option[Worker] = None,
    output: Vector[RunOutput] = Vector.empty,
    assignedTestClasses: Vector[TestClassName] = Vector.empty,
    module: ModuleName = this.module
  ): AssembledRun =
    AssembledRun(module, worker, eventStream, output, assignedTestClasses)

  def consolidatedModule(
    runs: Seq[AssembledRun] = Vector(assembledRun()),
    name: ModuleName = module,
    times: TimeRange = TimeRange.unmeasured,
    attachments: Attachments = Attachments.none
  ): ConsolidatedModule =
    ConsolidatedModule.of(name, times, runs, attachments)

  def consolidatedRoot(
    modules: Seq[ConsolidatedModule] = Vector(consolidatedModule()),
    times: TimeRange = TimeRange.unmeasured,
    attachments: Attachments = Attachments.none,
    moduleSelectors: Seq[ModuleSelector] = Vector.empty,
    buildTool: BuildTool = this.buildTool
  ): ConsolidatedRoot =
    ConsolidatedRoot(buildTool, moduleSelectors, times, modules.toVector, attachments)
}
