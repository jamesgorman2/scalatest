package org.scalatest.mill

import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName

/**
 * A build that selects and checks modules as `build` does. Its run stands in for Mill's evaluation of the selected
 * modules' tests and starts no module's tests. The run throws `evaluationThrows` where one is given. Otherwise it gives
 * each module's failure as `build` does, except that reading the failure of a module in `failureReadThrows` throws the
 * exception given for that module.
 */
private[mill] final class ThrowingTestCommandBuild private (
    build: TestCommandBuild[Unit],
    evaluationThrows: Option[Throwable],
    failureReadThrows: Map[ModuleName, Throwable]
) extends ForwardingTestCommandBuild(build) {

  override def run(moduleRuns: Seq[ModuleRun[Unit]], classGlobs: Seq[ClassGlob], consolidation: Consolidation): RunnableModule[Unit] => Option[String] = {
    val failureOf = build.run(Nil, classGlobs, consolidation)
    evaluationThrows.foreach(thrown => throw thrown)
    module => {
      failureReadThrows.get(module.name).foreach(thrown => throw thrown)
      failureOf(module)
    }
  }
}

private[mill] object ThrowingTestCommandBuild {

  /** A build whose evaluation of the selected modules' tests throws `thrown`. */
  def evaluationThrowing(build: TestCommandBuild[Unit], thrown: Throwable): ThrowingTestCommandBuild =
    new ThrowingTestCommandBuild(build, Some(thrown), Map.empty)

  /** A build whose evaluation returns, but where reading the failure of `module` from its results throws `thrown`. */
  def failureReadThrowing(build: TestCommandBuild[Unit], module: ModuleName, thrown: Throwable): ThrowingTestCommandBuild =
    new ThrowingTestCommandBuild(build, None, Map(module -> thrown))
}
