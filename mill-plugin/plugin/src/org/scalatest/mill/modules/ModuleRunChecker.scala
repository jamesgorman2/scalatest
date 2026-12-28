package org.scalatest.mill.modules

import mill.api.Logger
import org.scalatest.consolidation.ModuleName
import org.scalatest.mill.evaluation.{TaskEvaluator, TaskResult, typedResultOf}

private[mill] final class ModuleRunChecker(taskEvaluator: TaskEvaluator) {

  /**
   * Checks which modules can run. Every module is checked, even if the check of another module fails. If the evaluation
   * of the checks throws, returns the error as a `Left`.
   *
   * @param modules         the modules, sorted by name
   * @param capturingLogger returns the logger that captures the output of each module's tasks
   */
  def check(modules: Seq[SelectedModule], capturingLogger: ModuleTasks => Logger): Either[Throwable, ModuleRunCheckResult] = {
    val (jvmModules, otherModules) = modules.partition(_.isJvm)
    evaluate(jvmModules, capturingLogger).map { checks =>
      checks.foreach { (module, result) =>
        if (result == TaskResult.NotRun)
          throw new IllegalStateException(s"the check of ${module.displayName} did not run, although no task that it depends on failed")
      }
      val notTestModuleReasons = checks.collect { case (_, TaskResult.Succeeded(Left(reasons))) => reasons }.flatten
      ModuleRunCheckResult(
        runnable = checks.collect { case (_, TaskResult.Succeeded(Right(runnable))) => runnable },
        notTestModules = (otherModules.map(module => NotTestModuleReason.NotJvm(module.name)) ++ notTestModuleReasons).sortBy(_.module.value),
        startFailures = checks.collect { case (module, TaskResult.Failed(message)) => ModuleStartFailure(module, message) },
      )
    }
  }

  private def evaluate(
    modules:         Seq[SelectedModule],
    capturingLogger: ModuleTasks => Logger,
  ): Either[Throwable, Seq[(ModuleName, TaskResult[Either[Seq[NotTestModuleReason], RunnableModule]])]] = {
    val logger = capturingLogger(modules.map(module => module.name -> module.tasks).toMap)
    taskEvaluator.evaluate(modules.map(_.check), logger, onTaskFailure = None).map { evaluated =>
      modules.map(module => module.name -> evaluated.typedResultOf(module.check))
    }
  }
}

/**
 * @param runnable       the modules that can run
 * @param notTestModules the reasons that modules are not test modules, sorted by module name
 * @param startFailures  the modules whose check failed
 */
private[mill] final case class ModuleRunCheckResult(
  runnable:       Seq[RunnableModule],
  notTestModules: Seq[NotTestModuleReason],
  startFailures:  Seq[ModuleStartFailure],
)
