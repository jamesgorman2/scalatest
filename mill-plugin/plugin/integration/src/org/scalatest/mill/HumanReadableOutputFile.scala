package org.scalatest.mill

final class HumanReadableOutputFile(path: os.Path) {

  def lines: Seq[String] = os.read.lines(path)

  def trimmedUncolouredLines: Seq[String] = lines.map(line => MillCommandResult.withoutEscapes(line).trim)
}
