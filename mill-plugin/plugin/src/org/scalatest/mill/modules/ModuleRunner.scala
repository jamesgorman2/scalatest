package org.scalatest.mill.modules

import mill.api.Logger
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.ConsolidationStateBuilder
import org.scalatest.mill.arguments.HaltOnFailure
import org.scalatest.mill.evaluation.{TaskEvaluator, TaskResult}
import org.scalatest.mill.workers.TaskDrain

import java.util.concurrent.atomic.AtomicBoolean

/**
 * @param taskEvaluator evaluate the runs
 * @param consolidation the consolidation that takes the modules' results
 * @param haltOnFailure whether `scalatest/test` starts no further module's tests, test worker or waiting test class once it
 *                      knows of a failure
 * @param taskDrain     keep the waiting test classes of each module from starting
 */
private[mill] final class ModuleRunner(
  taskEvaluator: TaskEvaluator,
  consolidation: ConsolidationStateBuilder,
  haltOnFailure: HaltOnFailure,
  taskDrain:     TaskDrain = new TaskDrain(),
) {

  private val hasHalted: AtomicBoolean = new AtomicBoolean(false)

  /**
   * Run the modules' tests. Each module's results, or the reason its tests did not run, go to the consolidation. Where
   * the evaluation throws, give what it threw as a `Left`, and do not attach a reason to the modules that did not run.
   *
   * A failure after a module has ended goes to the root, and leaves the module's outcome as it is. A module whose tests had
   * not started when `scalatest/test` halted ends as not run, except as [[RunnableModule.testRun]] states.
   *
   * @param modules         the modules to run
   * @param capturingLogger give the logger that captures the output of each module's tasks
   */
  def run(modules: Seq[RunnableModule], capturingLogger: ModuleTasks => Logger): Either[Throwable, Unit] = {
    val onFailure = Option.when(haltOnFailure)(() => halt(modules))
    onFailure.foreach(consolidation.onFailure)
    val testRuns = modules.map(module => module -> module.testRun(consolidation, hasHalted = () => hasHalted.get))
    val logger = capturingLogger(testRuns.map((module, testRun) => module.name -> (module.tasks :+ testRun)).toMap)
    taskEvaluator.evaluate(testRuns.map((_, testRun) => testRun), logger, onTaskFailure = onFailure).map { evaluated =>
      testRuns.foreach { (module, testRun) =>
        evaluated.resultOf(testRun) match {
          case TaskResult.Succeeded(_) => ()
          case TaskResult.Failed(message) => attachFailure(module.name, message)
          case TaskResult.NotRun => consolidation.module(module.name).endAsNotRun()
        }
      }
    }
  }

  // Called on Mill's threads and on those of the event log readers, and by several at once.
  //
  // The flag must be set before the drain. A module reads the flag again once it has laid out its queues, so a module that
  // lays them out too late for the drain to find them starts no worker.
  private def halt(modules: Seq[RunnableModule]): Unit =
    if (hasHalted.compareAndSet(false, true)) taskDrain.drainAll(modules.map(_.outputDirectory))

  private def attachFailure(module: ModuleName, message: String): Unit =
    consolidation.state.moduleNamed(module).filter(_.complete) match {
      case None =>
        ModuleStartFailure(module, message).attachTo(consolidation)
      case Some(ended) if !ended.failed =>
        consolidation.addFailure(s"${module.displayName} failed after its tests ended: $message")
      case Some(_) =>
        // The task fails where the module's tests failed, and the module already shows why.
        ()
    }
}
