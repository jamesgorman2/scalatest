package org.scalatest.mill

import org.scalatest.Assertions
import org.scalatest.consolidation.ModuleName

/**
 * An evaluation of `scalatest/test` in `world`, on the modules that `selectors` name, writing its JSON output to
 * `report`. Run it once: running it freezes the build of `world`.
 *
 * Where a module's tests are held open, the build's run ends while they are still running, and running `scalatest/test`
 * fails the test unless they were held open until their release.
 */
private[mill] final class TestCommandInvocation(world: TestCommandWorld, selectors: Seq[String], report: String) {

  private val held = new HeldModuleBody
  private var heldModule: Option[ModuleName] = None
  private var lateModule: Option[ModuleName] = None
  private var modulesWhoseTestsEnd: Set[ModuleName] = Set.empty
  private var modulesWhoseTestsNeverStart: Set[ModuleName] = Set.empty
  private var evaluationThrows: Option[Throwable] = None
  private var ran = false

  /**
   * Runs `scalatest/test`, then fails the test where the set-up did not take effect, whether `scalatest/test` returns or
   * throws. Where `scalatest/test` throws, the set-up failure holds what it threw as a suppressed exception.
   */
  def run(): Either[TestCommandFailure, Unit] = {
    ran = true
    heldModule match {
      case Some(module) =>
        world.changeEvaluation(new EvaluationEndingWhileTestsRun(_, held, module, lateModule, evaluationThrows))
      case None =>
        evaluationThrows.foreach(thrown => world.changeEvaluation(ThrowingTestCommandBuild.evaluationThrowing(_, modulesWhoseTestsEnd, thrown)))
    }
    val result =
      try world.testCommand.executeWritingJsonOutput(world.outputFiles.pathOf(report), selectors)
      catch {
        case thrown: Throwable =>
          try theSetUpShouldHaveTakenEffect()
          catch {
            case setUpFailure: Throwable =>
              setUpFailure.addSuppressed(thrown)
              throw setUpFailure
          }
          throw thrown
      }
    theSetUpShouldHaveTakenEffect()
    result
  }

  private def theSetUpShouldHaveTakenEffect(): Unit = {
    heldModule.foreach(_ => held.shouldHaveBeenHeldUntilReleased())
    modulesWhoseTestsEnd.filterNot(world.build.modulesWhoseTestsStarted.contains).foreach(module => Assertions.fail(s"the tests of ${module.value} never ran"))
    modulesWhoseTestsNeverStart.filter(world.build.modulesWhoseTestsStarted.contains).foreach(module => Assertions.fail(s"the tests of ${module.value} started"))
  }

  private def requireNotRun(setUp: String): Unit = require(!ran, s"$setUp once scalatest/test has run")

  /**
   * Holds the test `test` of the one selected module running until `scalatest/test` waits for it to end. The test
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
    hold(module)
    world.changeClock(() => clock.now())
    world.changeBuild(_.withTestAlsoRunning(test)(held.holdUntilReleased()).withEventsTimedBy(() => clock.now()))
  }

  /** Holds the tests of `module` open, before any of them starts, until `scalatest/test` waits for them to end. */
  def holdTestsStarted(module: ModuleName): Unit = {
    hold(module)
    world.changeBuild(_.withTestsFirstDoing(module)(held.holdUntilReleased()))
  }

  /**
   * Leaves the tests of the selected module `module` not started at the root failure. Where the world enters such a
   * module after the failure, enters its run as `enterAfterTheFailure` does. Otherwise the build's run never enters it,
   * and running `scalatest/test` fails the test where the module's tests started.
   */
  def leaveTestsNotStarted(module: ModuleName): Unit =
    if (world.entersNotStartedModulesAfterTheFailure)
      enterAfterTheFailure(module)
    else {
      requireNotRun(s"the tests of ${module.value} cannot be left not started")
      require(selectors.contains(module.value), s"${module.value} is not selected, so its tests cannot be left not started")
      modulesWhoseTestsNeverStart += module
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

  private def hold(module: ModuleName): Unit = {
    require(modulesWhoseTestsEnd.isEmpty, s"the tests of ${module.value} cannot be held open while those of ${modulesWhoseTestsEnd.map(_.value).mkString(", ")} end")
    heldModule = Some(module)
  }

  /**
   * Runs the tests of the selected module `module` to their end before the build's evaluation ends, whether it throws
   * or returns. Running `scalatest/test` fails the test where they never ran.
   */
  def endTests(module: ModuleName): Unit = {
    requireNotRun(s"the tests of ${module.value} cannot be made to end")
    require(selectors.contains(module.value), s"${module.value} is not selected, so its tests cannot end")
    heldModule.foreach(heldOpen => throw new IllegalArgumentException(s"the tests of ${module.value} cannot end while those of ${heldOpen.value} are held open"))
    modulesWhoseTestsEnd += module
  }

  private def theOneSelectedModule(except: Option[ModuleName]): ModuleName =
    selectors.filterNot(selector => except.exists(_.value == selector)) match {
      case Seq(module) => ModuleName(module)
      case modules => throw new IllegalArgumentException(s"${modules.size} selected modules could be held open, not one")
    }

  def throwFromTheEvaluation(thrown: Throwable): Unit = {
    requireNotRun("the evaluation cannot be made to throw")
    evaluationThrows = Some(thrown)
  }

  def runWhileTheEvaluationThrows(thrown: Throwable): Either[TestCommandFailure, Unit] = {
    throwFromTheEvaluation(thrown)
    run()
  }

  def runWhileTheTestsThrow(module: ModuleName, thrown: Throwable): Either[TestCommandFailure, Unit] = {
    world.changeBuild(_.withTestsThrowing(module, thrown))
    run()
  }

  def runWhileCheckingAModuleForItsOwnFailureThrows(module: ModuleName, thrown: Throwable): Either[TestCommandFailure, Unit] = {
    world.changeEvaluation(ThrowingTestCommandBuild.failureReadThrowing(_, modulesWhoseTestsEnd, module, thrown))
    run()
  }
}
