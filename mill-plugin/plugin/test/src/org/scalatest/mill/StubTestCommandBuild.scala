package org.scalatest.mill

import org.scalatest.consolidation.CapturedLine
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ConsolidationState
import org.scalatest.consolidation.ModuleName
import scala.collection.mutable

private[mill] final class TestCommandSteps {

  private val takenSteps = mutable.Buffer.empty[String]
  private val writingStepsAllowedAnywhere = mutable.Buffer.empty[String]
  private var writesAllowedAnywhere = false

  def taken: Seq[String] = takenSteps.toSeq

  /** The steps that write to the file system, taken while the build allowed writes outside the command's folder. */
  def writesTakenWhileAllowedAnywhere: Seq[String] = writingStepsAllowedAnywhere.toSeq

  def take(step: String): Unit = takenSteps += step

  def takeWriting(step: String): Unit = {
    take(step)
    if (writesAllowedAnywhere) {
      writingStepsAllowedAnywhere += step
    }
  }

  def allowingWritesAnywhere[A](write: => A): A = {
    val allowedBefore = writesAllowedAnywhere
    writesAllowedAnywhere = true
    try {
      write
    } finally {
      writesAllowedAnywhere = allowedBefore
    }
  }
}

/**
 * A build that selects, from the modules it is given, those its selection picks (every one by default), and resolves
 * each module selector to the module it names. It checks each module as runnable unless told otherwise. It runs a
 * module that holds sample suites by adding to the consolidation the run of those suites its class globs keep, and any
 * other module by writing one line of its stdout to the consolidation.
 */
private[mill] final class StubTestCommandBuild(
    modules: Seq[SelectedModule[Unit]],
    suites: Map[ModuleName, Seq[SampleSuite]] = Map.empty,
    checkFailures: Map[ModuleName, String] = Map.empty,
    checks: Map[ModuleName, ModuleCheck] = Map.empty,
    runFailures: Map[ModuleName, String] = Map.empty,
    steps: TestCommandSteps = new TestCommandSteps,
    selection: StubTestCommandBuild.Selection = StubTestCommandBuild.everyModule
) extends TestCommandBuild[Unit] {

  private val ranModules = mutable.Buffer.empty[RunnableModule[Unit]]
  private val ranSuites = mutable.Buffer.empty[SampleSuite]
  private val consolidationsRun = mutable.Buffer.empty[(Consolidation, ConsolidationState)]

  def ran: Seq[RunnableModule[Unit]] = ranModules.toSeq

  def testsRun: Seq[String] = ranSuites.toSeq.flatMap(_.tests.map(_.name))

  /** Each test that ran, as `<suite>.<test>`. */
  def suiteTestsRun: Seq[String] = ranSuites.toSeq.flatMap(suite => suite.tests.map(test => s"${suite.name}.${test.name}"))

  /** How many times each of the tests, given as `<suite>.<test>`, ran. */
  def timesRun(suiteTests: Seq[String]): Map[String, Int] = suiteTests.map(suiteTest => suiteTest -> suiteTestsRun.count(_ == suiteTest)).toMap

  def consolidationModulesRanWith: Consolidation = consolidationsRun.head._1

  def consolidationStateWhileModulesRan: ConsolidationState = consolidationsRun.head._2

  def select(moduleSelectors: Seq[ModuleSelectorArgument]): Either[TestCommandFailure, SelectedModules[Unit]] = {
    steps.take("select the modules")
    Right(
      SelectedModules(
        selection(modules, moduleSelectors),
        moduleSelectors.map(selector => selector.resolvedTo(modules.filter(StubTestCommandBuild.isNamedBy(selector)).map(_.name).toVector))
      )
    )
  }

  def check(modules: Seq[SelectedModule[Unit]]): SelectedModule[Unit] => Either[String, ModuleCheck] = {
    modules.foreach(module => steps.take(s"check ${module.name.value}"))
    module => checkFailures.get(module.name).toLeft(checks.getOrElse(module.name, StubTestCommandBuild.runnableCheck))
  }

  def run(modules: Seq[RunnableModule[Unit]], classGlobs: Seq[ClassGlob], consolidation: Consolidation): RunnableModule[Unit] => Option[String] = {
    modules.foreach { module =>
      steps.take(s"run ${module.name.value}")
      suites.get(module.name) match {
        case Some(moduleSuites) =>
          val keptSuites = moduleSuites.filter(suite => ClassGlob.keeping(classGlobs)(suite.className))
          SampleSuite.addRun(consolidation, module.name, keptSuites)
          ranSuites ++= keptSuites
        case None => consolidation.addModuleOutput(module.name, CapturedLine.Stdout(s"${module.name.value} ran"))
      }
    }
    ranModules ++= modules
    consolidationsRun += consolidation -> consolidation.state
    module => runFailures.get(module.name)
  }

  def allowingWritesAnywhere[A](write: => A): A = steps.allowingWritesAnywhere(write)

  private def copy(
      modules: Seq[SelectedModule[Unit]] = this.modules,
      suites: Map[ModuleName, Seq[SampleSuite]] = this.suites,
      checkFailures: Map[ModuleName, String] = this.checkFailures,
      checks: Map[ModuleName, ModuleCheck] = this.checks,
      runFailures: Map[ModuleName, String] = this.runFailures
  ): StubTestCommandBuild =
    new StubTestCommandBuild(modules, suites, checkFailures, checks, runFailures, steps, selection)

  /** This build, also holding the module, which its check gives `check`. */
  def withModule(module: SelectedModule[Unit], check: ModuleCheck): StubTestCommandBuild =
    copy(modules = modules :+ module, checks = checks.updated(module.name, check))

  /** This build, also holding the JVM module `name`, whose check finds no ScalaTest among its dependencies. */
  def withModuleNotTestingWithScalaTest(name: String): StubTestCommandBuild = withModule(StubTestCommandBuild.jvmModule(name), ModuleCheck(Nil, Set.empty))

  /** This build, also holding the JVM module `name`, whose check fails with `message`. */
  def withModuleFailingItsCheck(name: String, message: String): StubTestCommandBuild = {
    val module = StubTestCommandBuild.jvmModule(name)
    copy(modules = modules :+ module, checkFailures = checkFailures.updated(module.name, message))
  }

  /** This build, also holding the JVM module `name`, whose run fails with `failure`. */
  def withModuleFailingItsRun(name: String, failure: String): StubTestCommandBuild = {
    val module = StubTestCommandBuild.jvmModule(name)
    copy(modules = modules :+ module, runFailures = runFailures.updated(module.name, failure))
  }

  /** This build, with the module holding `moduleSuites` in place of its own. */
  def withSuites(module: ModuleName, moduleSuites: Seq[SampleSuite]): StubTestCommandBuild =
    copy(suites = suites.updated(module, moduleSuites))

  /** This build, in which the test `test` of the suite `suite` fails. */
  def withTestFailing(suite: String, test: String): StubTestCommandBuild = {
    require(suites.values.flatten.exists(_.name == suite), s"the build holds no suite $suite")
    def failingIn(moduleSuites: Seq[SampleSuite]): Seq[SampleSuite] =
      moduleSuites.map(sample => if (sample.name == suite) sample.withTestFailing(test) else sample)
    copy(suites = suites.view.mapValues(failingIn).toMap)
  }
}

private[mill] object StubTestCommandBuild {

  type Selection = (Seq[SelectedModule[Unit]], Seq[ModuleSelectorArgument]) => Seq[SelectedModule[Unit]]

  val everyModule: Selection = (modules, _) => modules

  val modulesTheSelectorsName: Selection = (modules, selectors) => modules.filter(module => selectors.exists(selector => isNamedBy(selector)(module)))

  private def isNamedBy(selector: ModuleSelectorArgument)(module: SelectedModule[Unit]): Boolean = module.name.value == selector.text

  val runnableCheck: ModuleCheck = ModuleCheck(Nil, Set(ResolvedDependency.forkCoreOfThisRelease))

  def jvmModule(name: String): SelectedModule[Unit] = SelectedModule((), ModuleName(name), isJvm = true)

  def scalaJsModule(name: String): SelectedModule[Unit] = SelectedModule((), ModuleName(name), isJvm = false)
}
