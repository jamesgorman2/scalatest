package org.scalatest.consolidation

import org.scalatest.consolidation.testresults.state.ExecutionNode
import org.scalatest.consolidation.testresults.state.NodeKind

private[consolidation] object ExecutionNodeTree {

  extension (node: ExecutionNode) {

    def kind: NodeKind = NodeKind.of(node)

    def descendants: Vector[ExecutionNode] = node.children.flatMap(_.withDescendants)

    def withDescendants: Vector[ExecutionNode] = node +: node.descendants

    def ownScopesAndTests: Vector[ExecutionNode] =
      node.children.filter(_.kind.isScopeOrTest).flatMap(child => child +: child.ownScopesAndTests)
  }
}
