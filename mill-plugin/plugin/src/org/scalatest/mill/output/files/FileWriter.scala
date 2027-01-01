package org.scalatest.mill.output.files

import org.scalatest.consolidation.Writer
import org.scalatest.mill.ScalatestCommandException

import java.io.BufferedWriter
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, StandardOpenOption}
import scala.annotation.tailrec
import scala.util.Try

/** @param open create the file at the path, which must not exist, and open it */
private[mill] final class FileWriter(val path: os.Path, open: os.Path => BufferedWriter) extends Writer {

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

  /** Create the file now, and not at the first write to it. */
  def create(): Either[ScalatestCommandException, Unit] =
    Try(fileHandle).toEither.map(_ => ()).left.map(cause => ScalatestCommandException.OutputFileNotCreated(path, cause))

  /** Close and delete the file, but only where this writer created it. A second call does nothing. */
  def discard(): Either[Throwable, Unit] =
    _fileHandle.fold(Right(())) { handle =>
      _fileHandle = None
      // Closing writes the text still buffered, so it can fail where writing did, and with an error of any type.
      try {
        handle.close()
      } catch {
        case _: Throwable => ()
      }
      delete()
    }

  private def delete(): Either[Throwable, Unit] =
    Try(Files.deleteIfExists(path.toNIO)).toEither.map(_ => ())

  private var _fileHandle: Option[BufferedWriter] = None

  private def fileHandle: BufferedWriter = _fileHandle.getOrElse {
    val writer = open(path)
    _fileHandle = Some(writer)
    writer
  }

  @tailrec
  private def parentThatIsFile(path: os.Path): Option[os.Path] =
    if (path.segmentCount == 0) None
    else if (os.isFile(path / os.up)) Some(path / os.up)
    else parentThatIsFile(path / os.up)
}

private[mill] object FileWriter {

  /** Create the file at the path, with its missing parent folders, and open it. Fails if anything is at the path. */
  def openNew(path: os.Path): BufferedWriter = {
    Option.when(path.segmentCount > 0)(path / os.up).foreach(parent => Files.createDirectories(parent.toNIO))
    Files.newBufferedWriter(path.toNIO, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
  }
}
