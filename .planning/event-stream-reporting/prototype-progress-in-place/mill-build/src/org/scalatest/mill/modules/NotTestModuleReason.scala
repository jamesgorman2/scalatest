package org.scalatest.mill.modules

import org.scalatest.consolidation.ModuleName
import org.scalatest.mill.modules.dependencies.ResolvedDependency
import org.scalatest.mill.modules.dependencies.ResolvedDependency.pluginScalaTestVersion

private[mill] enum NotTestModuleReason {
  case NotJvm(module: ModuleName)
  case InvalidScalaTestVersion(module: ModuleName, scalaTestDependency: Option[ResolvedDependency])
  case UnrecognisedArgument(module: ModuleName, argument: String)
  case InvalidArgument(module: ModuleName, flag: String, message: String)

  def module: ModuleName

  def line: String =
    this match {
      case NotJvm(module) =>
        s"${module.displayName}: Scala.js and Native tests not implemented"
      case InvalidScalaTestVersion(module, scalaTestDependency) =>
        val scalaTestMillDeps = s"${pluginScalaTestVersion.organization.value}::scalatest::${pluginScalaTestVersion.version.value}"
        scalaTestDependency.map { d =>
          val moduleScalaTestDeps = s"${d.organization}::scalatest::${d.version}"
          s"scalatest and scalatest-mill must be the same version: " +
            s"scalatest-mill depends on $scalaTestMillDeps but ${module.displayName} depends on $moduleScalaTestDeps"
        }
          .getOrElse(
            s"${module.displayName} must depend on $scalaTestMillDeps"
          )
      case UnrecognisedArgument(module, argument) =>
        s"${module.displayName}: unrecognised testArgsDefault $argument"
      case InvalidArgument(module, flag, message) =>
        s"${module.displayName}: rejected testArgsDefault $flag: $message"
    }
}
