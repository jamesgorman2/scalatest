package org.scalatest.mill.output.files

import org.scalatest.mill.ScalatestCommandException

private[mill] case class FileHandles(private val files: Seq[FileWriter]) extends AutoCloseable {
  def clear(): Either[ScalatestCommandException, Unit] =
    files.foldLeft[Either[ScalatestCommandException, Unit]](Right(()))((acc, f) => acc.flatMap(_ => f.clear()))

  override def close(): Unit =
    files.foreach(_.close())
}
