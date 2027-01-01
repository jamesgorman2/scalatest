package org.scalatest.mill.output

import org.scalatest.consolidation.ConsolidatedWriter
import org.scalatest.consolidation.testresults.state.ConsolidatedTestResultState
import org.scalatest.mill.output.files.{FileOutput, OutputFileFailure}

private[mill] type ResultWriter = ConsolidatedWriter

private[mill] final case class ResultWriters(
  private val files:  Seq[FileOutput],
  private val stdout: Option[ResultWriter],
) {

  /**
   * Write every file, then stdout. A file that cannot be written does not stop the other outputs.
   *
   * @return a failure for each file that was not written, in the order given
   */
  def write(consolidatedTestResultState: ConsolidatedTestResultState): Seq[OutputFileFailure] = {
    val unwrittenFiles = files.flatMap(_.write(consolidatedTestResultState).left.toOption)
    stdout.foreach(_(consolidatedTestResultState))
    unwrittenFiles
  }

  /** Ends every file after an evaluation in which no tests ran at all. Writes no result. */
  def endWithoutResult(): Unit = files.foreach(_.endWithoutResult())
}
