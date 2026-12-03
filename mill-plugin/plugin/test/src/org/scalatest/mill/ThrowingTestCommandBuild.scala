package org.scalatest.mill

import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName

/**
 * A build that selects and checks modules as `build` does, and whose run, as Mill's evaluation of the selected modules'
 * tests, starts no module's tests. Its run throws `evaluationThrows` where one is given. Otherwise it gives each
 * module's failure as `build` gives it, except that reading the failure of a module in `failureReadThrows` throws.
 */
private[mill] final class ThrowingTestCommandBuild private (
    build: TestCommandBuild[Unit],
    evaluationThrows: Option[Throwable],
    failureReadThrows: Map[ModuleName, Throwable]
) extends ForwardingTestCommandBuild(build) {

  override def run(moduleRuns: Seq[ModuleRun[Unit]], classGlobs: Seq[ClassGlob], consolidation: Consolidation): RunnableModule[Unit] => Option[String] = {
    val failureOf = build.run(Nil, classGlobs, consolidation)
    evaluationThrows.foreach(thrown => throw thrown)
    module =>
      failureReadThrows.get(module.name) match {
        case Some(thrown) => throw thrown
        case None => failureOf(module)
      }
  }
}

private[mill] object ThrowingTestCommandBuild {

  /** A build whose evaluation of the selected modules' tests throws `thrown`. */
  def evaluationThrowing(build: TestCommandBuild[Unit], thrown: Throwable): ThrowingTestCommandBuild =
    new ThrowingTestCommandBuild(build, Some(thrown), Map.empty)

  /** A build whose evaluation returns, and from whose results reading the failure of `module` throws `thrown`. */
  def failureReadThrowing(build: TestCommandBuild[Unit], module: ModuleName, thrown: Throwable): ThrowingTestCommandBuild =
    new ThrowingTestCommandBuild(build, None, Map(module -> thrown))
}
