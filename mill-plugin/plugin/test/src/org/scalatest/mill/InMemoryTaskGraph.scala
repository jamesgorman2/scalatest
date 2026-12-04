package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import scala.collection.mutable

/**
 * A build's tasks, each held by its label. A test module's goal tasks are its check task and the task that gives its
 * tests their inputs, which takes the module's compile as its input. A module's run task takes that task as its input.
 * A module's compile takes the compile of each module it depends on.
 */
private[mill] final class InMemoryTaskGraph {

  import InMemoryTaskGraph.*

  private val compileInputs = mutable.Map.empty[TaskLabel, Vector[TaskLabel]]

  def addDependency(dependents: Seq[String], dependency: String): Unit =
    dependents.foreach { dependent =>
      compileInputs.update(compileOf(dependent), compileInputs.getOrElse(compileOf(dependent), Vector.empty) :+ compileOf(dependency))
    }

  def taskNodesOf(selection: Seq[ModuleName]): TaskNodes[TaskLabel] =
    new TaskNodes(selection.map(module => module -> Seq(checkOf(module.value), testInputsOf(module.value))).toMap, inputsOf, identity)

  def runTasksOf(selection: Seq[ModuleName]): Map[ModuleName, TaskLabel] = selection.map(module => module -> runOf(module.value)).toMap

  private def inputsOf(task: TaskLabel): Seq[TaskLabel] =
    task.value match {
      case TestInputsTask(module) => Seq(compileOf(module))
      case RunTask(module) => Seq(testInputsOf(module))
      case _ => compileInputs.getOrElse(task, Vector.empty)
    }
}

private[mill] object InMemoryTaskGraph {

  private val TestInputsTask = "test inputs of (.+)".r

  private val RunTask = "run of (.+)".r

  def compileOf(module: String): TaskLabel = TaskLabel(s"$module.compile")

  def checkOf(module: String): TaskLabel = TaskLabel(s"check of $module")

  def testInputsOf(module: String): TaskLabel = TaskLabel(s"test inputs of $module")

  def runOf(module: String): TaskLabel = TaskLabel(s"run of $module")
}
