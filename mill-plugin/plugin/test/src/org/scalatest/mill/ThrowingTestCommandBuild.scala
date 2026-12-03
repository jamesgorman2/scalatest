package org.scalatest.mill

import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName

/**
 * A build that selects and checks modules as `build` does. Its run stands in for Mill's evaluation of the selected
 * modules' tests. It runs the tests of only the modules in `modulesWhoseTestsEnd` to their end, as `build` does, then
 * throws `evaluationThrows` where one is given. Otherwise it gives each module's failure as `build` does, except
 * that reading the failure of a module in `failureReadThrows` throws the exception given for that module.
 */
private[mill] final class ThrowingTestCommandBuild private (
    build: TestCommandBuild[Unit],
    modulesWhoseTestsEnd: Set[ModuleName],
    evaluationThrows: Option[Throwable],
    failureReadThrows: Map[ModuleName, Throwable]
) extends ForwardingTestCommandBuild(build) {

  override def run(moduleRuns: Seq[ModuleRun[Unit]], classGlobs: Seq[ClassGlob], consolidation: Consolidation): ModuleRun[Unit] => Option[String] = {
    val failureOf = build.run(moduleRuns.filter(moduleRun => modulesWhoseTestsEnd.contains(moduleRun.module.name)), classGlobs, consolidation)
    evaluationThrows.foreach(thrown => throw thrown)
    moduleRun => {
      failureReadThrows.get(moduleRun.module.name).foreach(thrown => throw thrown)
      failureOf(moduleRun)
    }
  }
}

private[mill] object ThrowingTestCommandBuild {

  /** A build whose evaluation of the selected modules' tests throws `thrown` once the tests of `modulesWhoseTestsEnd` have ended. */
  def evaluationThrowing(build: TestCommandBuild[Unit], modulesWhoseTestsEnd: Set[ModuleName], thrown: Throwable): ThrowingTestCommandBuild =
    new ThrowingTestCommandBuild(build, modulesWhoseTestsEnd, Some(thrown), Map.empty)

  /**
   * A build whose evaluation returns once the tests of `modulesWhoseTestsEnd` have ended, but where reading the failure
   * of `module` from its results throws `thrown`.
   */
  def failureReadThrowing(build: TestCommandBuild[Unit], modulesWhoseTestsEnd: Set[ModuleName], module: ModuleName, thrown: Throwable): ThrowingTestCommandBuild =
    new ThrowingTestCommandBuild(build, modulesWhoseTestsEnd, None, Map(module -> thrown))
}
