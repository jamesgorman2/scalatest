package org.scalatest.mill

final class HumanReadableOutputFile(path: os.Path) {

  def lines: Seq[String] = os.read.lines(path)

  def trimmedUncolouredLines: Seq[String] = lines.map(line => TestCommandResult.withoutEscapes(line).trim)
}

object HumanReadableOutputFile {

  val testsTxt: os.SubPath = os.sub / "tests.txt"
}
