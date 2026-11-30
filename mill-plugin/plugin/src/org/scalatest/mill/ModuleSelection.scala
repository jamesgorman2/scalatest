package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.ModuleSelector

private[mill] final case class ModuleSelection(resolvedSelectors: Seq[ResolvedModuleSelector]) {

  val modules: Seq[ResolvedModule] = ModuleSelection.distinctSortedByName(resolvedSelectors.flatMap(_.modules))

  def moduleSelectors: Seq[ModuleSelector] =
    resolvedSelectors.map(resolved => resolved.selector.resolvedTo(ModuleSelection.distinctSortedByName(resolved.modules).map(_.name).toVector))
}

private[mill] object ModuleSelection {

  /** @param resolve the modules a selector's text resolves to, or the build's error where it resolves to none */
  def from(moduleSelectors: Seq[ModuleSelectorArgument], resolve: String => Either[String, Seq[ResolvedModule]]): Either[TestCommandFailure, ModuleSelection] =
    if (moduleSelectors.isEmpty) {
      Left(TestCommandFailure.NoModuleSelector)
    } else {
      val (failures, resolvedSelectors) = moduleSelectors.map(selector => ResolvedModuleSelector.from(selector, resolve)).partitionMap(identity)
      if (failures.nonEmpty)
        Left(TestCommandFailure.ModuleSelectorsWithNoTestModule(failures))
      else
        Right(ModuleSelection(resolvedSelectors))
    }

  private def distinctSortedByName(modules: Seq[ResolvedModule]): Seq[ResolvedModule] = modules.distinctBy(_.name).sortBy(_.name.value)
}

/** @param modules the test modules the selector resolves to */
private[mill] final case class ResolvedModuleSelector(selector: ModuleSelectorArgument, modules: Seq[ResolvedModule])

private[mill] object ResolvedModuleSelector {

  def from(selector: ModuleSelectorArgument, resolve: String => Either[String, Seq[ResolvedModule]]): Either[ModuleSelectorFailure, ResolvedModuleSelector] =
    resolve(selector.text) match {
      case Right(resolved) =>
        val testModules = resolved.filter(_.isTestModule)
        if (testModules.isEmpty)
          Left(ModuleSelectorFailure.NoTestModule(selector))
        else
          Right(ResolvedModuleSelector(selector, testModules))
      case Left(error) =>
        Left(ModuleSelectorFailure.Unresolved(selector, error))
    }
}

/** A module that a module selector resolves to. */
private[mill] final case class ResolvedModule(name: ModuleName, isTestModule: Boolean, isJvm: Boolean)
