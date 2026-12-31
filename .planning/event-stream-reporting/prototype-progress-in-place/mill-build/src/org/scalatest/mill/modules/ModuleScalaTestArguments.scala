package org.scalatest.mill.modules

import org.scalatest.arguments.Arguments
import org.scalatest.consolidation.ModuleName
import org.scalatest.tools.Framework

private[mill] object ModuleScalaTestArguments {

  def parse(module: ModuleName, moduleArguments: Seq[String]): Either[NotTestModuleReason, Arguments.Parsed] =
    Framework.unrestrictedArgumentParser.split(moduleArguments) match {
      case parsed: Arguments.Parsed => Right(parsed)
      case Arguments.Invalid(flag, _, message) => Left(NotTestModuleReason.InvalidArgument(module, flag, message))
      case Arguments.Unrecognised(argument) => Left(NotTestModuleReason.UnrecognisedArgument(module, argument))
    }
}
