package org.scalatest.mill.modules

import mill.api.Logger
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultStateBuilder
import org.scalatest.mill.arguments.HaltOnFailure
import org.scalatest.mill.evaluation.{TaskEvaluator, TaskResult}
import org.scalatest.mill.workers.{HaltOnFirstFailure, TestQueueDrain}

/**
 * @param consolidation  receives the modules' results
 * @param testQueueDrain stops the waiting test classes of each module from starting
 */
private[mill] final class ModuleRunner(
  taskEvaluator:  TaskEvaluator,
  consolidation:  ConsolidatedTestResultStateBuilder,
  haltOnFailure:  HaltOnFailure,
  testQueueDrain: TestQueueDrain = new TestQueueDrain(),
) {

  /**
   * Runs the modules' tests. The consolidation receives each module's results, or the reason that its tests did not run.
   *
   *  - If the evaluation throws, returns the error as a `Left`. The consolidation then does not receive a reason for the
   *    modules that did not run.
   *  - If a module fails after it has ended, the failure is attached to the root. The module's outcome does not change.
   *  - If `scalatest/test` halts before a module's tests start, the module ends as not run. [[RunnableModule.testRun]]
   *    describes the exceptions.
   *
   * @param capturingLogger returns the logger that captures the output of each module's tasks
   */
  def run(modules: Seq[RunnableModule], capturingLogger: ModuleTasks => Logger): Either[Throwable, Unit] = {
    val haltOnFirstFailure = new HaltOnFirstFailure(
      haltOnFailure,
      drainQueues = () => testQueueDrain.drainAll(modules.map(_.moduleDirectory)),
      onDrainError = thrown => consolidation.addFailure(s"Could not stop the waiting test classes from starting: $thrown"),
    )
    val testRuns = modules.map(module => module -> module.testRun(consolidation, haltOnFirstFailure))
    val logger = capturingLogger(testRuns.map((module, testRun) => module.name -> (module.tasks :+ testRun)).toMap)
    val onTaskFailure = Option.when(haltOnFailure)(() => haltOnFirstFailure.halt())
    taskEvaluator.evaluate(testRuns.map((_, testRun) => testRun), logger, onTaskFailure).map { evaluated =>
      testRuns.foreach { (module, testRun) =>
        evaluated.resultOf(testRun) match {
          case TaskResult.Succeeded(_) => ()
          case TaskResult.Failed(message) => attachFailure(module.name, message)
          case TaskResult.NotRun => consolidation.module(module.name).endAsNotRun()
        }
      }
    }
  }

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
