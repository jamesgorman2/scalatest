package org.scalatest.mill.modules

import org.scalatest.arguments.Arguments
import org.scalatest.consolidation.ModuleName
import org.scalatest.mill.arguments.RunArguments
import org.scalatest.mill.modules.dependencies.ResolvedDependency

private[mill] final case class ModuleCheck(testArgsDefault: Seq[String], runtimeDependencies: Set[ResolvedDependency]) {

  def runArguments(module: ModuleName, testArguments: Arguments.Parsed): Either[Seq[NotTestModuleReason], RunArguments] = {
    val invalidScalaTestVersion =
      Option.when(!runtimeDependencies.contains(ResolvedDependency.pluginScalaTestVersion))(NotTestModuleReason.InvalidScalaTestVersion(module, runtimeDependencies.scalaTestDependency))
    ModuleScalaTestArguments.parse(module, testArgsDefault) match {
      case Left(reason) =>
        Left(invalidScalaTestVersion.toSeq :+ reason)
      case Right(moduleArguments) =>
        invalidScalaTestVersion.map(Seq(_)).toLeft(RunArguments.from(moduleArguments, testArguments))
    }
  }
  
  extension (runtimeDependencies: Set[ResolvedDependency]) {
    def scalaTestDependency: Option[ResolvedDependency] =
      runtimeDependencies.find(d => d.name == ResolvedDependency.pluginScalaTestVersion.name)
  }
}
