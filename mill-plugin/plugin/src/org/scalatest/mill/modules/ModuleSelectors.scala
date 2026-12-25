package org.scalatest.mill.modules

import mill.api.{Evaluator, Result, SelectMode}
import org.scalatest.consolidation.ModuleSelector
import org.scalatest.consolidation.testresults.state.ConsolidationStateBuilder
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.arguments.{HaltOnFailure, ModuleSelectorArgument}
import org.scalatest.mill.evaluation.FailFastEvaluator

/**
 * @param selectors      the module selectors, in the order given
 * @param haltOnFailure  whether to stop dispatching checks and runs once any module's check or run fails
 * @param selectedModule give the selected module for a test module that a selector resolves to
 */
private[mill] final case class ModuleSelectors(
  selectors:      Seq[ModuleSelectorArgument],
  haltOnFailure:  HaltOnFailure,
  selectedModule: ScalaTestModule => SelectedModule,
) {

  /**
   * Fail where any selector does not resolve to a test module.
   */
  def apply(
    evaluator:            Evaluator,
    consolidationBuilder: ConsolidationStateBuilder,
  ): Either[ScalatestCommandException, SelectedModules] =
    resolve(evaluator).map { resolvedSelectors =>
      resolvedSelectors.foreach(resolved => consolidationBuilder.add(resolved.toModuleSelector))
      val failFastEvaluator = FailFastEvaluator.from(evaluator, failFast = haltOnFailure)
      new SelectedModules(
        consolidationBuilder = consolidationBuilder,
        moduleRunChecker = new ModuleRunChecker(failFastEvaluator),
        moduleRunner = new ModuleRunner(failFastEvaluator, consolidationBuilder),
        haltOnFailure = haltOnFailure,
        modules = distinctSortedByName(resolvedSelectors.flatMap(_.modules)),
      )
    }

  private def resolve(evaluator: Evaluator): Either[ScalatestCommandException, Seq[ResolvedSelector]] = {
    val (failures, resolvedSelectors) = selectors.partitionMap(ResolvedSelector.from(evaluator, selectedModule))
    Either.cond(failures.isEmpty, resolvedSelectors, ScalatestCommandException.ModuleSelectorsWithNoTestModule(failures))
  }
}

private final case class ResolvedSelector(selector: ModuleSelectorArgument, modules: Seq[SelectedModule]) {

  def toModuleSelector: ModuleSelector = ModuleSelector(selector.toString, modules.map(_.name).toVector)
}

private object ResolvedSelector {

  def from(
    evaluator:      Evaluator,
    selectedModule: ScalaTestModule => SelectedModule,
  )(selector: ModuleSelectorArgument): Either[ModuleSelectorFailure, ResolvedSelector] =
    evaluator.resolveModulesOrTasks(Seq(selector.toString), SelectMode.Multi) match {
      case Result.Success(resolved) =>
        val modules = resolved.collect { case Left(module: ScalaTestModule) => selectedModule(module) }
        Either.cond(modules.nonEmpty, ResolvedSelector(selector, distinctSortedByName(modules)), ModuleSelectorFailure.NoTestModule(selector))
      case failure: Result.Failure =>
        Left(ModuleSelectorFailure.Unresolved(selector, failure.error))
    }
}

private def distinctSortedByName(modules: Seq[SelectedModule]): Seq[SelectedModule] =
  modules.distinctBy(_.name).sortBy(_.name.value)
