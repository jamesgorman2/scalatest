package org.scalatest.consolidation

import org.scalatest.tools.AnsiColor
import org.scalatest.tools.StringReporter

private[scalatest] final case class Segment(text: String, colour: Option[AnsiColor]) {

  def rendered(coloured: Boolean): String =
    if (coloured)
      colour.map(_.code + text + StringReporter.ansiReset).getOrElse(text)
    else
      text

  def splitAtLineBreaks: Vector[Segment] = text.split("\n", -1).toVector.map(piece => Segment(piece.stripSuffix("\r"), colour))
}

private[scalatest] object Segment {

  def apply(text: String, colour: AnsiColor): Segment = Segment(text, Some(colour))

  extension (segments: Vector[Segment]) {
    def rendered(coloured: Boolean): String = segments.map(_.rendered(coloured)).mkString
  }
}
