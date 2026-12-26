package org.scalatest.mill.modules

import org.scalatest.consolidation.ModuleSelector
import org.scalatest.consolidation.testresults.state.ConsolidationStateBuilder
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.arguments.{HaltOnFailure, ModuleSelectorArgument}
import org.scalatest.mill.evaluation.TaskEvaluator

/** Give the test modules that a module selector resolves to, in any order, or why it resolves to none. */
private[mill] type ModuleResolver = ModuleSelectorArgument => Either[ModuleSelectorFailure, Seq[SelectedModule]]

/**
 * @param selectors      the module selectors, in the order given
 * @param haltOnFailure  whether `scalatest/test` starts no further module's tests, test worker or waiting test class once
 *                       it knows of a failure
 * @param moduleResolver resolve each module selector
 */
private[mill] final case class ModuleSelectors(
  selectors:      Seq[ModuleSelectorArgument],
  haltOnFailure:  HaltOnFailure,
  moduleResolver: ModuleResolver,
) {

  /**
   * Fail where any selector does not resolve to a test module.
   *
   * @param taskEvaluator evaluate the modules' checks and runs
   */
  def apply(
    taskEvaluator:        TaskEvaluator,
    consolidationBuilder: ConsolidationStateBuilder,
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
