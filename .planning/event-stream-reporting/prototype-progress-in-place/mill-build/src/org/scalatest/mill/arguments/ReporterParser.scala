package org.scalatest.mill.arguments

import org.scalatest.consolidation.{OutputFilter, OutputFormatting}
import org.scalatest.mill.ScalatestCommandException
import org.scalatest.mill.arguments.ConsolidationReporterArgument.{HumanReadable, Json, Noop}

private[mill] object ReporterParser {
  val noop: Either[ScalatestCommandException, ConsolidationReporterArgument] = Right(Noop)

  def progress(characters: String): Either[ScalatestCommandException, ConsolidationReporterArgument] = ???

  def progressAndHumanReadable(characters: String): Either[ScalatestCommandException, ConsolidationReporterArgument] = ???

  def humanReadable(characters: String): Either[ScalatestCommandException, ConsolidationReporterArgument] =
    rejectUnexpectedCharacters(characters, formattingCharacters ++ filterCharacters, ReporterKind.HumanReadable)
      .map(_ => HumanReadable(formattingIn(characters), filtersIn(characters)))

  def json(characters: String): Either[ScalatestCommandException, ConsolidationReporterArgument] =
    rejectUnexpectedCharacters(characters, filterCharacters, ReporterKind.Json)
      .map(_ => Json(filtersIn(characters)))

  private val formattingCharacters: Set[Char] = OutputFormatting.values.map(_.character).toSet

  private val filterCharacters: Set[Char] = OutputFilter.values.map(_.character).toSet

  private def formattingIn(characters: String): Set[OutputFormatting] =
    OutputFormatting.values.filter(formatting => characters.contains(formatting.character)).toSet

  private def filtersIn(characters: String): Set[OutputFilter] =
    OutputFilter.values.filter(filter => characters.contains(filter.character)).toSet

  private def rejectUnexpectedCharacters(characters: String, accepted: Set[Char], reporter: ReporterKind) = {
    val unexpected = characters.filterNot(accepted.contains).distinct
    Either.cond(unexpected.isEmpty, (), ScalatestCommandException.UnexpectedOutputCharacters(reporter, unexpected))
  }
}
