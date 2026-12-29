package org.scalatest.mill.modules

import mill.api.{Evaluator, Result, SelectMode}

private[mill] object MillModuleResolver {

  def from(evaluator: Evaluator, toSelectedModule: ScalaTestModule => SelectedModule): ModuleResolver =
    selector =>
      evaluator.resolveModulesOrTasks(Seq(selector.toString), SelectMode.Multi) match {
        case Result.Success(resolved) =>
          val modules = resolved.collect { case Left(module: ScalaTestModule) => toSelectedModule(module) }
          Either.cond(modules.nonEmpty, modules, ModuleSelectorFailure.NoTestModule(selector))
        case failure: Result.Failure =>
          Left(ModuleSelectorFailure.Unresolved(selector, failure.error))
      }
}
