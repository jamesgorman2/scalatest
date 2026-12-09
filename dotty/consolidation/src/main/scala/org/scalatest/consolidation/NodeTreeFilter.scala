package org.scalatest.consolidation

/**
 * Decides what a set of output filters omits from the node tree and from a run's output, for each writer that takes
 * output filters.
 *
 * It filters a collapsed node's children the same way as any other node's.
 */
private[consolidation] final class NodeTreeFilter(outputFilters: Set[OutputFilter]) {

  def filtered(node: AssembledNode): FilteredNode = {
    val children = node.execution.children.map(filtered)
    val keepsAChild = children.exists(_.isKept)
    val isMatched = matches(node)
    val omitsAllChildren = children.nonEmpty && !keepsAChild
    val isOmitted = node.kind match {
      case NodeKind.Suite => false
      case NodeKind.Scope => (isMatched && !keepsAChild) || (omitsAllChildren && !node.failed)
      case NodeKind.Test => isMatched && !keepsAChild
    }
    if (isOmitted)
      FilteredNode.Omitted
    else {
      val isHeader = isMatched && keepsAChild
      val shownMessages = if (isHeader) Vector.empty else node.execution.messages.filterNot(placed => matches(placed.message))
      FilteredNode.Kept(node, shownMessages, children)
    }
  }

  def filtered(output: Vector[RunOutput]): Vector[RunOutput] =
    output.filterNot {
      case RunOutput.Message(message) => matches(message)
      case RunOutput.Captured(_) => false
    }

  private def matches(node: AssembledNode): Boolean = outputFilters.exists(_.matches(node))

  private def matches(message: ProvidedMessage): Boolean = outputFilters.exists(_.matches(message))
}

private[consolidation] enum FilteredNode {

  case Omitted

  case Kept(node: AssembledNode, shownMessages: Vector[PlacedMessage], children: Vector[FilteredNode])

  def isKept: Boolean =
    this match {
      case Omitted => false
      case _: Kept => true
    }
}
