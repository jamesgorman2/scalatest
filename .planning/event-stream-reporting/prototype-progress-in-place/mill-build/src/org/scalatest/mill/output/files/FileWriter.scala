package org.scalatest.mill.output.files

import org.scalatest.consolidation.Writer
import org.scalatest.mill.ScalatestCommandException

import java.io.BufferedWriter
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, StandardOpenOption}
import scala.annotation.tailrec
import scala.util.Try

private[mill] final class FileWriter(val path: os.Path) extends Writer {

  override def print(flush: Boolean)(line: String): Unit = {
    fileHandle.write(line)
    if (flush) this.flush()
  }

  override def println(line: String): Unit = {
    fileHandle.write(line)
    fileHandle.newLine()
    fileHandle.flush()
  }

  override def flush(): Unit = fileHandle.flush()

  def close(): Unit = _fileHandle.foreach(_.close())

  def clear(): Either[ScalatestCommandException, Unit] =
    if (os.isDir(path, followLinks = false)) {
      Left(ScalatestCommandException.OutputPathIsDirectory(path))
    } else {
      parentThatIsFile(path) match {
        case Some(file) =>
          Left(ScalatestCommandException.OutputPathParentIsFile(path, file))
        case None =>
          delete().left.map(cause => ScalatestCommandException.OutputFileNotDeleted(path, cause))
      }
    }

  /** Close and delete the file, but only where this writer created it. */
  def discard(): Either[Throwable, Unit] =
    _fileHandle.fold(Right(())) { handle =>
      // Closing writes the text still buffered, so it can fail where writing did.
      Try(handle.close())
      delete()
    }

  private def delete(): Either[Throwable, Unit] =
    Try(Files.deleteIfExists(path.toNIO)).toEither.map(_ => ())

  private var _fileHandle: Option[BufferedWriter] = None

  private def fileHandle: BufferedWriter = _fileHandle.getOrElse {
    Option.when(path.segmentCount > 0)(path / os.up).foreach(parent => Files.createDirectories(parent.toNIO))
    val writer: BufferedWriter =
      Files.newBufferedWriter(path.toNIO, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
    _fileHandle = Some(writer)
    writer
  }

  @tailrec
  private def parentThatIsFile(path: os.Path): Option[os.Path] =
    if (path.segmentCount == 0) None
    else if (os.isFile(path / os.up)) Some(path / os.up)
    else parentThatIsFile(path / os.up)
}
