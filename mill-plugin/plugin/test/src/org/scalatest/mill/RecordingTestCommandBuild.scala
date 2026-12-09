package org.scalatest.mill

import java.time.Instant
import org.scalatest.consolidation.CapturedLine
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName

/**
 * A build that:
 *
 *  - selects the given modules that the module selectors name, in name order as Mill does, and resolves each selector
 *    to its module;
 *  - first does what the check is told to do first, then checks each module as runnable unless told otherwise;
 *  - inside each module's `ModuleRun`:
 *     - first does what the module's tests are told to do first;
 *     - then throws what they are told to throw, if anything;
 *     - otherwise adds to the consolidation the run of the module's sample suites that the class globs keep or, for a
 *       module without sample suites, one line of its stdout;
 *  - never enters the `ModuleRun` of a module whose tests depend on a failed task;
 *  - records each step it takes, each module it is asked to run, each module whose tests start and each test that runs.
 */
private[mill] final class RecordingTestCommandBuild(
    modules: Seq[SelectedModule[Unit]],
    suites: Map[ModuleName, Seq[SampleSuite]] = Map.empty,
    checkFailures: Map[ModuleName, String] = Map.empty,
    checks: Map[ModuleName, ModuleCheck] = Map.empty,
    checkFirstDoing: () => Unit = () => (),
    upstreamFailures: Map[ModuleName, String] = Map.empty,
    testsFirstDoing: Map[ModuleName, () => Unit] = Map.empty,
    testsThrowing: Map[ModuleName, Throwable] = Map.empty,
    eventClock: Option[() => Instant] = None,
    steps: RecordedSteps = new RecordedSteps
) extends TestCommandBuild[Unit] {

  private var modulesAskedToRun = Seq.empty[RunnableModule[Unit]]
  private var startedModules = Seq.empty[ModuleName]

  val testsRun: TestsRun = new TestsRun

  def askedToRun: Seq[RunnableModule[Unit]] = modulesAskedToRun

  def modulesWhoseTestsStarted: Seq[ModuleName] = synchronized(startedModules)

  def select(moduleSelectors: Seq[ModuleSelectorArgument]): Either[TestCommandFailure, SelectedModules[Unit]] = {
    steps.take("select the modules")
    Right(
      SelectedModules(
        modules.filter(module => moduleSelectors.exists(RecordingTestCommandBuild.names(module))).sortBy(_.name.value),
        moduleSelectors.map(selector => selector.resolvedTo(modules.filter(RecordingTestCommandBuild.names(_)(selector)).map(_.name).toVector))
      )
    )
  }

  def check(modules: Seq[SelectedModule[Unit]]): SelectedModule[Unit] => Either[String, ModuleCheck] = {
    checkFirstDoing()
    modules.foreach(module => steps.take(s"check ${module.name.value}"))
    module => checkFailures.get(module.name).toLeft(checks.getOrElse(module.name, RecordingTestCommandBuild.runnableCheck))
  }

  def run(moduleRuns: Seq[ModuleRun[Unit]], classGlobs: Seq[ClassGlob], consolidation: Consolidation): ModuleRun[Unit] => Option[String] = {
    moduleRuns.foreach { moduleRun =>
      val module = moduleRun.module
      steps.take(s"run ${module.name.value}")
      // Mill skips every task downstream of a failed one.
      if (!upstreamFailures.contains(module.name))
        moduleRun.enter(runTests(module, classGlobs, consolidation))
    }
    modulesAskedToRun = modulesAskedToRun ++ moduleRuns.map(_.module)
    moduleRun => upstreamFailures.get(moduleRun.module.name)
  }

  private def runTests(module: RunnableModule[Unit], classGlobs: Seq[ClassGlob], consolidation: Consolidation): Unit = {
    synchronized { startedModules = startedModules :+ module.name }
    testsFirstDoing.get(module.name).foreach(effect => effect())
    testsThrowing.get(module.name).foreach(thrown => throw thrown)
    addRunOrOutput(module, classGlobs, consolidation)
  }

  private def addRunOrOutput(module: RunnableModule[Unit], classGlobs: Seq[ClassGlob], consolidation: Consolidation): Unit =
    suites.get(module.name) match {
      case Some(moduleSuites) =>
        val keptSuites = moduleSuites.filter(suite => ClassGlob.keeping(classGlobs)(suite.className)).map(_.recordingRunsIn(testsRun))
        eventClock match {
          case Some(now) => SampleSuite.addRun(consolidation, module.name, keptSuites, now)
          case None => SampleSuite.addRun(consolidation, module.name, keptSuites)
        }
      case None => consolidation.addModuleOutput(module.name, CapturedLine.Stdout(s"${module.name.value} ran"))
    }

  def allowingWritesAnywhere[A](write: => A): A = steps.allowingWritesAnywhere(write)

  private def copy(
      modules: Seq[SelectedModule[Unit]] = this.modules,
      suites: Map[ModuleName, Seq[SampleSuite]] = this.suites,
      checkFailures: Map[ModuleName, String] = this.checkFailures,
      checks: Map[ModuleName, ModuleCheck] = this.checks,
      checkFirstDoing: () => Unit = this.checkFirstDoing,
      upstreamFailures: Map[ModuleName, String] = this.upstreamFailures,
      testsFirstDoing: Map[ModuleName, () => Unit] = this.testsFirstDoing,
      testsThrowing: Map[ModuleName, Throwable] = this.testsThrowing,
      eventClock: Option[() => Instant] = this.eventClock
  ): RecordingTestCommandBuild =
    new RecordingTestCommandBuild(modules, suites, checkFailures, checks, checkFirstDoing, upstreamFailures, testsFirstDoing, testsThrowing, eventClock, steps)

  /** This build, also holding the module, which its check gives `check`. */
  def withModule(module: SelectedModule[Unit], check: ModuleCheck): RecordingTestCommandBuild =
    copy(modules = modules :+ module, checks = checks.updated(module.name, check))

  /** This build, also holding the JVM module `name`, whose check does not find ScalaTest among its dependencies. */
  def withModuleNotTestingWithScalaTest(name: String): RecordingTestCommandBuild =
    withModule(RecordingTestCommandBuild.jvmModule(name), ModuleCheck(Nil, Set.empty))

  /** This build, also holding the JVM module `name`, whose check fails with `message`. */
  def withModuleFailingItsCheck(name: String, message: String): RecordingTestCommandBuild =
    withJvmModule(name).withCheckFailing(ModuleName(name), message)

  /** This build, in which the check of `module` fails with `message`. */
  def withCheckFailing(module: ModuleName, message: String): RecordingTestCommandBuild =
    copy(checkFailures = checkFailures.updated(module, message))

  /** This build, whose check first does what `effect` does. */
  def withCheckFirstDoing(effect: => Unit): RecordingTestCommandBuild = copy(checkFirstDoing = () => effect)

  /** This build, also holding the JVM module `name`, whose tests depend on a task that fails with `failure`. */
  def withModuleFailingUpstreamOfItsTests(name: String, failure: String): RecordingTestCommandBuild =
    withJvmModule(name).withUpstreamFailure(ModuleName(name), failure)

  /** This build, in which the tests of `module` depend on a task that fails with `failure`. */
  def withUpstreamFailure(module: ModuleName, failure: String): RecordingTestCommandBuild =
    copy(upstreamFailures = upstreamFailures.updated(module, failure))

  private def withJvmModule(name: String): RecordingTestCommandBuild = copy(modules = modules :+ RecordingTestCommandBuild.jvmModule(name))

  /** This build, with the module holding `moduleSuites` in place of its own. */
  def withSuites(module: ModuleName, moduleSuites: Seq[SampleSuite]): RecordingTestCommandBuild =
    copy(suites = suites.updated(module, moduleSuites))

  /** This build, with the module holding only StackSuite, whose one test `test` succeeds. */
  def withTestWhichSucceeds(module: ModuleName, test: String): RecordingTestCommandBuild =
    withSuites(module, Seq(SampleSuite.stackSuiteHoldingOnly(test)))

  /** This build, in which the tests of `module`, once they start, first do what `effect` does. */
  def withTestsFirstDoing(module: ModuleName)(effect: => Unit): RecordingTestCommandBuild =
    copy(testsFirstDoing = testsFirstDoing.updated(module, () => effect))

  /** This build, in which the tests of `module` throw `thrown` before any test starts. */
  def withTestsThrowing(module: ModuleName, thrown: Throwable): RecordingTestCommandBuild =
    copy(testsThrowing = testsThrowing.updated(module, thrown))

  /** This build, in which each event of a module's run is timed by `now` as it is written. */
  def withEventsTimedBy(now: () => Instant): RecordingTestCommandBuild = copy(eventClock = Some(now))

  /** This build, in which the test `test` of its suites, each time it runs, first does what `effect` does. */
  def withTestAlsoRunning(test: String)(effect: => Unit): RecordingTestCommandBuild = {
    require(suites.values.flatten.exists(_.tests.exists(_.name == test)), s"the build does not hold the test $test")
    def alsoRunningIn(moduleSuites: Seq[SampleSuite]): Seq[SampleSuite] =
      moduleSuites.map(sample => sample.copy(tests = sample.tests.map(existing => if (existing.name == test) existing.alsoRunning(effect) else existing)))
    copy(suites = suites.view.mapValues(alsoRunningIn).toMap)
  }

  /** This build, in which the test `test` of the suite `suite` fails. */
  def withTestFailing(suite: String, test: String): RecordingTestCommandBuild = {
    require(suites.values.flatten.exists(_.name == suite), s"the build does not hold the suite $suite")
    def failingIn(moduleSuites: Seq[SampleSuite]): Seq[SampleSuite] =
      moduleSuites.map(sample => if (sample.name == suite) sample.withTestFailing(test) else sample)
    copy(suites = suites.view.mapValues(failingIn).toMap)
  }
}

private[mill] object RecordingTestCommandBuild {

  private def names(module: SelectedModule[Unit])(selector: ModuleSelectorArgument): Boolean = module.name.value == selector.text

  val runnableCheck: ModuleCheck = ModuleCheck(Nil, Set(ResolvedDependency.forkCoreOfThisRelease))

  def jvmModule(name: String): SelectedModule[Unit] = SelectedModule((), ModuleName(name), isJvm = true)

  def scalaJsModule(name: String): SelectedModule[Unit] = SelectedModule((), ModuleName(name), isJvm = false)
}
