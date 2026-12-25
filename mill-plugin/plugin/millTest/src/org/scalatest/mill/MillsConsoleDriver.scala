package org.scalatest.mill

private[mill] trait MillsConsoleDriver {

  /** The text of each line that Mill's console shows, without its line ending, in the order shown. */
  def millsConsoleLines: Seq[String]
}
