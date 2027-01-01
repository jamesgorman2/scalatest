package org.scalatest.mill

object HumanReadableLines {

  private val colour: String = "\u001b\\[[0-9;]*m"

  def withoutColourOrIndent(lines: Seq[String]): Seq[String] = lines.map(withoutColour(_).trim)

  def withoutColour(text: String): String = text.replaceAll(colour, "")
}
