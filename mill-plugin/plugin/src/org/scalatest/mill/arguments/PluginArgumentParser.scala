package org.scalatest.mill.arguments

import org.scalatest.arguments.{ArgumentParser, Arguments}
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.arguments.PluginArgumentParser.separator

type HaltOnFailure = Boolean

private[mill] final class PluginArgumentParser(
  consolidationArgumentParser: ConsolidationArgumentParser,
  testArgumentParser:          ArgumentParser,
) {

  /** Parse the arguments of `scalatest/test`: its own arguments, then optionally a `--` and the test arguments. */
  def parse(arguments: Seq[String]): Either[ScalatestCommandException, (ConsolidationArguments, Arguments.Parsed)] = {
    val (rawConsolidationArguments, rawTestArguments) = split(arguments)
    for {
      consolidationArguments <- consolidationArgumentParser.parse(rawConsolidationArguments)
      testArguments <- testArgumentParser.split(rawTestArguments) match {
        case parsed: Arguments.Parsed => Right(parsed)
        case Arguments.Unrecognised(argument) => Left(ScalatestCommandException.UnexpectedTestArgument(argument))
        case Arguments.Invalid(flag, values, message) => Left(ScalatestCommandException.InvalidTestArgument(flag, values, message))
      }
    } yield {
      (consolidationArguments, testArguments)
    }
  }

  private def split(arguments: Seq[String]): (Seq[String], Seq[String]) =
    arguments.span(_ != separator) match {
      case (a, b) => (a, b.drop(1))
    }
}

private[mill] object PluginArgumentParser {

  val separator: String = "--"

  val default: PluginArgumentParser =
    new PluginArgumentParser(
      new ConsolidationArgumentParser(
        new ConsoleOutputArgument.Parser(),
        new FileOutputArgument.Parser(),
        new HaltOnFailureArgument.Parser(),
        new ModuleSelectorArgument.Parser()
      ),
      TestArguments.defaultParser,
    )
}
