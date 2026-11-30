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

/** A Mill module whose tests the test command can run. */
private[mill] type MillTestModule = TestModule & JavaModule

private[mill] object MillModuleSelection {

  def from(evaluator: Evaluator, moduleSelectors: Seq[ModuleSelectorArgument]): Either[TestCommandFailure, SelectedModules[MillTestModule]] = {
    val modulesBySelector = moduleSelectors.map(selector => selector.text -> modulesResolvedBy(evaluator, selector.text)).toMap
    val testModulesByName = modulesBySelector.values.flatMap(_.getOrElse(Nil)).flatMap(testModuleOf).map(testModule => nameOf(testModule) -> testModule).toMap
    ModuleSelection
      .from(moduleSelectors, text => modulesBySelector(text).map(_.map(resolvedModule)))
      .map(selection =>
        SelectedModules(selection.modules.map(module => SelectedModule(testModulesByName(module.name), module.name, module.isJvm)), selection.moduleSelectors)
      )
  }

  private def modulesResolvedBy(evaluator: Evaluator, selectorText: String): Either[String, Seq[Module]] =
    evaluator.resolveModulesOrTasks(Seq(selectorText), SelectMode.Multi) match {
      case Result.Success(resolved) => Right(resolved.collect { case Left(module) => module })
      case failure: Result.Failure => Left(failure.error)
    }

  private def resolvedModule(module: Module): ResolvedModule = ResolvedModule(nameOf(module), testModuleOf(module).isDefined, isJvm(module))

  private def testModuleOf(module: Module): Option[MillTestModule] =
    module match {
      case testModule: MillTestModule => Some(testModule)
      case _ => None
    }

  private def nameOf(module: Module): ModuleName = ModuleName(module.moduleSegments.render)

  private def isJvm(module: Module): Boolean = !module.isInstanceOf[ScalaJSModule] && !module.isInstanceOf[ScalaNativeModule]
}
