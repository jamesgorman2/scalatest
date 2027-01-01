package org.scalatest.mill.output.files

import org.scalatest.mill.ScalatestCommandException

private[mill] case class FileHandles(private val files: Seq[FileOutput]) extends AutoCloseable {
  def clear(): Either[ScalatestCommandException, Unit] =
    FileOutput.untilFirstFailure(files)(_.clear())

  override def close(): Unit =
    files.flatMap(errorInClosing).headOption.foreach(throw _)

  private def errorInClosing(file: FileOutput): Option[Throwable] =
    try {
      file.close()
      None
    } catch {
      case thrown: Throwable => Some(thrown)
    }
}
