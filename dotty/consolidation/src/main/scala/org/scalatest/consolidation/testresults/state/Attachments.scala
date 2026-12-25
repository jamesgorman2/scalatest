package org.scalatest.consolidation.testresults.state

import org.scalatest.consolidation.CapturedIO

/**
 * @param failures the failures, in the order in which they were attached
 * @param output   the lines captured from processes, in the order in which they were attached
 */
final case class Attachments(
  failures: Vector[String],
  output:   Vector[CapturedIO]
) {

  private[consolidation] def withFailure(message: String): Attachments = copy(failures = failures :+ message)

  private[consolidation] def withOutput(line: CapturedIO): Attachments = copy(output = output :+ line)

  def isEmpty: Boolean = failures.isEmpty && output.isEmpty
}

object Attachments {

  private[consolidation] val none: Attachments = Attachments(Vector.empty, Vector.empty)
}
