package org.scalatest.mill

import org.scalatest.consolidation.Consolidation

/** A build that takes each step as `build` takes it, for a test double to override the steps it takes its own way. */
private[mill] abstract class ForwardingTestCommandBuild(build: => TestCommandBuild[Unit]) extends TestCommandBuild[Unit] {

  def select(moduleSelectors: Seq[ModuleSelectorArgument]): Either[TestCommandFailure, SelectedModules[Unit]] = build.select(moduleSelectors)

  def check(modules: Seq[SelectedModule[Unit]]): SelectedModule[Unit] => Either[String, ModuleCheck] = build.check(modules)

  def run(moduleRuns: Seq[ModuleRun[Unit]], classGlobs: Seq[ClassGlob], consolidation: Consolidation): RunnableModule[Unit] => Option[String] =
    build.run(moduleRuns, classGlobs, consolidation)

  def allowingWritesAnywhere[A](write: => A): A = build.allowingWritesAnywhere(write)
}
