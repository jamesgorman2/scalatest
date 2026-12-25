package org.scalatest.mill

private[mill] object HumanReadableLines {

  private val colour: String = "\u001b\\[[0-9;]*m"

  def withoutColourOrIndent(lines: Seq[String]): Seq[String] = lines.map(_.replaceAll(colour, "").trim)
}
