package org.scalatest.mill

import org.scalatest.consolidation.ModuleName

/**
 * The test command of `world`, run on the modules that `selectors` name, writing its JSON output to `report`. Run it
 * once: running it freezes the build of `world`.
 */
private[mill] final class TestCommandInvocation(world: TestCommandWorld, selectors: Seq[String], report: String) {

  private val held = new HeldModuleBody
  private var heldModule: Option[ModuleName] = None
  private var lateModule: Option[ModuleName] = None
  private var evaluationThrows: Option[Throwable] = None

  def run(): Either[TestCommandFailure, Unit] = {
    evaluationThrows.foreach(thrown => world.changeEvaluation(evaluationThrowing(_, thrown)))
    world.testCommand.executeWritingJsonOutput(world.outputFiles.pathOf(report), selectors)
  }

  /**
   * Holds the test `test` of `module` running until the test command waits for it to end. The test command and the
   * module's events read their times from one clock.
   */
  def holdTestRunning(module: ModuleName, test: String): Unit = {
    val clock = new TickingClock
    heldModule = Some(module)
    world.changeClock(() => clock.now())
    world.changeBuild(_.withTestAlsoRunning(test)(held.start()).withEventsTimedBy(() => clock.now()))
  }

  /** Holds the tests of `module` open, before any of them starts, until the test command waits for them to end. */
  def holdTestsStarted(module: ModuleName): Unit = {
    heldModule = Some(module)
    world.changeBuild(_.withTestsFirstDoing(module)(held.start()))
  }

  /** Enters the run of `module` once the root has a failure, while the tests of `heldModule` are held open. */
  def enterAfterTheFailure(module: ModuleName, heldModule: ModuleName): Unit = {
    holdTestsStarted(heldModule)
    lateModule = Some(module)
  }

  def theEvaluationHasThrown(thrown: Throwable): Unit = evaluationThrows = Some(thrown)

  def runWhileTheEvaluationThrows(thrown: Throwable): Either[TestCommandFailure, Unit] = {
    theEvaluationHasThrown(thrown)
    run()
  }

  def runWhileTheTestsThrow(module: ModuleName, thrown: Throwable): Either[TestCommandFailure, Unit] = {
    world.changeBuild(_.withTestsThrowing(module, thrown))
    run()
  }

  def runWhileCheckingAModuleForItsOwnFailureThrows(module: ModuleName, thrown: Throwable): Either[TestCommandFailure, Unit] = {
    world.changeEvaluation(ThrowingTestCommandBuild.failureReadThrowing(_, module, thrown))
    run()
  }

  private def evaluationThrowing(build: TestCommandBuild[Unit], thrown: Throwable): TestCommandBuild[Unit] =
    heldModule.fold(ThrowingTestCommandBuild.evaluationThrowing(build, thrown)) { module =>
      new EvaluationEndingWhileTestsRun(build, held, module, lateModule, Some(thrown))
    }
}
