package org.scalatest.mill.modules

import mill.api.{Logger, Task}
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.testresults.state.ConsolidationStateBuilder
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.arguments.HaltOnFailure
import org.scalatest.mill.evaluation.ThrownException

private[mill] type ModuleTasks = Map[ModuleName, Seq[Task[?]]]

/**
 * @param consolidationBuilder the consolidation that takes the modules' results
 * @param moduleRunChecker     check which modules can run
 * @param moduleRunner         run the tests of the modules that can run
 * @param haltOnFailure        whether to run no module's tests once any module's check fails
 * @param modules              the modules, sorted by name
 */
private[mill] final class SelectedModules(
  consolidationBuilder: ConsolidationStateBuilder,
  moduleRunChecker:     ModuleRunChecker,
  moduleRunner:         ModuleRunner,
  haltOnFailure:        HaltOnFailure,
  modules:              Seq[SelectedModule],
) {

  /**
   * Run the modules' tests, unless any selected module is not a test module. Where `haltOnFailure` is true, a module
   * that fails to start stops every other module's tests. Where the fail-fast of `moduleRunner`'s evaluator is on, a
   * run that fails stops any run that has not started.
   */
  def runTests(capturingLogger: ModuleTasks => Logger): Either[ScalatestCommandException, Unit] =
    moduleRunChecker.check(modules, capturingLogger) match {
      case Left(thrown) =>
        Right(failRoot(thrown))
      case Right(checkResult) if checkResult.notTestModules.nonEmpty =>
        Left(ScalatestCommandException.NotTestModules(checkResult.notTestModules, checkResult.startFailures))
      case Right(checkResult) =>
        checkResult.startFailures.foreach(_.attachTo(consolidationBuilder))
        if (haltOnFailure && checkResult.startFailures.nonEmpty)
          checkResult.runnable.foreach(runnable => ModuleStartFailure.notRun(runnable.name).attachTo(consolidationBuilder))
        else
          moduleRunner.run(checkResult.runnable, runTasks => capturingLogger(ownTasks ++ runTasks)).left.foreach(failRoot)
        Right(())
    }

  // The output of a task that the tests of two modules depend on goes to the root, even where the check of one failed.
  private def ownTasks: ModuleTasks = modules.map(module => module.name -> module.tasks).toMap

  private def failRoot(thrown: Throwable): Unit = {
    consolidationBuilder.addFailure(ThrownException.errorOf(thrown))
    modulesNeitherStartedNorEnded.foreach(ModuleStartFailure.notRunAfterRootFailure(_).attachTo(consolidationBuilder))
  }

  private def modulesNeitherStartedNorEnded: Seq[ModuleName] = {
    val state = consolidationBuilder.state
    modules
      .map(_.name)
      .filterNot(name => state.moduleNamed(name).exists(module => module.duration.startedAt.nonEmpty || module.complete))
  }
}
