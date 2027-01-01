package org.scalatest.mill.arguments

import org.scalatest.consolidation.*
import org.scalatest.mill.output.{ProgressWriter, ResultWriter}

private[mill] type WritersFromArgument = (Option[ProgressWriter], Option[ResultWriter])

private[mill] sealed trait ConsolidationReporterArgument {
  def toWriters(writer: Writer): WritersFromArgument

  def args: String
}

private[mill] object ConsolidationReporterArgument {
  object Noop extends ConsolidationReporterArgument {
    override def toWriters(writer: Writer): WritersFromArgument = (None, None)

    override def args: String = ""
  }

  final case class Progress(outputFormatting: Set[OutputFormatting]) extends ConsolidationReporterArgument {
    def withFormatting(formatting: OutputFormatting): Progress = copy(outputFormatting = outputFormatting + formatting)

    def withHumanReadable: ProgressAndHumanReadable = ProgressAndHumanReadable(outputFormatting, Set.empty)

    override def toWriters(writer: Writer): WritersFromArgument = (???, None)

    override def args: String = s"${Progress.flag}${formattingCharacters(outputFormatting)}"
  }

  object Progress {
    val flag: String = "P"

    val Flag: ReporterFlag = new ReporterFlag(flag)
  }

  final case class HumanReadable(
    outputFormatting: Set[OutputFormatting],
    outputFilters:    Set[OutputFilter]
  ) extends ConsolidationReporterArgument {
    def withFormatting(formatting: OutputFormatting): HumanReadable = copy(outputFormatting = outputFormatting + formatting)

    def withFilter(filter: OutputFilter): HumanReadable = copy(outputFilters = outputFilters + filter)

    override def toWriters(writer: Writer): WritersFromArgument =
      (None, Some(HumanReadableWriter(writer, outputFormatting, outputFilters)))

    override def args: String = s"${HumanReadable.flag}${formattingCharacters(outputFormatting)}${filterCharacters(outputFilters)}"
  }

  object HumanReadable {
    val flag: String = "H"

    val Flag: ReporterFlag = new ReporterFlag(flag)
  }

  final case class ProgressAndHumanReadable(
    outputFormatting: Set[OutputFormatting],
    outputFilters:    Set[OutputFilter]
  ) extends ConsolidationReporterArgument {
    def withFormatting(formatting: OutputFormatting): ProgressAndHumanReadable = copy(outputFormatting = outputFormatting + formatting)

    def withFilter(filter: OutputFilter): ProgressAndHumanReadable = copy(outputFilters = outputFilters + filter)

    override def toWriters(writer: Writer): WritersFromArgument =
      (???, Some(HumanReadableWriter(writer, outputFormatting, outputFilters)))

    override def args: String = s"${ProgressAndHumanReadable.flag}${formattingCharacters(outputFormatting)}${filterCharacters(outputFilters)}"
  }

  object ProgressAndHumanReadable {
    val flag: String = "PH"
    private val flagReverse: String = "HP"

    val Flag: ReporterFlag = new ReporterFlag(flag, flagReverse)
  }

  final case class Json(outputFilters: Set[OutputFilter]) extends ConsolidationReporterArgument {
    def withFilter(filter: OutputFilter): Json = copy(outputFilters = outputFilters + filter)

    override def toWriters(writer: Writer): WritersFromArgument =
      (None, Some(JsonWriter(writer, outputFilters)))

    override def args: String = s"${Json.flag}${filterCharacters(outputFilters)}"
  }

  object Json {
    val flag: String = "J"

    val Flag: ReporterFlag = new ReporterFlag(flag)
  }

  private def formattingCharacters(formatting: Set[OutputFormatting]): String = formatting.map(_.character.toString).mkString

  private def filterCharacters(filters: Set[OutputFilter]): String = filters.map(_.character.toString).mkString
}

private[arguments] final class ReporterFlag(flags: String*) {

  def unapply(text: String): Option[String] = flags.find(text.startsWith).map(flag => text.drop(flag.length))
}
