package org.scalatest.mill.arguments

import org.scalatest.arguments.RawArguments

private[mill] opaque type ModuleSelectorArgument = String

private[mill] object ModuleSelectorArgument {

  def apply(text: String): ModuleSelectorArgument = text

  final class Parser extends SingleConsolidationArgumentParser {

    def apply(rawArguments: RawArguments, parsedArguments: ConsolidationArguments): ConsolidationArgumentParseResult =
      rawArguments match {
        case selector +: following if !selector.startsWith("-") =>
          Some(Right(parsedArguments.withModuleSelectors(Seq(selector)) -> following))
        case _ => None
      }
  }
}
