package org.scalatest.mill

import org.scalatest.consolidation.Consolidation
import org.scalatest.consolidation.ModuleName

/**
 * A build that selects its test modules through module selection, and checks and runs them as the stub build does. It
 * resolves a module selector among the build's modules as Mill resolves a module's name, `__` or `__.test`, and any
 * other selector as Mill resolves one that names no module.
 */
private[mill] final class ResolvingTestCommandBuild(modulesOfTheBuild: Seq[ResolvedModule[Unit]], stub: StubTestCommandBuild) extends TestCommandBuild[Unit] {

  def select(moduleSelectors: Seq[ModuleSelectorArgument]): Either[TestCommandFailure, SelectedModules[Unit]] =
    ModuleSelection.from(moduleSelectors, resolve).map(_.selectedModules)

  def check(modules: Seq[SelectedModule[Unit]]): SelectedModule[Unit] => Either[String, ModuleCheck] = stub.check(modules)

  def run(modules: Seq[RunnableModule[Unit]], classGlobs: Seq[ClassGlob], consolidation: Consolidation): RunnableModule[Unit] => Option[String] =
    stub.run(modules, classGlobs, consolidation)

  def allowingWritesAnywhere[A](write: => A): A = stub.allowingWritesAnywhere(write)

  private def resolve(selector: ModuleSelectorArgument): Either[String, Seq[ResolvedModule[Unit]]] =
    selector.text match {
      case "__" => Right(modulesOfTheBuild)
      case "__.test" => Right(modulesOfTheBuild.filter(_.name.value.endsWith(".test")))
      case name =>
        val named = modulesOfTheBuild.filter(_.name.value == name)
        if (named.isEmpty)
          Left(s"Cannot resolve $name.")
        else
          Right(named)
    }
}

private[mill] object ResolvingTestCommandBuild {

  def testModule(name: String): ResolvedModule[Unit] = ResolvedModule(ModuleName(name), testModule = Some(()), isJvm = true)

  def testModuleOffTheJvm(name: String): ResolvedModule[Unit] = ResolvedModule(ModuleName(name), testModule = Some(()), isJvm = false)

  def notATestModule(name: String): ResolvedModule[Unit] = ResolvedModule(ModuleName(name), testModule = None, isJvm = true)
}
