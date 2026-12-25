package org.scalatest.consolidation.testresults.state

import org.scalatest.events.StructureNode

private[consolidation] enum NodeKind(val word: String) {
  case Suite extends NodeKind("suite")
  case Scope extends NodeKind("scope")
  case Test extends NodeKind("test")

  def isScopeOrTest: Boolean = this != Suite
}

private[consolidation] object NodeKind {

  def of(node: StructureNode): NodeKind =
    node match {
      case _: StructureNode.Suite => Suite
      case _: StructureNode.Scope => Scope
      case _: StructureNode.Test  => Test
    }

  def of(node: ExecutionNode): NodeKind =
    node match {
      case _: SuiteState => Suite
      case _: ScopeState => Scope
      case _: TestState  => Test
    }
}
