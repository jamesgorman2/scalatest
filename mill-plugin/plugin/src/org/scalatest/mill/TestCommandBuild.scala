package org.scalatest.mill

import java.nio.file.Path
import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.ModuleSelector

/**
 * What the test command asks of the build it runs in: to select, check and run test modules, and to write outside the
 * command's own folder.
 *
 * @tparam M the build's handle on a test module
 */
private[mill] trait TestCommandBuild[M] {

  def select(moduleSelectors: Seq[ModuleSelectorArgument]): Either[TestCommandFailure, SelectedModules[M]]

  /** Checks every module together, and gives each one's check, or the message of its failure. */
  def check(modules: Seq[SelectedModule[M]]): SelectedModule[M] => Either[String, ModuleCheck]

  /** Runs every module's tests together, and gives the message of each one's failure, where it failed. */
  def run(modules: Seq[RunnableModule[M]], classGlobs: Seq[ClassGlob], consolidation: Consolidation): RunnableModule[M] => Option[String]

  def allowingWritesAnywhere[A](write: => A): A
}

/** @param moduleSelectors the module selectors, in the order given, each with the test modules it resolved to */
private[mill] final case class SelectedModules[M](modules: Seq[SelectedModule[M]], moduleSelectors: Seq[ModuleSelector])

private[mill] final case class SelectedModule[M](handle: M, name: ModuleName, isJvm: Boolean)

/** @param folder the module's folder, cleared for this run */
private[mill] final case class RunnableModule[M](module: SelectedModule[M], runArguments: RunArguments, folder: Path) {

  def name: ModuleName = module.name
}
