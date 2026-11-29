package org.scalatest.mill

final class HumanReadableOutputFile(path: os.Path) {

  def text: String = os.read(path)

  def lines: Seq[String] = os.read.lines(path)

  def trimmedUncolouredLines: Seq[String] = lines.map(line => TestCommandResult.withoutEscapes(line).trim)
}
