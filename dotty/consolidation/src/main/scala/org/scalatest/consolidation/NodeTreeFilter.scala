package org.scalatest.consolidation

import org.scalatest.consolidation.ExecutionNodeTree.kind
import org.scalatest.consolidation.testresults.state.ExecutionMessage
import org.scalatest.consolidation.testresults.state.ExecutionNode
import org.scalatest.consolidation.testresults.state.Message
import org.scalatest.consolidation.testresults.state.NodeKind
import org.scalatest.consolidation.testresults.state.NodeOutcome
import org.scalatest.consolidation.testresults.state.RunOutput

/**
 * Decides what a set of output filters omits from the node tree and from a run's output, for each writer that takes
 * output filters.
 *
 * It filters a collapsed node's children the same way as any other node's.
 */
private[consolidation] final class NodeTreeFilter(outputFilters: Set[OutputFilter]) {

  def filtered(node: ExecutionNode): FilteredNode = {
    val children = node.children.map(filtered)
    val keepsAChild = children.exists(_.isKept)
    val isMatched = matches(node)
    val omitsAllChildren = children.nonEmpty && !keepsAChild
    val isOmitted = node.kind match {
      case NodeKind.Suite => false
      case NodeKind.Scope => (isMatched && !keepsAChild) || (omitsAllChildren && !node.failed && !isNotRun(node))
      case NodeKind.Test => isMatched && !keepsAChild
    }
    if (isOmitted)
      FilteredNode.Omitted
    else {
      val isHeader = isMatched && keepsAChild
      val shownMessages = if (isHeader) Vector.empty else node.messages.filterNot(placed => matches(placed.message))
      FilteredNode.Kept(node, shownMessages, children)
    }
  }

  def filtered(output: Vector[RunOutput]): Vector[RunOutput] =
    output.filterNot {
      case RunOutput.Provided(message) => matches(message)
      case RunOutput.Captured(_) => false
    }

  private def isNotRun(node: ExecutionNode): Boolean = node.outcome.exists(_.isInstanceOf[NodeOutcome.NotRun])

  private def matches(node: ExecutionNode): Boolean = outputFilters.exists(_.matches(node))

  private def matches(message: Message): Boolean = outputFilters.exists(_.matches(message))
}

private[consolidation] enum FilteredNode {

  case Omitted

  case Kept(node: ExecutionNode, shownMessages: Vector[ExecutionMessage], children: Vector[FilteredNode])

  def isKept: Boolean =
    this match {
      case Omitted => false
      case _: Kept => true
    }
}
