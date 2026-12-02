package org.scalatest.mill

/** Where the test command writes one consolidated output. It is deleted before any test starts. */
private[mill] trait ConsolidatedOutputTarget {

  def delete(): Either[TestCommandFailure, Unit]

  /** Writes what `writeOutput` passes to the function it is given. */
  def write(writeOutput: (String => Unit) => Unit): Either[OutputFileNotWritten, Unit]
}
