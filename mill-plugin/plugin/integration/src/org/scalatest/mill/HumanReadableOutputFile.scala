package org.scalatest.mill

final class HumanReadableOutputFile(path: os.Path) {

  def text: String = os.read(path)

  def lines: Seq[String] = os.read.lines(path)

  def colourMarkedLines: Seq[String] = lines.map(TestCommandResult.colourMarked)

  def trimmedUncolouredLines: Seq[String] = lines.map(line => TestCommandResult.withoutEscapes(line).trim)
}

object HumanReadableOutputFile {

  val testsTxt: os.SubPath = os.sub / "tests.txt"
}
