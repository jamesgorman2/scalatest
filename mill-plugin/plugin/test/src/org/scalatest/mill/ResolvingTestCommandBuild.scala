package org.scalatest.mill

import org.scalatest.consolidation.ModuleName

/**
 * A build that selects its test modules through module selection, and checks and runs them as the recording build does.
 * It resolves a module selector among the build's modules as Mill resolves a module's name, `__` or `__.test`, and any
 * other selector as Mill resolves one that does not name a module.
 */
private[mill] final class ResolvingTestCommandBuild(modulesOfTheBuild: Seq[ResolvedModule[Unit]], build: RecordingTestCommandBuild)
    extends ForwardingTestCommandBuild(build) {

  override def select(moduleSelectors: Seq[ModuleSelectorArgument]): Either[TestCommandFailure, SelectedModules[Unit]] =
    ModuleSelection.from(moduleSelectors, resolve).map(_.selectedModules)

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
