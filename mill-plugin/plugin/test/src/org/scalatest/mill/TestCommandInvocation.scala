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
  private var heldModule: Option[ModuleName] = None
  private var lateModule: Option[ModuleName] = None
  private var modulesWhoseTestsEnd: Set[ModuleName] = Set.empty
  private var evaluationThrows: Option[Throwable] = None

  def run(): Either[TestCommandFailure, Unit] = {
    heldModule match {
      case Some(module) =>
        require(modulesWhoseTestsEnd.isEmpty, s"the tests of ${modulesWhoseTestsEnd.map(_.value).mkString(", ")} cannot end while those of ${module.value} are held open")
        world.changeEvaluation(new EvaluationEndingWhileTestsRun(_, held, module, lateModule, evaluationThrows))
      case None =>
        evaluationThrows.foreach(thrown => world.changeEvaluation(ThrowingTestCommandBuild.evaluationThrowing(_, modulesWhoseTestsEnd, thrown)))
    }
    val result = world.testCommand.executeWritingJsonOutput(world.outputFiles.pathOf(report), selectors)
    heldModule.foreach(_ => held.shouldHaveBeenHeldUntilReleased())
    result
  }

  /**
   * Holds the test `test` of the one selected module running until the test command waits for it to end. The test
   * command and the module's events read their times from one clock.
   */
  def holdTestRunning(test: String): Unit = holdRunning(theOneSelectedModule(except = None), test)

  /** Gives `module` the test `test`, which succeeds, and holds it running as `holdTestRunning` does. */
  def holdTestRunningIn(module: ModuleName, test: String): Unit = {
    world.changeBuild(_.withTestWhichSucceeds(module, test))
    holdRunning(module, test)
  }

  private def holdRunning(module: ModuleName, test: String): Unit = {
    val clock = new TickingClock
    heldModule = Some(module)
    world.changeClock(() => clock.now())
    world.changeBuild(_.withTestAlsoRunning(test)(held.holdUntilReleased()).withEventsTimedBy(() => clock.now()))
  }

  /** Holds the tests of `module` open, before any of them starts, until the test command waits for them to end. */
  def holdTestsStarted(module: ModuleName): Unit = {
    heldModule = Some(module)
    world.changeBuild(_.withTestsFirstDoing(module)(held.holdUntilReleased()))
  }

  /**
   * Enters the run of `module` once the root has a failure, while the tests of the one other selected module are held
   * open as `holdTestsStarted` holds them, except that they are held until that entry has returned, whatever the test
   * command is doing.
   */
  def enterAfterTheFailure(module: ModuleName): Unit = {
    holdTestsStarted(theOneSelectedModule(except = Some(module)))
    lateModule = Some(module)
  }

  /**
   * Runs the tests of `module` to their end before the build's evaluation ends, whether it throws or returns. Running
   * the test command fails the test where the tests of a module are also held open.
   */
  def endTests(module: ModuleName): Unit = modulesWhoseTestsEnd += module

  private def theOneSelectedModule(except: Option[ModuleName]): ModuleName =
    selectors.filterNot(selector => except.exists(_.value == selector)) match {
      case Seq(module) => ModuleName(module)
      case modules => throw new IllegalArgumentException(s"${modules.size} selected modules could be held open, not one")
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
