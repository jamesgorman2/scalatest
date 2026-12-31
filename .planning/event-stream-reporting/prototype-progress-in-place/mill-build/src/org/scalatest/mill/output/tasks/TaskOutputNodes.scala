package org.scalatest.mill.output.tasks

import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.{AddIO, ConsolidatedTestResultStateBuilder}
import org.scalatest.mill.evaluation.UpstreamTasks

final class TaskOutputNodes private(
  byLabel: Map[TaskLabel, AddIO],
  root: AddIO
) {

  /** The node of the first of `labels` that has one, or the root where none has. */
  def of(labels: Seq[TaskLabel]): AddIO =
    labels.iterator.flatMap(byLabel.get).nextOption().getOrElse(root)
}

private[mill] object TaskOutputNodes {

  /**
   * Map each task at or upstream of a module's tasks to that module's node, or to the root where the tests of several
   * modules depend on it. A module's node adds a line written after the module has ended to the root.
   *
   * @param consolidation the root's node, which also takes each module's lines
   * @param tasks         each module's own tasks that its tests depend on
   * @param inputs        the tasks that a task depends on
   */
  def from[T](
    consolidation: ConsolidatedTestResultStateBuilder,
    tasks: Map[ModuleName, Seq[T]],
    inputs: T => Seq[T],
  ): TaskOutputNodes = {
    val labelledNodes = for {
      (module, moduleTasks) <- tasks.toSeq
      // Add the module to the consolidation only when it has output.
      node: AddIO = line => consolidation.addToModuleOrRoot(module, line)
      task <- UpstreamTasks.atOrUpstreamOf(moduleTasks, inputs).toSeq
    } yield {
      TaskLabel(task.toString) -> node
    }
    val byLabel = labelledNodes
      .groupMap((taskLabel, _) => taskLabel)((_, node) => node)
      .map((taskLabel, nodes) => taskLabel -> onlyNodeOr(consolidation, nodes.distinct))
    new TaskOutputNodes(byLabel, consolidation)
  }

  private def onlyNodeOr(root: AddIO, nodes: Seq[AddIO]): AddIO =
    if (nodes.size == 1)
      nodes.head
    else
      root
}
