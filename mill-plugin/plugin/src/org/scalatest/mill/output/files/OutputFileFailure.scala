package org.scalatest.mill.output.files

/**
 * @param path          the output file that was not written
 * @param cause         what stopped it being written
 * @param deleteFailure what stopped the partly written file being deleted, if anything did
 */
private[mill] final case class OutputFileFailure(path: os.Path, cause: Throwable, deleteFailure: Option[Throwable]) {

  def line: String =
    s"cannot write $path: $cause" + deleteFailure.fold("")(failure => s"; cannot delete the partly written file: $failure")
}
