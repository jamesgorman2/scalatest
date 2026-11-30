package org.scalatest.mill

import mill.api.Evaluator
import mill.api.Module
import mill.api.Result
import mill.api.SelectMode
import mill.javalib.JavaModule
import mill.javalib.TestModule
import mill.scalajslib.ScalaJSModule
import mill.scalanativelib.ScalaNativeModule
import org.scalatest.consolidation.ModuleName

/** A Mill test module that the test command can select. */
private[mill] type MillTestModule = TestModule & JavaModule

private[mill] object MillModuleSelection {

  def select(evaluator: Evaluator, moduleSelectors: Seq[ModuleSelectorArgument]): Either[TestCommandFailure, SelectedModules[MillTestModule]] =
    ModuleSelection.from(moduleSelectors, modulesResolvedBy(evaluator)).map(_.selectedModules)

  private def modulesResolvedBy(evaluator: Evaluator)(selector: ModuleSelectorArgument): Either[String, Seq[ResolvedModule[MillTestModule]]] =
    evaluator.resolveModulesOrTasks(Seq(selector.text), SelectMode.Multi) match {
      case Result.Success(resolved) => Right(resolved.collect { case Left(module) => resolvedModuleOf(module) })
      case failure: Result.Failure => Left(failure.error)
    }

  private def resolvedModuleOf(module: Module): ResolvedModule[MillTestModule] = ResolvedModule(nameOf(module), testModuleOf(module), isJvm(module))

  private def testModuleOf(module: Module): Option[MillTestModule] =
    module match {
      case testModule: MillTestModule => Some(testModule)
      case _ => None
    }

  private def nameOf(module: Module): ModuleName = ModuleName(module.moduleSegments.render)

  private def isJvm(module: Module): Boolean = !module.isInstanceOf[ScalaJSModule] && !module.isInstanceOf[ScalaNativeModule]
}
