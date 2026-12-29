package org.scalatest.consolidation.testresults.state

import org.scalatest.Assertions

private[state] trait RunTrees extends StateBuilders { this: Assertions =>

  def stateOfEndedRunGiven(notations: String*): ConsolidatedTestResultState = {
    val consolidation = started()
    runOfCoreGiven(consolidation, notations*).end()
    consolidation.state
  }

  def stateOfOpenRunGiven(notations: String*): ConsolidatedTestResultState = {
    val consolidation = started()
    runOfCoreGiven(consolidation, notations*)
    consolidation.state
  }

  /** Each node's name, indented 2 spaces for each level below the first, in tree order. */
  def outlineOf(nodes: Vector[ExecutionNode]): Vector[String] = nodes.flatMap(node => node.name +: outlineOf(node.children).map("  " + _))

  extension (state: ConsolidatedTestResultState) {

    def nodesNamed(name: String): Vector[ExecutionNode] = {
      def withDescendants(node: ExecutionNode): Vector[ExecutionNode] = node +: node.children.flatMap(withDescendants)
      state.onlyRunOfCoreTest.suites.flatMap(withDescendants).filter(_.name == name)
    }

    def outline: Vector[String] = outlineOf(state.onlyRunOfCoreTest.suites)
  }
}
