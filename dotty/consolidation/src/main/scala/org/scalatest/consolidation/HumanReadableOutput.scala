package org.scalatest.consolidation

/** The human-readable output of an ended consolidation, formatted and filtered by the characters of one output argument. */
final class HumanReadableOutput private[consolidation] (lines: Vector[OutputLine], coloured: Boolean) {

  /**
   * Gives each line of the human-readable output to `output`, in order, without its line ending. The last line is the
   * summary line.
   *
   * Throws what `output` throws.
   */
  def writeTo(output: String => Unit): Unit = lines.foreach(line => output(line.rendered(coloured)))
}
