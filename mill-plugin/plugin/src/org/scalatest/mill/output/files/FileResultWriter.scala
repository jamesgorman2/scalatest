package org.scalatest.mill.output.files

import org.scalatest.consolidation.testresults.state.ConsolidationState
import org.scalatest.mill.output.ResultWriter

import scala.util.Try

/**
 * @param file   the file that takes the result
 * @param writer write the result to `file`
 */
private[mill] final class FileResultWriter(file: FileWriter, writer: ResultWriter) {

  /** Write the result and close the file. Where either fails, delete the file if it is partly written. */
  def write(consolidationState: ConsolidationState): Either[OutputFileFailure, Unit] =
    Try {
      writer(consolidationState)
      file.close()
    }.toEither.left.map(cause => OutputFileFailure(file.path, cause, file.discard().left.toOption))
}
