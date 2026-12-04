package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import scala.collection.mutable

/** A task of a build held in an `InMemoryTaskGraph`. */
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
 * A build's tasks. A test module's goal tasks are its check task and the task that gives its tests their inputs, which
 * takes the module's compile as its input. A module's run task takes that task as its input. A module's compile takes
 * the compile of each module it depends on.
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
