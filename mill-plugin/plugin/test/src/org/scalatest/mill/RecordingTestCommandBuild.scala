package org.scalatest.mill

import org.scalatest.consolidation.CapturedLine
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName

/**
 * A build that:
 *
 *  - selects the given modules the module selectors name, in name order as Mill's module selection gives them, and
 *    resolves each selector to its module;
 *  - checks each module as runnable unless told otherwise;
 *  - inside each module's `ModuleRun`, adds to the consolidation the run of the module's sample suites that the class
 *    globs keep or, for a module without sample suites, one line of its stdout;
 *  - never enters the `ModuleRun` of a module whose tests depend on a failed task;
 *  - records each step it takes, each module it is asked to run and each test that runs.
 */
private[mill] final class RecordingTestCommandBuild(
    modules: Seq[SelectedModule[Unit]],
    suites: Map[ModuleName, Seq[SampleSuite]] = Map.empty,
    checkFailures: Map[ModuleName, String] = Map.empty,
    checks: Map[ModuleName, ModuleCheck] = Map.empty,
    upstreamFailures: Map[ModuleName, String] = Map.empty,
    steps: RecordedSteps = new RecordedSteps
) extends TestCommandBuild[Unit] {

  private var modulesAskedToRun = Seq.empty[RunnableModule[Unit]]

  val testsRun: TestsRun = new TestsRun

  def askedToRun: Seq[RunnableModule[Unit]] = modulesAskedToRun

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
    modules.foreach(module => steps.take(s"check ${module.name.value}"))
    module => checkFailures.get(module.name).toLeft(checks.getOrElse(module.name, RecordingTestCommandBuild.runnableCheck))
  }

  def run(moduleRuns: Seq[ModuleRun[Unit]], classGlobs: Seq[ClassGlob], consolidation: Consolidation): RunnableModule[Unit] => Option[String] = {
    moduleRuns.foreach { moduleRun =>
      val module = moduleRun.module
      steps.take(s"run ${module.name.value}")
      // Mill skips every task downstream of a failed one.
      if (!upstreamFailures.contains(module.name))
        moduleRun.enter(addRunOrOutput(module, classGlobs, consolidation))
    }
    modulesAskedToRun = modulesAskedToRun ++ moduleRuns.map(_.module)
    module => upstreamFailures.get(module.name)
  }

  private def addRunOrOutput(module: RunnableModule[Unit], classGlobs: Seq[ClassGlob], consolidation: Consolidation): Unit =
    suites.get(module.name) match {
      case Some(moduleSuites) =>
        val keptSuites = moduleSuites.filter(suite => ClassGlob.keeping(classGlobs)(suite.className))
        SampleSuite.addRun(consolidation, module.name, keptSuites.map(_.recordingRunsIn(testsRun)))
      case None => consolidation.addModuleOutput(module.name, CapturedLine.Stdout(s"${module.name.value} ran"))
    }

  def allowingWritesAnywhere[A](write: => A): A = steps.allowingWritesAnywhere(write)

  private def copy(
      modules: Seq[SelectedModule[Unit]] = this.modules,
      suites: Map[ModuleName, Seq[SampleSuite]] = this.suites,
      checkFailures: Map[ModuleName, String] = this.checkFailures,
      checks: Map[ModuleName, ModuleCheck] = this.checks,
      upstreamFailures: Map[ModuleName, String] = this.upstreamFailures
  ): RecordingTestCommandBuild =
    new RecordingTestCommandBuild(modules, suites, checkFailures, checks, upstreamFailures, steps)

  /** This build, also holding the module, which its check gives `check`. */
  def withModule(module: SelectedModule[Unit], check: ModuleCheck): RecordingTestCommandBuild =
    copy(modules = modules :+ module, checks = checks.updated(module.name, check))

  /** This build, also holding the JVM module `name`, whose check finds no ScalaTest among its dependencies. */
  def withModuleNotTestingWithScalaTest(name: String): RecordingTestCommandBuild =
    withModule(RecordingTestCommandBuild.jvmModule(name), ModuleCheck(Nil, Set.empty))

  /** This build, also holding the JVM module `name`, whose check fails with `message`. */
  def withModuleFailingItsCheck(name: String, message: String): RecordingTestCommandBuild =
    withJvmModule(name).withCheckFailing(ModuleName(name), message)

  /** This build, in which the check of `module` fails with `message`. */
  def withCheckFailing(module: ModuleName, message: String): RecordingTestCommandBuild =
    copy(checkFailures = checkFailures.updated(module, message))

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

  /** This build, in which the test `test` of the suite `suite` fails. */
  def withTestFailing(suite: String, test: String): RecordingTestCommandBuild = {
    require(suites.values.flatten.exists(_.name == suite), s"the build holds no suite $suite")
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
