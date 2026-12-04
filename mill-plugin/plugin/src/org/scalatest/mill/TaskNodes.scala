package org.scalatest.mill

import org.scalatest.consolidation.ModuleName

/**
 * The node that each task's output is captured against: the one selected test module whose tests depend on the
 * task, otherwise the root.
 *
 * @param goalTasks each selected JVM test module's own tasks that its tests depend on, such as its check task and the
 *                  task that gives its tests their inputs
 * @param label     the label that Mill's prompt shows for a task
 * @tparam T the build's handle on a task
 */
private[mill] final class TaskNodes[T](goalTasks: Map[ModuleName, Seq[T]], inputs: T => Seq[T], label: T => TaskLabel) {

  private val nodesByLabel: Map[TaskLabel, OutputNode] =
    goalTasks.toSeq
      .flatMap((module, tasks) => UpstreamTasks.atOrUpstreamOf(tasks, inputs).toSeq.map(task => label(task) -> module))
      .groupMap((taskLabel, _) => taskLabel)((_, module) => module)
      .map((taskLabel, modules) => taskLabel -> TaskNodes.onlyModuleOrRoot(modules.toSet))

  /** Whether the tests of any selected test module depend on the task with this label. */
  def holds(taskLabel: TaskLabel): Boolean = nodesByLabel.contains(taskLabel)

  /** The label's node, or the root where there is no label or no selected test module's tests depend on the task with that label. */
  def of(taskLabel: Option[TaskLabel]): OutputNode = taskLabel.flatMap(nodesByLabel.get).getOrElse(OutputNode.Root)

  /** A copy that also holds each module's run task as that module's own task. */
  def withRunTasks(runTasks: Map[ModuleName, T]): TaskNodes[T] = {
    val goalAndRunTasks = runTasks.foldLeft(goalTasks) { case (tasks, (module, runTask)) => tasks.updated(module, tasks.getOrElse(module, Nil) :+ runTask) }
    new TaskNodes(goalAndRunTasks, inputs, label)
  }
}

private object TaskNodes {

  private def onlyModuleOrRoot(modules: Set[ModuleName]): OutputNode =
    if (modules.size == 1)
      OutputNode.Module(modules.head)
    else
      OutputNode.Root
}
