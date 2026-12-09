package org.scalatest.mill

import org.scalatest.consolidation.ModuleName
import org.scalatest.consolidation.ModuleSelector

private[mill] final case class ModuleSelection[M](resolvedSelectors: Seq[ResolvedModuleSelector[M]]) {

  val modules: Seq[SelectedModule[M]] = ModuleSelection.distinctSortedByName(resolvedSelectors.flatMap(_.testModules))

  def moduleSelectors: Seq[ModuleSelector] =
    resolvedSelectors.map(resolved => resolved.selector.resolvedTo(ModuleSelection.distinctSortedByName(resolved.testModules).map(_.name).toVector))

  def selectedModules: SelectedModules[M] = SelectedModules(modules, moduleSelectors)
}

private[mill] object ModuleSelection {

  /** @param resolve the modules a selector resolves to, or the build's error where it does not resolve to any */
  def from[M](
      moduleSelectors: Seq[ModuleSelectorArgument],
      resolve: ModuleSelectorArgument => Either[String, Seq[ResolvedModule[M]]]
  ): Either[TestCommandFailure, ModuleSelection[M]] =
    if (moduleSelectors.isEmpty) {
      Left(TestCommandFailure.NoModuleSelector)
    } else {
      val (failures, resolvedSelectors) = moduleSelectors.map(selector => ResolvedModuleSelector.from(selector, resolve)).partitionMap(identity)
      if (failures.nonEmpty)
        Left(TestCommandFailure.ModuleSelectorsWithNoTestModule(failures))
      else
        Right(ModuleSelection(resolvedSelectors))
    }

  private def distinctSortedByName[M](modules: Seq[SelectedModule[M]]): Seq[SelectedModule[M]] = modules.distinctBy(_.name).sortBy(_.name.value)
}

private[mill] final case class ResolvedModuleSelector[M](selector: ModuleSelectorArgument, testModules: Seq[SelectedModule[M]])

private[mill] object ResolvedModuleSelector {

  def from[M](
      selector: ModuleSelectorArgument,
      resolve: ModuleSelectorArgument => Either[String, Seq[ResolvedModule[M]]]
  ): Either[ModuleSelectorFailure, ResolvedModuleSelector[M]] =
    resolve(selector) match {
      case Right(resolved) =>
        val testModules = resolved.flatMap(_.asSelected)
        if (testModules.isEmpty)
          Left(ModuleSelectorFailure.NoTestModule(selector))
        else
          Right(ResolvedModuleSelector(selector, testModules))
      case Left(error) =>
        Left(ModuleSelectorFailure.Unresolved(selector, error))
    }
}

/** @param testModule the build's handle on the module, where it is a test module */
private[mill] final case class ResolvedModule[M](name: ModuleName, testModule: Option[M], isJvm: Boolean) {

  def asSelected: Option[SelectedModule[M]] = testModule.map(handle => SelectedModule(handle, name, isJvm))
}
