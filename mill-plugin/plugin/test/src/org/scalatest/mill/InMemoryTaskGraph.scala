package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import scala.collection.mutable

private[mill] enum InMemoryTask {
  case Compile(module: ModuleName)
  case Check(module: ModuleName)
  case TestInputs(module: ModuleName)
  case Run(module: ModuleName)

  def label: TaskLabel =
    this match {
      case Compile(module) => TaskLabel(s"${ module.value }.compile")
      case Check(module) => TaskLabel(s"check of ${ module.value }")
      case TestInputs(module) => TaskLabel(s"test inputs of ${ module.value }")
      case Run(module) => TaskLabel(s"run of ${ module.value }")
    }
}

/**
 * A build's tasks, and each task's inputs:
 *  - a test module's own tasks are its check task and its test inputs task;
 *  - a check task does not take inputs;
 *  - a test inputs task takes the module's compile;
 *  - a run task takes the module's test inputs task;
 *  - a compile takes the compile of each module the module depends on.
 */
private[mill] final class InMemoryTaskGraph {

  import InMemoryTask.*

  private val moduleDependencies = mutable.Map.empty[ModuleName, Vector[ModuleName]]

  def addModuleDependency(dependents: Seq[ModuleName], dependency: ModuleName): Unit =
    dependents.foreach { dependent =>
      moduleDependencies.update(dependent, moduleDependencies.getOrElse(dependent, Vector.empty) :+ dependency)
    }

  def taskNodesOf(selection: Seq[ModuleName]): TaskNodes[InMemoryTask] =
    new TaskNodes(selection.map(module => module -> Seq(Check(module), TestInputs(module))).toMap, inputsOf, _.label)

  def runTasksOf(selection: Seq[ModuleName]): Map[ModuleName, InMemoryTask] = selection.map(module => module -> Run(module)).toMap

  private def inputsOf(task: InMemoryTask): Seq[InMemoryTask] =
    task match {
      case Compile(module) => moduleDependencies.getOrElse(module, Vector.empty).map(Compile(_))
      case Check(_) => Nil
      case TestInputs(module) => Seq(Compile(module))
      case Run(module) => Seq(TestInputs(module))
    }
}
