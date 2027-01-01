package org.scalatest.mill.output.files

import org.scalatest.mill.ScalatestCommandException

private[mill] case class FileHandles(private val files: Seq[FileOutput]) extends AutoCloseable {
  def clear(): Either[ScalatestCommandException, Unit] =
    FileOutput.untilFirstFailure(files)(_.clear())

  override def close(): Unit =
    files.foreach(_.close())
}
