package org.scalatest.mill.modules

import mill.api.{Evaluator, Logger}
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.ConsolidationStateBuilder
import org.scalatest.mill.evaluation.{MillEvaluatedTasks, TaskResult}

/**
 * @param evaluator     the evaluator of the runs. With fail-fast on, it stops dispatching runs once one fails.
 * @param consolidation the consolidation that takes the modules' results
 */
private[mill] final class ModuleRunner(evaluator: Evaluator, consolidation: ConsolidationStateBuilder) {

  /**
   * Run the modules' tests. Each module's results, or the reason its tests did not run, go to the consolidation. Where
   * Mill's evaluation throws, give what it threw as a `Left`, and do not attach a reason to the modules that did not run.
   *
   * A failure after a module has ended goes to the root, and leaves the module's outcome as it is.
   *
   * @param modules         the modules to run
   * @param capturingLogger give the logger that captures the output of each module's tasks
   */
  def run(modules: Seq[RunnableModule], capturingLogger: ModuleTasks => Logger): Either[Throwable, Unit] = {
    val testRuns = modules.map(module => module -> module.testRun(consolidation))
    val logger = capturingLogger(testRuns.map((module, testRun) => module.name -> (module.tasks :+ testRun)).toMap)
    MillEvaluatedTasks.evaluate(evaluator, testRuns.map((_, testRun) => testRun), logger).map { evaluated =>
      testRuns.foreach { (module, testRun) =>
        evaluated.resultOf(testRun) match {
          case TaskResult.Succeeded(_) => ()
          case TaskResult.Failed(message) => attachFailure(module.name, message)
          case TaskResult.NotRun => ModuleStartFailure.notRun(module.name).attachTo(consolidation)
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
