package org.scalatest.mill.arguments

import org.scalatest.arguments.RawArguments

private[mill] type HaltOnFailure = Boolean

private[mill] object HaltOnFailureArgument {

  val flag: String = "--halt-on-failure"

  final class Parser extends SingleConsolidationArgumentParser {

    def apply(rawArguments: RawArguments, parsedArguments: ConsolidationArguments): ConsolidationArgumentParseResult =
      rawArguments match {
        case `flag` +: following => Some(Right(parsedArguments.withHaltOnFailure -> following))
        case _ => None
      }
  }
}
