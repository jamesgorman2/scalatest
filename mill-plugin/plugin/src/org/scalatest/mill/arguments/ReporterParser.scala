package org.scalatest.mill.arguments

import org.scalatest.consolidation.{OutputFilter, OutputFormatting}
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.arguments.ConsolidationReporterArgument.{HumanReadable, Json, Noop, Progress, ProgressAndHumanReadable}

private[mill] sealed abstract class ReporterParser(
  progressKind:                 ReporterKind,
  progressAndHumanReadableKind: ReporterKind,
  progressFormattings:          Set[OutputFormatting]
) {

  def progress(characters: String): Either[ScalatestCommandException, ConsolidationReporterArgument] =
    ReporterParser.parse(characters, progressKind, progressFormattings, Set.empty) { (formattings, _) =>
      Progress(formattings)
    }

  def progressAndHumanReadable(characters: String): Either[ScalatestCommandException, ConsolidationReporterArgument] =
    ReporterParser.parse(
      characters,
      progressAndHumanReadableKind,
      progressFormattings ++ ReporterParser.humanReadableFormattings,
      ReporterParser.everyFilter
    )(ProgressAndHumanReadable(_, _))

  def humanReadable(characters: String): Either[ScalatestCommandException, ConsolidationReporterArgument] =
    ReporterParser.parse(characters, ReporterKind.HumanReadable, ReporterParser.humanReadableFormattings, ReporterParser.everyFilter)(
      HumanReadable(_, _)
    )
}

private[mill] object ReporterParser {

  object Console
      extends ReporterParser(
        progressKind = ReporterKind.ProgressOnConsole,
        progressAndHumanReadableKind = ReporterKind.ProgressAndHumanReadableOnConsole,
        progressFormattings = Set(OutputFormatting.WithoutColour)
      ) {
    val noop: Either[ScalatestCommandException, ConsolidationReporterArgument] = Right(Noop)
  }

  object File
      extends ReporterParser(
        progressKind = ReporterKind.Progress,
        progressAndHumanReadableKind = ReporterKind.ProgressAndHumanReadable,
        progressFormattings = Set(OutputFormatting.WithoutColour, OutputFormatting.Terse)
      ) {
    def json(characters: String): Either[ScalatestCommandException, ConsolidationReporterArgument] =
      parse(characters, ReporterKind.Json, Set.empty, everyFilter)((_, filters) => Json(filters))
  }

  private val humanReadableFormattings: Set[OutputFormatting] = Set(OutputFormatting.WithoutColour, OutputFormatting.Durations)

  private val everyFilter: Set[OutputFilter] = OutputFilter.values.toSet

  private def parse(
    characters:          String,
    reporter:            ReporterKind,
    acceptedFormattings: Set[OutputFormatting],
    acceptedFilters:     Set[OutputFilter]
  )(
    toArgument: (Set[OutputFormatting], Set[OutputFilter]) => ConsolidationReporterArgument
  ): Either[ScalatestCommandException, ConsolidationReporterArgument] = {
    val accepted = acceptedFormattings.map(_.character) ++ acceptedFilters.map(_.character)
    val unexpected = characters.filterNot(accepted.contains).distinct
    Either.cond(
      unexpected.isEmpty,
      toArgument(
        acceptedFormattings.filter(formatting => characters.contains(formatting.character)),
        acceptedFilters.filter(filter => characters.contains(filter.character))
      ),
      ScalatestCommandException.UnexpectedOutputCharacters(reporter, unexpected)
    )
  }
}
