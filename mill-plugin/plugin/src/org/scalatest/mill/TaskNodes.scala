package org.scalatest.mill

import org.scalatest.consolidation.ModuleName

/**
 * The node that each task's output is captured against: the one selected test module whose tests depend on the
 * task, otherwise the root.
 *
 * @param ownTasks each selected JVM test module's own tasks that its tests depend on, such as its check task and the
 *                 task that gives its tests their inputs
 * @param label    the label that Mill's prompt shows for a task
 * @tparam T the build's handle on a task
 */
private[mill] final class TaskNodes[T](ownTasks: Map[ModuleName, Seq[T]], inputs: T => Seq[T], label: T => TaskLabel) {

  private val nodesByLabel: Map[TaskLabel, OutputNode] =
    ownTasks.toSeq
      .flatMap((module, tasks) => UpstreamTasks.atOrUpstreamOf(tasks, inputs).toSeq.map(task => label(task) -> module))
      .groupMap((taskLabel, _) => taskLabel)((_, module) => module)
      .map((taskLabel, modules) => taskLabel -> TaskNodes.onlyModuleOrRoot(modules.toSet))

  /** Whether the tests of any selected test module depend on the task with this label. */
  def holds(taskLabel: TaskLabel): Boolean = nodesByLabel.contains(taskLabel)

  /** The label's node, or the root where there is not a label or the task with that label is not one the tests of any selected test module depend on. */
  def of(taskLabel: Option[TaskLabel]): OutputNode = taskLabel.flatMap(nodesByLabel.get).getOrElse(OutputNode.Root)

  def withRunTasks(runTasks: Map[ModuleName, T]): TaskNodes[T] = {
    val modules = ownTasks.keySet ++ runTasks.keySet
    val ownAndRunTasks = modules.map(module => module -> (ownTasks.getOrElse(module, Nil) ++ runTasks.get(module))).toMap
    new TaskNodes(ownAndRunTasks, inputs, label)
  }
}

private object TaskNodes {

  private def onlyModuleOrRoot(modules: Set[ModuleName]): OutputNode =
    if (modules.size == 1)
      OutputNode.Module(modules.head)
    else
      OutputNode.Root
}
