package org.scalatest.mill.arguments

import org.scalatest.consolidation.*
import org.scalatest.mill.output.{CountsLines, ProgressLine, ProgressWriter, RedrawnCounts, ResultWriter, TerseProgress}

import scala.concurrent.duration.FiniteDuration

private[mill] type WritersFromArgument = (Option[ProgressWriter], Option[ResultWriter])

private[mill] sealed trait ConsolidationReporterArgument {

  /**
   * @param progressLine the line in which the latest counts replace the earlier ones. If `None`, the counts are written to
   *                     `writer` in whole lines. Terse progress always goes to `writer`.
   * @param interval     the shortest time between two whole counts lines while the tests run
   * @param now          the time since a fixed moment
   */
  def toWriters(writer: Writer, progressLine: Option[ProgressLine], interval: FiniteDuration, now: () => FiniteDuration): WritersFromArgument

  def args: String
}

private[mill] object ConsolidationReporterArgument {
  object Noop extends ConsolidationReporterArgument {
    override def toWriters(writer: Writer, progressLine: Option[ProgressLine], interval: FiniteDuration, now: () => FiniteDuration): WritersFromArgument = (None, None)

    override def args: String = ""
  }

  final case class Progress(outputFormatting: Set[OutputFormatting]) extends ConsolidationReporterArgument {
    def withFormatting(formatting: OutputFormatting): Progress = copy(outputFormatting = outputFormatting + formatting)

    def withHumanReadable: ProgressAndHumanReadable = ProgressAndHumanReadable(outputFormatting, Set.empty)

    override def toWriters(writer: Writer, progressLine: Option[ProgressLine], interval: FiniteDuration, now: () => FiniteDuration): WritersFromArgument =
      (Some(progressWriter(writer, progressLine, interval, now, outputFormatting, humanReadableOutputFollows = false)), None)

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

    override def toWriters(writer: Writer, progressLine: Option[ProgressLine], interval: FiniteDuration, now: () => FiniteDuration): WritersFromArgument =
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

    override def toWriters(writer: Writer, progressLine: Option[ProgressLine], interval: FiniteDuration, now: () => FiniteDuration): WritersFromArgument =
      (
        Some(progressWriter(writer, progressLine, interval, now, outputFormatting, humanReadableOutputFollows = true)),
        Some(HumanReadableWriter(writer, outputFormatting, outputFilters)),
      )

    override def args: String = s"${ProgressAndHumanReadable.flag}${formattingCharacters(outputFormatting)}${filterCharacters(outputFilters)}"
  }

  object ProgressAndHumanReadable {
    val flag: String = "PH"
    private val flagReverse: String = "HP"

    val Flag: ReporterFlag = new ReporterFlag(flag, flagReverse)
  }

  final case class Json(outputFilters: Set[OutputFilter]) extends ConsolidationReporterArgument {
    def withFilter(filter: OutputFilter): Json = copy(outputFilters = outputFilters + filter)

    override def toWriters(writer: Writer, progressLine: Option[ProgressLine], interval: FiniteDuration, now: () => FiniteDuration): WritersFromArgument =
      (None, Some(JsonWriter(writer, outputFilters)))

    override def args: String = s"${Json.flag}${filterCharacters(outputFilters)}"
  }

  object Json {
    val flag: String = "J"

    val Flag: ReporterFlag = new ReporterFlag(flag)
  }

  private def progressWriter(
    writer:                     Writer,
    progressLine:               Option[ProgressLine],
    interval:                   FiniteDuration,
    now:                        () => FiniteDuration,
    outputFormatting:           Set[OutputFormatting],
    humanReadableOutputFollows: Boolean,
  ): ProgressWriter = {
    val coloured = !outputFormatting.contains(OutputFormatting.WithoutColour)
    if (outputFormatting.contains(OutputFormatting.Terse))
      new TerseProgress(writer, coloured, humanReadableOutputFollows)
    else
      progressLine.fold(new CountsLines(writer, interval, now, coloured, humanReadableOutputFollows))(
        new RedrawnCounts(_, stdout = writer, coloured, humanReadableOutputFollows)
      )
  }

  private def formattingCharacters(formatting: Set[OutputFormatting]): String = formatting.map(_.character.toString).mkString

  private def filterCharacters(filters: Set[OutputFilter]): String = filters.map(_.character.toString).mkString
}

private[arguments] final class ReporterFlag(flags: String*) {

  def unapply(text: String): Option[String] = flags.find(text.startsWith).map(flag => text.drop(flag.length))
}
