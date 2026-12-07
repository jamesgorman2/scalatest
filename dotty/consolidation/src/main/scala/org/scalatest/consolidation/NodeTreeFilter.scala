package org.scalatest.consolidation

/**
 * Decides what a set of filtering characters omits from the node tree and from a run's output, for each writer that
 * takes filtering characters. Suites are never omitted.
 *
 * It filters a collapsed node's children the same way as any other node's.
 */
private[consolidation] final class NodeTreeFilter(filteringCharacters: Set[FilteringCharacter]) {

  def filtered(node: AssembledNode): FilteredNode = {
    val children = node.execution.children.map(filtered)
    val keepsAChild = children.exists(_.isKept)
    val isNamed = names(node)
    val omitsAllChildren = children.nonEmpty && !keepsAChild
    val isOmitted = node.kind match {
      case NodeKind.Suite => false
      case NodeKind.Scope => (isNamed && !keepsAChild) || (omitsAllChildren && !node.failed)
      case NodeKind.Test => isNamed && !keepsAChild
    }
    if (isOmitted)
      FilteredNode.Omitted
    else {
      val isHeader = isNamed && keepsAChild
      val shownMessages = if (isHeader) Vector.empty else node.execution.messages.filterNot(placed => names(placed.message))
      FilteredNode.Kept(node, isHeader, shownMessages, children)
    }
  }

  def filtered(output: Vector[RunOutput]): Vector[RunOutput] =
    output.filterNot {
      case RunOutput.Message(message) => names(message)
      case RunOutput.Captured(_) => false
    }

  private def names(node: AssembledNode): Boolean = filteringCharacters.exists(_.names(node))

  private def names(message: ProvidedMessage): Boolean = filteringCharacters.exists(_.names(message))
}

/**
 * A node as filtering characters leave it: omitted, or kept. A kept node has an entry for each of its children, omitted
 * ones included, because a shown message's `childrenBefore` counts all the node's children.
 */
private[consolidation] enum FilteredNode {

  case Omitted

  case Kept(node: AssembledNode, isHeader: Boolean, shownMessages: Vector[PlacedMessage], children: Vector[FilteredNode])

  def isKept: Boolean =
    this match {
      case Omitted => false
      case _: Kept => true
    }
}
