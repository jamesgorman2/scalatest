package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import scala.collection.mutable

private[mill] enum InMemoryTask {
  case Compile(module: ModuleName)
  case Check(module: ModuleName)
  case TestInputs(module: ModuleName)
  case Run(module: ModuleName)

  /** The task's name, which is also the label that Mill's prompt shows for it. */
  override def toString: String =
    this match {
      case Compile(module) => s"${ module.value }.compile"
      case Check(module) => s"check of ${ module.value }"
      case TestInputs(module) => s"test inputs of ${ module.value }"
      case Run(module) => s"run of ${ module.value }"
    }
}

/**
 * A build's tasks, and each task's inputs:
 *  - a test module's own tasks are its check task and its test inputs task, and its run task once its tests run;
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

  def tasksOfTheCheckOf(selection: Seq[ModuleName]): Map[ModuleName, Seq[InMemoryTask]] =
    selection.map(module => module -> Seq(Check(module), TestInputs(module))).toMap

  def tasksOfTheRunOf(selection: Seq[ModuleName]): Map[ModuleName, Seq[InMemoryTask]] =
    tasksOfTheCheckOf(selection).map((module, tasks) => module -> (tasks :+ Run(module)))

  def inputsOf(task: InMemoryTask): Seq[InMemoryTask] =
    task match {
      case Compile(module) => moduleDependencies.getOrElse(module, Vector.empty).map(Compile(_))
      case Check(_) => Nil
      case TestInputs(module) => Seq(Compile(module))
      case Run(module) => Seq(TestInputs(module))
    }
}
