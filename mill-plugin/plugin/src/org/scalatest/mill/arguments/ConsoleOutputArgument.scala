package org.scalatest.mill.arguments

import org.scalatest.arguments.RawArguments
import org.scalatest.mill.ScalatestCommandException.UnexpectedArgument
import org.scalatest.mill.arguments.ConsolidationReporterArgument.{HumanReadable, Progress, ProgressAndHumanReadable}

/** An `-o` output argument. */
private[mill] final case class ConsoleOutputArgument(reporter: ConsolidationReporterArgument)

private[mill] object ConsoleOutputArgument {

  val flag: String = "-o"

  /** What `scalatest/test` writes where it is not given an `-o`. */
  val default: ConsoleOutputArgument = ConsoleOutputArgument(ProgressAndHumanReadable(Set.empty, Set.empty))

  final class Parser extends PrefixMatchingParser {

    override val flag: String = ConsoleOutputArgument.flag

    override protected def parse(
      value:              String,
      followingArguments: RawArguments,
      parsedArguments:    ConsolidationArguments
    ): ConsolidationArgumentParseResult =
      Some(
        (value match {
          case "" => ReporterParser.Console.noop
          case ProgressAndHumanReadable.Flag(characters) => ReporterParser.Console.progressAndHumanReadable(characters)
          case Progress.Flag(characters) => ReporterParser.Console.progress(characters)
          case HumanReadable.Flag(characters) => ReporterParser.Console.humanReadable(characters)
          case _ => Left(UnexpectedArgument(s"$flag$value"))
        })
          .flatMap(parsedArguments.withConsoleOutput)
          .map(_ -> followingArguments)
      )
  }
}
