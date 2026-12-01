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
 * module that holds sample suites by adding their run to the consolidation, and any other module by writing one line of
 * its stdout to the consolidation.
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
  private val consolidationsRun = mutable.Buffer.empty[(Consolidation, ConsolidationState)]

  def ran: Seq[RunnableModule[Unit]] = ranModules.toSeq

  def testsRun: Seq[String] = suitesRun.flatMap(_.tests.map(_.name))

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
        case Some(moduleSuites) => SampleSuite.addRun(consolidation, module.name, moduleSuites)
        case None => consolidation.addModuleOutput(module.name, CapturedLine.Stdout(s"${module.name.value} ran"))
      }
    }
    ranModules ++= modules
    consolidationsRun += consolidation -> consolidation.state
    module => runFailures.get(module.name)
  }

  def allowingWritesAnywhere[A](write: => A): A = steps.allowingWritesAnywhere(write)

  /** This build, also holding the module, which its check gives `check`. */
  def withModule(module: SelectedModule[Unit], check: ModuleCheck): StubTestCommandBuild =
    new StubTestCommandBuild(modules :+ module, suites, checkFailures, checks.updated(module.name, check), runFailures, steps, selection)

  /** This build, with the module holding `moduleSuites` in place of its own. */
  def withSuites(module: ModuleName, moduleSuites: Seq[SampleSuite]): StubTestCommandBuild =
    new StubTestCommandBuild(modules, suites.updated(module, moduleSuites), checkFailures, checks, runFailures, steps, selection)

  private def suitesRun: Seq[SampleSuite] = ran.flatMap(module => suites.getOrElse(module.name, Nil))

  private def suiteTestsRun: Seq[String] = suitesRun.flatMap(suite => suite.tests.map(test => s"${suite.name}.${test.name}"))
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
