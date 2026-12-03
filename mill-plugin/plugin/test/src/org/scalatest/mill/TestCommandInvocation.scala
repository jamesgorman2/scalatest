package org.scalatest.mill

import org.scalatest.consolidation.ModuleName

/**
 * The test command of `world`, run on the modules that `selectors` name, writing its JSON output to `report`. Run it
 * once: running it freezes the build of `world`.
 *
 * Where a module's tests are held open, the build's run ends while they are still running, and running the test command
 * fails the test unless they were held open until their release.
 */
private[mill] final class TestCommandInvocation(world: TestCommandWorld, selectors: Seq[String], report: String) {

  private val held = new HeldModuleBody
  private var heldModuleIn: Option[RecordingTestCommandBuild => ModuleName] = None
  private var lateModule: Option[ModuleName] = None
  private var evaluationThrows: Option[Throwable] = None

  def run(): Either[TestCommandFailure, Unit] = {
    heldModuleIn match {
      case Some(heldModuleOf) =>
        world.changeEvaluation(new EvaluationEndingWhileTestsRun(_, held, heldModuleOf(world.build), lateModule, evaluationThrows))
      case None =>
        evaluationThrows.foreach(thrown => world.changeEvaluation(ThrowingTestCommandBuild.evaluationThrowing(_, thrown)))
    }
    val result = world.testCommand.executeWritingJsonOutput(world.outputFiles.pathOf(report), selectors)
    heldModuleIn.foreach(_ => held.shouldHaveBeenHeldUntilReleased())
    result
  }

  /**
   * Holds the test `test` running until the test command waits for it to end. The test command and the events of the
   * module holding `test` read their times from one clock.
   */
  def holdTestRunning(test: String): Unit = {
    val clock = new TickingClock
    heldModuleIn = Some(_.moduleHolding(test))
    world.changeClock(() => clock.now())
    world.changeBuild(_.withTestAlsoRunning(test)(held.holdUntilReleased()).withEventsTimedBy(() => clock.now()))
  }

  /** Gives `module` the test `test`, which succeeds, and holds it running as `holdTestRunning` does. */
  def holdTestRunningIn(module: ModuleName, test: String): Unit = {
    world.changeBuild(_.withTestWhichSucceeds(module, test))
    holdTestRunning(test)
  }

  /** Holds the tests of `module` open, before any of them starts, until the test command waits for them to end. */
  def holdTestsStarted(module: ModuleName): Unit = {
    heldModuleIn = Some(_ => module)
    world.changeBuild(_.withTestsFirstDoing(module)(held.holdUntilReleased()))
  }

  /**
   * Enters the run of `module` once the root has a failure, while the tests of the one other selected module are held
   * open.
   */
  def enterAfterTheFailure(module: ModuleName): Unit = {
    val otherModule = selectors.filterNot(_ == module.value) match {
      case Seq(other) => ModuleName(other)
      case others => throw new IllegalArgumentException(s"${others.size} modules other than ${module.value} are selected, not one")
    }
    holdTestsStarted(otherModule)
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
}
