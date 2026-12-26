package org.scalatest.mill.modules

import mill.api.{Evaluator, Result, SelectMode}

private[mill] object MillModuleResolver {

  /**
   * Resolve module selectors with Mill's evaluator.
   *
   * @param selectedModule give the selected module for a test module that a selector resolves to
   */
  def from(evaluator: Evaluator, selectedModule: ScalaTestModule => SelectedModule): ModuleResolver =
    selector =>
      evaluator.resolveModulesOrTasks(Seq(selector.toString), SelectMode.Multi) match {
        case Result.Success(resolved) =>
          val modules = resolved.collect { case Left(module: ScalaTestModule) => selectedModule(module) }
          Either.cond(modules.nonEmpty, modules, ModuleSelectorFailure.NoTestModule(selector))
        case failure: Result.Failure =>
          Left(ModuleSelectorFailure.Unresolved(selector, failure.error))
      }
}
