package org.scalatest.tools

private[tools] final case class StatedRun(
  reported: Vector[String],
  eventLogInNotation: String,
  eventLogInFormat: List[String],
  eventNamesOfEachNode: Map[NodePath, Vector[String]] = Map.empty,
  eventLogTheDecoderReads: Option[List[String]] = None
) {

  def linesTheDecoderReads: List[String] = eventLogTheDecoderReads.getOrElse(eventLogInFormat)
}
