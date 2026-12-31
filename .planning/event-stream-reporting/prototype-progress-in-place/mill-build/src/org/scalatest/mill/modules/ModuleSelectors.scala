package org.scalatest.mill.modules

import org.scalatest.consolidation.ModuleSelector
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultStateBuilder
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.arguments.{HaltOnFailure, ModuleSelectorArgument}
import org.scalatest.mill.evaluation.TaskEvaluator

/** The resolved modules can be in any order. */
private[mill] type ModuleResolver = ModuleSelectorArgument => Either[ModuleSelectorFailure, Seq[SelectedModule]]

private[mill] final case class ModuleSelectors(
  selectors:      Seq[ModuleSelectorArgument],
  haltOnFailure:  HaltOnFailure,
  moduleResolver: ModuleResolver,
) {

  def apply(
    taskEvaluator:        TaskEvaluator,
    consolidationBuilder: ConsolidatedTestResultStateBuilder,
  ): Either[ScalatestCommandException, SelectedModules] =
    resolve.map { resolvedSelectors =>
      resolvedSelectors.foreach(resolved => consolidationBuilder.add(resolved.toModuleSelector))
      new SelectedModules(
        consolidationBuilder = consolidationBuilder,
        moduleRunChecker = new ModuleRunChecker(taskEvaluator),
        moduleRunner = new ModuleRunner(taskEvaluator, consolidationBuilder, haltOnFailure),
        haltOnFailure = haltOnFailure,
        modules = distinctSortedByName(resolvedSelectors.flatMap(_.modules)),
      )
    }

  private def resolve: Either[ScalatestCommandException, Seq[ResolvedSelector]] = {
    val (failures, resolvedSelectors) = selectors.partitionMap { selector =>
      moduleResolver(selector).map(modules => ResolvedSelector(selector, distinctSortedByName(modules)))
    }
    Either.cond(failures.isEmpty, resolvedSelectors, ScalatestCommandException.ModuleSelectorsWithNoTestModule(failures))
  }
}

private final case class ResolvedSelector(selector: ModuleSelectorArgument, modules: Seq[SelectedModule]) {

  def toModuleSelector: ModuleSelector = ModuleSelector(selector.toString, modules.map(_.name).toVector)
}

private def distinctSortedByName(modules: Seq[SelectedModule]): Seq[SelectedModule] =
  modules.distinctBy(_.name).sortBy(_.name.value)
